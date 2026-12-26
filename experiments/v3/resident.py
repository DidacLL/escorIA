"""Private resident Core and its real stdio MCP transport for v3 experiments."""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import queue
import shutil
import sqlite3
import subprocess
import tempfile
import threading
import time
import uuid

WORKTREE = Path(__file__).resolve().parents[2]
PORT = 8765  # LocalProtocol.PORT is a compile-time constant.


def _listeners() -> set[int]:
    result = subprocess.run(['netstat', '-ano', '-p', 'TCP'], capture_output=True,
                            text=True, check=True)
    return {int(fields[-1]) for line in result.stdout.splitlines()
            if len(fields := line.split()) == 5
            and fields[0] == 'TCP' and fields[1].endswith(f':{PORT}')
            and fields[3].upper() == 'LISTENING'}


def _digest_tree(path: Path) -> str:
    digest = hashlib.sha256()
    for file in sorted(path.rglob('*')):
        if file.is_file():
            digest.update(file.relative_to(path).as_posix().encode())
            digest.update(hashlib.sha256(file.read_bytes()).digest())
    return digest.hexdigest()


def _classpath(module: str, root: Path) -> str:
    target = WORKTREE / module / 'target'
    paths = [target / 'classes', WORKTREE / 'local-protocol' / 'target' / 'classes']
    if module == 'core':
        paths.insert(0, root / 'classes')
    paths += [Path(p) for p in (target / 'cp.txt').read_text(encoding='utf-8-sig').strip().split(os.pathsep)]
    for path in paths:
        if not path.exists():
            raise FileNotFoundError(f'Prebuilt artifact unavailable: {path}')
    return os.pathsep.join(map(str, dict.fromkeys(paths)))


class Resident:
    def __init__(self, root: Path | None = None, qa: bool = True):
        self.root = Path(root).resolve() if root is not None else Path(tempfile.mkdtemp(prefix='escoria-v3-')).resolve()
        if any(part.lower() == '.escoria' for part in self.root.parts):
            raise ValueError('Private root cannot be .escoria')
        if root is not None:
            self.root.mkdir(parents=True, exist_ok=False)
        (self.root / 'classes').mkdir()
        self.java = shutil.which('java')
        if not self.java:
            raise FileNotFoundError('java')
        self.core = None
        self.mcp = None
        self.sequence = 0
        self.responses = queue.Queue()
        self.core_cp = _classpath('core', self.root)
        self.mcp_cp = _classpath('mcp', self.root)
        git = ['git', '-c', f'safe.directory={WORKTREE.as_posix()}']
        self.provenance = {
            'root': str(self.root), 'worktree': str(WORKTREE), 'port': PORT,
            'java': self.java,
            'java_version': subprocess.run([self.java, '-version'], capture_output=True, text=True, check=True).stderr.strip(),
            'source_revision': subprocess.run([*git, 'rev-parse', 'HEAD'], cwd=WORKTREE, text=True, capture_output=True, check=True).stdout.strip(),
            'source_status': subprocess.run([*git, 'status', '--short', '--', 'core/src', 'mcp/src', 'local-protocol/src'], cwd=WORKTREE, text=True, capture_output=True, check=True).stdout.strip(),
            'artifacts': {module: {'classes_sha256': _digest_tree(WORKTREE / module / 'target' / 'classes'),
                                    'source_sha256': _digest_tree(WORKTREE / module / 'src' / 'main')}
                          for module in ('core', 'local-protocol', 'mcp')},
            'build_linkage': 'Existing prebuilt classes and dependency classpaths; no rebuild or embedded revision attestation.',
            'starts': [],
        }
        if qa:
            self.configure_qa()

    def configure_qa(self):
        model_dir = Path(r'V:\AI\escoria-exp-models\qa')
        files = {
            'model': (model_dir / 'model_quantized.onnx', 'fb134f63a53c22ce070ccaedd3a299b57ed546e71ab391579e418e8d0bd69ee6'),
            'tokenizer': (model_dir / 'tokenizer.json', '343989712a36cd8b253efeaf8baF6a08b9d2583f78e395e83832e8ee9f8d8ee1'.lower()),
        }
        settings = {'onnx.provider': 'CPU', 'onnx.threads': '4'}
        evidence = {}
        for key, (path, expected) in files.items():
            with path.open('rb') as stream:
                observed = hashlib.file_digest(stream, 'sha256').hexdigest()
            if observed != expected:
                raise ValueError(f'Unexpected SHA-256 for {path}: {observed}')
            settings[f'qa.onnx.{key}'] = path.as_posix()
            evidence[key] = {'path': str(path), 'bytes': path.stat().st_size, 'sha256': observed}
        native = Path(r'C:\Users\SCVRI\.djl.ai\tokenizers\0.21.0-0.34.0-cpu-win-x86_64\61\tokenizers.dll')
        if not native.is_file():
            raise FileNotFoundError(f'Local native tokenizer unavailable: {native}')
        settings['djl.tokenizer.library'] = native.as_posix()
        for path in native.parent.glob('*.dll'):
            with path.open('rb') as stream:
                evidence[path.name] = {'path': str(path), 'sha256': hashlib.file_digest(stream,'sha256').hexdigest(), 'bytes': path.stat().st_size}
        config = self.root / 'configuration' / 'escoria.properties'
        config.parent.mkdir(exist_ok=True)
        config.write_text(''.join(f'{key}={value}\n' for key, value in settings.items()), encoding='utf-8')
        self.provenance['qa'] = {'model_id':'Xenova/distilbert-base-cased-distilled-squad', 'assets':evidence, 'settings':settings}

    def __enter__(self):
        self.start()
        return self

    def __exit__(self, exc_type, exc, tb):
        self.close()

    def _read_responses(self, process):
        try:
            for line in process.stdout:
                self.responses.put(json.loads(line))
        except Exception as error:
            self.responses.put(error)
        finally:
            self.responses.put(EOFError('MCP stdout closed'))

    def start(self):
        if self.core is not None:
            raise RuntimeError('Resident already started')
        owners = _listeners()
        if owners:
            raise RuntimeError(f'Core port {PORT} already occupied by {owners}; no connection attempted')
        started = time.monotonic()
        try:
            with (self.root / 'core-console.log').open('ab') as console:
                self.core = subprocess.Popen([self.java, f'-Descoria.root={self.root}',
                    '--enable-native-access=ALL-UNNAMED', '-cp', self.core_cp, 'escoria.application.Application'],
                    cwd=self.root, stdout=console, stderr=subprocess.STDOUT)
            deadline = time.monotonic() + 40
            while time.monotonic() < deadline:
                if self.core.poll() is not None:
                    raise RuntimeError(f'Private Core exited: {self.core.returncode}; see {self.root / "core-console.log"}')
                owners = _listeners()
                if owners == {self.core.pid}:
                    break
                if owners:
                    raise RuntimeError(f'Unexpected owner on port {PORT}: {owners}')
                time.sleep(.15)
            else:
                raise TimeoutError('Private Core did not bind')
            self.responses = queue.Queue()
            with (self.root / 'mcp-console.log').open('ab') as console:
                self.mcp = subprocess.Popen([self.java, f'-Descoria.root={self.root}', '-cp', self.mcp_cp, 'escoria.mcp.McpServer'],
                    cwd=self.root, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=console,
                    text=True, encoding='utf-8', bufsize=1)
            self.reader = threading.Thread(target=self._read_responses, args=(self.mcp,), daemon=True)
            self.reader.start()
            self._rpc('initialize', {'protocolVersion': '2024-11-05', 'capabilities': {}, 'clientInfo': {'name':'escoria-v3','version':'1'}})
            self._send({'jsonrpc':'2.0','method':'notifications/initialized'})
            self.call('get_operations')  # readiness beyond the bound server socket
            self.provenance['starts'].append({'pid': self.core.pid, 'mcp_pid': self.mcp.pid,
                'startup_ms': (time.monotonic() - started) * 1000})
        except BaseException:
            self.close()
            raise

    def _send(self, message):
        self.mcp.stdin.write(json.dumps(message, ensure_ascii=False) + '\n')
        self.mcp.stdin.flush()

    def _rpc(self, method, params, timeout=60):
        if self.core is None or self.core.poll() is not None:
            raise RuntimeError('Private Core is not alive')
        self.sequence += 1
        self._send({'jsonrpc':'2.0', 'id':self.sequence, 'method':method, 'params':params})
        response = self.responses.get(timeout=timeout)
        if isinstance(response, Exception):
            raise response
        if response.get('id') != self.sequence or 'error' in response:
            raise RuntimeError(f'MCP response error: {response}')
        return response['result']

    def call(self, name, arguments=None):
        args = arguments or {}
        timeout = max(60, args.get('timeoutMs', 0) / 1000 + 10)
        result = self._rpc('tools/call', {'name':name, 'arguments':args}, timeout)
        payload = json.loads(result['content'][0]['text'])
        if result.get('isError'):
            raise RuntimeError(f'{name}: {payload}')
        return payload

    def run(self, operation_class, input, caller_id='v3', timeout_ms=60000):
        started = time.monotonic()
        run = self.call('run_operation', {'operationClass':operation_class, 'input':input,
                        'callerId':caller_id, 'await':True, 'timeoutMs':timeout_ms})
        elapsed = (time.monotonic() - started) * 1000
        if not run or not run.get('finishedAt'):
            raise TimeoutError(f'Incomplete Run: {run}')
        uuid.UUID(run['id'])
        return run, elapsed

    def verify(self, run, timeout=10):
        deadline = time.monotonic() + timeout
        db = self.root / 'escoria.db'
        while time.monotonic() < deadline:
            with sqlite3.connect(db.as_uri() + '?mode=ro', uri=True) as connection:
                connection.row_factory = sqlite3.Row
                row = connection.execute('SELECT * FROM runs WHERE id = ?', (run['id'],)).fetchone()
            if row and row['finished_at']:
                row = dict(row)
                for key in ('input', 'output', 'checkpoint'):
                    row[key] = json.loads(row[key]) if row[key] is not None else None
                for db_key, wire_key in [('id','id'), ('operation_class','operationClass'), ('caller_id','callerId'),
                                         ('input','input'), ('output','output'), ('exception','exception')]:
                    if row[db_key] != run.get(wire_key):
                        raise AssertionError(f'Run {run["id"]}: mismatch in {db_key}')
                return row
            time.sleep(.03)
        raise TimeoutError(f'Run {run["id"]} not durably recorded in {db}')

    def restart(self):
        self.close()
        self.start()

    def close(self):
        if self.core is None:
            return
        core_pid = self.core.pid
        stop_error = None
        try:
            if self.core.poll() is None and self.mcp is not None and _listeners() == {core_pid}:
                response = self.call('stop_core')
                if response['stoppingPid'] != core_pid:
                    raise RuntimeError(f'Unexpected stopping PID: {response}')
                self.core.wait(timeout=20)
        except Exception as error:
            stop_error = error
        finally:
            for process in (self.mcp, self.core):
                if process is not None and process.poll() is None:
                    process.terminate()
                    process.wait(timeout=10)
            if self.mcp is not None:
                self.reader.join(timeout=3)
                self.mcp.stdin.close()
                self.mcp.stdout.close()
            self.mcp = self.core = None
        if stop_error:
            raise stop_error
