"""Run a single full-information request per frozen case on local llama.cpp."""
import json
import random
import re
from cases import HERE,generate,prompt,CELLS
from llm import Server


def parse(text):
    match=re.match(r"^\s*[*_]*\s*(yes|no)\b",text,re.I)
    return int(match.group(1).lower()=="yes") if match else None


def main():
    rows=[json.loads(line) for line in (HERE/"cases.jsonl").read_text().splitlines()]
    selected=[r for r in rows if int(r["id"].split("-")[-1])<40]
    random.Random(738942).shuffle(selected)
    assert len(selected)==160
    with Server() as server, (HERE/"direct.jsonl").open("x",encoding="utf-8") as f:
        (HERE/"llama.json").write_text(json.dumps(server.meta,indent=2),encoding="utf-8")
        warm=[generate(f,n,601+i) for i,(f,n) in enumerate(CELLS)]
        for i,r in enumerate(warm+selected):
            question=prompt(r)
            answer=server.ask(question)
            record=dict(id=r["id"],warmup=i<4,prompt=question,pred=parse(answer["text"]),**answer)
            print(json.dumps(record,ensure_ascii=False),file=f,flush=True)
            if i%20==3:
                print(i-3,"measured",flush=True)


if __name__=="__main__":
    main()
