"""Bounded comparison/resource measurements for the final local acceptance run."""
import json
import os
from pathlib import Path
import platform
import re
import subprocess
import threading
import time
import urllib.request
from traffic import percentile


def measure(root, out, env, compose, base_url, baseline, candidate):
    out.mkdir(parents=True, exist_ok=True)
    ids = subprocess.check_output(compose + ['ps', '-q'], env=env, text=True).split()
    samples, failures = [], []
    stop = threading.Event()

    def sample():
        try:
            raw = subprocess.check_output(
                ['docker', 'stats', '--no-stream', '--format', '{{json .}}', *ids],
                text=True, timeout=20)
            samples.append({'seconds': round(time.monotonic() - started, 3),
                            'containers': [json.loads(line) for line in raw.splitlines()]})
        except Exception as error:
            failures.append(type(error).__name__)

    def sampler():
        while not stop.is_set():
            sample()
            stop.wait(2)

    def compare():
        payload = json.dumps({'baselineRevisionId': baseline, 'candidateRevisionId': candidate}).encode()
        request = urllib.request.Request(base_url + '/api/v1/analyses', data=payload,
            headers={'Content-Type': 'application/json', 'X-Nexus-Request': '1'})
        begin = time.perf_counter()
        with urllib.request.urlopen(request, timeout=30) as response:
            report = json.load(response)
        assert report['status'] == 'COMPLETE' and report['structuralDecision'] == 'BLOCK'
        return {'id': report['id'], 'milliseconds': round((time.perf_counter() - begin) * 1000, 3)}

    started = time.monotonic()
    worker = threading.Thread(target=sampler, daemon=True)
    worker.start()
    try:
        warmup = [compare() for _ in range(3)]
        rows = []
        for _ in range(20):
            rows.append(compare())
            time.sleep(.1)
    finally:
        stop.set()
        worker.join(timeout=25)
    assert not worker.is_alive() and not failures, failures
    if not samples:
        sample()
    assert samples and not failures
    elapsed = time.monotonic() - started
    info = json.loads(subprocess.check_output(['docker', 'info', '--format', '{{json .}}'], text=True))
    hardware = {'os': platform.system(), 'architecture': platform.machine(), 'logicalCpus': os.cpu_count()}
    if platform.system() == 'Darwin':
        hardware['memoryBytes'] = int(subprocess.check_output(['sysctl', '-n', 'hw.memsize'], text=True))
        hardware['cpu'] = subprocess.check_output(['sysctl', '-n', 'machdep.cpu.brand_string'], text=True).strip()
    sizes = {}
    for name in ('work/toolchains', 'work/m2', 'work/npm-cache', 'work/playwright-browsers'):
        folder = root / name
        if folder.exists():
            sizes[name] = int(subprocess.check_output(['du', '-sk', str(folder)], text=True).split()[0]) * 1024
    peak = {}
    factors = {'B': 1, 'KiB': 1024, 'MiB': 1024**2, 'GiB': 1024**3, 'kB': 1000, 'MB': 1000**2, 'GB': 1000**3}
    for sample_row in samples:
        for container in sample_row['containers']:
            size, unit = re.fullmatch(r'([\d.]+)([A-Za-z]+)', container['MemUsage'].split(' / ')[0]).groups()
            name = container['Name']
            peak[name] = max(peak.get(name, 0), int(float(size) * factors[unit]))
    values = [row['milliseconds'] for row in rows]
    result = {'status': 'PASS', 'hardware': hardware,
        'dockerAllocation': {key: info[key] for key in ('NCPU', 'MemTotal', 'Architecture', 'OperatingSystem')},
        'comparison': {'fixture': 'orders-v1 with all paths removed', 'baselineId': baseline, 'candidateId': candidate,
            'warmupRequests': len(warmup), 'requests': len(rows), 'workers': 1, 'pauseSeconds': .1,
            'errors': 0, 'p50Ms': percentile(values, .5), 'p95Ms': percentile(values, .95),
            'maxMs': max(values), 'provisionalP95TargetMs': 2000, 'targetMet': percentile(values, .95) < 2000,
            'timingScope': 'HTTP request, validation, engine subprocess, and persistence; no throughput claim', 'rows': rows},
        'elapsedSeconds': round(elapsed, 3), 'resourceSamples': samples, 'sampledPeakMemoryBytes': peak,
        'samplingLimit': 'Docker stats samples approximately every two seconds plus command time; short peaks can be missed. These are observed working-set samples, not process lifetime peaks.',
        'hostCacheDiskBytes': sizes, 'diskScope': 'Existing local tools/dependency/browser caches; Docker layers, volumes, and build cache are separate.'}
    (out / 'report.json').write_text(json.dumps(result, indent=2) + '\n')
    return result
