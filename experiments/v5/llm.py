"""Offline loopback llama.cpp chat client for the v5 fixed-checkpoint comparisons."""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import socket
import subprocess
import tempfile
import time
from urllib.error import URLError
from urllib.request import build_opener, ProxyHandler, Request

EXE = Path(r'V:\AI\runtime\llama.cpp\llama-server.exe')
MODEL = Path(r'V:\AI\models\general\qwen3-4b-q4\Qwen3-4B-Q4_K_M.gguf')


def _asset(path):
    with path.open('rb') as stream:
        sha = hashlib.file_digest(stream, 'sha256').hexdigest()
    return {'path': str(path), 'bytes': path.stat().st_size, 'sha256': sha}


def _fresh_port():
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
        sock.bind(('127.0.0.1', 0))
        return sock.getsockname()[1]


class Server:
    def __init__(self):
        self.proc = None
        self.opener = build_opener(ProxyHandler({}))
        self.port = _fresh_port()
        self.logdir = Path(tempfile.mkdtemp(prefix='escoria-v5-llama-'))
        self.logpath = self.logdir / 'llama-server.log'
        self.base = f'http://127.0.0.1:{self.port}'
        argv = [str(EXE), '--offline', '--host', '127.0.0.1', '--port', str(self.port),
                '-m', str(MODEL), '-t', '6', '-tb', '6', '-np', '1', '-ngl', '0', '-c', '4096',
                '--device', 'none', '--no-op-offload', '--jinja', '--reasoning', 'off']
        version = subprocess.run([str(EXE), '--version'], text=True, capture_output=True, check=True)
        dependencies = ['llama-server-impl.dll', 'llama.dll', 'llama-common.dll', 'ggml.dll',
                        'ggml-base.dll', 'libomp.dll']
        dependencies.extend(path.name for path in sorted(EXE.parent.glob('ggml-cpu-*.dll')))
        self.meta = {'model': _asset(MODEL), 'server': _asset(EXE),
                     'dependencies': {filename: _asset(EXE.parent / filename) for filename in dependencies},
                     'version': (version.stdout + version.stderr).strip(), 'argv': argv,
                     'log_path': str(self.logpath), 'request_defaults': {'temperature': 0.0,
                     'seed': 6301, 'max_tokens': 16, 'stop': ['\n']},
                     'cache_policy': 'llama.cpp default prompt-cache behavior; request reports observed cache statistics.'}

    def _http(self, path, body=None, timeout=180):
        data = json.dumps(body, ensure_ascii=False).encode('utf-8') if body is not None else None
        req = Request(self.base + path, data=data, headers={'Content-Type': 'application/json'})
        with self.opener.open(req, timeout=timeout) as response:
            return json.load(response)

    def __enter__(self):
        started = time.perf_counter()
        env = {key: value for key, value in os.environ.items() if not key.upper().startswith('LLAMA_ARG_')}
        try:
            with self.logpath.open('wb') as log:
                self.proc = subprocess.Popen(self.meta['argv'], cwd=self.logdir, env=env,
                    stdout=log, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL)
            self.meta['pid'] = self.proc.pid
            deadline = started + 180
            while time.perf_counter() < deadline:
                if self.proc.poll() is not None:
                    raise RuntimeError(f'llama-server exited {self.proc.returncode}; see {self.logpath}')
                try:
                    health = self._http('/health', timeout=3)
                    if health.get('status') == 'ok':
                        self.meta['startup_ms'] = (time.perf_counter() - started) * 1000
                        props = self._http('/props', timeout=5)
                        self.meta['server_properties'] = {key: props[key] for key in ('total_slots', 'model_path', 'default_generation_settings', 'chat_template_caps') if key in props}
                        return self
                except (URLError, TimeoutError, ValueError):
                    pass
                time.sleep(.25)
            raise TimeoutError(f'llama-server did not become ready; see {self.logpath}')
        except BaseException:
            self.close()
            raise

    def ask(self, prompt):
        if self.proc is None or self.proc.poll() is not None:
            raise RuntimeError('llama-server not running')
        body = {'messages': [{'role': 'user', 'content': prompt}], **self.meta['request_defaults'], 'stream': False}
        start = time.perf_counter()
        raw = self._http('/v1/chat/completions', body)
        elapsed = (time.perf_counter() - start) * 1000
        choice = raw['choices'][0]
        message = choice['message']
        # Only expose parsed final content. Hidden reasoning is never returned or written by this client.
        text = message.get('content') or ''
        if not isinstance(text, str):
            raise RuntimeError('Expected string content')
        return {'text': text, 'ms': elapsed, 'usage': raw.get('usage', {}),
                'timings': raw.get('timings', {}), 'finish_reason': choice.get('finish_reason'),
                'model': raw.get('model'), 'response_id': raw.get('id'),
                'reasoning_returned': bool(message.get('reasoning_content') or message.get('reasoning'))}

    def close(self):
        if self.proc is not None:
            if self.proc.poll() is None:
                self.proc.terminate()
                try:
                    self.proc.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    self.proc.kill()
                    self.proc.wait(timeout=15)
            self.meta['exit_code'] = self.proc.returncode
            self.proc = None

    def __exit__(self, exc_type, exc, tb):
        self.close()
