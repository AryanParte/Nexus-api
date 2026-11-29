#!/usr/bin/env python3
"""Fixed local Orders deployment runner. Docker access stays outside Nexus."""
from contextlib import contextmanager
from datetime import datetime, timezone
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid


def canonical(value):
    return json.dumps(value, sort_keys=True, separators=(',', ':'))


def digest(value):
    return hashlib.sha256(canonical(value).encode()).hexdigest()


def atomic_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix('.tmp')
    fd = os.open(temporary, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, 'w') as stream:
        stream.write(json.dumps(value, indent=2) + '\n')
        stream.flush()
        os.fsync(stream.fileno())
    os.replace(temporary, path)


@contextmanager
def runner_lock(home):
    home.mkdir(parents=True, exist_ok=True)
    with (home / 'runner.lock').open('a') as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise RuntimeError('Another local runner owns this workspace; inspect status and retry later.') from None
        try:
            yield
        finally:
            fcntl.flock(lock, fcntl.LOCK_UN)


class ApiError(RuntimeError):
    def __init__(self, status, code):
        super().__init__(f'Nexus HTTP {status}: {code}')
        self.status, self.code = status, code


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class Api:
    def __init__(self, origin, token):
        parsed = urllib.parse.urlsplit(origin)
        if parsed.scheme != 'http' or parsed.hostname != '127.0.0.1' or parsed.port is None or parsed.path or parsed.query or parsed.fragment or parsed.username or parsed.password:
            raise ValueError('Runner target must be an explicit 127.0.0.1 HTTP origin.')
        self.origin, self.token = origin, token
        self.opener = urllib.request.build_opener(NoRedirect)

    def call(self, path, body=None, method=None, raw=False):
        if not path.startswith('/') or path.startswith('//') or '..' in path:
            raise ValueError('Expected a local management path.')
        payload = None if body is None else json.dumps(body).encode()
        if payload and len(payload) > 1048576:
            raise ValueError('Management payload exceeds 1 MiB.')
        headers = {'Content-Type': 'application/json', 'X-Nexus-Request': '1'}
        if path.startswith('/runner/'):
            headers['X-Nexus-Runner'] = self.token
        request = urllib.request.Request(self.origin + '/api/v1' + path, data=payload, headers=headers, method=method)
        try:
            with self.opener.open(request, timeout=60) as response:
                data = response.read()
                return data if raw else json.loads(data)
        except urllib.error.HTTPError as error:
            try:
                code = json.loads(error.read(8192)).get('code', 'HTTP_ERROR')
            except ValueError:
                code = 'HTTP_ERROR'
            raise ApiError(error.code, str(code)) from None

    def pages(self, path):
        rows = []
        for offset in range(0, 10001, 100):
            page = self.call(path + f'?limit=100&offset={offset}')
            rows.extend(page)
            if len(page) < 100:
                return rows
        raise RuntimeError('Collection exceeds bounded runner pagination.')


class InterruptedActivation(RuntimeError):
    pass


class Runner:
    def __init__(self, root, home):
        self.root, self.home = Path(root).resolve(), Path(home).resolve()
        if self.home == self.root / 'work' or not self.home.is_relative_to(self.root / 'work'):
            raise ValueError('Runner state must stay under this project work/ directory.')
        self.config = json.loads((self.home / 'config.json').read_text())
        self.state_path = self.home / 'runner.json'
        self.state = json.loads(self.state_path.read_text())
        self.project = self.config['project']
        if not re.fullmatch(r'nexus-demo|nexus-check-p(?:10|11)-[a-z0-9-]+', self.project):
            raise ValueError('Unexpected Docker project scope.')
        if self.config['network'] != self.project + '_default':
            raise ValueError('Unexpected Docker network.')
        uuid.UUID(self.state['owner'])
        if not 1024 <= int(self.config['providerPort']) <= 65535:
            raise ValueError('Invalid provider port.')
        private = json.loads((self.home / 'private.json').read_text())
        self.env = os.environ | private
        self.api = Api(self.config['apiOrigin'], private['NEXUS_RUNNER_TOKEN'])
        self.active_name = self.project + '-provider'
        self.active_origin = 'http://127.0.0.1:' + str(self.config['providerPort'])
        self.logs = self.home / 'logs'
        self.logs.mkdir(exist_ok=True)

    def save(self):
        atomic_json(self.state_path, self.state)

    def command(self, name, args, allowed=(0,), timeout=240):
        path = self.logs / (name + '-' + uuid.uuid4().hex[:8] + '.log')
        with path.open('w') as stream:
            result = subprocess.run(args, cwd=self.root, env=self.env, stdout=stream, stderr=subprocess.STDOUT, timeout=timeout)
        if result.returncode not in allowed:
            raise RuntimeError(f'{name} failed (exit {result.returncode}); see {path.relative_to(self.root)}')
        return result.returncode

    def docker(self, *args):
        return subprocess.check_output(['docker', *args], cwd=self.root, env=self.env, text=True, timeout=60, stderr=subprocess.PIPE).strip()

    def inspect(self, name):
        try:
            result = json.loads(self.docker('container', 'inspect', name))[0]
        except subprocess.CalledProcessError as error:
            # A daemon/permission failure must never be interpreted as container absence.
            message = error.stderr or ''
            if 'No such container' in message or 'No such object' in message:
                return None
            raise RuntimeError('Docker inspection failed; runtime state is unknown.') from None
        if (result['Config'].get('Labels') or {}).get('dev.nexus.runner.owner') != self.state['owner']:
            raise RuntimeError('Container ownership mismatch; refusing to operate on it.')
        return result

    def remove(self, name):
        if self.inspect(name) is not None:
            self.docker('rm', '-f', name)

    def installation(self, record=True):
        observed = self.api.call('/system')['installationId']
        if self.state.get('installationId') not in (None, observed):
            raise RuntimeError('Installation identity changed; do not reuse release state.')
        if record and not self.state.get('installationId'):
            self.state['installationId'] = observed
            self.save()
        return observed

    def source_hash(self):
        sources = []
        for module in ('examples/consumers', 'examples/orders-provider'):
            sources.extend(p for p in (self.root / module).rglob('*') if p.is_file() and 'target' not in p.parts)
        return hashlib.sha256(b''.join(str(p.relative_to(self.root)).encode() + b'\0' + p.read_bytes() + b'\0' for p in sorted(sources))).hexdigest()

    def build(self, already_built=False):
        if self.state.get('image'):
            if self.state['sourceHash'] != self.source_hash():
                raise RuntimeError('Reference sources changed since seed. Recover first if needed, then explicitly reset the demo.')
            self.docker('image', 'inspect', self.state['image'])
            return
        if not already_built:
            self.command('build-reference', ['scripts/mvn-local.sh', '-pl', 'examples/consumers,examples/orders-provider', '-am', 'clean', 'verify'])
        context = self.home / 'image'
        context.mkdir(exist_ok=True)
        jar = self.root / 'examples/orders-provider/target/orders-provider-0.1.0-SNAPSHOT.jar'
        shutil.copyfile(jar, context / 'orders-provider.jar')
        shutil.copyfile(self.root / 'infra/OrdersProvider.Dockerfile', context / 'Dockerfile')
        tag = 'nexus-release-demo:' + self.state['owner']
        self.command('build-provider-image', ['docker', 'build', '-t', tag, str(context)])
        image = self.docker('image', 'inspect', tag, '--format', '{{.Id}}')
        artifacts = self.home / 'consumers'
        if artifacts.exists():shutil.rmtree(artifacts)
        artifacts.mkdir(exist_ok=True)
        for directory in ('classes', 'lib', 'pacts-v1', 'pacts-v2'):
            shutil.copytree(self.root / 'examples/consumers/target' / directory, artifacts / directory, dirs_exist_ok=True)
        hashes = {str(p.relative_to(artifacts)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(artifacts.rglob('*')) if p.is_file()}
        self.state.update(image=image, sourceHash=self.source_hash(), consumerBuild=digest(hashes), consumerArtifactHashes=hashes, providerJarSha256=hashlib.sha256(jar.read_bytes()).hexdigest())
        self.save()

    def verify_consumer_artifacts(self):
        folder=self.home/'consumers'
        hashes={str(p.relative_to(folder)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(folder.rglob('*')) if p.is_file()}
        if hashes != self.state['consumerArtifactHashes']:raise RuntimeError('Frozen consumer artifacts changed; refusing to use them.')

    def seed(self, already_built=False):
        self.installation()
        if self.api.call('/releases/deployment')['reserved_attempt']:
            raise RuntimeError('A reservation is held; recover before changing registry data.')
        self.build(already_built)
        self.verify_consumer_artifacts()
        def named(path, name, body):
            matches = [row for row in self.api.pages(path) if row['name'] == name]
            return matches[0] if matches else self.api.call(path, body)
        api = named('/apis', 'release-demo-orders', {'name':'release-demo-orders','owner':'release-demo','description':'Gate-controlled Orders release and consumer migration'})
        if api['owner']!='release-demo':raise RuntimeError('Existing demo API has a different owner; refusing to adopt it.')
        lines = {version:named('/apis/'+api['id']+'/lines', version, {'name':version}) for version in ('v1','v2')}
        revisions = {}
        for key, version in [('v1','v1'),('unsafe-v1','v1'),('v2','v2')]:
            spec = (self.root / 'api/examples/release' / (key+'.json')).read_text()
            revisions[key] = self.api.call('/lines/'+lines[version]['id']+'/revisions', {'label':key,'specification':spec})
        bindings, contracts = {}, {}
        for version, names in [('v1',['invoice-worker','fulfillment-worker']),('v2',['invoice-worker'])]:
            for name in names:
                consumer = named('/consumers', name, {'name':name,'owner':'release-demo'})
                existing = [row for row in self.api.pages('/lines/'+lines[version]['id']+'/bindings') if row['consumer_id']==consumer['id']]
                binding = existing[0] if existing else self.api.call('/bindings', {'consumerId':consumer['id'],'lineId':lines[version]['id']})
                source = self.home / 'consumers' / ('pacts-'+version) / (name+'-OrdersProvider.json')
                known = self.api.pages('/bindings/'+binding['id']+'/contracts')
                sha = hashlib.sha256(source.read_bytes()).hexdigest()
                contract = next((c for c in known if c['sha256']==sha and c['consumer_build']==self.state['consumerBuild']), None)
                if contract is None:
                    contract = self.api.call('/contracts', {'bindingId':binding['id'],'consumerBuild':self.state['consumerBuild'],'pact':source.read_text()})
                binding = self.api.call('/bindings/'+binding['id'])
                if binding['required_contract_id'] is None:
                    binding = self.api.call('/bindings/'+binding['id']+'/required-contract', {'contractId':contract['id'],'expectedRevision':binding['revision']})
                elif binding['required_contract_id'] != contract['id']:
                    raise RuntimeError('Demo binding expectation differs from the generated contract.')
                key = version+'/'+name
                bindings[key], contracts[key] = binding['id'], contract['id']
        self.state.update(apiId=api['id'],lines={key:row['id'] for key,row in lines.items()},revisions=revisions,bindings=bindings,contracts=contracts)
        self.save()
        return {'apiId':api['id'],'lines':self.state['lines'],'image':self.state['image']}

    def descriptor(self, profile):
        if profile not in ('v1','unsafe','coexist'):
            raise ValueError('Only fixed v1, unsafe, and coexist candidates are supported.')
        versions = ('v1','v2') if profile=='coexist' else ('v1',)
        surfaces = {}
        for version in versions:
            revision = self.state['revisions']['unsafe-v1' if profile=='unsafe' else version]
            surfaces[version] = {'lineId':self.state['lines'][version],'revisionId':revision['id'],'sha256':revision['sha256']}
        config = {'ORDERS_MODE':'removed-money' if profile=='unsafe' else 'normal','ORDERS_RELEASE_PROFILE':'coexist' if profile=='coexist' else 'v1','ORDERS_RELEASE_MANIFEST':canonical(surfaces),'ORDERS_DEMO_CONTROLS':'false'}
        return {'image':self.state['image'],'config':config,'configurationHash':digest(config),'manifest':{s['lineId']:s['revisionId'] for s in surfaces.values()},'surfaces':surfaces,'profile':profile}

    def launch(self, descriptor, name, active=False):
        if not re.fullmatch(r'sha256:[a-f0-9]{64}', descriptor['image']):
            raise ValueError('An immutable Docker image ID is required.')
        if set(descriptor['config']) != {'ORDERS_MODE','ORDERS_RELEASE_PROFILE','ORDERS_RELEASE_MANIFEST','ORDERS_DEMO_CONTROLS'} or digest(descriptor['config']) != descriptor['configurationHash']:
            raise ValueError('Unrecognized or altered behavior configuration.')
        if self.inspect(name) is not None:
            raise RuntimeError('Refusing to replace an existing container without reconciliation.')
        port = str(self.config['providerPort']) if active else ''
        args = ['run','--detach','--name',name,'--label','dev.nexus.runner.owner='+self.state['owner'],'--label','dev.nexus.runner.role='+('active' if active else 'candidate'),'--read-only','--cap-drop','ALL','--security-opt','no-new-privileges:true','--tmpfs','/tmp:rw,size=64m','--memory','384m','--log-driver','json-file','--log-opt','max-size=10m','--log-opt','max-file=3','--network',self.config['network'],'-p','127.0.0.1:'+port+':18081']
        if active:
            args += ['--network-alias','orders-active']
        for key,value in sorted(descriptor['config'].items()):
            args += ['-e',key+'='+value]
        args += [descriptor['image']]
        self.docker(*args)
        inspected = self.inspect(name)
        bound = inspected['NetworkSettings']['Ports']['18081/tcp'][0]
        if bound['HostIp'] != '127.0.0.1':
            raise RuntimeError('Provider is not loopback-bound.')
        origin = 'http://127.0.0.1:'+bound['HostPort']
        deadline = time.monotonic()+45
        while time.monotonic()<deadline:
            observation = self.observe(name, descriptor)
            if observation['healthy']:
                return origin
            time.sleep(.25)
        raise RuntimeError('Provider did not reach its expected runtime identity/health; recovery may be required.')

    def observe(self, name, descriptor):
        inspected = self.inspect(name)
        empty = {'providerImageId':'','configurationHash':'','manifest':{},'healthy':False,'absent':True}
        if inspected is None:
            return empty
        env = dict(item.split('=',1) for item in inspected['Config']['Env'])
        config = {key:env.get(key,'') for key in descriptor['config']}
        try:
            surfaces = json.loads(config['ORDERS_RELEASE_MANIFEST'])
            manifest = {value['lineId']:value['revisionId'] for value in surfaces.values()}
        except (ValueError,KeyError,AttributeError):
            surfaces,manifest = {},{}
        result = {'providerImageId':inspected['Image'],'configurationHash':digest(config),'manifest':manifest,'healthy':False,'absent':False}
        image_config = json.loads(self.docker('image','inspect',descriptor['image']))[0]['Config']
        expected_env = dict(item.split('=',1) for item in image_config.get('Env',[])) | descriptor['config']
        if (env != expected_env or inspected['Config'].get('Cmd') != image_config.get('Cmd')
                or inspected['Config'].get('Entrypoint') != image_config.get('Entrypoint')
                or not inspected['HostConfig']['ReadonlyRootfs'] or inspected['HostConfig'].get('Binds')):
            return result
        if not inspected['State']['Running']:
            return result
        try:
            port = inspected['NetworkSettings']['Ports']['18081/tcp'][0]
            if port['HostIp']!='127.0.0.1':return result
            origin = 'http://127.0.0.1:'+port['HostPort']
            with urllib.request.urlopen(origin+'/health',timeout=2) as response:health=json.load(response)
            with urllib.request.urlopen(origin+'/__nexus/release',timeout=2) as response:routing=json.load(response)
            expected_routing = {'mode':config['ORDERS_MODE'],'routing':{'profile':config['ORDERS_RELEASE_PROFILE'],'surfaces':surfaces,'legacyEnabled':False}}
            result['healthy'] = health.get('status')=='UP' and routing==expected_routing and inspected['Image']==descriptor['image'] and config==descriptor['config'] and manifest==descriptor['manifest']
        except (OSError,ValueError,KeyError,TypeError):pass
        return result

    def published_baselines(self, line):
        revisions = set()
        for attempt in self.api.pages('/releases/attempts'):
            if attempt['state']=='SUCCEEDED':
                decision = self.api.call('/releases/decisions/'+attempt['decision_id'])
                if line in decision['manifest']:revisions.add(decision['manifest'][line])
        return sorted(revisions)

    def prepare(self, descriptor, action):
        self.installation()
        self.verify_consumer_artifacts()
        if self.source_hash()!=self.state['sourceHash']:
            raise RuntimeError('Reference sources changed after seed; refusing new verification.')
        if self.api.call('/releases/deployment')['reserved_attempt']:
            raise RuntimeError('A release reservation is held; recover it first.')
        epoch = self.api.call('/releases/deployment')['registry_epoch']
        name = self.project+'-candidate-'+uuid.uuid4().hex[:10]
        proof = self.home / 'evidence' / uuid.uuid4().hex
        proof.mkdir(parents=True)
        try:
            origin = self.launch(descriptor,name)
            surfaces = []
            for version, manifest in descriptor['surfaces'].items():
                line,revision = manifest['lineId'],manifest['revisionId']
                analyses = [self.api.call('/analyses',{'baselineRevisionId':baseline,'candidateRevisionId':revision}) for baseline in (self.published_baselines(line) or [revision])]
                bindings = [b for b in self.api.pages('/lines/'+line+'/bindings') if b['status'] in ('ACTIVE','MIGRATING')]
                verification_ids = []
                if bindings:
                    folder = proof/version
                    folder.mkdir()
                    selected,names = [],[]
                    for binding in bindings:
                        if not binding['required_contract_id']:raise RuntimeError('Unpinned protected consumer.')
                        contract = self.api.call('/contracts/'+binding['required_contract_id'])
                        content = self.api.call('/contracts/'+contract['id']+'/content',raw=True)
                        consumer = self.api.call('/consumers/'+binding['consumer_id'])['name']
                        if consumer not in ('invoice-worker','fulfillment-worker') or consumer in names:raise RuntimeError('Unsupported or duplicate required consumer.')
                        if hashlib.sha256(content).hexdigest()!=contract['sha256']:raise RuntimeError('Contract content changed.')
                        (folder/(consumer+'-OrdersProvider.json')).write_bytes(content)
                        selected.append(contract);names.append(consumer)
                    native = proof/(version+'-verification.json')
                    code = self.command('pact-'+version,['scripts/mvn-local.sh','-f','examples/consumers/pom.xml','-Pprovider-verify','-DskipConsumerTests=true','-Dpact.required.consumers='+','.join(sorted(names)),'-Dprovider.url='+origin,'-Dprovider.identity='+descriptor['image']+'@'+descriptor['configurationHash'],'-Dpact.verification.dir='+str(folder),'-Dverification.evidence='+str(native),'verify'],allowed=(0,1))
                    evidence = json.loads(native.read_text())
                    if (code==0)!=(evidence['status']=='PASS') or evidence['expectedInteractions']<1 or evidence['executedInteractions']!=evidence['expectedInteractions']:
                        raise RuntimeError('Pact command outcome/coverage is inconsistent.')
                    for contract in selected:
                        if hashlib.sha256((folder/(contract['consumer_name']+'-OrdersProvider.json')).read_bytes()).hexdigest()!=contract['sha256']:raise RuntimeError('Selected contract changed during verification.')
                    if self.api.call('/releases/deployment')['registry_epoch']!=epoch:raise RuntimeError('Registry changed during candidate verification; rerun with current selection.')
                    stored = self.api.call('/runner/verifications',{'verification':{'lineId':line,'contractIds':[c['id'] for c in selected],'providerImageId':descriptor['image'],'configurationHash':descriptor['configurationHash'],'evidence':native.read_text()},'manifest':descriptor['manifest']})
                    verification_ids = [stored['id']]
                surfaces.append({'lineId':line,'revisionId':revision,'analysisIds':[a['id'] for a in analyses],'verificationIds':verification_ids})
            if not self.observe(name,descriptor)['healthy']:raise RuntimeError('Candidate runtime changed during verification.')
            if self.api.call('/releases/deployment')['registry_epoch']!=epoch:raise RuntimeError('Registry changed; rerun verification.')
            decision = self.api.call('/releases/decisions',{'id':str(uuid.uuid4()),'action':action,'providerImageId':descriptor['image'],'configurationHash':descriptor['configurationHash'],'surfaces':surfaces,'retireLineIds':[]})
            atomic_json(proof/'decision.json',decision)
            self.state.setdefault('decisions',[]).append({'id':decision['id'],'profile':descriptor['profile'],'action':action,'outcome':decision['decision'],'evidenceDirectory':str(proof.relative_to(self.root))})
            self.save()
            return decision
        finally:
            self.remove(name)

    def active_descriptor(self):
        slot = self.api.call('/releases/deployment')
        if not slot['active_attempt']:
            return None
        attempt = self.api.call('/releases/attempts/'+slot['active_attempt'])
        decision = self.api.call('/releases/decisions/'+attempt['decision_id'])
        descriptor = self.state.get('artifacts',{}).get(decision['configurationHash'])
        if descriptor is None or descriptor['image']!=decision['providerImageId'] or descriptor['manifest']!=decision['manifest'] or digest(descriptor['config'])!=decision['configurationHash']:
            raise RuntimeError('Confirmed deployment is not a known immutable local artifact.')
        return descriptor

    def assert_active_matches(self):
        descriptor = self.active_descriptor()
        if descriptor is None:
            if self.inspect(self.active_name) is not None:raise RuntimeError('Runtime exists without a confirmed active deployment; reconcile before release.')
        elif not self.observe(self.active_name,descriptor)['healthy']:
            raise RuntimeError('Confirmed deployment and runtime differ; repair/recover before release.')

    def deploy(self, profile, action='RELEASE', interrupt=False, fail_activation=False):
        self.installation()
        if self.state.get('pending'):raise RuntimeError('Local deployment intent is unresolved; run recover.')
        self.assert_active_matches()
        descriptor = self.descriptor(profile)
        decision = self.prepare(descriptor,action)
        if decision['decision']!='ALLOW':
            self.assert_active_matches()
            return {'decision':decision,'state':'BLOCKED'}
        previous = self.active_descriptor()
        attempt_id = str(uuid.uuid4())
        self.state.setdefault('artifacts',{})[descriptor['configurationHash']] = descriptor
        self.state['pending'] = {'attemptId':attempt_id,'decisionId':decision['id'],'descriptor':descriptor,'previous':previous,'phase':'CLAIMING'}
        self.save()  # Persist retry identity before any privileged mutation.
        claim = self.api.call('/runner/releases/claims',{'attemptId':attempt_id,'decisionId':decision['id']})
        self.state['pending'].update(fence=claim['fence'],phase='RESERVED');self.save()
        self.api.call('/runner/releases/attempts/'+attempt_id+'/begin',{'fence':claim['fence']})
        self.state['pending']['phase']='ACTIVATING';self.save()
        if interrupt:raise InterruptedActivation('Runner stopped after begin. Reservation remains held; run recover in a fresh process.')
        # Single fixed host port: replacement has a short, explicit downtime window.
        self.remove(self.active_name)
        self.launch(descriptor,self.active_name,active=True)
        if fail_activation:self.docker('stop',self.active_name)
        observed = self.observe(self.active_name,descriptor)|{'fence':claim['fence']}
        completed = self.api.call('/runner/releases/attempts/'+attempt_id+'/complete',observed)
        self.state.setdefault('attempts',[]).append(attempt_id)
        if completed['state']=='SUCCEEDED':
            self.state['pending']=None
        else:
            self.state['pending']['phase']='RECOVERY_REQUIRED'
        self.save()
        return {'decision':decision,'attempt':completed,'observation':observed,'state':completed['state']}

    def recover(self):
        self.installation()
        pending = self.state.get('pending')
        if not pending:
            self.assert_active_matches()
            if self.api.call('/releases/deployment')['reserved_attempt']:raise RuntimeError('Unknown reservation: inspect backend journal; no force-release operation is available.')
            return {'state':'NO_PENDING_ATTEMPT'}
        try:
            attempt = self.api.call('/releases/attempts/'+pending['attemptId'])
        except ApiError as error:
            if error.status!=404:raise
            if self.api.call('/releases/deployment')['reserved_attempt']:raise RuntimeError('Another reservation exists; local claim outcome is unresolved.')
            self.assert_active_matches();self.state['pending']=None;self.save()
            return {'state':'CLAIM_NOT_RECORDED'}
        if attempt['decision_id']!=pending['decisionId']:raise RuntimeError('Pending attempt identity mismatch.')
        if attempt['state'] in ('SUCCEEDED','RECOVERED','CANCELLED'):
            self.assert_active_matches();self.state['pending']=None;self.save()
            return {'state':attempt['state'],'reconciled':True}
        if attempt['state']=='RESERVED':
            self.assert_active_matches()
            result=self.api.call('/runner/releases/attempts/'+attempt['id']+'/cancel',{'fence':attempt['fence']})
        else:
            previous = self.active_descriptor()
            if previous!=pending['previous']:raise RuntimeError('Previous active artifact changed; refusing guessed recovery.')
            if previous is None:
                self.remove(self.active_name)
                observed=self.observe(self.active_name,pending['descriptor'])
            else:
                observed=self.observe(self.active_name,previous)
                if not observed['healthy']:
                    self.remove(self.active_name)
                    self.launch(previous,self.active_name,active=True)
                    observed=self.observe(self.active_name,previous)
                if not observed['healthy']:raise RuntimeError('Previous artifact is not confirmed healthy; reservation retained.')
            result=self.api.call('/runner/releases/attempts/'+attempt['id']+'/recover',observed|{'fence':attempt['fence']})
        self.state['pending']=None;self.save()
        return result

    def start_migration(self):
        binding = self.api.call('/bindings/'+self.state['bindings']['v1/invoice-worker'])
        if binding['status']=='ACTIVE':
            binding = self.api.call('/bindings/'+binding['id']+'/status',{'status':'MIGRATING','expectedRevision':binding['revision']},method='PATCH')
        return binding

    def traffic(self, version, rounds=20):
        self.verify_consumer_artifacts()
        self.assert_active_matches()
        if version=='v2' and 'v2' not in self.active_descriptor()['surfaces']:raise RuntimeError('The confirmed artifact does not serve v2.')
        output=self.home/'traffic'/('traffic-'+uuid.uuid4().hex+'.json');output.parent.mkdir(exist_ok=True)
        classpath=str(self.home/'consumers/classes')+os.pathsep+str(self.home/'consumers/lib/*')
        java=str(Path(self.env['JAVA_HOME'])/'bin/java')
        self.command('consumer-traffic',[java,'-cp',classpath,'dev.nexus.examples.consumers.ConsumerTraffic',self.active_origin,version,str(rounds),str(output)])
        result=json.loads(output.read_text())
        if result['status']!='PASS':raise RuntimeError('Consumer traffic failed.')
        self.state['lastTraffic']={'path':str(output.relative_to(self.root)),'invoiceVersion':version,'activeAttempt':self.api.call('/releases/deployment')['active_attempt']}
        self.save();return result

    def migrate(self):
        source=self.start_migration()
        if source['status']=='RETIRED':return source
        target=self.api.call('/bindings/'+self.state['bindings']['v2/invoice-worker'])
        self.traffic('v2',8)
        result=self.api.call('/runner/bindings/'+source['id']+'/complete-migration',{'targetBindingId':target['id'],'expectedSourceRevision':source['revision'],'expectedTargetRevision':target['revision']})
        return result

    def status(self):
        installation=self.installation(record=False)
        slot=self.api.call('/releases/deployment')
        active=self.active_descriptor()
        runtime=self.observe(self.active_name,active or self.descriptor('v1')) if self.state.get('image') and self.state.get('revisions') else None
        return {'installationId':installation,'deployment':slot,'pending':self.state.get('pending'),'runtime':runtime,'runtimeMatchesConfirmed':bool(active and runtime and runtime['healthy']),'providerUrl':self.active_origin}


def initialize(root, home, config, private):
    home=Path(home);home.mkdir(parents=True,exist_ok=True)
    if (home/'config.json').exists():raise RuntimeError('Runner workspace already exists.')
    atomic_json(home/'config.json',config)
    atomic_json(home/'private.json',private)
    atomic_json(home/'runner.json',{'owner':str(uuid.uuid4()),'pending':None})
    return Runner(root,home)
