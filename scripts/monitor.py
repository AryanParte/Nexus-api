#!/usr/bin/env python3
"""Optional local monitoring; never alters a release slot or an unrelated project."""
import os
from pathlib import Path
import secrets
import subprocess
import sys
import dev

SERVICES=['orders-monitor','prometheus','grafana']

def settings():
    values=dev.environment()
    for key,default in [('NEXUS_PROVIDER_PORT','18081'),('NEXUS_PROMETHEUS_PORT','9090'),('NEXUS_GRAFANA_PORT','3001')]:
        port=int(values.get(key,default))
        if not 1024<=port<=65535:raise ValueError(f'{key} must be between 1024 and 65535.')
        values[key]=str(port)
    ports=[values[k] for k in ('NEXUS_HTTP_PORT','NEXUS_PROVIDER_PORT','NEXUS_PROMETHEUS_PORT','NEXUS_GRAFANA_PORT')]
    if len(set(ports))!=len(ports):raise ValueError('Application and monitoring ports must be distinct.')
    # No interactive administrator is needed: dashboards use anonymous Viewer, with login disabled.
    values['NEXUS_GRAFANA_PASSWORD']=secrets.token_urlsafe(48)
    return values

def main():
    action=sys.argv[1] if len(sys.argv)>1 else 'help'
    if action not in {'up','down','status','logs','traffic','help'}:raise ValueError('Unknown monitoring command.')
    if action=='help':print('Usage: scripts/monitor.sh {up|down|status|logs|traffic}\nup builds the local app and optional sandbox; down removes only monitoring containers and preserves volumes.');return
    values=settings();env=os.environ|values
    compose=dev.BASE+['-f',str(dev.ROOT/'infra/compose.monitoring.yaml')]
    def command(args):subprocess.run(args,cwd=dev.ROOT,env=env,check=True)
    if action=='up':
        command(compose+['up','--build','--detach','--wait','--wait-timeout','180'])
        print(f'Grafana: http://localhost:{values["NEXUS_GRAFANA_PORT"]}/d/nexus-overview/nexus\nPrometheus: http://localhost:{values["NEXUS_PROMETHEUS_PORT"]}\nSandbox provider: http://localhost:{values["NEXUS_PROVIDER_PORT"]}')
    elif action=='down':
        command(compose+['stop']+SERVICES);command(compose+['rm','-f']+SERVICES)
    elif action=='status':command(compose+['ps'])
    elif action=='logs':command(compose+['logs','--tail','100']+SERVICES)
    else:command([sys.executable,str(dev.ROOT/'scripts/traffic.py'),'--url','http://127.0.0.1:'+values['NEXUS_PROVIDER_PORT']]+sys.argv[2:])

if __name__=='__main__':
    try:main()
    except (ValueError,subprocess.CalledProcessError) as error:print(f'Monitoring command failed: {error}',file=sys.stderr);sys.exit(1)
