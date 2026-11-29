"""Real release/consumer/recovery acceptance in the full verifier's disposable stack."""
import json
from pathlib import Path
import socket
import subprocess
import time
import urllib.parse
import urllib.error
import urllib.request
from release_runner import Runner, initialize, atomic_json, runner_lock
from monitoring_check import wait_for, get


def verify(root,out,env,compose,run,base_url,project):
    out.mkdir(parents=True,exist_ok=True)
    with socket.socket() as port:
        port.bind(('127.0.0.1',0));active_port=port.getsockname()[1]
    home=out/'runner'
    r=initialize(root,home,{'project':project,'network':project+'_default','apiOrigin':base_url,'providerPort':active_port,'managedStack':False},{key:env[key] for key in ('NEXUS_RUNNER_TOKEN','NEXUS_DB_PASSWORD','NEXUS_GRAFANA_PASSWORD')})
    result={'status':'RUNNING','checks':[]}
    def save():atomic_json(out/'report.json',result)
    def check(name,value):result['checks'].append({'name':name,'evidence':value});save()
    def cli(name,args,expected=0):
        log=out/(name+'.log')
        with log.open('w') as stream:completed=subprocess.run(['scripts/demo.sh','--workspace',str(home),*args],cwd=root,env=env,stdout=stream,stderr=subprocess.STDOUT,timeout=240)
        assert completed.returncode==expected,f'{name}: expected {expected}, got {completed.returncode}; see {log}'
        return log.read_text()
    def reload():return Runner(root,home)
    try:
        seed=r.seed(already_built=True);epoch=r.api.call('/releases/deployment')['registry_epoch'];again=r.seed(already_built=True)
        assert seed==again and epoch==r.api.call('/releases/deployment')['registry_epoch'];result['seed']=seed
        check('idempotent-seed',{'epochUnchanged':True,'image':r.state['image'],'consumerBuild':r.state['consumerBuild']})
        initial=r.deploy('v1');assert initial['state']=='SUCCEEDED';result['initial']=initial
        r.assert_active_matches();result['v1Traffic']=r.traffic('v1',20)
        assert result['v1Traffic']['requests']==40
        with urllib.request.urlopen(r.active_origin+'/v1/orders/42') as response:assert json.load(response)['totalCents']==1299
        for path in ('/v2/orders/42','/orders/42'):
            try:urllib.request.urlopen(r.active_origin+path)
            except urllib.error.HTTPError as error:assert error.code==404
            else:raise AssertionError('Undeclared API route is served')
        check('observed-v1-activation',initial['observation'])
        before=r.api.call('/releases/deployment');container=r.inspect(r.active_name)['Id']
        blocked=r.deploy('unsafe');assert blocked['state']=='BLOCKED'
        assert r.api.call('/releases/deployment')==before and r.inspect(r.active_name)['Id']==container
        reasons={reason['code'] for reason in blocked['decision']['reasons']}
        assert 'STRUCTURAL_EVIDENCE_REQUIRED' in reasons and 'TRUSTED_CONTRACT_EVIDENCE_REQUIRED' in reasons
        result['unsafe']=blocked;check('unsafe-release-leaves-v1-untouched',{'sameContainer':True,'sameDeploymentSlot':True,'reasons':sorted(reasons)})
        source=r.start_migration();assert source['status']=='MIGRATING'
        try:r.migrate()
        except RuntimeError as error:assert 'does not serve v2' in str(error)
        else:raise AssertionError('Migration completed before target deployment')
        check('migration-cannot-retire-before-target-is-active',{'sourceStatus':r.api.call('/bindings/'+source['id'])['status']})
        cli('interrupted-activation',['release','coexist','--interrupt-after-begin'],75)
        r=reload();pending=r.state['pending'];attempt=r.api.call('/releases/attempts/'+pending['attemptId']);assert attempt['state']=='ACTIVATING'
        assert r.api.call('/releases/deployment')['reserved_attempt']==attempt['id']
        run('release-interruption-backend-restart',compose+['restart','app'])
        wait_for(lambda:get(base_url+'/api/v1/system')['status']=='UP',60)
        assert r.api.call('/releases/attempts/'+attempt['id'])['state']=='ACTIVATING'
        cli('interrupted-recovery',['recover']);r=reload();r.assert_active_matches()
        assert r.api.call('/releases/attempts/'+attempt['id'])['state']=='RECOVERED'
        assert r.api.call('/releases/deployment')['active_attempt']==initial['attempt']['id']
        result['interruption']={'attemptId':attempt['id'],'events':r.api.call('/releases/attempts/'+attempt['id']+'/events')}
        check('fresh-process-recovery-after-backend-restart',result['interruption'])
        cli('unhealthy-activation',['release','coexist','--fail-activation'],3)
        r=reload();failed_id=r.state['pending']['attemptId'];assert r.api.call('/releases/attempts/'+failed_id)['state']=='RECOVERY_REQUIRED'
        assert r.status()['runtimeMatchesConfirmed'] is False
        assert r.api.call('/releases/deployment')['reserved_attempt']==failed_id
        cli('unhealthy-recovery',['recover']);r=reload();r.assert_active_matches()
        assert r.api.call('/releases/attempts/'+failed_id)['state']=='RECOVERED'
        check('real-stopped-candidate-recovery',{'attemptId':failed_id,'events':r.api.call('/releases/attempts/'+failed_id+'/events')})
        scenario=json.loads(cli('complete-scenario',['scenario']))
        assert scenario['status']=='PASS';result['scenario']=scenario
        coexist=scenario['steps']['coexist'];assert coexist['state']=='SUCCEEDED';result['coexist']=coexist
        migrated=scenario['steps']['migration'];assert migrated['status']=='RETIRED'
        r=reload()
        fulfillment=r.api.call('/bindings/'+r.state['bindings']['v1/fulfillment-worker']);target=r.api.call('/bindings/'+r.state['bindings']['v2/invoice-worker'])
        assert fulfillment['status']=='ACTIVE' and target['status']=='ACTIVE'
        result['migration']={'oldInvoice':migrated,'fulfillment':fulfillment,'newInvoice':target}
        check('verified-consumer-migration-keeps-fulfillment-on-v1',result['migration'])
        protected=r.deploy('v1',action='RESTORE');assert protected['state']=='BLOCKED'
        assert 'OMITTED_SUPPORTED_LINE' in {reason['code'] for reason in protected['decision']['reasons']}
        result['protectedRestore']=protected
        restored=r.deploy('coexist',action='RESTORE');assert restored['state']=='SUCCEEDED';result['gatedRestore']=restored
        check('restore-is-gated-against-current-consumers',{'v1Only':'BLOCK','coexist':'SUCCEEDED'})
        # A lost acknowledgement after a real success must not trigger an accidental rollback.
        r.state['pending']={'attemptId':restored['attempt']['id'],'decisionId':restored['decision']['id'],'descriptor':r.descriptor('coexist'),'previous':r.descriptor('coexist'),'phase':'ACTIVATING'};r.save()
        container=r.inspect(r.active_name)['Id'];cli('success-ack-reconciliation',['recover']);r=reload()
        assert r.inspect(r.active_name)['Id']==container and r.state['pending'] is None
        check('lost-success-ack-keeps-confirmed-container',{'containerUnchanged':True})
        # Use the same graph definitions, with an explicit real active-provider scrape target.
        prom_config=out/'prometheus.yaml'
        prom_config.write_text((root/'infra/prometheus/prometheus.yaml').read_text()+"\n  - job_name: orders-active\n    metrics_path: /actuator/prometheus\n    scrape_interval: 5s\n    static_configs:\n      - targets: ['orders-active:18081']\n")
        override=out/'monitoring-overlay.json'
        override.write_text(json.dumps({'services':{'prometheus':{'volumes':[str(prom_config)+':/etc/prometheus/prometheus.yml:ro']},'grafana':{'volumes':[str(root/'infra/grafana/demo-dashboards')+':/var/lib/grafana/dashboards:ro']}}}))
        run('active-provider-monitoring',compose+['-f',str(override),'up','--no-build','--no-deps','--detach','--wait','--wait-timeout','120','prometheus','grafana'])
        prom='http://127.0.0.1:'+env['NEXUS_PROMETHEUS_PORT']
        def query(expression):return get(prom+'/api/v1/query?'+urllib.parse.urlencode({'query':expression}))['data']['result']
        wait_for(lambda:any(row['value'][1]=='1' for row in query('up{job="orders-active"}')))
        result['migratedTraffic']=r.traffic('v2',24)
        def counts():return {row['metric']['api_version']:int(float(row['value'][1])) for row in query('sum by(api_version)(nexus_provider_requests_seconds_count{job="orders-active",api_version=~"v1|v2"})')}
        wait_for(lambda:counts()=={'v1':24,'v2':24})
        result['activeProviderCounts']=counts()
        check('real-java-consumers-feed-both-version-metrics',result['activeProviderCounts'])
        before=r.api.call('/system')['installationId'];run('active-deployment-backend-restart',compose+['restart','app'])
        wait_for(lambda:get(base_url+'/api/v1/system')['status']=='UP',60);r=reload();r.assert_active_matches();assert r.api.call('/system')['installationId']==before
        check('confirmed-active-provider-survives-control-plane-restart',{'activeAttempt':r.api.call('/releases/deployment')['active_attempt']})
        # Exercise repeatable scenario completion as a new command without seeding duplicate resources.
        repeated=json.loads(cli('repeat-scenario',['scenario']));assert repeated['status']=='ALREADY_COMPLETE'
        r=reload();r.assert_active_matches()
        result['final']=r.status();result['runtimeImageId']=r.inspect(r.active_name)['Image'];result['status']='PASS'
        atomic_json(out/'report.json',result)
        browser_env=env|{'NEXUS_BASE_URL':base_url,'NEXUS_GRAFANA_URL':'http://127.0.0.1:'+env['NEXUS_GRAFANA_PORT'],'NEXUS_RELEASE_EVIDENCE':str(out/'report.json'),'NEXUS_EVIDENCE_DIR':str(out/'browser')}
        run('release-browser',['scripts/npm-local.sh','--prefix','tests/browser','run','check:release'],env=browser_env)
        result['browser']=json.loads((out/'browser/release-report.json').read_text());assert result['browser']['status']=='PASS'
        save()
        return result
    except Exception as error:
        result['status']='FAIL';result['error']=str(error);save();raise
    finally:
        # This is disposal of an entire acceptance installation, not a production release transition.
        for container in r.docker('ps','-aq','--filter','label=dev.nexus.runner.owner='+r.state['owner']).split():r.remove(container)
        result['acceptanceRuntimeDisposed']=True
        result['runtimeClaim']='Observed during checks; disposable provider removed for whole-stack teardown. Not a currently active workspace deployment.'
        save()
