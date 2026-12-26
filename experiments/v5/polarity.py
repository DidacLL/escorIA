"""Runtime polarity controls only. Never pooled with the problem-family experiments."""
import json
from cases import HERE
from llm import Server
from direct import parse


def main():
    checks=[]
    for a,b in [(4,4),(4,7),(7,4),(7,7)]:
        checks.append((f"Are {a} and {b} the same number? Answer Yes or No only.",int(a==b)))
    settings=json.loads((HERE/"forced_server.json").read_text())["request_defaults"]
    with Server() as server, (HERE/"polarity.json").open("x",encoding="utf-8") as file:
        data={"meta":server.meta,"checks":[]}
        for mode in ("ordinary","grammar"):
            if mode=="grammar":
                server.meta["request_defaults"]=settings
            for question,truth in checks:
                result=server.ask(question)
                data["checks"].append(dict(mode=mode,request=dict(server.meta["request_defaults"]),
                       prompt=question,gold=truth,pred=parse(result["text"]),**result))
        json.dump(data,file,indent=2)


if __name__=="__main__":
    main()
