"""Independently reproduce and compare the resident binary artifacts without rebuilding modules."""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import tempfile
import time

WORKTREE = Path(__file__).resolve().parents[2]
MODULES = ('local-protocol', 'core', 'mcp')


def command(args, cwd=None):
    p = subprocess.run(args, cwd=cwd, text=True, capture_output=True)
    return {'command': [str(arg) for arg in args], 'returncode': p.returncode,
            'stdout': p.stdout.strip(), 'stderr': p.stderr.strip()}


def sha256(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def tree_hashes(path, glob='*'):
    return {f.relative_to(path).as_posix(): sha256(f) for f in sorted(path.rglob(glob)) if f.is_file()}


def classpath(module):
    raw = (WORKTREE / module / 'target/cp.txt').read_text(encoding='utf-8-sig').strip()
    return [Path(p) for p in raw.split(os.pathsep) if p]


def jar_evidence(path):
    parent = path.parent
    repository = next(p for p in path.parents if p.name == 'repository')
    relative = path.relative_to(repository).parts
    return {'path': str(path), 'group_id': '.'.join(relative[:-3]),
            'artifact_id': relative[-3], 'version': relative[-2],
            'bytes': path.stat().st_size, 'sha256': sha256(path)}


def main():
    result = {'source_revision': command(['git', '-c', f'safe.directory={WORKTREE.as_posix()}', 'rev-parse', 'HEAD'], WORKTREE),
              'source_status': command(['git', '-c', f'safe.directory={WORKTREE.as_posix()}', 'status', '--short', '--', 'core/src', 'local-protocol/src', 'mcp/src', 'pom.xml', 'core/pom.xml', 'local-protocol/pom.xml', 'mcp/pom.xml'], WORKTREE),
              'javac': command(['javac', '-version']), 'java': command(['java', '-version']),
              'maven_compiler_plugin_version': '3.14.0 (pom.xml)',
              'hardware': {'platform': platform.platform(), 'logical_processors': os.cpu_count(),
                           'gpu': command(['nvidia-smi', '--query-gpu=name,driver_version,memory.total', '--format=csv,noheader']),
                           'cpu': command(['pwsh', '-NoProfile', '-Command', "(Get-ItemProperty 'HKLM:\\HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0').ProcessorNameString"])},
              'modules': {}, 'dependencies': {}}
    maven = shutil.which('mvn') or shutil.which('mvn.cmd')
    result['maven'] = command([maven, '-version']) if maven else 'mvn unavailable on PATH; existing cp.txt used as artifact inventory'
    with tempfile.TemporaryDirectory(prefix='escoria-v3-build-proof-') as name:
        temporary = Path(name)
        compiled_protocol = temporary / 'local-protocol'
        for module in MODULES:
            started = time.monotonic()
            source = WORKTREE / module / 'src/main/java'
            output = temporary / module
            output.mkdir()
            target = WORKTREE / module / 'target/classes'
            cp = classpath('mcp' if module == 'local-protocol' else module)
            jars = [p for p in cp if p.suffix.lower() == '.jar']
            for path in jars:
                if str(path) not in result['dependencies']:
                    result['dependencies'][str(path)] = jar_evidence(path)
            if module != 'local-protocol':
                jars.insert(0, compiled_protocol)
            args = ['--release', '25', '-encoding', 'UTF-8', '-g', '-Xpkginfo:always', '-classpath', os.pathsep.join(map(str, jars)),
                    '-d', str(output), *map(str, sorted(source.rglob('*.java')))]
            argfile = temporary / f'{module}.args'
            # javac argument files accept quoted paths and forward slashes on Windows.
            argfile.write_text('\n'.join('"' + arg.replace('\\', '/') + '"' for arg in args), encoding='utf-8')
            compiled = command(['javac', f'@{argfile}'], temporary)
            original = tree_hashes(target, '*.class')
            rebuilt = tree_hashes(output, '*.class')
            common = original.keys() & rebuilt.keys()
            different = sorted(f for f in common if original[f] != rebuilt[f])
            missing = sorted(original.keys() - rebuilt.keys())
            extra = sorted(rebuilt.keys() - original.keys())
            resources = WORKTREE / module / 'src/main/resources'
            source_resources = tree_hashes(resources)
            resource_matches = {f: (target / f).is_file() and sha256(target / f) == h for f, h in source_resources.items()}
            result['modules'][module] = {
                'javac': compiled, 'javac_arguments': args, 'duration_seconds': time.monotonic() - started,
                'source_hashes': tree_hashes(source, '*.java'), 'original_class_hashes': original,
                'reproduced_class_hashes': rebuilt, 'original_classes': len(original), 'reproduced_classes': len(rebuilt),
                'byte_identical_classes': len(common) - len(different), 'different': different,
                'different_javap': {f: {'original': command(['javap', '-v', str(target / f)]),
                    'reproduced': command(['javap', '-v', str(output / f)])} for f in different},
                'missing_from_reproduced': missing, 'extra_in_reproduced': extra,
                'resource_hashes': source_resources, 'resource_matches': resource_matches,
            }
            if compiled['returncode']:
                break
    output_file = Path(__file__).with_suffix('.json')
    output_file.write_text(json.dumps(result, indent=2), encoding='utf-8')
    print(json.dumps({module: {key: value for key, value in data.items() if key in ['original_classes','reproduced_classes','byte_identical_classes','different','missing_from_reproduced','extra_in_reproduced','resource_matches']} for module, data in result['modules'].items()}, indent=2))
    return 0 if all(module['javac']['returncode'] == 0 and not module['different'] and not module['missing_from_reproduced'] and not module['extra_in_reproduced'] for module in result['modules'].values()) and len(result['modules']) == len(MODULES) else 1


if __name__ == '__main__':
    raise SystemExit(main())
