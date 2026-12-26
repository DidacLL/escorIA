"""Offline checks and descriptive diagnostics from the saved evidence; no server needed."""
import argparse
import csv
import hashlib
import json
import random
from collections import Counter
from functools import lru_cache
from pathlib import Path
from statistics import mean

from composition import quality, units
from dre import quantile

HERE = Path(__file__).resolve().parent


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def lines(path):
    return [json.loads(x) for x in path.read_text(encoding="utf-8").splitlines()]


def check(out):
    manifest = read(out/"verification.json")
    for name,digest in manifest["files_sha256"].items():
        assert hashlib.sha256((out/name).read_bytes()).hexdigest()==digest,name
    entries = lines(out/"sqlite_runs.jsonl")
    db = {r["id"]:r for r in entries}
    ledger = lines(out/"calls.jsonl")
    assert len(entries)==len(db) and len({l["run"]["id"] for l in ledger})==len(ledger)
    for entry in ledger:
        wire=entry["run"]
        stored=db[wire["id"]]
        for k,col in [("input","input"),("output","output")]:
            assert json.loads(stored[col])==wire[k]
        assert stored["caller_id"]==wire["callerId"] and stored["operation_class"]==wire["operationClass"]
        assert stored["finished_at"] and not stored["exception"]
    for case in read(out/"cases.json")["cases"]:
        matrix=case["matrix"]
        @lru_cache(None)
        def optimum(i, remaining):
            if not remaining: return 0
            return max(matrix[i][j]+optimum(i+1,remaining-{j}) for j in remaining)
        expected=optimum(0,frozenset(range(len(matrix))))
        assert expected==case["oracle"]["weight"]
        for result in case["arms"].values():
            assert json.loads(db[result["run_id"]]["output"])==result["output"]
    qrows=lines(out/"composition_rows.jsonl")
    source={r["id"]:r for r in read(HERE/"squad_v2_80.json")}
    cm=Counter()
    error=Counter()
    for row in qrows:
        item=source[row["id"]]
        assert item["question"]==row["question"] and item["answers"]==row["answers"] and not item["is_impossible"]
        for arm in ("direct","routed"):
            obs=row[arm]
            stored=db[obs["run_id"]]
            txt=json.loads(stored["input"])["sourceText"]
            assert units(txt)==obs["input_utf16"] and json.loads(stored["output"])==obs["output"]
            assert quality(obs["prediction"],item["answers"])==(obs["em"],obs["token_f1"])
        cm[str((row["direct"]["em"],row["routed"]["em"]))]+=1
        error[str((row["routing_hit"],row["routed"]["em"]))]+=1
    with (out/"dre.csv").open(newline="",encoding="utf-8") as f:
        rows=list(csv.DictReader(f))
    history=read(out/"history.json")
    cutoff=min(t for t,_,_ in history["later"])
    assert max(t for t,_,_ in history["train"])<cutoff
    sets={tuple(paths) for _,_,paths in history["train"]}
    repeated={sha for _,sha,paths in history["later"] if tuple(paths) in sets}
    for r in rows:
        assert json.loads(db[r["run_id"]]["output"])==json.loads(r["prediction"])
    def delta(pairs):
        return mean(float(r["recall"]) * (2 if r["arm"]=="relational" else -2) for r in pairs)
    ag=read(HERE.parent/"datasets"/"ag_news_320.json")
    ids=[]
    for seed in range(101,106):
        rng=random.Random(seed)
        for label in ["Business","SciTech","Sports","World"]:
            items=[i["id"] for i in ag if i["label"]==label]
            rng.shuffle(items)
            ids.extend(items[70:80])
    return dict(assignment_DP_checked=len(read(out/"cases.json")["cases"]),
                qa_em_direct_routed=cm,qa_routing_hit_vs_routed_em=error,
                qa_wall_time={arm:[quantile([r[arm]["ms"] for r in qrows],p) for p in (.25,.5,.75,.95)]
                              for arm in ("direct","routed")},
                dre_recurrent_sets=sum(r["commit"] in repeated for r in rows)//2,
                dre_delta_nonrecurrent_sets=delta([r for r in rows if r["commit"] not in repeated]),
                dre_delta_seen_cue=delta([r for r in rows if r["seen"]=="True"]),
                dre_delta_unseen_cue=delta([r for r in rows if r["seen"]=="False"]),
                v2_ag_distinct_test_articles=len(set(ids)),v2_ag_test_instances=len(ids))


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("outdir",type=Path)
    args=parser.parse_args()
    print(json.dumps(check(args.outdir),indent=2))
