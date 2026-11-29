#!/usr/bin/env python3
"""Fetch checksum-pinned tools into this workspace; never installs globally."""
import concurrent.futures
import hashlib
import json
import platform
from pathlib import Path
import tarfile
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
TOOLS = ROOT / 'work' / 'toolchains'
LOCK = json.loads((ROOT / 'spikes/phase1/toolchain-lock.json').read_text())


def install(item, destination):
    archives = TOOLS / 'archives'
    archives.mkdir(parents=True, exist_ok=True)
    archive = archives / item['archive']
    algorithm = 'sha256' if 'sha256' in item else 'sha512'
    if not archive.exists():
        partial = archive.with_suffix(archive.suffix + '.partial')
        request = urllib.request.Request(item['url'], headers={'User-Agent': 'Nexus-local-spike'})
        with urllib.request.urlopen(request, timeout=120) as response, partial.open('wb') as target:
            while chunk := response.read(1024 * 1024):
                target.write(chunk)
        partial.replace(archive)
    with archive.open('rb') as source:
        actual = hashlib.file_digest(source, algorithm).hexdigest()
    if actual != item[algorithm]:
        raise RuntimeError(f'Checksum mismatch: {archive.name}; remove it and retry')
    destination.mkdir(parents=True, exist_ok=True)
    marker = destination / '.archive-checksum'
    if not marker.exists() or marker.read_text().strip() != actual:
        with tarfile.open(archive) as bundle:
            bundle.extractall(destination, filter='data')
        marker.write_text(actual + '\n')
    print(f'Verified {archive.name}', flush=True)


def main():
    if (platform.system(), platform.machine()) != ('Darwin', 'arm64'):
        raise SystemExit('This Phase 1 toolchain lock targets macOS ARM64; see the phase report for platform limits.')
    tasks = [(LOCK['java'], TOOLS / 'java'), (LOCK['maven'], TOOLS / 'maven')]
    for item in LOCK['oasdiff']['assets']:
        target = 'oasdiff' if 'darwin_all' in item['archive'] else item['archive'].removesuffix('.tar.gz')
        tasks.append((item, TOOLS / target))
    with concurrent.futures.ThreadPoolExecutor(max_workers=3) as executor:
        list(executor.map(lambda task: install(*task), tasks))


if __name__ == '__main__':
    main()
