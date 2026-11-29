#!/usr/bin/env python3
"""Bounded real HTTP workload for the local Orders monitoring sandbox."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
import json
import math
import os
from pathlib import Path
import platform
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid


def local_url(value):
    url = urllib.parse.urlsplit(value)
    if url.scheme != 'http' or url.hostname not in {'127.0.0.1', 'localhost', '::1'} or url.username or url.password or url.query or url.fragment or url.path not in {'', '/'}:
        raise ValueError('Use a loopback HTTP origin without credentials, path, query or fragment.')
    return value.rstrip('/')


def percentile(values, fraction):
    return sorted(values)[max(0, math.ceil(len(values) * fraction) - 1)] if values else None


def exercise(url, count=240, workers=4, interval=0.4, controlled=True):
    url = local_url(url)
    if not 1 <= count <= 2000 or not 1 <= workers <= 8 or not 0 <= interval <= 1:
        raise ValueError('Workload bounds: 1–2000 requests, 1–8 workers, 0–1 second worker interval.')
    run_id = 'traffic_' + uuid.uuid4().hex[:12]
    started = datetime.now(timezone.utc).isoformat(); start = time.monotonic()
    def worker(worker_id):
        rows = []
        for index in range(worker_id, count, workers):
            version = 'v1' if index % 10 < 6 else 'v2'
            scenario = 'error' if controlled and index % 10 in {0, 9} else 'slow' if controlled and index % 5 == 1 else 'normal'
            headers = {'X-Request-Id': f'{run_id}_{index}'}
            if scenario != 'normal': headers['X-Nexus-Demo'] = scenario
            request = urllib.request.Request(url + f'/{version}/orders/42', headers=headers)
            begin = time.perf_counter(); valid = False; status = 0; correlated = False
            try:
                try: response = urllib.request.urlopen(request, timeout=5)
                except urllib.error.HTTPError as error: response = error
                with response:
                    status = response.status
                    body = json.loads(response.read())
                    correlated = response.headers.get('X-Request-Id') == headers['X-Request-Id']
                    if scenario == 'error': valid = status == 503 and body.get('code') == 'DEMO_UNAVAILABLE'
                    elif version == 'v1': valid = status == 200 and body.get('totalCents') == 1299 and body.get('status') == 'PAID'
                    else: valid = status == 200 and body.get('total') == {'amount':'12.99','currency':'USD'} and body.get('status') == 'PAID'
            except (OSError, ValueError): pass
            rows.append({'version':version,'scenario':scenario,'status':status,'valid':valid,'correlated':correlated,'milliseconds':round((time.perf_counter()-begin)*1000,3)})
            time.sleep(interval)
        return rows
    with ThreadPoolExecutor(max_workers=workers) as pool:
        rows = [row for batch in pool.map(worker, range(workers)) for row in batch]
    elapsed = time.monotonic()-start
    def summary(selected):
        values=[r['milliseconds'] for r in selected]
        return {'requests':len(selected),'httpErrors':sum(r['status']>=400 for r in selected),'unexpectedResponses':sum(not r['valid'] for r in selected),'p50Ms':percentile(values,.5),'p95Ms':percentile(values,.95),'maxMs':max(values) if values else None}
    return {'status':'PASS' if all(r['valid'] and r['correlated'] for r in rows) else 'FAIL', 'runId':run_id,'startedAt':started,'finishedAt':datetime.now(timezone.utc).isoformat(),'hardware':{'os':platform.system(),'architecture':platform.machine(),'logicalCpus':os.cpu_count()},'workload':{'requests':count,'workers':workers,'workerPauseSeconds':interval,'controlled':controlled,'transport':'Python urllib HTTP/1.1; new connection per request; closed-loop workers'},'elapsedSeconds':round(elapsed,3),'requestsPerSecond':round(count/elapsed,3),'total':summary(rows),'versions':{v:summary([r for r in rows if r['version']==v]) for v in ('v1','v2')},'scenarios':{s:summary([r for r in rows if r['scenario']==s]) for s in ('normal','slow','error')},'rows':rows}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--url',default='http://127.0.0.1:18081');parser.add_argument('--count',type=int,default=240);parser.add_argument('--workers',type=int,default=4);parser.add_argument('--interval',type=float,default=.4);parser.add_argument('--normal',action='store_true');parser.add_argument('--output',type=Path,default=Path('work/traffic-result.json'))
    args=parser.parse_args();result=exercise(args.url,args.count,args.workers,args.interval,not args.normal)
    args.output.parent.mkdir(parents=True,exist_ok=True);args.output.write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps({k:v for k,v in result.items() if k!='rows'},indent=2));return 0 if result['status']=='PASS' else 1

if __name__=='__main__':raise SystemExit(main())
