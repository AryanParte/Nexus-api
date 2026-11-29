#!/usr/bin/env python3
"""Reproducible local release demo; every Docker operation is scoped to owned resources."""
import argparse
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
from release_runner import Runner, InterruptedActivation, initialize, atomic_json, runner_lock

ROOT=Path(__file__).resolve().parents[1]


def compose(runner):
    if not runner.config.get('managedStack'):raise RuntimeError('This acceptance workspace does not own its parent Compose stack.')
    env_file=runner.home/'compose.env';env_file.touch(mode=0o600,exist_ok=True)
    return ['docker','compose','-p',runner.project,'--env-file',str(env_file),'-f',str(ROOT/'infra/compose.yaml'),'-f',str(ROOT/'infra/compose.demo.yaml')]


def create_default(home):
    # Never adopt an existing installation or database after its ownership/credential file was lost.
    for args in [('ps','-aq'),('volume','ls','-q')]:
        result=subprocess.check_output(['docker',*args,'--filter','label=com.docker.compose.project=nexus-demo'],text=True).strip()
        if result:raise RuntimeError('Existing nexus-demo resources have no local ownership state; refusing to adopt or delete them.')
    private={'NEXUS_DB_PASSWORD':secrets.token_hex(24),'NEXUS_RUNNER_TOKEN':secrets.token_hex(32),'NEXUS_GRAFANA_PASSWORD':secrets.token_urlsafe(48),'NEXUS_HTTP_PORT':'9180','NEXUS_PROMETHEUS_PORT':'9092','NEXUS_GRAFANA_PORT':'3002'}
    config={'project':'nexus-demo','network':'nexus-demo_default','apiOrigin':'http://127.0.0.1:9180','providerPort':18082,'managedStack':True}
    return initialize(ROOT,home,config,private)


def fresh(runner):return Runner(ROOT,runner.home)


def scenario(runner):
    if runner.state.get('scenarioComplete'):
        runner.assert_active_matches()
        runner.traffic('v2',8)
        return {'status':'ALREADY_COMPLETE','evidence':runner.state['scenarioComplete']}
    if runner.state.get('pending'):raise RuntimeError('Recover pending activation before resuming the scenario.')
    result=runner.state.setdefault('scenario',{})
    def record(name,value):
        runner.state.setdefault('scenario',{})[name]=value;runner.save()
    if 'initial' not in result:
        initial=runner.deploy('v1');assert initial['state']=='SUCCEEDED';record('initial',initial)
        record('v1Traffic',runner.traffic('v1',20))
    if 'unsafe' not in runner.state['scenario']:
        before=runner.api.call('/releases/deployment')['active_attempt']
        container=runner.inspect(runner.active_name)['Id']
        blocked=runner.deploy('unsafe');assert blocked['state']=='BLOCKED'
        assert runner.api.call('/releases/deployment')['active_attempt']==before and runner.inspect(runner.active_name)['Id']==container
        record('unsafe',blocked);record('unsafePreservedActiveContainer',True)
    runner.start_migration()
    if 'coexist' not in runner.state['scenario']:
        coexist=runner.deploy('coexist');assert coexist['state']=='SUCCEEDED';record('coexist',coexist)
    if 'migration' not in runner.state['scenario']:
        record('migration',runner.migrate());assert runner.state['scenario']['migration']['status']=='RETIRED'
    if 'protectedRestore' not in runner.state['scenario']:
        blocked=runner.deploy('v1',action='RESTORE');assert blocked['state']=='BLOCKED';record('protectedRestore',blocked)
    record('migratedTraffic',runner.traffic('v2',20))
    runner.state['scenarioComplete']=str(runner.home.relative_to(ROOT)/'scenario.json');runner.save()
    report={'status':'PASS','steps':runner.state['scenario'],'final':runner.status()}
    atomic_json(runner.home/'scenario.json',report)
    return report


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--workspace',type=Path,default=ROOT/'work/demo')
    commands=parser.add_subparsers(dest='command',required=True)
    for name in ('up','seed','scenario','status','recover','migrate'):commands.add_parser(name)
    release=commands.add_parser('release');release.add_argument('profile',choices=['v1','unsafe','coexist']);release.add_argument('--restore',action='store_true');release.add_argument('--interrupt-after-begin',action='store_true');release.add_argument('--fail-activation',action='store_true')
    traffic=commands.add_parser('traffic');traffic.add_argument('--invoice-version',choices=['v1','v2'],default='v2');traffic.add_argument('--rounds',type=int,default=20)
    reset=commands.add_parser('reset');reset.add_argument('--confirm-reset',required=True)
    args=parser.parse_args();home=args.workspace.resolve()
    if home==ROOT/'work' or not home.is_relative_to(ROOT/'work'):raise ValueError('Workspace must be a dedicated directory inside work/.')
    if args.command=='status':
        result=Runner(ROOT,home).status()
    else:
        with runner_lock(home):
            if not (home/'config.json').exists():
                if args.command!='up' or home!=ROOT/'work/demo':raise RuntimeError('Initialize the standard demo using scripts/demo.sh up.')
                r=create_default(home)
            else:r=Runner(ROOT,home)
            if args.command=='up':
                env=r.env|{'NEXUS_DEMO_OWNER':r.state['owner']}
                r.env=env
                r.command('compose-up',compose(r)+['up','--build','--detach','--wait','--wait-timeout','180'])
                r.installation()
                result={'status':'UP','nexus':r.config['apiOrigin'],'provider':r.active_origin,'grafana':'http://localhost:'+r.env['NEXUS_GRAFANA_PORT']+'/d/nexus-overview/nexus','note':'Provider is absent until a gated release succeeds.'}
            elif args.command=='seed':result=r.seed()
            elif args.command=='scenario':result=scenario(r)
            elif args.command=='recover':result=r.recover()
            elif args.command=='migrate':result=r.migrate()
            elif args.command=='release':result=r.deploy(args.profile,'RESTORE' if args.restore else 'RELEASE',args.interrupt_after_begin,args.fail_activation)
            elif args.command=='traffic':result=r.traffic(args.invoice_version,args.rounds)
            elif args.command=='reset':
                if args.confirm_reset!=r.project or not r.config.get('managedStack'):raise RuntimeError('Reset requires the exact owned project name and a managed demo stack.')
                for container in r.docker('ps','-aq','--filter','label=com.docker.compose.project='+r.project).split():r.inspect(container)
                for container in r.docker('ps','-aq','--filter','label=dev.nexus.runner.owner='+r.state['owner']).split():r.remove(container)
                r.env|={'NEXUS_DEMO_OWNER':r.state['owner']}
                r.command('reset-compose',compose(r)+['down','--volumes','--remove-orphans'])
                shutil.rmtree(home)
                result={'status':'RESET','project':r.project,'scope':'Owned demo containers, volumes, and local runner state only; images retained.'}
    print(json.dumps(result,indent=2))
    if result.get('state')=='BLOCKED':return 2
    if result.get('state')=='RECOVERY_REQUIRED':return 3
    return 0


if __name__=='__main__':
    if not __debug__:raise SystemExit('Do not disable assertions for this demo.')
    try:raise SystemExit(main())
    except InterruptedActivation as error:print(str(error),file=sys.stderr);raise SystemExit(75)
    except Exception as error:print(f'Demo command failed: {error}',file=sys.stderr);raise SystemExit(1)
