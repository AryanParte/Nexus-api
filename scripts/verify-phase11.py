#!/usr/bin/env python3
"""Verify the functional interface, SDK, release policy, and local stack in a disposable Compose project."""
from datetime import datetime, timezone
import hashlib
import json
import os
import re
from pathlib import Path
import secrets
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
RUN_ID = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ') + '-' + secrets.token_hex(3)
OUT = ROOT / 'work/evidence/phase11' / RUN_ID
OUT.mkdir(parents=True)
PROJECT = 'nexus-check-p11-' + RUN_ID.lower()
REPORT = {'phase': 11, 'runId': RUN_ID, 'status': 'RUNNING', 'checks': [], 'project': PROJECT}
ENV = os.environ.copy()
ENV['NEXUS_DB_PASSWORD'] = secrets.token_hex(24)
ENV['NEXUS_RUNNER_TOKEN'] = secrets.token_hex(32)
ENV['NEXUS_PHASE6'] = '1'
ENV['NEXUS_GRAFANA_PASSWORD'] = secrets.token_urlsafe(48)
for key in ('NEXUS_PROVIDER_PORT','NEXUS_PROMETHEUS_PORT','NEXUS_GRAFANA_PORT'):
    with socket.socket() as port:
        port.bind(('127.0.0.1',0)); ENV[key] = str(port.getsockname()[1])
with socket.socket() as free_port:
    free_port.bind(('127.0.0.1', 0))
    ENV['NEXUS_HTTP_PORT'] = str(free_port.getsockname()[1])
BASE_URL = 'http://127.0.0.1:' + ENV['NEXUS_HTTP_PORT']
# An explicit empty environment file prevents Compose loading a developer's .env.
ENV_FILE = OUT / 'compose.env'
ENV_FILE.touch(mode=0o600)
COMPOSE = ['docker', 'compose', '-p', PROJECT, '--env-file', str(ENV_FILE),
           '-f', str(ROOT / 'infra/compose.yaml'), '-f', str(ROOT / 'infra/compose.monitoring.yaml')]


def save():
    (OUT / 'report.json').write_text(json.dumps(REPORT, indent=2) + '\n')


def run(name, args, timeout=600, env=None):
    print(f'Checking {name}…', flush=True)
    start = time.monotonic()
    log = OUT / (name + '.log')
    with log.open('w') as stream:
        result = subprocess.run(args, cwd=ROOT, env=env or ENV, stdout=stream,
                                stderr=subprocess.STDOUT, timeout=timeout)
    REPORT['checks'].append({'name': name, 'exitCode': result.returncode,
                             'seconds': round(time.monotonic() - start, 2), 'log': log.name})
    save()
    if result.returncode:
        raise RuntimeError(f'{name} failed; see {log.relative_to(ROOT)}')
    return log.read_text()


def http(path, expected=200, method='GET', body=None, headers=None):
    request = urllib.request.Request(BASE_URL + path, data=body, method=method, headers=headers or {})
    try:
        response = urllib.request.urlopen(request, timeout=15)
    except urllib.error.HTTPError as error:
        response = error
    with response:
        raw = response.read().decode()
        if response.status != expected:
            raise AssertionError(f'{method} {path}: expected {expected}, got {response.status}: {raw[:300]}')
        content = json.loads(raw) if 'json' in response.headers.get('Content-Type', '') else raw
        return content, dict(response.headers)


def ready():
    deadline = time.monotonic() + 100
    while time.monotonic() < deadline:
        try:
            data, _ = http('/actuator/health/readiness')
            if data['status'] == 'UP':
                return
        except (OSError, AssertionError):
            pass
        time.sleep(1)
    raise RuntimeError('Readiness did not recover within 100 seconds.')


def check(name, function):
    print(f'Checking {name}…', flush=True)
    result = function()
    REPORT['checks'].append({'name': name, 'status': 'PASS', 'evidence': result})
    save()
    return result


def runtime_boundaries():
    database = run('inspect-database-ports', COMPOSE + ['ps', '-q', 'postgres']).strip()
    ports = json.loads(run('database-port-bindings', ['docker', 'inspect', '--format', '{{json .HostConfig.PortBindings}}', database]))
    assert not ports, f'Database unexpectedly published: {ports}'
    app = run('inspect-app-id', COMPOSE + ['ps', '-q', 'app']).strip()
    config = json.loads(run('app-runtime-boundary', ['docker', 'inspect', '--format',
        '{"user":{{json .Config.User}},"readOnly":{{json .HostConfig.ReadonlyRootfs}},"ports":{{json .HostConfig.PortBindings}},"mounts":{{json .Mounts}}}', app]))
    assert config['user'] == '10001:10001'
    assert config['readOnly'] is True
    assert config['ports']['9080/tcp'] == [{'HostIp': '127.0.0.1', 'HostPort': ENV['NEXUS_HTTP_PORT']}]
    assert not any('docker.sock' in mount.get('Source', '') for mount in config['mounts'])
    return {'databasePorts': ports, 'appUser': config['user'], 'readOnly': True, 'loopbackOnly': True}


def routes():
    html, _ = http('/')
    assert '<div id="root">' in html and '/assets/' in html
    unknown, headers = http('/api/v1/not-real', 404, headers={'X-Request-Id': 'phase2_http_check'})
    assert unknown['code'] == 'NOT_FOUND' and unknown['requestId'] == 'phase2_http_check'
    assert headers['Content-Type'].startswith('application/problem+json')
    http('/actuator/env', 404)
    for request_headers, expected, code in [
        ({'Content-Type': 'application/json'}, 403, 'MUTATION_FORBIDDEN'),
        ({'Content-Type': 'application/json', 'X-Nexus-Request': '1', 'Origin': 'https://untrusted.example'}, 403, 'MUTATION_FORBIDDEN'),
        ({'Content-Type': 'application/json', 'X-Nexus-Request': '1', 'Origin': BASE_URL}, 405, 'METHOD_NOT_ALLOWED'),
    ]:
        problem, _ = http('/api/v1/system', expected, 'POST', b'{}', request_headers)
        assert problem['code'] == code
    return {'staticUi': True, 'safeErrors': True, 'mutationBoundary': True, 'actuatorEnvExposed': False}


def test_totals():
    totals = dict.fromkeys(('tests', 'failures', 'errors', 'skipped'), 0)
    for path in (ROOT / 'backend/target/surefire-reports').glob('TEST-*.xml'):
        suite = ET.parse(path).getroot()
        for key in totals:
            totals[key] += int(suite.get(key, 0))
    assert totals['tests'] >= 73 and not any(totals[key] for key in ('failures', 'errors', 'skipped'))
    return totals


def source_inventory():
    paths = []
    for directory in ('backend', 'web', 'infra', 'scripts', 'tools', 'tests', 'api', 'examples', 'sdk', '.mvn', '.github'):
        for path in (ROOT / directory).rglob('*'):
            if path.is_file() and not any(part in {'node_modules', 'target', 'dist', '__pycache__'} for part in path.parts):
                paths.append(path)
    paths.extend(ROOT / name for name in ('pom.xml', 'mvnw', 'mvnw.cmd', '.dockerignore', '.gitignore', '.env.example'))
    return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in sorted(paths)}


def main():
    try:
        if not __debug__:
            raise RuntimeError('Verification requires Python assertions; unset PYTHONOPTIMIZE and do not use -O.')
        initial_sources = source_inventory()
        REPORT['initialSourceHashes'] = initial_sources
        save()
        run('management-openapi-validation', [ENV['NEXUS_OASDIFF_PATH'], 'validate', 'api/nexus.openapi.json', '--format', 'json', '--fail-on', 'WARN', '--allow-external-refs=false'])
        local_result = run('local-config-tests', [sys.executable, '-m', 'unittest', 'discover', '-s', 'tests/local', '-v'])
        REPORT['localHelperTests'] = int(re.search(r'Ran (\d+) tests', local_result).group(1))
        run('frontend-install', ['scripts/npm-local.sh', '--prefix', 'web', 'ci'])
        frontend_result = run('frontend-tests', ['scripts/npm-local.sh', '--prefix', 'web', 'test'])
        REPORT['frontendTests'] = int(re.search(r'Tests\s+(\d+) passed', re.sub(r'\x1b\[[0-9;]*m', '', frontend_result)).group(1))
        run('frontend-build', ['scripts/npm-local.sh', '--prefix', 'web', 'run', 'build'])
        run('sdk-regeneration', [sys.executable, 'scripts/generate-sdk.py', '--check'])
        REPORT['sdkGeneration'] = json.loads((ROOT / 'sdk/java/target/regeneration-evidence.json').read_text())
        run('backend-verify', ['./mvnw', '-B', '-ntp', 'clean', 'verify'])
        REPORT['backendTests'] = test_totals()
        REPORT['exampleTests'] = {}
        for module in ('consumers', 'orders-provider'):
            totals = dict.fromkeys(('tests','failures','errors','skipped'), 0)
            for report_file in (ROOT / 'examples' / module / 'target/surefire-reports').glob('TEST-*.xml'):
                suite = ET.parse(report_file).getroot()
                for key in totals: totals[key] += int(suite.get(key, 0))
            assert totals['tests'] > 0 and not any(totals[k] for k in ('failures','errors','skipped'))
            REPORT['exampleTests'][module] = totals
        sdk_totals = dict.fromkeys(('tests','failures','errors','skipped'), 0)
        for report_file in (ROOT / 'sdk/java/target/surefire-reports').glob('TEST-*.xml'):
            suite = ET.parse(report_file).getroot()
            for key in sdk_totals: sdk_totals[key] += int(suite.get(key, 0))
        assert sdk_totals['tests'] >= 6 and not any(sdk_totals[k] for k in ('failures','errors','skipped'))
        REPORT['sdkTests'] = sdk_totals
        generated = ROOT / 'sdk/java/target/generated-sdk'
        compiled_sources = {str(p.relative_to(generated)): hashlib.sha256(p.read_bytes()).hexdigest()
                            for p in sorted((generated / 'src/main/java').rglob('*.java'))}
        assert compiled_sources == REPORT['sdkGeneration']['sourceHashes'], 'Compiled SDK differs from regeneration proof.'
        run('sdk-dependencies', ['./mvnw', '-B', '-ntp', '-f', 'sdk/java/pom.xml', 'dependency:tree'])
        run('consumer-dependencies', ['./mvnw', '-B', '-ntp', '-f', 'examples/consumers/pom.xml', 'dependency:tree'])
        run('backend-dependencies', ['./mvnw', '-B', '-ntp', '-f', 'backend/pom.xml', 'dependency:tree'])
        run('browser-install', ['scripts/npm-local.sh', '--prefix', 'tests/browser', 'ci', '--ignore-scripts'])
        run('chromium-install', ['scripts/npm-local.sh', '--prefix', 'tests/browser', 'exec', '--', 'playwright', 'install', 'chromium'])
        run('compose-up', COMPOSE + ['up', '--build', '--detach', '--wait', '--wait-timeout', '180'])
        check('runtime-boundaries', runtime_boundaries)
        check('http-contracts', routes)
        before, _ = http('/api/v1/system')
        uuid.UUID(before['installationId'])
        assert before['schemaVersion'] == '5'
        REPORT['initialSystem'] = before
        def mutate(path, data, expected=201):
            return http(path, expected, 'POST', json.dumps(data).encode(), {'Content-Type':'application/json','X-Nexus-Request':'1'})[0]
        api = mutate('/api/v1/apis', {'name':'orders','description':'Registry acceptance','owner':'platform'})
        line = mutate('/api/v1/apis/'+api['id']+'/lines', {'name':'v1'})
        spec = (ROOT / 'api/examples/orders-v1.json').read_text()
        revision = mutate('/api/v1/lines/'+line['id']+'/revisions', {'label':'1.0.0','specification':spec})
        content, _ = http('/api/v1/revisions/'+revision['id']+'/content')
        assert content == spec and revision['sha256'] == hashlib.sha256(spec.encode()).hexdigest()
        duplicate = mutate('/api/v1/lines/'+line['id']+'/revisions', {'label':'1.0.0','specification':spec},200)
        assert duplicate['id'] == revision['id']
        REPORT['registry'] = {'apiId':api['id'],'lineId':line['id'],'revisionId':revision['id'],'sha256':revision['sha256']}

        consumer = mutate('/api/v1/consumers', {'name':'invoice','owner':'finance'})
        binding = mutate('/api/v1/bindings', {'consumerId':consumer['id'],'lineId':line['id']})
        broken = json.loads(spec)
        broken['paths'] = {}
        proposed = mutate('/api/v1/lines/'+line['id']+'/revisions', {'label':'breaking','specification':json.dumps(broken)})
        analysis = mutate('/api/v1/analyses', {'baselineRevisionId':revision['id'],'candidateRevisionId':proposed['id']})
        assert analysis['status'] == 'COMPLETE' and analysis['structuralDecision'] == 'BLOCK'
        assert analysis['releaseAuthorized'] is False
        assert any(f['ruleId'] == 'api-path-removed-without-deprecation' and f['path'] == '/orders' for f in analysis['findings'])
        assert analysis['consumers'][0]['assessment'] == 'POTENTIALLY_AFFECTED'
        raw, _ = http('/api/v1/analyses/'+analysis['id']+'/raw')
        assert any(f['id'] == 'api-path-removed-without-deprecation' for f in raw)
        repeat = mutate('/api/v1/analyses', {'baselineRevisionId':revision['id'],'candidateRevisionId':proposed['id']})
        assert repeat['findings'] == analysis['findings']
        REPORT['analysis'] = analysis
        REPORT['nativeChangelog'] = raw
        sdk_output = OUT / 'sdk-example.json'
        classpath = str(ROOT / 'examples/sdk-usage/target/classes') + os.pathsep + str(ROOT / 'examples/sdk-usage/target/lib/*')
        run('sdk-real-http-example', [str(Path(ENV['JAVA_HOME']) / 'bin/java'), '-cp', classpath,
                                    'dev.nexus.examples.sdk.ManagementExample', BASE_URL + '/api/v1',
                                    str(ROOT / 'api/examples/orders-v1.json'), str(sdk_output)])
        REPORT['sdkExample'] = json.loads(sdk_output.read_text())
        assert REPORT['sdkExample']['status'] == 'PASS'
        assert REPORT['sdkExample']['releaseDecision']['decision'] == 'BLOCK'
        from pact_runner import exercise
        REPORT['pact'] = exercise(ROOT, OUT / 'pact', ENV, BASE_URL)
        browser_env = ENV | {'NEXUS_BASE_URL': BASE_URL, 'NEXUS_EVIDENCE_DIR': str(OUT / 'browser')}
        run('browser-checks', ['scripts/npm-local.sh', '--prefix', 'tests/browser', 'run', 'check'], env=browser_env)
        workflow_env = browser_env | {'NEXUS_EVIDENCE_DIR': str(OUT / 'workflow-browser'), 'NEXUS_PACT_EVIDENCE': str(OUT / 'pact/report.json')}
        run('workflow-browser-checks', ['scripts/npm-local.sh', '--prefix', 'tests/browser', 'run', 'check:workflow'], env=workflow_env)
        REPORT['workflowBrowser'] = json.loads((OUT / 'workflow-browser/workflow-report.json').read_text())
        assert REPORT['workflowBrowser']['status'] == 'PASS'
        from final_check import measure
        REPORT['measurements'] = measure(ROOT, OUT / 'measurements', ENV, COMPOSE, BASE_URL, revision['id'], proposed['id'])
        from monitoring_check import verify as verify_monitoring
        REPORT['monitoring'] = verify_monitoring(ROOT, OUT / 'monitoring', ENV, COMPOSE, run, BASE_URL)
        run('compose-stop-preserving-volume', COMPOSE + ['down'])
        run('compose-recreate', COMPOSE + ['up', '--detach', '--wait', '--wait-timeout', '180'])
        after, _ = http('/api/v1/system')
        assert before['installationId'] == after['installationId']
        assert before['startedAt'] != after['startedAt']
        persisted, _ = http('/api/v1/revisions/'+revision['id']+'/content')
        assert persisted == spec
        saved_analysis, _ = http('/api/v1/analyses/'+analysis['id']+'/report')
        assert saved_analysis == analysis
        sdk_decision, _ = http('/api/v1/releases/decisions/' + REPORT['sdkExample']['releaseDecision']['id'])
        assert sdk_decision['decision'] == 'BLOCK'
        assert sdk_decision['manifest'] == REPORT['sdkExample']['releaseDecision']['manifest']
        for mode in REPORT['pact']['modes'].values():
            v = mode['verification']
            saved, _ = http('/api/v1/verifications/'+v['id'])
            assert saved == v
            d = mode['releaseDecision']
            saved_decision, _ = http('/api/v1/releases/decisions/'+d['id'])
            assert saved_decision == d
        REPORT['checks'].append({'name': 'durable-installation-after-recreation', 'status': 'PASS', 'installationId': after['installationId']})
        run('database-outage', COMPOSE + ['stop', 'postgres'])
        down, _ = http('/actuator/health/readiness', 503)
        live, _ = http('/actuator/health/liveness')
        unavailable, _ = http('/api/v1/system', 503)
        assert down['status'] == 'DOWN' and live['status'] == 'UP'
        assert unavailable['code'] == 'DATABASE_UNAVAILABLE'
        REPORT['outage'] = {'readiness': 503, 'liveness': 200, 'system': 503, 'problemCode': unavailable['code']}
        run('database-restart', COMPOSE + ['start', 'postgres'])
        ready()
        recovered, _ = http('/api/v1/system')
        assert recovered['installationId'] == before['installationId']
        REPORT['checks'].append({'name': 'database-recovery-without-app-restart', 'status': 'PASS'})
        from release_check import verify as verify_release
        REPORT['release'] = verify_release(ROOT, OUT / 'release', ENV, COMPOSE, run, BASE_URL, PROJECT)
        REPORT['browser'] = json.loads((OUT / 'browser/browser-report.json').read_text())
        REPORT['automatedTestCounts'] = {'backend': REPORT['backendTests']['tests'], 'sdk': REPORT['sdkTests']['tests'], 'consumers': REPORT['exampleTests']['consumers']['tests'], 'provider': REPORT['exampleTests']['orders-provider']['tests'], 'frontend': REPORT['frontendTests'], 'localHelpers': REPORT['localHelperTests']}
        REPORT['automatedTestTotal'] = sum(REPORT['automatedTestCounts'].values())
        REPORT['browserCheckTotal'] = sum(len(v['checks']) for v in (REPORT['browser'], REPORT['workflowBrowser'], REPORT['monitoring']['browser'], REPORT['release']['browser']))
        REPORT['imageId'] = run('image-identity', ['docker', 'image', 'inspect', 'nexus-local:phase2', '--format', '{{.Id}}']).strip()
        REPORT['toolchain'] = json.loads((ROOT / 'tools/toolchain-lock.json').read_text())
        REPORT['sourceHashes'] = source_inventory()
        assert REPORT['sourceHashes'] == initial_sources, 'Source files changed during verification; rerun against stable inputs.'
        REPORT['status'] = 'PASS'
    except Exception as error:
        REPORT['status'] = 'FAIL'
        REPORT['error'] = str(error)
        print(f'Verification failed: {error}', file=sys.stderr, flush=True)
    finally:
        try:
            run('runtime-logs', COMPOSE + ['logs', '--no-color', '--tail', '150'])
        except Exception as error:
            REPORT['logCollectionError'] = str(error)
            REPORT['status'] = 'FAIL'
        try:
            run('cleanup-disposable-project', COMPOSE + ['down', '--volumes', '--remove-orphans'])
            REPORT['cleanup'] = 'PASS'
        except Exception as error:
            REPORT['cleanup'] = str(error)
            REPORT['status'] = 'FAIL'
        ENV_FILE.unlink(missing_ok=True)
        REPORT['finishedAt'] = datetime.now(timezone.utc).isoformat()
        save()
    print(f'{REPORT["status"]}: {OUT.relative_to(ROOT) / "report.json"}', flush=True)
    return 0 if REPORT['status'] == 'PASS' else 1


if __name__ == '__main__':
    sys.exit(main())
