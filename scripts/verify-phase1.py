#!/usr/bin/env python3
"""Reproduce the local integration proof. Expected negative checks must really fail."""
import hashlib
import json
import os
from pathlib import Path
import platform
import secrets
import shutil
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
import xml.etree.ElementTree as ET
from datetime import datetime, timezone

ROOT = Path(__file__).resolve().parents[1]
SPIKE = ROOT / 'spikes/phase1'
LOCK = json.loads((SPIKE / 'toolchain-lock.json').read_text())
RUN_ID = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ') + '-' + uuid.uuid4().hex[:6]
OUT = ROOT / 'work/evidence/phase1' / RUN_ID
OUT.mkdir(parents=True)
MVN = str(ROOT / 'scripts/mvn-phase1.sh')
JAVA = str(Path(os.environ['JAVA_HOME']) / 'bin/java')
SUMMARY = {'runId': RUN_ID, 'status': 'RUNNING', 'host': platform.platform(), 'checks': []}
PROCESSES = []
HANDLES = []
CONTAINER = None


def digest(path):
    with Path(path).open('rb') as source:
        return hashlib.file_digest(source, 'sha256').hexdigest()


def run(name, args, *, expect_failure=False, env=None, timeout=600):
    print(f'Running {name}...', flush=True)
    started = time.monotonic()
    logfile = OUT / f'{name}.log'
    with logfile.open('w') as log:
        result = subprocess.run(args, cwd=ROOT, env=env, stdout=log,
                                stderr=subprocess.STDOUT, timeout=timeout)
    passed = result.returncode != 0 if expect_failure else result.returncode == 0
    SUMMARY['checks'].append({'name': name, 'exitCode': result.returncode,
                             'expectedFailure': expect_failure, 'passed': passed,
                             'seconds': round(time.monotonic() - started, 3),
                             'log': str(logfile.relative_to(ROOT))})
    if not passed:
        print('\n'.join(logfile.read_text(errors='replace').splitlines()[-35:]), file=sys.stderr)
        raise RuntimeError(f'{name} returned unexpected exit code {result.returncode}')
    print(f'PASS {name}' + (' (expected rejection)' if expect_failure else ''), flush=True)
    return logfile.read_text(errors='replace')


def maven(name, module, *args, **kwargs):
    return run(name, [MVN, '-f', str(SPIKE / module / 'pom.xml'), *args], **kwargs)


def copy_evidence(source, name):
    destination = OUT / name
    shutil.copy2(source, destination)
    return json.loads(destination.read_text())


def http(url):
    # Never use host HTTP_PROXY settings for the isolated loopback probes.
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    with opener.open(url, timeout=3) as response:
        return json.load(response)


def start_provider(name, broken, database_env=None):
    with socket.socket() as reservation:
        reservation.bind(('127.0.0.1', 0))
        port = reservation.getsockname()[1]
    logfile = (OUT / f'{name}.log').open('w')
    HANDLES.append(logfile)
    env = os.environ.copy()
    # A developer's previous provider settings must not influence this proof.
    for key in ('NEXUS_DB_URL', 'NEXUS_DB_USER', 'NEXUS_DB_PASSWORD'):
        env.pop(key, None)
    env.update(database_env or {})
    args = [JAVA, '-jar', str(SPIKE / 'provider/target/provider-0.1.0-SNAPSHOT.jar'),
            f'--server.port={port}', '--server.address=127.0.0.1',
            f'--nexus.spike.broken={str(broken).lower()}']
    process = subprocess.Popen(args, cwd=ROOT, env=env, stdout=logfile, stderr=subprocess.STDOUT)
    PROCESSES.append(process)
    url = f'http://127.0.0.1:{port}'
    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f'{name} exited before readiness; inspect its log')
        try:
            if http(url + '/spike/health').get('status') == 'UP':
                return url
        except (urllib.error.URLError, TimeoutError, ConnectionError):
            pass
        time.sleep(.2)
    raise RuntimeError(f'{name} did not become ready')


def contract_hashes(folder):
    return {p.name: digest(p) for p in sorted(folder.glob('*.json'))}


def main():
    global CONTAINER
    SUMMARY['java'] = run('java-version', [JAVA, '-version']).strip()
    SUMMARY['maven'] = run('maven-version', [MVN, '--version']).strip()
    run('docker-ready', ['docker', 'info', '--format', '{{.ServerVersion}}'], timeout=30)
    SUMMARY['oasdiffBinarySha256'] = digest(os.environ['NEXUS_OASDIFF'])
    for arch in ('arm64', 'amd64'):
        binary_dir = ROOT / 'work/toolchains' / f'oasdiff_1.41.0_linux_{arch}'
        output = run(f'oasdiff-linux-{arch}-startup', [
            'docker', 'run', '--rm', '--platform', f'linux/{arch}', '--network', 'none',
            '--entrypoint', '/probe/oasdiff', '-v', f'{binary_dir}:/probe:ro',
            LOCK['postgres']['image'], '--version'])
        if 'oasdiff version 1.41.0' not in output:
            raise RuntimeError(f'Unexpected oasdiff version for Linux {arch}')
    maven('compatibility', 'compatibility', 'clean', 'test',
          f'-Doasdiff.binary={os.environ["NEXUS_OASDIFF"]}')
    copy_evidence(SPIKE / 'compatibility/target/compatibility-evidence.json', 'compatibility.json')
    maven('provider-build', 'provider', 'clean', 'package')
    maven('consumer-contracts', 'contracts', 'clean', 'test')
    pacts = SPIKE / 'contracts/target/pacts'
    hashes = contract_hashes(pacts)
    if len(hashes) != 2:
        raise RuntimeError('Expected exactly two real generated consumer contracts')
    SUMMARY['contracts'] = hashes
    shutil.copytree(pacts, OUT / 'pacts')
    jar = SPIKE / 'provider/target/provider-0.1.0-SNAPSHOT.jar'
    SUMMARY['providerJarSha256'] = digest(jar)

    # Use a digest-pinned image, unique name, loopback port, and disposable data.
    image = LOCK['postgres']['image']
    run('postgres-pull', ['docker', 'pull', '--platform', 'linux/arm64', image])
    pg_env = os.environ.copy()
    pg_env['POSTGRES_PASSWORD'] = secrets.token_hex(16)
    CONTAINER = subprocess.check_output([
        'docker', 'run', '-d', '--rm', '--name', f'nexus-phase1-{uuid.uuid4().hex[:10]}',
        '--platform', 'linux/arm64', '-e', 'POSTGRES_USER=nexus_spike',
        '-e', 'POSTGRES_DB=nexus_spike', '-e', 'POSTGRES_PASSWORD',
        '-p', '127.0.0.1::5432', image], env=pg_env, text=True).strip()
    deadline = time.monotonic() + 45
    while subprocess.run(['docker', 'exec', CONTAINER, 'pg_isready', '-U', 'nexus_spike'],
                         stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode:
        if time.monotonic() > deadline:
            raise RuntimeError('PostgreSQL did not become ready')
        time.sleep(.25)
    port = subprocess.check_output(['docker', 'port', CONTAINER, '5432/tcp'], text=True).strip().rsplit(':', 1)[1]
    db_env = {'NEXUS_DB_URL': f'jdbc:postgresql://127.0.0.1:{port}/nexus_spike',
              'NEXUS_DB_USER': 'nexus_spike', 'NEXUS_DB_PASSWORD': pg_env['POSTGRES_PASSWORD']}
    good = start_provider('provider-good', False, db_env)
    broken = start_provider('provider-broken', True)
    probe = http(good + '/spike/database')
    if probe.get('probeValue') != 42 or not probe.get('databaseVersion', '').startswith('PostgreSQL 17.12 '):
        raise RuntimeError(f'Unexpected database probe: {probe}')
    SUMMARY['database'] = probe
    SUMMARY['postgresImage'] = image
    (OUT / 'database.json').write_text(json.dumps(probe, indent=2) + '\n')
    maven('sdk-http-with-database', 'sdk-smoke', 'clean', 'test',
          f'-Dprovider.url={good}', '-Ddatabase.expected=true')
    # Also prove generated ApiException handling against the unconfigured DB endpoint.
    maven('sdk-http-error', 'sdk-smoke', 'test', f'-Dprovider.url={broken}', '-Ddatabase.expected=false')
    run('sdk-regeneration', [sys.executable, str(SPIKE / 'sdk-smoke/check-regeneration.py')])
    SUMMARY['regeneration'] = copy_evidence(SPIKE / 'sdk-smoke/target/regeneration-evidence.json', 'regeneration.json')

    for mode, url in [('good', good), ('broken', broken)]:
        config_hash = hashlib.sha256(json.dumps({'broken': mode == 'broken'}, sort_keys=True).encode()).hexdigest()
        identity = f'jar-sha256:{digest(jar)};behavior-sha256:{config_hash}'
        evidence = OUT / f'pact-{mode}.json'
        maven(f'pact-{mode}', 'contracts', '-Pprovider-verify', 'verify',
              '-DskipConsumerTests=true', f'-Dprovider.url={url}',
              f'-Dprovider.identity={identity}', f'-Dpact.verification.dir={pacts}',
              f'-Dverification.evidence={evidence}', expect_failure=mode == 'broken')
        result = json.loads(evidence.read_text())
        outcomes = {x['consumer']: x['status'] for x in result['outcomes']}
        expected = {'invoice-worker': 'PASS' if mode == 'good' else 'FAIL', 'fulfillment-worker': 'PASS'}
        if outcomes != expected or result['executedInteractions'] != 2 or result['expectedInteractions'] != 2:
            raise RuntimeError(f'Incorrect {mode} verification evidence: {outcomes}')
        expected_status, expected_passed = ('PASS', 2) if mode == 'good' else ('FAIL', 1)
        if result['status'] != expected_status or result['passedInteractions'] != expected_passed:
            raise RuntimeError(f'Incorrect {mode} aggregate verification result')
        if mode == 'broken':
            invoice = next(x for x in result['outcomes'] if x['consumer'] == 'invoice-worker')
            mismatch = "$.totalCents Expected 'not-a-number' (String) to be an integer"
            if invoice.get('failureType') != 'AssertionError' or mismatch not in invoice.get('failureMessage', ''):
                raise RuntimeError('Negative check failed for an unexpected reason, not the intended Pact body mismatch')
        if result['providerIdentity'] != identity or contract_hashes(pacts) != hashes:
            raise RuntimeError('Artifact identity or original consumer contracts changed during verification')
        SUMMARY[f'pact-{mode}'] = {'status': result['status'], 'outcomes': outcomes, 'interactions': 2}

    for case in ('empty', 'missing'):
        folder = OUT / f'{case}-contracts'
        if case == 'empty':
            folder.mkdir()
        evidence = OUT / f'pact-{case}.json'
        maven(f'pact-{case}-guard', 'contracts', '-Pprovider-verify', 'verify',
              '-DskipConsumerTests=true', f'-Dprovider.url={good}',
              f'-Dpact.verification.dir={folder}', f'-Dverification.evidence={evidence}',
              expect_failure=True)
        result = json.loads(evidence.read_text())
        if result['status'] != 'FAIL' or result['executedInteractions'] != 0 or result['expectedInteractions'] != 0:
            raise RuntimeError(f'{case} contract selection did not fail closed')

    SUMMARY['unitTests'] = {}
    for module in ('compatibility', 'provider', 'contracts', 'sdk-smoke'):
        totals = {key: 0 for key in ('tests', 'failures', 'errors', 'skipped')}
        for report in (SPIKE / module / 'target/surefire-reports').glob('TEST-*.xml'):
            tree = ET.parse(report).getroot()
            for key in totals:
                totals[key] += int(tree.attrib.get(key, 0))
        if not totals['tests'] or totals['failures'] or totals['errors'] or totals['skipped']:
            raise RuntimeError(f'Incomplete {module} unit-test evidence: {totals}')
        SUMMARY['unitTests'][module] = totals
        maven(f'{module}-dependencies', module,
              'org.apache.maven.plugins:maven-dependency-plugin:3.8.1:tree',
              f'-DoutputFile={OUT / (module + "-dependencies.txt")}')
    # The trees identify active dependencies; this inventory hashes downloaded artifacts.
    repository = Path(os.environ['NEXUS_MAVEN_REPO'])
    artifacts = {str(p.relative_to(repository)): digest(p)
                 for p in sorted(repository.rglob('*')) if p.suffix in ('.jar', '.pom')}
    (OUT / 'maven-artifact-checksums.json').write_text(json.dumps(artifacts, indent=2) + '\n')
    SUMMARY['mavenArtifactCount'] = len(artifacts)
    SUMMARY['status'] = 'PASS'


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        SUMMARY['status'] = 'FAIL'
        SUMMARY['error'] = str(error)
        print(f'FAIL: {error}', file=sys.stderr)
    finally:
        for process in PROCESSES:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait(timeout=5)
        for handle in HANDLES:
            handle.close()
        if CONTAINER:
            subprocess.run(['docker', 'rm', '-f', CONTAINER], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        SUMMARY['finishedAt'] = datetime.now(timezone.utc).isoformat()
        (OUT / 'summary.json').write_text(json.dumps(SUMMARY, indent=2) + '\n')
        (ROOT / 'work/evidence/phase1-latest.json').write_text(json.dumps({'summary': str((OUT / 'summary.json').relative_to(ROOT))}) + '\n')
        print(f'{SUMMARY["status"]}: evidence in {OUT.relative_to(ROOT)}', flush=True)
    sys.exit(0 if SUMMARY['status'] == 'PASS' else 1)
