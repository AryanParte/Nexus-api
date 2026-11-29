"""Traffic acceptance must fail when the reference behavior or opt-in controls are missing."""
import importlib.util
import json
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import threading
import unittest

ROOT=Path(__file__).resolve().parents[2]
spec=importlib.util.spec_from_file_location('traffic',ROOT/'scripts/traffic.py')
traffic=importlib.util.module_from_spec(spec);spec.loader.exec_module(traffic)

class TrafficTest(unittest.TestCase):
    def server(self,controls):
        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                error=controls and self.headers.get('X-Nexus-Demo')=='error'
                self.send_response(503 if error else 200)
                self.send_header('Content-Type','application/json')
                self.send_header('X-Request-Id',self.headers['X-Request-Id']);self.end_headers()
                body={'code':'DEMO_UNAVAILABLE'} if error else {'status':'PAID','totalCents':1299} if self.path.startswith('/v1/') else {'status':'PAID','total':{'amount':'12.99','currency':'USD'}}
                self.wfile.write(json.dumps(body).encode())
            def log_message(self,*args):pass
        server=ThreadingHTTPServer(('127.0.0.1',0),Handler)
        threading.Thread(target=server.serve_forever,daemon=True).start()
        self.addCleanup(server.server_close);self.addCleanup(server.shutdown)
        return f'http://127.0.0.1:{server.server_port}'
    def test_validates_both_schemas_and_counts_expected_errors(self):
        result=traffic.exercise(self.server(True),10,2,0,True)
        self.assertEqual('PASS',result['status']);self.assertEqual(2,result['total']['httpErrors'])
        self.assertEqual(6,result['versions']['v1']['requests']);self.assertEqual(4,result['versions']['v2']['requests'])
    def test_missing_fault_controls_fail_instead_of_claiming_success(self):
        result=traffic.exercise(self.server(False),10,2,0,True)
        self.assertEqual('FAIL',result['status']);self.assertEqual(2,result['total']['unexpectedResponses'])
    def test_rejects_nonlocal_targets_and_unbounded_work_before_requests(self):
        for value in ['https://127.0.0.1','http://example.com','http://user:pass@localhost','http://localhost/?key=x']:
            with self.assertRaises(ValueError):traffic.local_url(value)
        with self.assertRaises(ValueError):traffic.exercise('http://127.0.0.1',2001)
        with self.assertRaises(ValueError):traffic.exercise('http://127.0.0.1',workers=9)
