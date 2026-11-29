#!/usr/bin/env python3
"""Small local development entry point. Never changes another Compose project."""
import os
from pathlib import Path
import secrets
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
ENV = ROOT / '.env'
BASE = ['docker', 'compose', '--project-name', 'nexus-local', '--env-file', str(ENV),
        '-f', str(ROOT / 'infra/compose.yaml')]


def environment():
    if not ENV.exists():
        fd = os.open(ENV, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(fd, 'w') as stream:
            stream.write('# Generated local credentials. Keep private; do not commit.\n')
            stream.write(f'NEXUS_DB_PASSWORD={secrets.token_hex(24)}\n')
            stream.write('NEXUS_HTTP_PORT=9080\nNEXUS_DB_PORT=15433\n')
        print('Created private .env for this local installation.', flush=True)
    values = {}
    for line in ENV.read_text().splitlines():
        if not line.strip() or line.lstrip().startswith('#'):
            continue
        key, separator, value = line.partition('=')
        if not separator:
            raise ValueError('The local .env must contain KEY=value lines.')
        values[key.strip()] = value.strip().strip('"').strip("'")
    if not values.get('NEXUS_DB_PASSWORD'):
        raise ValueError('Set a nonempty NEXUS_DB_PASSWORD in .env before starting.')
    for key, default in [('NEXUS_HTTP_PORT', '9080'), ('NEXUS_DB_PORT', '15433')]:
        port = int(values.get(key, default))
        if not 1024 <= port <= 65535:
            raise ValueError(f'{key} must be between 1024 and 65535.')
        values[key] = str(port)
    if not values.get('NEXUS_RUNNER_TOKEN'):
        values['NEXUS_RUNNER_TOKEN'] = secrets.token_hex(32)
        with ENV.open('a') as stream:
            stream.write('\nNEXUS_RUNNER_TOKEN=' + values['NEXUS_RUNNER_TOKEN'] + '\n')
        ENV.chmod(0o600)
    return values


def command(args, **options):
    return subprocess.run(args, cwd=ROOT, check=True, **options)


def main():
    action = sys.argv[1] if len(sys.argv) > 1 else 'help'
    if action not in {'up', 'down', 'status', 'logs', 'restart', 'db', 'backend', 'web', 'build', 'help'}:
        raise ValueError(f'Unknown command: {action}')
    if action == 'help':
        print('Usage: scripts/dev.sh {up|down|status|logs|restart|db|backend|web|build}')
        print('up: build/start full local stack; down: stop, preserving data.')
        print('db/backend/web: host development; stop the full stack before switching.')
        print('No command deletes the database volume. See docs/development.md for explicit reset instructions.')
        return
    settings = environment()
    env = os.environ.copy()
    env.update(settings)
    if action == 'up':
        command(BASE + ['up', '--build', '--detach', '--wait', '--wait-timeout', '180'], env=env)
        print(f'Nexus is available at http://localhost:{settings["NEXUS_HTTP_PORT"]}', flush=True)
    elif action == 'down':
        command(BASE + ['down'], env=env)
        print('Stopped Nexus; its PostgreSQL volume is retained.')
    elif action == 'status':
        command(BASE + ['ps'], env=env)
    elif action == 'logs':
        command(BASE + ['logs', '--tail', '100'], env=env)
    elif action == 'restart':
        command(BASE + ['restart'], env=env)
        command(BASE + ['up', '--detach', '--wait', '--wait-timeout', '120'], env=env)
    elif action == 'build':
        command(BASE + ['build'], env=env)
    elif action == 'db':
        command(BASE + ['-f', str(ROOT / 'infra/compose.dev.yaml'), 'up', '--detach', '--wait', 'postgres'], env=env)
        print(f'Development PostgreSQL is on 127.0.0.1:{settings["NEXUS_DB_PORT"]}.')
    else:
        if action == 'backend':
            env.update({'NEXUS_DB_URL': f'jdbc:postgresql://127.0.0.1:{settings["NEXUS_DB_PORT"]}/nexus',
                        'NEXUS_DB_USER': 'nexus', 'NEXUS_DB_PASSWORD': settings['NEXUS_DB_PASSWORD'],
                        'NEXUS_PORT': settings['NEXUS_HTTP_PORT'], 'NEXUS_BIND_ADDRESS': '127.0.0.1',
                        'NEXUS_ALLOWED_ORIGINS': f'http://localhost:{settings["NEXUS_HTTP_PORT"]},http://127.0.0.1:{settings["NEXUS_HTTP_PORT"]},http://localhost:5173,http://127.0.0.1:5173'})
            args = [str(ROOT / 'scripts/mvn-local.sh'), '-f', str(ROOT / 'backend/pom.xml'), 'spring-boot:run']
        else:
            env['NEXUS_API_TARGET'] = f'http://127.0.0.1:{settings["NEXUS_HTTP_PORT"]}'
            args = [str(ROOT / 'scripts/npm-local.sh'), '--prefix', str(ROOT / 'web'), 'run', 'dev']
        os.chdir(ROOT)
        os.execvpe(args[0], args, env)


if __name__ == '__main__':
    try:
        main()
    except (ValueError, subprocess.CalledProcessError) as error:
        print(f'Nexus development command failed: {error}', file=sys.stderr)
        sys.exit(1)
