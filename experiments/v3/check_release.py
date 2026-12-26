"""Reconcile each release event, child Run and follow-up with the final SQLite exports."""
import argparse
import hashlib
import json
from collections import Counter
from pathlib import Path

from composition import cluster_comparison, quality
from dre import quantile

HERE = Path(__file__).resolve().parent


def read_lines(path):
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]


def check(out):
    rows = read_lines(out/"trials.jsonl")
    refs = {r["id"]:r for r in json.loads((HERE/"squad_v2_80.json").read_text(encoding="utf-8"))}
    measured = [r for r in rows if r["id"]]
    db = {r["id"]:r for r in read_lines(out/"runs.jsonl")}
    pubs = {r["run_id"]:json.loads(r["value"]) for r in read_lines(out/"intermediate_outputs.jsonl")}
    assert len(measured)==40 and len(set(r["id"] for r in measured))==40
    assert len(rows)==45 and len(pubs)==45
    all_ids=set()
    results = {m:Counter() for m in ("early","bundled","direct")}
    for row in rows:
        gold=refs.get(row["id"])
        for mode in row["order"]:
            r=row[mode]
            parent=db[r["parent_id"]]
            assert parent["caller_id"]=="deferred-"+mode
            output=json.loads(parent["output"])
            assert output==[r["provisional"],r["rank_id"],r["fast_id"],r["final"],r["deep_id"]]
            assert json.loads(parent["input"])[0]==mode
            if mode=="early":
                assert r["intermediate"]==[pubs[r["parent_id"]]]==[output[:3]]
            else:
                assert r["parent_id"] not in pubs
            ids=[r["parent_id"],r["deep_id"],r["follow_id"]]
            if mode!="direct":
                ids.extend([r["rank_id"],r["fast_id"]])
                assert json.loads(db[r["fast_id"]]["output"])["value"]==r["provisional"]
            assert not (set(ids)&all_ids)
            all_ids.update(ids)
            for k in ("deep_id","fast_id","rank_id"):
                if r[k]:
                    assert db[r[k]]["caller_id"]==r["parent_id"]
            follow=db[r["follow_id"]]
            assert follow["caller_id"]=="source-"+r["parent_id"]
            assert json.loads(follow["input"])["query"]==r["first_answer"]
            assert json.loads(db[r["deep_id"]]["output"])["value"]==r["final"]
            if gold:
                assert quality(r["final"],gold["answers"])[0]==r["final_em"]
                assert quality(r["first_answer"],gold["answers"])[0]==r["first_em"]
                rank=json.loads(follow["output"])["matches"]
                results[mode]["follow_gold_paragraph"]+=int(bool(rank) and rank[0]["text"]==gold["context"])
                results[mode]["answer_changed"]+=int(r["final"]!=r["first_answer"])
    assert set(db)==all_ids and all(r["finished_at"] and not r["exception"] for r in db.values())
    baseline=[dict(gold_context_index=r["gold_context_index"],routed=r["early"],direct=r["direct"]) for r in measured]
    return dict(persisted=len(db),warmup_blocks=5,questions=len(measured),published_intermediates=len(pubs),
                per_policy=results,early_minus_direct_first_ms=cluster_comparison(baseline,"first_ms"),
                hashes={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(out.iterdir())
                        if p.is_file() and p.name!="verification.json"})


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("outdir",type=Path)
    args=parser.parse_args()
    print(json.dumps(check(args.outdir), indent=2))
