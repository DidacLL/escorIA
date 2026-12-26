"""Run live reconstruction, then reconcile the outputs with the isolated SQLite ledger."""
import hashlib
import json
import random
import sqlite3
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent/"v3"))
from resident import Resident

CLASS = "escoria.routines.custom.Recover"
IMPORTS = ["families.PairAssignment","families.TextScoreMatrix","operations.encoding.OnnxTextEncode",
           "operations.matching.WeightedMatch","operations.matching.GreedyWeightedMatch",
           "operations.ranking.OnnxVectorPrepare","operations.similarity.LexicalScoreMatrix",
           "operations.similarity.VectorScoreMatrix"]


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def save(path, data):
    path.write_text(json.dumps(data,ensure_ascii=False,indent=1),encoding="utf-8")


def split(items):
    rng = random.Random(85473)
    orders = random.Random(91764)
    cases, tails = [], []
    for label in sorted({i["label"] for i in items}):
        indices=[i for i,r in enumerate(items) if r["label"]==label]
        rng.shuffle(indices)
        for start in range(0,len(indices),8):
            left=indices[start:start+8]
            if len(left)<8:
                tails.extend(items[i]["id"] for i in left)
                break
            right=left.copy()
            rng.shuffle(right)
            cases.append(dict(label=label,left=left,right=right,gold=[right.index(i) for i in left],
                              order=orders.sample(range(8),8)))
    return cases,tails


def run(out):
    data=read(HERE/"encoded/data.json")
    cases,tails=split(data["items"])
    payload=[]
    for case in cases[:5]+cases:
        for field in ("short","long","body"):
            source=case["right" if field=="body" else "left"]
            payload.extend(data["items"][i][field] for i in source)
        payload.append("".join(map(str,case["order"])))
    rt=Resident(qa=False)
    print(rt.root,flush=True)
    evidence=read(HERE/"encoded/provenance.json")
    for asset in evidence["assets"].values():
        assert hashlib.sha256(Path(asset["path"]).read_bytes()).hexdigest()==asset["sha256"]
    cfg=rt.root/"configuration"/"escoria.properties"
    cfg.parent.mkdir()
    cfg.write_text("".join(f"{k}={v}\n" for k,v in evidence["settings"].items()),encoding="utf-8")
    with rt:
        result=rt.call("compile_routine",dict(className=CLASS,title="Fragment recovery",
                 description="Allocate a bounded query budget to reconstruction",inputType="java.lang.String[]",
                 outputType="java.lang.String[]",resumable=False,imports=["escoria."+i for i in IMPORTS],
                 sharedOperations=[],body=(HERE/"Recover.java.body").read_text(encoding="utf-8")))
        if not result["successful"]:
            raise RuntimeError(result)
        rt.restart()
        parent,wall=rt.run(CLASS,payload,caller_id="v4-natural",timeout_ms=300000)
        rt.verify(parent,timeout=180)
        if parent["exception"]: raise RuntimeError(parent["exception"])
        save(out/"environment.json",dict(environment=rt.provenance,wall_ms=wall,excluded_tails=tails,
                                        parent=parent["id"],compilation=result))
        save(out/"parent.json",parent)
    return rt.root


def reconcile(out,root):
    data=read(HERE/"encoded/data.json")
    cases,_=split(data["items"])
    parent=read(out/"parent.json")
    with sqlite3.connect((root/"escoria.db").as_uri()+"?mode=ro",uri=True) as db:
        db.row_factory=sqlite3.Row
        rows={r["id"]:dict(r) for r in db.execute("SELECT * FROM runs")}
        pubs=[json.loads(r[0]) for r in db.execute("SELECT value FROM intermediate_outputs ORDER BY position")]
    assert pubs==parent["intermediateOutputs"] and len(pubs)==2*(5+len(cases))
    assert json.loads(rows.pop(parent["id"])["output"])==parent["output"]
    seen=set()

    def child(key):
        assert key not in seen
        seen.add(key)
        row=rows[key]
        assert row["caller_id"]==parent["id"] and row["finished_at"] and not row["exception"]
        return json.loads(row["input"]),json.loads(row["output"])

    parsed=[]
    for line in parent["output"]:
        arm,*parts=line.split("|")
        if arm=="block":
            block=dict((cases[:5]+cases)[len(parsed)],rows=[])
            parsed.append(block)
            child(parts[0])
            child(parts[1])
            continue
        if arm=="brief":
            child(parts[0])
            _,score=child(parts[1])
            for i,row in zip(block["left"],score["scores"]):
                assert max(abs(x-data["short"][i][j]) for x,j in zip(row,block["right"]))<1e-6
            continue
        if arm=="acquire":
            idx,qid,sid,ns=parts
            query,_=child(qid)
            _,scores=child(sid)
            idx=int(idx)
            i=block["left"][idx]
            assert query["texts"]==[data["items"][i]["long"]]
            expected=[data["long"][i][j] for j in block["right"]]
            assert max(abs(a-b) for a,b in zip(expected,scores["scores"][0]))<1e-6
            acquisition=dict(index=idx,query=qid,score=sid,ms=int(ns)/1e6)
            continue
        key,ns,pred,weights=parts
        pred=json.loads(pred)
        weights=json.loads(weights)
        if key:
            graph,answer=child(key)
            assert all(e["weight"]==weights[int(e["left"])][int(e["right"])] for e in graph["weights"])
            assert sorted(pred)==list(range(8)) and len(answer["matches"])==8
            assert all(pred[int(e["left"])]==int(e["right"]) for e in answer["matches"])
        else:
            assert pred==[max(range(8),key=r.__getitem__) for r in weights]
        obs=dict(arm=arm,pred=pred,run_id=key or parent["id"],ms=int(ns)/1e6,weights=weights)
        if arm.startswith(("target","random")) and not arm.endswith("0"):
            obs["acquire"]=acquisition
        block["rows"].append(obs)
    assert seen==set(rows)
    for k,b in enumerate(parsed):
        by={r["arm"]:r for r in b["rows"]}
        assert len(by)==30
        for offset,policy in enumerate(("target","random")):
            assert json.loads(pubs[2*k+offset][2])==by[policy+"4"]["pred"]
            assert by[policy+"8"]["weights"]==by["long_exact"]["weights"]
            used=set()
            for step in range(8):
                r=by[policy+str(step)]
                def margin(i):
                    row=r["weights"][i]
                    j=r["pred"][i]
                    return row[j]-max(x for col,x in enumerate(row) if col!=j),i
                expected=min(set(range(8))-used,key=margin) if policy=="target" else b["order"][step]
                assert by[policy+str(step+1)]["acquire"]["index"]==expected
                used.add(expected)
    save(out/"blocks.json",parsed[5:])
    save(out/"warmups.json",parsed[:5])
    with (out/"children.jsonl").open("w",encoding="utf-8") as f:
        for row in rows.values():
            for field in ("input","output"):
                row[field+"_sha256"]=hashlib.sha256(row.pop(field).encode()).hexdigest()
            print(json.dumps(row),file=f)
    print("Verified",len(rows),"children,",len(cases),"measured blocks")


if __name__=="__main__":
    out=HERE/sys.argv[1]
    out.mkdir()
    reconcile(out,run(out))
