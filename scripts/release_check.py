"""Real release/consumer/recovery acceptance in the full verifier's disposable stack."""
import json
import os
import uuid
from pathlib import Path
import socket
import subprocess
import time
import urllib.parse
import urllib.error
import urllib.request
from release_runner import ApiError, Runner, initialize, atomic_json, runner_lock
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
        cli('failed-first-activation',['release','v1','--fail-activation'],3)
        r=reload();first_attempt=r.state['pending']['attemptId']
        assert r.api.call('/releases/deployment')['active_attempt'] is None
        assert r.api.call('/releases/attempts/'+first_attempt)['state']=='RECOVERY_REQUIRED'
        cli('failed-first-recovery',['recover']);r=reload()
        assert r.inspect(r.active_name) is None and r.api.call('/releases/deployment')['reserved_attempt'] is None
        check('failed-first-deployment-recovers-by-confirming-absence',{'attemptId':first_attempt,'events':r.api.call('/releases/attempts/'+first_attempt+'/events')})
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
        epoch=r.api.call('/releases/deployment')['registry_epoch']
        cli('repeat-seed-after-migration',['seed']);r=reload()
        assert r.api.call('/releases/deployment')['registry_epoch']==epoch
        check('seed-after-migration-preserves-registry-epoch',{'epoch':epoch})
        # Public policy evaluation of a proposed shutdown: no provider is stopped or claimed.
        slot=r.api.call('/releases/deployment');container=r.inspect(r.active_name)['Id']
        retirement=r.api.call('/releases/decisions',{'id':str(uuid.uuid4()),'action':'RELEASE',
            'providerImageId':coexist['decision']['providerImageId'],'configurationHash':coexist['decision']['configurationHash'],
            'surfaces':[],'retireLineIds':[r.state['lines']['v1'],r.state['lines']['v2']]})
        assert retirement['decision']=='BLOCK'
        assert any(reason['code']=='PROTECTED_CONSUMERS' and reason.get('detail')==r.state['lines']['v1'] for reason in retirement['reasons'])
        assert slot==r.api.call('/releases/deployment') and container==r.inspect(r.active_name)['Id']
        check('retirement-rejected-while-fulfillment-remains-protected',retirement)
        # A metadata edit invalidates a real ALLOW before claim; no reservation is acquired.
        eligible=r.prepare(r.descriptor('coexist'),'RELEASE');assert eligible['decision']=='ALLOW'
        metadata=r.api.call('/apis/'+r.state['apiId'])
        r.api.call('/apis/'+r.state['apiId'],{'description':metadata['description']+' (freshness check)',
            'owner':metadata['owner'],'expectedRevision':metadata['revision']},method='PATCH')
        current_epoch=r.api.call('/releases/deployment')['registry_epoch']
        assert current_epoch>eligible['registryEpoch'], 'Registry mutation did not advance the policy epoch'
        try:r.api.call('/runner/releases/claims',{'attemptId':str(uuid.uuid4()),'decisionId':eligible['id']})
        except ApiError as error:assert error.status==409 and error.code=='STALE_DECISION'
        else:raise AssertionError('Stale release was claimed')
        assert r.api.call('/releases/deployment')['reserved_attempt'] is None
        check('registry-edit-invalidates-real-allow-before-claim',{'decisionId':eligible['id'],'decisionEpoch':eligible['registryEpoch'],'currentEpoch':current_epoch,'rejection':'STALE_DECISION'})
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
        active=r.inspect(r.active_name)['Id']
        run('control-plane-outage',compose+['stop','app'])
        try:
            try:r.deploy('coexist')
            except OSError:pass
            else:raise AssertionError('Release proceeded without the control plane')
            r.verify_consumer_artifacts()
            traffic=out/'control-plane-outage-traffic.json'
            classpath=str(home/'consumers/classes')+os.pathsep+str(home/'consumers/lib/*')
            run('consumers-during-control-plane-outage',[str(Path(env['JAVA_HOME'])/'bin/java'),'-cp',classpath,
                'dev.nexus.examples.consumers.ConsumerTraffic',r.active_origin,'v2','8',str(traffic)])
            observed=json.loads(traffic.read_text());assert observed['status']=='PASS' and observed['requests']==16
            assert r.inspect(r.active_name)['Id']==active
        finally:
            run('control-plane-restart',compose+['start','app'])
            wait_for(lambda:get(base_url+'/api/v1/system')['status']=='UP',60)
        r.assert_active_matches()
        check('consumer-traffic-continues-while-control-plane-is-down',observed)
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
