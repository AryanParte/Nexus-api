"""Observed monitoring acceptance against an already isolated Compose stack."""
import json
from concurrent.futures import ThreadPoolExecutor
from traffic import percentile
import math
from pathlib import Path
import subprocess
import time
import urllib.parse
import urllib.request
from traffic import exercise


def get(url):
    with urllib.request.urlopen(url,timeout=10) as response:return json.load(response)


def wait_for(predicate,seconds=45):
    deadline=time.monotonic()+seconds
    while time.monotonic()<deadline:
        try:
            result=predicate()
            if result:return result
        except (OSError,ValueError,AssertionError):pass
        time.sleep(1)
    raise AssertionError('Monitoring condition did not become true within deadline.')


def verify(root,out,env,compose,run,base_url):
    out.mkdir(parents=True,exist_ok=True)
    prom='http://127.0.0.1:'+env['NEXUS_PROMETHEUS_PORT'];grafana='http://127.0.0.1:'+env['NEXUS_GRAFANA_PORT'];provider='http://127.0.0.1:'+env['NEXUS_PROVIDER_PORT']
    def query(expression):
        data=get(prom+'/api/v1/query?'+urllib.parse.urlencode({'query':expression}))
        assert data['status']=='success';return data['data']['result']
    def values(expression):return [float(r['value'][1]) for r in query(expression)]
    wait_for(lambda:len(values('up'))==2 and all(v==1 for v in values('up')))
    wait_for(lambda:get(grafana+'/api/health').get('database')=='ok')
    dashboard=get(grafana+'/api/dashboards/uid/nexus-overview')['dashboard']
    assert dashboard['uid']=='nexus-overview'
    wait_for(lambda:len(values('sum by(api_version)(rate(nexus_provider_requests_seconds_count{api_version=~"v1|v2"}[2m]))'))==2)
    rate=values('sum(rate(nexus_provider_requests_seconds_count{api_version=~"v1|v2"}[2m]))');assert rate==[0.0],rate
    empty_p95=values('histogram_quantile(0.95,sum by(le)(rate(nexus_provider_requests_seconds_bucket{api_version=~"v1|v2"}[2m])))');assert not empty_p95 or all(math.isnan(v) for v in empty_p95)
    result={'status':'RUNNING','noTraffic':{'requestsPerSecond':0,'latencyUndefined':True},'dashboardUid':dashboard['uid']}
    def management_request(_):
        begin=time.perf_counter()
        assert get(base_url+'/api/v1/system')['status']=='UP'
        return round((time.perf_counter()-begin)*1000,3)
    with ThreadPoolExecutor(max_workers=4) as pool:
        management_latencies=list(pool.map(management_request,range(40)))
    result['managementWorkload']={'requests':40,'workers':4,'errors':0,'p50Ms':percentile(management_latencies,.5),'p95Ms':percentile(management_latencies,.95),'maxMs':max(management_latencies),'rawMs':management_latencies}
    boundaries={}
    for service,key,port in [('orders-monitor','NEXUS_PROVIDER_PORT','18081'),('prometheus','NEXUS_PROMETHEUS_PORT','9090'),('grafana','NEXUS_GRAFANA_PORT','3000')]:
        container=subprocess.check_output(compose+['ps','-q',service],env=env,text=True).strip()
        fmt='{"ports":{{json .HostConfig.PortBindings}},"user":{{json .Config.User}},"readOnly":{{json .HostConfig.ReadonlyRootfs}},"memoryLimit":{{json .HostConfig.Memory}}}'
        inspected=json.loads(subprocess.check_output(['docker','inspect','--format',fmt,container],text=True))
        assert inspected['ports']=={port+'/tcp':[{'HostIp':'127.0.0.1','HostPort':env[key]}]},service
        assert inspected['readOnly'] and inspected['memoryLimit']>0 and inspected['user'] not in ('','0','root'),service
        boundaries[service]=inspected
    result['runtimeBoundaries']=boundaries
    result['baseline']=exercise(provider,100,4,0,False);assert result['baseline']['status']=='PASS'
    result['controlled']=exercise(provider,240,4,.4,True);assert result['controlled']['status']=='PASS'
    assert result['controlled']['scenarios']['slow']['p50Ms']>=100
    assert result['controlled']['total']['httpErrors']==48
    expected={v:result['baseline']['versions'][v]['requests']+result['controlled']['versions'][v]['requests'] for v in ('v1','v2')}
    def observed():return {r['metric']['api_version']:int(float(r['value'][1])) for r in query('sum by(api_version)(nexus_provider_requests_seconds_count{api_version=~"v1|v2"})')}
    wait_for(lambda:observed()==expected)
    result['exactRequestCounts']=observed()
    panel_results={}
    for panel in dashboard['panels']:
        if 'targets' not in panel:continue
        expression=panel['targets'][0]['expr'];rows=query(expression)
        panel_results[panel['title']]=rows
        assert rows and any(math.isfinite(float(r['value'][1])) for r in rows),panel['title']
    result['queries']=panel_results
    shares=[float(r['value'][1]) for r in panel_results['Version request share']];assert abs(sum(shares)-1)<.001
    errors=[float(r['value'][1]) for r in panel_results['Provider server error rate']];assert all(0<v<1 for v in errors)
    # Show the real provisioned dashboard, including its query responses, in Chromium.
    browser_env=env|{'NEXUS_BASE_URL':base_url,'NEXUS_GRAFANA_URL':grafana,'NEXUS_EVIDENCE_DIR':str(out/'browser')}
    run('monitoring-browser',['scripts/npm-local.sh','--prefix','tests/browser','run','check:monitoring'],env=browser_env)
    result['browser']=json.loads((out/'browser/monitoring-report.json').read_text());assert result['browser']['status']=='PASS'
    # Request IDs correlate logs; sensitive query/header values never enter structured request logs.
    marker='private_query_marker_phase9'
    for origin,path in [(provider,'/v1/orders/42'),(base_url,'/api/v1/apis')]:
        request=urllib.request.Request(origin+path+'?token='+marker,headers={'X-Request-Id':'phase9_log_correlation','X-Nexus-Runner':marker})
        with urllib.request.urlopen(request,timeout=10) as response:assert response.status==200 and response.headers['X-Request-Id']=='phase9_log_correlation'
    logs=run('monitoring-correlation-logs',compose+['logs','--no-color','app','orders-monitor'])
    assert marker not in logs
    records=[]
    for line in logs.splitlines():
        try:records.append(json.loads(line[line.index('{'):]))
        except (ValueError,KeyError):pass
    correlated=[r for r in records if r.get('requestId')=='phase9_log_correlation']
    assert any(r.get('message')=='HTTP request completed' for r in correlated)
    assert any(r.get('message')=='Provider request completed' for r in correlated)
    result['structuredCorrelation']={'status':'PASS','records':correlated,'sensitiveQueryAbsent':True}
    run('monitoring-stop',compose+['stop','prometheus','grafana'])
    result['duringMonitoringOutage']=exercise(provider,30,2,0,False);assert result['duringMonitoringOutage']['status']=='PASS'
    assert get(base_url+'/api/v1/system')['status']=='UP'
    run('monitoring-restart',compose+['start','prometheus','grafana'])
    wait_for(lambda:len(values('up'))==2 and all(v==1 for v in values('up')))
    wait_for(lambda:get(grafana+'/api/health').get('database')=='ok')
    result['monitoringRecovery']='PASS'
    info=json.loads(subprocess.check_output(['docker','info','--format','{{json .}}'],text=True))
    result['dockerResources']={k:info[k] for k in ('NCPU','MemTotal','Architecture','OperatingSystem')}
    ids=subprocess.check_output(compose+['ps','-q'],env=env,text=True).split()
    stats=run('monitoring-resource-snapshot',['docker','stats','--no-stream','--format','{{json .}}']+ids)
    result['containerStats']=[json.loads(line) for line in stats.splitlines() if line.startswith('{')]
    result['status']='PASS';(out/'report.json').write_text(json.dumps(result,indent=2,allow_nan=False)+'\n')
    return result
