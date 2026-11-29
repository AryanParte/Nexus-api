"""Runner trust and crash-reconciliation boundaries; Docker is mocked, HTTP is real loopback."""
import importlib.util
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import threading
import unittest
from unittest.mock import Mock

ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'scripts'))
from release_runner import Api, ApiError, Runner, atomic_json, initialize, runner_lock


class RunnerTest(unittest.TestCase):
    def setUp(self):
        self.temporary=tempfile.TemporaryDirectory(dir=ROOT/'work');self.addCleanup(self.temporary.cleanup)
        self.home=Path(self.temporary.name)
        self.r=initialize(ROOT,self.home,{'project':'nexus-check-p10-unit','network':'nexus-check-p10-unit_default','apiOrigin':'http://127.0.0.1:12345','providerPort':18082,'managedStack':False},{'NEXUS_RUNNER_TOKEN':'test-runner-token-not-a-secret'})

    def server(self):
        received=[]
        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                received.append((self.path,self.headers.get('X-Nexus-Runner')))
                if self.path.endswith('/redirect'):
                    self.send_response(302);self.send_header('Location','/api/v1/leaked');self.end_headers()
                else:self.send_response(200);self.end_headers();self.wfile.write(b'{}')
            def log_message(self,*args):pass
        server=ThreadingHTTPServer(('127.0.0.1',0),Handler)
        threading.Thread(target=server.serve_forever,daemon=True).start()
        self.addCleanup(server.server_close);self.addCleanup(server.shutdown)
        return Api('http://127.0.0.1:'+str(server.server_port),'private-test-token'),received

    def test_credentials_are_path_scoped_and_redirects_are_not_followed(self):
        api,received=self.server()
        api.call('/apis');api.call('/runner/status')
        with self.assertRaises(ApiError):api.call('/runner/redirect')
        self.assertEqual([('/api/v1/apis',None),('/api/v1/runner/status','private-test-token'),('/api/v1/runner/redirect','private-test-token')],received)

    def test_nonlocal_origins_and_oversized_mutations_are_rejected(self):
        for origin in ['http://example.com:80','http://127.0.0.1:1/','http://user:pass@127.0.0.1:1','http://127.0.0.1:1?token=x']:
            with self.assertRaises(ValueError):Api(origin,'token')
        with self.assertRaises(ValueError):self.r.api.call('/apis',{'spec':'é'*1048576})

    def test_foreign_container_is_never_removed(self):
        self.r.docker=Mock(return_value=json.dumps([{'Config':{'Labels':{'dev.nexus.runner.owner':'foreign'}}}]))
        with self.assertRaisesRegex(RuntimeError,'ownership'):self.r.remove('container')
        self.assertEqual(('container','inspect','container'),self.r.docker.call_args.args)
        self.assertEqual(1,self.r.docker.call_count)

    def test_daemon_failure_is_unknown_not_absence(self):
        self.r.docker=Mock(side_effect=subprocess.CalledProcessError(1,'docker',stderr='Cannot connect to daemon'))
        with self.assertRaisesRegex(RuntimeError,'unknown'):self.r.inspect('container')
        self.r.docker=Mock(side_effect=subprocess.CalledProcessError(1,'docker',stderr='Error: No such container: container'))
        self.assertIsNone(self.r.inspect('container'))

    def test_lost_success_ack_reconciles_without_rolling_back(self):
        self.r.state['pending']={'attemptId':'attempt','decisionId':'decision'};self.r.save()
        self.r.installation=Mock();self.r.assert_active_matches=Mock();self.r.remove=Mock()
        self.r.api.call=Mock(return_value={'id':'attempt','decision_id':'decision','state':'SUCCEEDED'})
        self.assertEqual('SUCCEEDED',self.r.recover()['state'])
        self.assertIsNone(json.loads((self.home/'runner.json').read_text())['pending']);self.r.remove.assert_not_called()

    def test_recovery_refuses_changed_previous_artifact_and_keeps_intent(self):
        pending={'attemptId':'attempt','decisionId':'decision','previous':{'image':'prior'}}
        self.r.state['pending']=pending;self.r.save();self.r.installation=Mock();self.r.active_descriptor=Mock(return_value={'image':'different'});self.r.remove=Mock()
        self.r.api.call=Mock(return_value={'id':'attempt','decision_id':'decision','state':'RECOVERY_REQUIRED'})
        with self.assertRaisesRegex(RuntimeError,'Previous active artifact changed'):self.r.recover()
        self.assertEqual(pending,json.loads((self.home/'runner.json').read_text())['pending']);self.r.remove.assert_not_called()

    def test_concurrent_runner_is_rejected_and_lock_releases(self):
        with runner_lock(self.home):
            with self.assertRaisesRegex(RuntimeError,'Another local runner'):
                with runner_lock(self.home):pass
        with runner_lock(self.home):pass

    def test_atomic_state_write_preserves_previous_value_on_serialization_failure(self):
        path=self.home/'atomic.json';atomic_json(path,{'pending':'keep'})
        with self.assertRaises(TypeError):atomic_json(path,{'invalid':object()})
        self.assertEqual({'pending':'keep'},json.loads(path.read_text()));self.assertEqual(0o600,path.stat().st_mode & 0o777)

    def test_frozen_consumer_changes_and_nonimmutable_images_are_refused(self):
        folder=self.home/'consumers';folder.mkdir();(folder/'client.class').write_bytes(b'changed')
        self.r.state['consumerArtifactHashes']={}
        with self.assertRaisesRegex(RuntimeError,'artifacts changed'):self.r.verify_consumer_artifacts()
        self.r.docker=Mock()
        with self.assertRaises(ValueError):self.r.launch({'image':'mutable:latest'},'candidate')
        self.r.docker.assert_not_called()
