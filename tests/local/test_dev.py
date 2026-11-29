"""Development helper regressions; no Docker services or host processes are started."""
import contextlib
import importlib.util
import io
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch


ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location('nexus_dev', ROOT / 'scripts/dev.py')
dev = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(dev)


class DevelopmentEnvironmentTest(unittest.TestCase):
    def setUp(self):
        scratch = ROOT / 'work/test-local'
        scratch.mkdir(parents=True, exist_ok=True)
        self.temporary = tempfile.TemporaryDirectory(dir=scratch)
        self.addCleanup(self.temporary.cleanup)
        self.env_file = Path(self.temporary.name) / '.env'
        self.env_file.write_text('NEXUS_DB_PASSWORD=file-test-password\nNEXUS_HTTP_PORT=19080\nNEXUS_DB_PORT=15434\n')
        env_path = patch.object(dev, 'ENV', self.env_file)
        env_path.start()
        self.addCleanup(env_path.stop)
        inherited = patch.dict(os.environ, {
            'NEXUS_DB_PASSWORD': 'shell-test-password',
            'NEXUS_HTTP_PORT': '29080',
            'NEXUS_DB_PORT': '25434',
            'NEXUS_TEST_KEEP': 'preserved',
        })
        inherited.start()
        self.addCleanup(inherited.stop)

    def run_action(self, action):
        output = io.StringIO()
        with patch.object(dev.sys, 'argv', ['dev.py', action]), contextlib.redirect_stdout(output):
            dev.main()
        return output.getvalue()

    def assert_file_settings(self, environment):
        self.assertEqual('file-test-password', environment['NEXUS_DB_PASSWORD'])
        self.assertEqual('19080', environment['NEXUS_HTTP_PORT'])
        self.assertEqual('15434', environment['NEXUS_DB_PORT'])
        self.assertEqual('preserved', environment['NEXUS_TEST_KEEP'])

    def test_all_compose_commands_use_file_settings_without_changing_shell(self):
        inherited = dict(os.environ)
        for action in ['up', 'down', 'status', 'logs', 'restart', 'db', 'build']:
            with self.subTest(action=action), patch.object(dev.subprocess, 'run') as run:
                output = self.run_action(action)
                self.assertEqual(2 if action == 'restart' else 1, run.call_count)
                for call in run.call_args_list:
                    self.assert_file_settings(call.kwargs['env'])
                self.assertEqual(inherited, dict(os.environ))
                if action == 'up':
                    self.assertIn('http://localhost:19080', output)

    def test_host_commands_use_the_same_file_settings(self):
        inherited = dict(os.environ)
        for action in ['backend', 'web']:
            with self.subTest(action=action), patch.object(dev.os, 'chdir'), patch.object(dev.os, 'execvpe') as execute:
                self.run_action(action)
                environment = execute.call_args.args[2]
                self.assert_file_settings(environment)
                if action == 'backend':
                    self.assertEqual('jdbc:postgresql://127.0.0.1:15434/nexus', environment['NEXUS_DB_URL'])
                    self.assertEqual('19080', environment['NEXUS_PORT'])
                    self.assertEqual('127.0.0.1', environment['NEXUS_BIND_ADDRESS'])
                else:
                    self.assertEqual('http://127.0.0.1:19080', environment['NEXUS_API_TARGET'])
                self.assertEqual(inherited, dict(os.environ))

    def test_invalid_ports_fail_before_starting_a_process(self):
        for key in ['NEXUS_HTTP_PORT', 'NEXUS_DB_PORT']:
            for value in ['0', '1023', '65536', '-1', 'not-a-port']:
                with self.subTest(key=key, value=value), patch.object(dev.subprocess, 'run') as run:
                    self.env_file.write_text(f'NEXUS_DB_PASSWORD=file-test-password\n{key}={value}\n')
                    with self.assertRaises(ValueError):
                        self.run_action('up')
                    run.assert_not_called()

    def test_runner_credential_is_private_stable_and_not_printed(self):
        inherited = dict(os.environ)
        with patch.object(dev.subprocess, 'run'):
            output = self.run_action('up')
        first = dev.environment()['NEXUS_RUNNER_TOKEN']
        self.assertEqual(64, len(first))
        self.assertEqual(first, dev.environment()['NEXUS_RUNNER_TOKEN'])
        self.assertEqual(0o600, self.env_file.stat().st_mode & 0o777)
        self.assertNotIn(first, output)
        self.assertEqual(inherited, dict(os.environ))

    def test_invalid_file_configuration_is_not_repaired_by_shell_values(self):
        for content in ['NEXUS_DB_PASSWORD=\n', 'NEXUS_HTTP_PORT=19080\n', 'malformed line\n']:
            with self.subTest(content=content), patch.object(dev.subprocess, 'run') as run:
                self.env_file.write_text(content)
                with self.assertRaises(ValueError):
                    self.run_action('up')
                run.assert_not_called()


if __name__ == '__main__':
    unittest.main()
