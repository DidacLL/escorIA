"""Execute frozen inputs on the isolated Core without transmitting the hidden labels."""
import json
import random
import sqlite3
import sys
from cases import HERE,generate,CELLS

sys.path.insert(0,str(HERE.parent/"v3"))
from resident import Resident

CLASS="escoria.routines.custom.TransferDecision"


def pack(r):
    pairs=r["edges"] if r["family"]=="graph" else r["reports"]
    return [int(r["family"]=="graph"),r["tie"],*(x for pair in pairs for x in pair),*r["order"]]


def main():
    rows=[json.loads(line) for line in (HERE/"cases.jsonl").read_text().splitlines()]
    random.Random(56309).shuffle(rows)
    warm=[generate(f,n,700+i) for i in range(20) for f,n in CELLS]
    with Resident(qa=False) as rt, (HERE/"core.jsonl").open("x",encoding="utf-8") as file:
        compiled=rt.call("compile_routine",dict(className=CLASS,title="Inference transfer",
                         description="Directed closure and weighted binary evidence",
                         inputType="int[]",outputType="java.lang.String[]",
                         body=(HERE/"Decision.java.body").read_text(encoding="utf-8"),
                         imports=[],sharedOperations=[],resumable=False))
        if not compiled["successful"]:
            raise RuntimeError(compiled)
        rt.restart()
        rt.provenance["resources_before"]=rt.call("get_system_resources")
        (HERE/"environment.json").write_text(json.dumps(rt.provenance,indent=2),encoding="utf-8")
        for i,r in enumerate(warm+rows):
            payload=pack(r)
            run,ms=rt.run(CLASS,payload,caller_id="v5-transfer")
            if run["exception"]: raise RuntimeError(run["exception"])
            assert payload==run["input"]
            print(json.dumps(dict(id=r["id"],warmup=i<len(warm),run=run,wall_ms=ms)),file=file,flush=True)
            if (i+1)%40==0: rt.verify(run,timeout=180)
            if (i+1)%400==0: print(i+1,flush=True)
        rt.provenance["resources_after"]=rt.call("get_system_resources")
    with sqlite3.connect((rt.root/"escoria.db").as_uri()+"?mode=ro",uri=True) as db:
        db.row_factory=sqlite3.Row
        stored={r["id"]:dict(r) for r in db.execute("SELECT * FROM runs")}
    assert len(stored)==len(warm)+len(rows)
    for line in (HERE/"core.jsonl").read_text().splitlines():
        run=json.loads(line)["run"]
        r=stored.pop(run["id"])
        assert r["finished_at"] and not r["exception"] and r["operation_class"]==CLASS
        assert json.loads(r["input"])==run["input"] and json.loads(r["output"])==run["output"]
    rt.provenance.update(reconciled=len(rows)+len(warm),warmups=len(warm))
    (HERE/"environment.json").write_text(json.dumps(rt.provenance,indent=2),encoding="utf-8")


if __name__=="__main__":
    main()
