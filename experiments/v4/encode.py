"""Encode held-out AG News prefix/body views and score through resident escorIA Runs."""
from __future__ import annotations

from datetime import datetime
import hashlib
import json
import math
from pathlib import Path
import sqlite3
import sys
import uuid

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'v3'))
from resident import Resident

OUT = HERE / 'encoded'
DATASET = HERE.parent / 'datasets' / 'ag_news_320.json'
ENCODER = 'escoria.operations.encoding.OnnxTextEncode'
MATRIX = 'escoria.operations.similarity.VectorScoreMatrix'
ROUTINE = 'escoria.routines.v4.Encode'


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def save(name, value):
    (OUT / name).write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding='utf-8')


def elapsed(row):
    first = datetime.fromisoformat(row['started_at'])
    last = datetime.fromisoformat(row['finished_at'])
    return (last - first).total_seconds() * 1000


def main():
    OUT.mkdir(exist_ok=True)
    source = json.loads(DATASET.read_text(encoding='utf-8-sig'))
    assert len(source) == 320
    rows, excluded = [], []
    for item in source:
        words = item['text'].split()
        if len(words) < 23:
            excluded.append({'id': item['id'], 'words': len(words)})
            continue
        rows.append({'id': item['id'], 'label': item['label'], 'short': ' '.join(words[:4]),
                     'long': ' '.join(words[:10]), 'body': ' '.join(words[13:])})
    n = len(rows)
    assert len({r['id'] for r in rows}) == n and n > 0
    payload = [r[arm] for arm in ('short', 'long', 'body') for r in rows]
    rt = Resident(qa=False)
    modeldir = Path(r'V:\AI\escoria-exp-models\e5')
    expected = {'model_quantized.onnx': 'F80102D3F2A1229F387D3C81909990D8945513E347B0EAB049F7DE3C6F98C193',
                'tokenizer.json': '0B44A9D7B51C3C62626640CDA0E2C2F70FDACDC25BBBD68038369D14EBDF4C39'}
    evidence = {'dataset_sha256': sha(DATASET), 'input_count': len(source), 'eligible_count': n,
                'excluded': excluded, 'source_order': [r['id'] for r in rows],
                'routine_body_sha256': sha(HERE / 'Encode.java.body'),
                'model_id': 'Xenova/multilingual-e5-small', 'assets': {}}
    for filename, digest in expected.items():
        path = modeldir / filename
        observed = sha(path)
        assert observed == digest.lower(), (filename, observed)
        evidence['assets'][filename] = {'sha256': observed, 'bytes': path.stat().st_size, 'path': str(path)}
    native = Path(r'C:\Users\SCVRI\.djl.ai\tokenizers\0.21.0-0.34.0-cpu-win-x86_64\61\tokenizers.dll')
    assert native.is_file()
    for path in native.parent.glob('*.dll'):
        evidence['assets'][path.name] = {'sha256': sha(path), 'path': str(path), 'bytes': path.stat().st_size}
    settings = {'embedding.onnx.model': (modeldir / 'model_quantized.onnx').as_posix(),
                'embedding.onnx.tokenizer': (modeldir / 'tokenizer.json').as_posix(),
                'embedding.onnx.queryPrefix': 'query: ', 'embedding.onnx.passagePrefix': 'passage: ',
                'embedding.onnx.maxTokens': '512', 'embedding.onnx.output': 'last_hidden_state', 'embedding.onnx.pooling': 'mean',
                'onnx.provider': 'CPU', 'onnx.threads': '4', 'djl.tokenizer.library': native.as_posix()}
    cfg = rt.root / 'configuration' / 'escoria.properties'
    cfg.parent.mkdir()
    cfg.write_text(''.join(f'{key}={value}\n' for key, value in settings.items()), encoding='utf-8')
    evidence['settings'] = settings
    evidence['environment'] = rt.provenance
    evidence['warmup'] = {'count': 1, 'role': 'QUERY', 'text': 'warm model test'}
    save('provenance.json', evidence)
    print(f'Private root {rt.root}; {n} eligible, {len(excluded)} excluded', flush=True)
    with rt:
        compile_result = rt.call('compile_routine', {'className': ROUTINE, 'title': 'V4 score substrate',
            'description': 'Encode two query views and shared held-out passages', 'inputType': 'java.lang.String[]',
            'outputType': 'double[][]', 'resumable': False, 'imports': [], 'sharedOperations': [],
            'body': (HERE / 'Encode.java.body').read_text(encoding='utf-8-sig')})
        save('compile_result.json', compile_result)
        if not compile_result['successful']:
            raise RuntimeError(compile_result)
        rt.restart()
        evidence['class_hashes'] = {str(f.relative_to(rt.root)): sha(f) for f in (rt.root / 'classes').rglob('*.class')}
        evidence['resources_before'] = rt.call('get_system_resources')
        print('Running warmup + batches and two matrix Runs', flush=True)
        parent, wall = rt.run(ROUTINE, payload, 'v4-encode', timeout_ms=900000)
        parent_sql = rt.verify(parent)
        save('parent_run.json', {'run': parent, 'sqlite': parent_sql, 'wall_ms': wall})
        if parent['exception']:
            raise RuntimeError(parent['exception'])
        evidence['parent_wall_ms'] = wall
        evidence['resources_after'] = rt.call('get_system_resources')
    print('Core stopped; checking SQLite and matrices', flush=True)
    with sqlite3.connect((rt.root / 'escoria.db').as_uri() + '?mode=ro', uri=True) as db:
        db.row_factory = sqlite3.Row
        dbrows = [dict(r) for r in db.execute('SELECT * FROM runs ORDER BY started_at,id')]
    with (OUT / 'sqlite_runs.jsonl').open('w', encoding='utf-8') as file:
        for row in dbrows:
            print(json.dumps(row, ensure_ascii=False), file=file)
    child = [row for row in dbrows if row['caller_id'] == parent['id']]
    assert len(child) == 1 + 3 * math.ceil(n / 32) + 2 and len(dbrows) == len(child) + 1
    assert all(row['finished_at'] and not row['exception'] for row in dbrows)
    enc = [r for r in child if r['operation_class'] == ENCODER]
    batches = []
    index = 0
    model_ids = set()
    for i, row in enumerate(enc):
        inp, out = json.loads(row['input']), json.loads(row['output'])
        model_ids.add(out['modelId'])
        if i == 0:
            assert inp == {'texts': ['warm model test'], 'role': 'QUERY'}
            arm = 'warmup'
        else:
            arm = ('short','long','body')[index // n]
            assert inp['role'] == ('PASSAGE' if arm == 'body' else 'QUERY')
            assert inp['texts'] == payload[index:index+len(inp['texts'])]
            index += len(inp['texts'])
        assert len(out['vectors']) == len(inp['texts']) and out['dimensions'] == 384
        assert all(len(vector) == 384 and math.isclose(sum(v*v for v in vector), 1.0, abs_tol=1e-4) for vector in out['vectors'])
        batches.append({'run_id': row['id'], 'arm': arm, 'role': inp['role'], 'count': len(inp['texts']),
            'core_ms': elapsed(row), 'started_at': row['started_at'], 'finished_at': row['finished_at']})
    assert index == 3*n and len(model_ids) == 1
    matrix = [r for r in child if r['operation_class'] == MATRIX]
    assert len(matrix) == 2
    output = parent['output']
    assert len(output) == 2*n and all(len(r) == n and all(math.isfinite(v) and -1 <= v <= 1 for v in r) for r in output)
    assert json.loads(matrix[0]['output'])['scores'] == output[:n]
    assert json.loads(matrix[1]['output'])['scores'] == output[n:]
    evidence.update({'parent_run_id': parent['id'], 'encoder_model_identity': model_ids.pop(), 'encoded_sequences': {'warmup':1,'short':n,'long':n,'body':n},
        'batches': batches, 'matrix_runs': [{'run_id': r['id'], 'core_ms': elapsed(r), 'shape':[n,n]} for r in matrix],
        'sqlite_db_sha256_after_stop': sha(rt.root / 'escoria.db'), 'sqlite_runs_count': len(dbrows)})
    save('provenance.json', evidence)
    save('data.json', {'items': rows, 'short':output[:n], 'long':output[n:]})
    print(f'Completed {len(dbrows)} persisted Runs, {n} x {n} matrices each', flush=True)


if __name__ == '__main__':
    main()
