"""Separate runtime diagnosis. No replacement of primary or grammar-restricted answers."""
import json
import re
from cases import HERE,generate,prompt
from llm import Server
from direct import parse


def main():
    source=[json.loads(line) for line in (HERE/"direct.jsonl").read_text(encoding="utf-8").splitlines()]
    probe=[r for r in source if int(r["id"].split("-")[-1]) in (0,1)]
    assert len(probe)==8
    with Server() as server, (HERE/"extended.jsonl").open("x", encoding="utf-8") as file:
        template=[]
        for kwargs in ({},{"enable_thinking":False}):
            request={"messages":[dict(role="user",content="Answer Yes or No only.")],"chat_template_kwargs":kwargs}
            rendered=server._http("/apply-template",request)
            template.append(dict(kwargs=kwargs,rendered=rendered["prompt"]))
        assert template[0]["rendered"]==template[1]["rendered"]
        server.meta["render_check"]=template
        defaults=server.meta["request_defaults"]
        defaults["max_tokens"]=256
        defaults.pop("stop")
        warm=server.ask("Is the number 7 prime? Answer Yes or No only.")
        server.meta["warmup"]=warm
        (HERE/"extended_server.json").write_text(json.dumps(server.meta,indent=2),encoding="utf-8")
        for r in probe:
            answer=server.ask(r["prompt"])
            text=answer["text"]
            # The relaxed diagnostic accepts an explicit final Yes/No as well as an initial answer.
            end=re.search(r"\b(yes|no)[*_.!\s]*$",text,re.I)
            explicit=int(end.group(1).lower()=="yes") if end else parse(text)
            print(json.dumps(dict(id=r["id"],prompt=r["prompt"],pred=explicit,**answer)),file=file,flush=True)
            print(r["id"],answer["finish_reason"],answer["usage"]["completion_tokens"],explicit,flush=True)


if __name__=="__main__":
    main()
