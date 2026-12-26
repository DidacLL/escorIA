"""Measure live first-answer visibility and follow-up overlap with deferred model inference."""
import argparse
import itertools
import json
import random
import sqlite3
import time
from collections import Counter
from datetime import datetime
from pathlib import Path
from statistics import mean

from composition import quality, cluster_comparison
from dre import quantile
from resident import Resident

HERE=Path(__file__).resolve().parent
OP="escoria.routines.custom.V3DeferredQA"
RANK="escoria.operations.ranking.LexicalRank"


def save(path, obj):
    path.write_text(json.dumps(obj, indent=2,ensure_ascii=False),encoding="utf-8")


def instant(ts):
    return datetime.fromisoformat(ts)


def trial(rt, mode, item, contexts):
    start=time.perf_counter()
    def elapsed():
        return 1000*(time.perf_counter()-start)
    run_id=rt.call("run_operation",{"operationClass":OP,"input":[mode,item["question"],*contexts],
                                    "callerId":"deferred-"+mode,"await":False})["runId"]
    first=None
    follow=None
    while elapsed()<60000:
        dto=rt.call("get_run",{"id":run_id})
        if not dto:
            time.sleep(.012)
            continue
        observed=elapsed()
        if dto.get("exception"): raise RuntimeError(dto["exception"])
        if first is None and (dto["intermediateOutputs"] or dto["finishedAt"]):
            first=observed
            answer=(dto["intermediateOutputs"][0][0] if dto["intermediateOutputs"] else
                    dto["output"][3 if mode=="direct" else 0])
            follow,_=rt.run(RANK,dict(query=answer,candidates=contexts,topK=1),caller_id="source-"+run_id)
            follow_ms=elapsed()
        if dto["finishedAt"]:
            final_ms=observed
            break
        time.sleep(.012)
    else:
        raise TimeoutError(run_id)
    rt.verify(dto)
    rt.verify(follow)
    short,rank_id,fast_id,deeptext,deep_id=dto["output"]
    deep=rt.call("get_run",{"id":deep_id})
    rt.verify(deep)
    assert deep["output"]["value"]==deeptext
    if mode!="direct":
        for child_id in (rank_id,fast_id):
            rt.verify(rt.call("get_run",{"id":child_id}))
    assert bool(dto["intermediateOutputs"])==(mode=="early")
    if mode=="early": assert dto["intermediateOutputs"]==[[short,rank_id,fast_id]]
    inside=(instant(deep["startedAt"])<=instant(follow["startedAt"]) and
            instant(follow["finishedAt"])<instant(deep["finishedAt"]))
    return dict(mode=mode,parent_id=run_id,rank_id=rank_id,fast_id=fast_id,deep_id=deep_id,follow_id=follow["id"],
                first_answer=answer,first_ms=first,follow_ms=follow_ms,final_ms=final_ms,
                parent_core_ms=1000*(instant(dto["finishedAt"])-instant(dto["startedAt"])).total_seconds(),
                follow_inside_deep=int(inside), provisional=short,final=deeptext,intermediate=dto["intermediateOutputs"],
                first_em=quality(answer,item["answers"])[0],final_em=quality(deeptext,item["answers"])[0])


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("outdir",type=Path)
    args=parser.parse_args()
    out=args.outdir
    out.mkdir(exist_ok=False)
    obs=HERE/"observations"
    manifest=json.loads((obs/"composition_manifest.json").read_text(encoding="utf-8"))
    data={i["id"]:i for i in json.loads((HERE/"squad_v2_80.json").read_text(encoding="utf-8"))}
    contexts=manifest["contexts"]
    rng=random.Random(310789)
    modes=["early","bundled","direct"]
    rows=[]
    with Resident() as rt:
        cfg=dict(className=OP,inputType="java.lang.String[]",outputType="java.lang.String[]",
                 body=(HERE/"DeferredQA.java.body").read_text(encoding="utf-8"),imports=[],sharedOperations=[],
                 resumable=False,title="Deferred answer release",description="Observe bounded and full-document inference")
        res=rt.call("compile_routine",cfg)
        if not res["successful"]: raise ValueError(res)
        rt.restart()
        save(out/"environment.json",rt.provenance)
        with (out/"trials.jsonl").open("w",encoding="utf-8") as stream:
            for index, key in enumerate([None]*5+manifest["case_ids"]):
                item=data[key] if key else dict(question="Which people settled in Normandy?",answers=["Normans"])
                order=rng.sample(modes,3)
                rec=dict(id=key,order=order,gold_context_index=contexts.index(item["context"]) if key else None)
                for mode in order:
                    rec[mode]=trial(rt,mode,item,contexts)
                assert rec["early"]["provisional"]==rec["bundled"]["provisional"]
                assert len({rec[m]["final"] for m in modes})==1
                print(json.dumps(rec,ensure_ascii=False),file=stream,flush=True)
                if key: rows.append(rec)
                if index%5==4: print("completed question blocks",index+1,flush=True)
    with sqlite3.connect((rt.root/"escoria.db").as_uri()+"?mode=ro",uri=True) as db:
        db.row_factory=sqlite3.Row
        for table in ("runs","intermediate_outputs"):
            with (out/(table+".jsonl")).open("w",encoding="utf-8") as f:
                for r in db.execute("SELECT * FROM "+table):
                    print(json.dumps(dict(r),ensure_ascii=False),file=f)
    summary={}
    for mode in modes:
        summary[mode]={field:[quantile([r[mode][field] for r in rows],p) for p in (.25,.5,.75,.95)]
                       for field in ("first_ms","follow_ms","final_ms","parent_core_ms")}
        summary[mode]["follow_inside_deep"]=sum(r[mode]["follow_inside_deep"] for r in rows)
    # Orient contrasts in the same way as the common paragraph-cluster estimator.
    paired=[dict(gold_context_index=r["gold_context_index"],routed=r["early"],direct=r["bundled"]) for r in rows]
    for metric in ("first_ms","follow_inside_deep"):
        summary["early_minus_bundled_"+metric]=cluster_comparison(paired,metric)
    summary["exact_match_first_to_final"]=Counter(str((r["early"]["first_em"],r["early"]["final_em"])) for r in rows)
    save(out/"summary.json",summary)


if __name__=="__main__":
    main()
