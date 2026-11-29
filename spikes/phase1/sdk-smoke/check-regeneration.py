#!/usr/bin/env python3
"""Regenerate twice and compare every generated Java source without using Git."""
import hashlib
import json
from pathlib import Path
import shutil
import subprocess

module = Path(__file__).resolve().parent
root = module.parents[2]
build = module / "target"
trees = [build / "regeneration-a", build / "regeneration-b"]
evidence = build / "regeneration-evidence.json"
# A failed rerun must not leave a prior PASS record looking current.
evidence.unlink(missing_ok=True)

def sources(path):
    return {
        str(file.relative_to(path)): hashlib.sha256(file.read_bytes()).hexdigest()
        for file in sorted(path.rglob("*.java"))
    }

for destination in trees:
    if destination.exists():
        shutil.rmtree(destination)
    subprocess.run([
        str(root / "scripts/mvn-phase1.sh"), "-f", str(module / "pom.xml"),
        "generate-sources", f"-Dgenerator.output={destination}",
    ], check=True)

first, second = map(sources, trees)
if not first or first != second:
    raise SystemExit("FAIL: generated source trees are empty or differ")
report = {"result": "PASS", "generator": "7.28.0", "library": "native",
          "specSha256": hashlib.sha256((module.parent / "api/spike.openapi.yaml").read_bytes()).hexdigest(),
          "sourceFiles": len(first), "sourceHashes": first}
evidence.write_text(json.dumps(report, indent=2) + "\n")
print(f"PASS: {len(first)} generated Java files are byte-for-byte identical")
