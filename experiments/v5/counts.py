"""Same binary choice model and decision rule, intervention restricted to sufficient counts."""
from collections import Counter
import json
from cases import HERE, prompt
from llm import Server
from direct import parse


def counted(r):
    prefix=prompt(r).split("\n")[0]
    c=Counter(map(tuple,r["reports"]))
    counts=[f"{10*q}% reports: {c[q,1]} Y, {c[q,0]} N" for q in (8,6)]
    return prefix+"\n"+"; ".join(counts)


def main():
    source={r["id"]:r for r in map(json.loads,(HERE/"cases.jsonl").read_text().splitlines())}
    channel=[json.loads(line) for line in (HERE/"forced.jsonl").read_text(encoding="utf-8").splitlines()]
    assert len(channel)==164
    settings=json.loads((HERE/"forced_server.json").read_text())["request_defaults"]
    with Server() as server, (HERE/"counts.jsonl").open("x",encoding="utf-8") as file:
        server.meta["request_defaults"]=settings
        (HERE/"counts_server.json").write_text(json.dumps(server.meta,indent=2),encoding="utf-8")
        for r in channel:
            if not r["id"].startswith("sensor-"):
                continue
            if r["warmup"]:
                from cases import generate
                _,n,i=r["id"].split("-")
                case=generate("sensor",int(n),int(i))
            else:
                case=source[r["id"]]
            request=counted(case)
            answer=server.ask(request)
            print(json.dumps(dict(id=r["id"],warmup=r["warmup"],prompt=request,
                                  pred=parse(answer["text"]),**answer)),file=file,flush=True)


if __name__=="__main__":
    main()
