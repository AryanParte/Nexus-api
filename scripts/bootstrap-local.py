#!/usr/bin/env python3
"""Install verified development tools in work/, without changing the system toolchain."""
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import platform
import tarfile
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
TOOLS = ROOT / 'work/toolchains'
LOCK = json.loads((ROOT / 'tools/toolchain-lock.json').read_text())


def install(entry, name):
    cache = TOOLS / 'archives'
    cache.mkdir(parents=True, exist_ok=True)
    archive = cache / entry['archive']
    if not archive.exists():
        partial = archive.with_suffix(archive.suffix + '.partial')
        request = urllib.request.Request(entry['url'], headers={'User-Agent': 'Nexus-local-development'})
        with urllib.request.urlopen(request, timeout=120) as source, partial.open('wb') as destination:
            while chunk := source.read(1024 * 1024):
                destination.write(chunk)
        partial.replace(archive)
    algorithm = 'sha256' if 'sha256' in entry else 'sha512'
    with archive.open('rb') as source:
        checksum = hashlib.file_digest(source, algorithm).hexdigest()
    if checksum != entry[algorithm]:
        raise RuntimeError(f'Checksum mismatch for {archive.name}')
    target = TOOLS / name
    target.mkdir(parents=True, exist_ok=True)
    marker = target / '.archive-checksum'
    if not marker.exists() or marker.read_text().strip() != checksum:
        with tarfile.open(archive) as bundle:
            # Some Python 3.11 data-filter backports resolve symlinks against the
            # archive root instead of the link's parent. Validate links separately.
            members = bundle.getmembers()
            bundle.extractall(target, members=[m for m in members if not m.issym()], filter='data')
            for member in members:
                if not member.issym():
                    continue
                link = target / member.name
                resolved = (link.parent / member.linkname).resolve()
                if Path(member.linkname).is_absolute() or not resolved.is_relative_to(target.resolve()):
                    raise RuntimeError(f'Archive symlink escapes tool directory: {member.name}')
                if not link.parent.resolve().is_relative_to(target.resolve()):
                    raise RuntimeError(f'Archive symlink parent escapes tool directory: {member.name}')
                if link.is_symlink() and os.readlink(link) == member.linkname:
                    continue
                if link.exists() or link.is_symlink():
                    raise RuntimeError(f'Refusing to replace an unexpected archive link: {member.name}')
                link.symlink_to(member.linkname)
        marker.write_text(checksum + '\n')
    print(f'Verified {name}: {entry.get("version", archive.name)}', flush=True)


if __name__ == '__main__':
    if (platform.system(), platform.machine()) != ('Darwin', 'arm64'):
        raise SystemExit('The host toolchain currently targets macOS ARM64. Use the Docker Compose build on other hosts.')
    with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
        list(pool.map(lambda name: install(LOCK[name], name), ('java', 'maven', 'node')))

    install(LOCK["oasdiff"]["assets"][0], "oasdiff")
