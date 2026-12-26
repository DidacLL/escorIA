"""Output-channel sensitivity analysis on all 160 identical requests."""
import json
from cases import HERE
from llm import Server
from direct import parse


def main():
    raw=[json.loads(line) for line in (HERE/"direct.jsonl").read_text(encoding="utf-8").splitlines()]
    assert len(raw)==164 and sum(r["warmup"] for r in raw)==4
    with Server() as server, (HERE/"forced.jsonl").open("x",encoding="utf-8") as f:
        server.meta["request_defaults"]["grammar"]='root ::= "Yes" | "No"'
        (HERE/"forced_server.json").write_text(json.dumps(server.meta,indent=2),encoding="utf-8")
        for i,case in enumerate(raw):
            answer=server.ask(case["prompt"])
            record=dict(id=case["id"],warmup=case["warmup"],prompt=case["prompt"],
                        pred=parse(answer["text"]),**answer)
            print(json.dumps(record,ensure_ascii=False),file=f,flush=True)
            if i%20==3:
                print(i-3,"forced-choice responses",flush=True)


if __name__=="__main__":
    main()
