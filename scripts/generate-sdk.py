#!/usr/bin/env python3
"""Generate the pinned SDK and optionally prove byte-identical regeneration without Git."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]
MODULE = ROOT / 'sdk/java'
BUILD = MODULE / 'target'
REPORT = BUILD / 'regeneration-evidence.json'


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def sources(path):
    return {str(file.relative_to(path)): digest(file)
            for file in sorted((path / 'src/main/java').rglob('*.java'))}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='Compare three clean generated Java source trees byte for byte.')
    args = parser.parse_args()
    BUILD.mkdir(parents=True, exist_ok=True)
    REPORT.unlink(missing_ok=True)
    inputs = {str(p.relative_to(ROOT)): digest(p) for p in (ROOT / 'api/nexus.openapi.json', MODULE / 'pom.xml')}
    trees = [BUILD / 'generated-sdk']
    if args.check:
        trees += [BUILD / 'regeneration-a', BUILD / 'regeneration-b']
    for tree in trees:
        if tree.exists():
            shutil.rmtree(tree)
        log = BUILD / (tree.name + '.log')
        with log.open('w') as stream:
            subprocess.run([str(ROOT / 'scripts/mvn-local.sh'), '-f', str(MODULE / 'pom.xml'),
                            'generate-sources', '-Dgenerator.output=' + str(tree)],
                           cwd=ROOT, stdout=stream, stderr=subprocess.STDOUT, check=True)
    inventories = [sources(tree) for tree in trees]
    if not inventories[0] or any(item != inventories[0] for item in inventories[1:]):
        raise RuntimeError('Generated Java trees are empty or differ; inspect sdk/java/target.')
    if any(digest(ROOT / path) != expected for path, expected in inputs.items()):
        raise RuntimeError('Generation inputs changed during verification.')
    report = {'status':'PASS', 'generator':'7.28.0', 'library':'native', 'mode':'CHECK' if args.check else 'GENERATE',
              'independentGenerations':len(trees), 'inputs':inputs, 'sourceFiles':len(inventories[0]),
              'sourceHashes':inventories[0]}
    REPORT.write_text(json.dumps(report, indent=2)+'\n')
    print(f'PASS: {len(inventories[0])} generated Java files; {len(trees)} clean generation(s). Evidence: {REPORT.relative_to(ROOT)}')


if __name__ == '__main__':
    main()
