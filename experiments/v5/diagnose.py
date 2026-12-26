"""Separate decision errors from response availability and representation sensitivity."""
import itertools
import math
import random
from collections import Counter
from fractions import Fraction
from analyze import _diagnostic, _usage, _paired_correctness, _latency
from cases import HERE, CELLS, prompt
from counts import counted
from combine import lines, save, merge_core


def compare():
    cases={r["id"]:r for r in lines("cases.jsonl")}
    runs={r["id"]:r for r in merge_core()}
    channels={}
    for name in ("direct","forced","counts","extended"):
        records=[r for r in lines(name+".jsonl") if not r.get("warmup")]
        channels[name]={r["id"]:r for r in records}
        assert len(records)==len(channels[name])
    assert channels["forced"].keys()==channels["direct"].keys()
    assert len(channels["extended"])==8
    meta={}
    import json
    for name in ("llama","forced_server","counts_server","extended_server"):
        meta[name]=json.loads((HERE/(name+".json")).read_text())
    for setup in meta.values():
        for key in ("model","dependencies","version","server"):
            assert setup[key]==meta["llama"][key]
    assert meta["forced_server"]["request_defaults"]==meta["counts_server"]["request_defaults"]
    result={}
    rng=random.Random(8741)
    for family,n in CELLS:
        ids=[f"{family}-{n}-{i}" for i in range(40)]
        group=[]
        for key in ids:
            obs=cases[key]
            row={"id":key,"gold":obs["gold"],"full":runs[key]["full"]}
            for name in channels:
                if key not in channels[name]:
                    continue
                request=channels[name][key]
                assert request["prompt"]==(counted(obs) if name=="counts" else prompt(obs))
                assert not request["reasoning_returned"]
                row[name]=request["pred"]
            group.append(row)
        summary={}
        for name in channels:
            subset=[r for r in group if name in r]
            if not subset:
                continue
            records=[channels[name][r["id"]] for r in subset]
            valid=[r for r in subset if r[name]!=None]
            summary[name]=dict(outcome=_diagnostic(subset,name),
                         valid_only_accuracy=sum(r[name]==r["gold"] for r in valid)/len(valid) if valid else None,
                         agrees_with_algorithm=sum(r[name]==r["full"] for r in subset),
                         latency=_latency([r["ms"] for r in records]),tokens=_usage([dict(llm=r) for r in records]),
                         cached_tokens=sum(r["timings"].get("cache_n",0) for r in records))
        if family=="sensor":
            assert len([r for r in group if "counts" in r])==40
            summary["counts_minus_forced"]=_paired_correctness(group,"counts","forced",rng)
            summary["algorithm_agreement_counts_vs_forced"]=_paired_correctness(
                [dict(r,gold=r["full"]) for r in group],"counts","forced",rng)
            # Check every possible tally, including tallies absent from the sample.
            h=n//3
            for a,b in itertools.product(range(-h,h+1,2),range(-2*h,2*h+1,2)):
                assert (Fraction(4)**a*Fraction(3,2)**b>1)==(3419*a+1000*b>0)
        else:
            summary["incoming_only"]=_diagnostic([dict(r,shortcut=runs[r["id"]]["incoming"]) for r in group],"shortcut")
        result[family+"_"+str(n)]=summary
    contrasts=[s["counts_minus_forced"] for s in result.values() if "counts_minus_forced" in s]
    adj=0
    for i,rec in enumerate(sorted(contrasts,key=lambda r:r["mcnemar_exact_two_sided_p"])):
        adj=max(adj,min(1,(2-i)*rec["mcnemar_exact_two_sided_p"]))
        rec["holm_two"]=adj
    save("diagnostics.json",result)


if __name__=="__main__":
    compare()
