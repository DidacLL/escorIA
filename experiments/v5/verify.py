"""Offline checks on the archived case, invocation and prediction records."""
from collections import Counter, defaultdict
from hashlib import sha256
import json
from cases import HERE,generate,prompt
from combine import lines, graph_check, pack
from counts import counted
from direct import parse


def check_graph(case,out):
    queue=[0]
    for v in queue:
        for w in case["edges"][v]:
            if w not in queue:
                queue.append(w)
    assert case["gold"]==int(1 in queue)
    order=queue+[i for i in range(case["n"]) if i not in queue]
    for offset,seq in ((1,order),(4,case["order"])):
        assert json.loads(out[offset+2])==seq
        assert graph_check(case,seq)[0]==list(zip(*map(json.loads,out[offset:offset+2])))


def audit():
    source={r["id"]:r for r in lines("cases.jsonl")}
    for key,r in source.items():
        assert json.loads(json.dumps(generate(r["family"],r["n"],int(key.split("-")[-1]))))==r
    twins=defaultdict(list)
    for r in lines("degree/cases.jsonl"):
        twins[r["pair_id"]].append(r)
        assert Counter(w for edge in r["edges"] for w in edge)=={i:2 for i in range(20)}
        assert all(len(set(e))==2 and v not in e for v,e in enumerate(r["edges"]))
        source[r["id"]]=r
    assert len(twins)==100
    for pair in twins.values():
        a,b=pair
        assert a["gold"]+b["gold"]==1 and a["edges"][:2]==b["edges"][:2]
        assert sum(u!=v for u,v in zip(a["edges"],b["edges"]))==2
    ids=set()
    seen=set()
    for path in ("core.jsonl","degree/core.jsonl"):
        for record in lines(path):
            run=record["run"]
            assert run["id"] not in ids and not run["exception"]
            ids.add(run["id"])
            if record["warmup"]:
                continue
            r=source[record["id"]]
            assert pack(r)==run["input"] and r["id"] not in seen
            seen.add(r["id"])
            if r["family"]=="graph":
                check_graph(r,run["output"])
                assert int(run["output"][0].split(",")[0])==r["gold"]
    assert seen==set(source) and len(ids)==1890
    checks=json.loads((HERE/"degree/verification.json").read_text())
    for name,digest in checks["files_sha256"].items():
        assert sha256((HERE/"degree"/name).read_bytes()).hexdigest()==digest
    for channel in ("direct","forced","counts","extended"):
        n=2 if channel=="extended" else 40
        expected={f"{f}-{s}-{i}" for f,s in (("graph",8),("graph",20),("sensor",9),("sensor",27))
                  if channel!="counts" or f=="sensor" for i in range(n)}
        for record in lines(channel+".jsonl"):
            if record.get("warmup"):
                continue
            key=record["id"]
            expected.remove(key)
            assert record["prompt"]==(counted if channel=="counts" else prompt)(source[key])
            if channel!="extended":
                assert parse(record["text"])==record["pred"]
            assert record["usage"]["total_tokens"]<4096 and not record["reasoning_returned"]
        assert not expected
    print("Verified 1,800 paired-study inputs, 1,890 Core IDs and 408 scored chat records.")


if __name__=="__main__":
    audit()
