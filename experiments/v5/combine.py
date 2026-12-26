"""Reconcile both views of each case and reproduce the paired analyses offline."""
import json
import math
import random
import statistics
from fractions import Fraction
from cases import HERE, CELLS, prompt
from core_study import pack
from analyze import analyze, _paired_correctness, _diagnostic, _latency, _usage
from direct import parse


def lines(name):
    return [json.loads(s) for s in (HERE/name).read_text(encoding="utf-8").splitlines()]


def save(name,value):
    (HERE/name).write_text(json.dumps(value,indent=2,allow_nan=False),encoding="utf-8")


def graph_check(r,order):
    known=set()
    seen={0}
    out=[]
    for i in [None]+order:
        if i is not None:
            known.add(i)
        while True:
            expanded=seen.union(*(r["edges"][v] for v in known & seen))
            if expanded==seen:
                break
            seen=expanded
        out.append((int(1 in seen),int(1 in seen or seen<=known)))
    return out, len(seen)


def vote(r,indices):
    odds=Fraction(1)
    for i in indices:
        q,bit=r["reports"][i]
        odds*=Fraction(q,10-q)**(2*bit-1)
    return r["tie"] if odds==1 else int(odds>1)


def merge_core():
    source={r["id"]:r for r in lines("cases.jsonl")}
    initial={r["id"]:r["run"]["output"] for r in lines("preflight.jsonl")}
    rows=[]
    for rec in lines("core.jsonl"):
        if rec["warmup"]:
            continue
        r=source[rec["id"]]
        run=rec["run"]
        assert run["input"]==pack(r) and not run["exception"]
        out=run["output"]
        assert initial[r["id"]][1:]==out[1:] and initial[r["id"]][0].split(",")[:5]==out[0].split(",")[:5]
        full,baseline,shallow,stress,corrected,ns=map(int,out[0].split(","))
        row=dict(id=r["id"],family=r["family"],n=r["n"],gold=r["gold"],full=full,
                 baseline=baseline,ms=ns/1e6,wall_ms=rec["wall_ms"],uuid=run["id"],llm=None)
        for method,offset in (("targeted",1),("random",4)):
            pred,resolved,order=map(json.loads,out[offset:offset+3])
            assert sorted(order)==list(range(r["n"]))
            if method=="random":
                assert order==r["order"]
            row[method]=pred
            if r["family"]=="graph":
                ref,size=graph_check(r,order)
                assert list(zip(pred,resolved))==ref
                assert full==r["gold"]
                row["resolved_"+method]=resolved
                row.update(shallow=shallow,reachable=size,distance=r["distance"],
                           incoming=int(any(1 in pair for pair in r["edges"])))
            else:
                if method=="targeted":
                    assert order==sorted(order,key=lambda i:-r["reports"][i][0])
                assert pred==[vote(r,order[:k]) for k in range(r["n"]+1)]
                row.update(stress=stress,corrected=corrected)
        rows.append(row)
    assert len(rows)==len(source)==len(set(r["uuid"] for r in rows))==1600
    return rows


def certificate_stats(rows):
    results={}
    for n in (8,20):
        graph=[r for r in rows if r["family"]=="graph" and r["n"]==n]
        negative=[r for r in graph if not r["gold"]]
        positive=[r for r in graph if r["gold"]]
        assert all(r["resolved_targeted"].index(1)==r["reachable"] for r in negative)
        assert all(r["resolved_targeted"].index(1)>=r["distance"] for r in positive)
        results[n]=dict(no_incoming_negatives=sum(1-r["incoming"] for r in negative),
            simple_incoming_rule=_diagnostic(graph,"incoming"),
            mean_positive_minimum=statistics.mean(r["distance"] for r in positive),
            mean_negative_required_lists=statistics.mean(r["reachable"] for r in negative),
            positive_observed={m:statistics.mean(r["resolved_"+m].index(1) for r in positive)
                               for m in ("targeted","random")},
            negative_observed={m:statistics.mean(r["resolved_"+m].index(1) for r in negative)
                               for m in ("targeted","random")},
            expected_random_negative=statistics.mean(r["reachable"]*(n+1)/(r["reachable"]+1) for r in negative),
            trials_to_accept=sum(r["attempts"] for r in lines("cases.jsonl") if r["family"]=="graph" and r["n"]==n))
    return results


def attach(rows,name):
    source={r["id"]:r for r in lines("cases.jsonl")}
    answers=[r for r in lines(name) if not r["warmup"]]
    assert len(answers)==len({r["id"] for r in answers})==160
    lookup={r["id"]:r for r in answers}
    for r in rows:
        obs=lookup.get(r["id"])
        r["llm"]=obs
        if obs:
            assert obs["prompt"]==prompt(source[r["id"]])
            assert not obs["reasoning_returned"] and obs["usage"]["prompt_tokens"]<4080
            assert parse(obs["text"])==obs["pred"]


def supplement(rows):
    rng=random.Random(652739)
    result={}
    for f,n in CELLS:
        subset=[r for r in rows if r["family"]==f and r["n"]==n and r["llm"]]
        assert len(subset)==40
        result[f"{f}_{n}"]=dict(model=_diagnostic(subset,"llm"),engineered=_diagnostic(subset,"full"),
             paired=_paired_correctness(subset,"full","llm",rng),tokens=_usage(subset),
             model_ms=_latency([r["llm"]["ms"] for r in subset]),
             core_wall_ms=_latency([r["wall_ms"] for r in subset]))
    adjusted=0.
    for i,rec in enumerate(sorted(result.values(),key=lambda x:x["paired"]["mcnemar_exact_two_sided_p"])):
        adjusted=max(adjusted,min(1.,(4-i)*rec["paired"]["mcnemar_exact_two_sided_p"]))
        rec["paired"]["holm_four"]=adjusted
    return result


if __name__=="__main__":
    rows=merge_core()
    save("certificates.json",certificate_stats(rows))
    attach(rows,"direct.jsonl")
    save("primary.json",analyze(rows))
    attach(rows,"forced.jsonl")
    save("forced_summary.json",supplement(rows))
