"""Replay a historical inventory followed by held-out change prediction."""
import csv
import hashlib
import itertools
import json
import random
import statistics
import subprocess
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
REV = "e218df7d725339050ee5592b952287fc010c30e9"
PACKAGE = "escoria.routines.custom.V3"


def corpus():
    repo = HERE.parents[1]
    command = ["git", "-c", f"safe.directory={repo.as_posix()}", "-c", "core.quotepath=false",
               "log", "--no-merges", "--no-renames", "--format=!%ct %H", "--name-only", REV]
    data = subprocess.check_output(command, cwd=repo).decode("utf-8")
    events = []
    for record in data.split("!") [1:]:
        header, *paths = record.splitlines()
        timestamp, sha = header.split()
        paths = sorted({p for p in paths if p.lower().endswith((".java", ".md", ".py", ".xml", ".tex"))
                        and not p.startswith((".agents/", "experiments/", "documentation/tex/"))})
        if any("\t" in p for p in paths):
            raise ValueError("Tab in filename")
        if 1 <= len(paths) <= 12:
            events.append((int(timestamp), sha, paths))
    events.sort()
    cutoff = events[int(.7 * len(events))][0]
    return [e for e in events if e[0] < cutoff], [e for e in events if e[0] >= cutoff]


def compile_routines(rt):
    for name in ("Inventory", "Companions"):
        result = rt.call("compile_routine", dict(className=PACKAGE + name, title=name,
                         description="Historical change inventory experiment", inputType="java.lang.String[]",
                         outputType="java.lang.String[]", resumable=False, imports=[], sharedOperations=[],
                         body=(HERE / (name + ".java.body")).read_text(encoding="utf-8")))
        if not result["successful"]:
            raise RuntimeError(result)


def quantile(xs, p):
    s = sorted(xs)
    x = p * (len(s) - 1)
    lo = int(x)
    return s[lo] + (s[min(lo + 1, len(s)-1)] - s[lo]) * (x-lo)


def inference(ds):
    n = len(ds)
    rng = random.Random(173)
    samples = []
    for _ in range(5000):
        indices = [((start+j) % n) for start in rng.choices(range(n), k=(n+4)//5) for j in range(5)]
        samples.append(statistics.mean(ds[i] for i in indices[:n]))
    blocks = [sum(ds[i:i+5]) for i in range(0,n,5)]
    threshold = abs(sum(ds))-1e-10
    if len(blocks) <= 16:
        signs = itertools.product((-1,1), repeat=len(blocks))
        p = sum(abs(sum(a*b for a,b in zip(s,blocks))) >= threshold for s in signs)/2**len(blocks)
    else:
        hits = sum(abs(sum(rng.choice((-1,1))*v for v in blocks)) >= threshold for _ in range(19999))
        p = (hits+1)/20000
    return dict(mean=statistics.mean(ds), block_bootstrap_95=[quantile(samples,p) for p in (.025,.975)],
                paired_block_sign_p=p, blocks=len(blocks))


def execute(adapter, rt, root, out):
    train, later = corpus()
    (out/"history.json").write_text(json.dumps(dict(revision=REV,train=train,later=later), indent=1),encoding="utf-8")
    totals, edges = Counter(), Counter()
    for _, _, files in train:
        totals.update(files)
        edges.update(itertools.permutations(files, 2))
    inventory = adapter.run(PACKAGE+"Inventory", ["\t".join(e[2]) for e in train])
    assert list(map(float,inventory["output"])) == [len(totals),len(edges),statistics.median(totals.values())]
    artifacts = {p.name:dict(bytes=p.stat().st_size,sha256=hashlib.sha256(p.read_bytes()).hexdigest())
                 for p in (root/"information"/"v3-inventory").glob("*.tsv")}
    assert len(artifacts) == 2
    rt.restart()
    arms = ["marginal", "relational"]
    for _ in range(12):
        for arm in arms:
            adapter.run(PACKAGE+"Companions", [arm, min(totals)])
    rows, diffs = [], []
    rng = random.Random(7922)
    confusion = {a:Counter(dict(TP=0,TN=0,FP=0,FN=0)) for a in arms}
    for _, sha, paths in later:
        if len(paths) == 1:
            continue
        cue = paths[int(sha,16) % len(paths)]
        gold = set(paths)-{cue}
        recalled = {}
        for arm in rng.sample(arms,2):
            q = adapter.run(PACKAGE+"Companions", [arm,cue])
            expected = sorted(set(totals)-{cue}, key=lambda p: (-(edges[cue,p] if arm=="relational" else 0),-totals[p],p))[:5]
            assert q["output"] == expected
            pred = set(expected)
            universe = (set(totals)|gold)-{cue}
            confusion[arm].update(dict(TP=len(pred&gold),FP=len(pred-gold),FN=len(gold-pred),TN=len(universe-(pred|gold))))
            recalled[arm] = len(pred&gold)/len(gold)
            rows.append(dict(commit=sha,cue=cue,seen=cue in totals,arm=arm,gold=json.dumps(sorted(gold)),
                             prediction=json.dumps(expected),new_gold=len(gold-set(totals)),recall=recalled[arm],
                             hit=int(bool(pred&gold)),ms=q["ms"],run_id=q["run_id"]))
        diffs.append(recalled["relational"]-recalled["marginal"])
    with (out/"dre.csv").open("w",newline="",encoding="utf-8") as f:
        writer=csv.DictWriter(f, fieldnames=rows[0]); writer.writeheader(); writer.writerows(rows)
    results = {}
    for arm in arms:
        subset = [r for r in rows if r["arm"]==arm]
        results[arm] = dict(recall=statistics.mean(r["recall"] for r in subset),
                            hit=statistics.mean(r["hit"] for r in subset),confusion=confusion[arm],
                            latency_q25_med_q75_p95=[quantile([r["ms"] for r in subset],p) for p in (.25,.5,.75,.95)])
    return dict(training_events=len(train),eligible_later=len(later),evaluated=len(diffs),cutoff=later[0][0],
                unseen_cues=sum(not r["seen"] for r in subset), unseen_gold=sum(r["new_gold"] for r in subset),
                arms=results, paired=inference(diffs), artifacts=artifacts, inventory=inventory)
