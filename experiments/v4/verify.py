"""Offline checks of identity, score transformations, solver optima and inference allocation."""
import json
import math
import statistics
from functools import lru_cache

from natural import HERE, read, save, split
from frontier import generate, SETTINGS


def optimum(matrix):
    @lru_cache(None)
    def best(i, free):
        if not free:
            return 0
        return max(matrix[i][j]+best(i+1,free-{j}) for j in free)
    return best(0,frozenset(range(len(matrix))))


def scale(row):
    avg=statistics.mean(row)
    sd=statistics.pstdev(row)
    return [40000+math.floor(.5+10000*(x-avg)/sd) if sd>1e-12 else 40000 for x in row]


def check():
    data=read(HERE/"encoded/data.json")
    blocks=read(HERE/"natural/blocks.json")
    cases,_=split(data["items"])
    indices=[i for b in cases for i in b["left"]]
    assert len(set(indices))==len(indices)==8*len(blocks)
    solves=0
    for b,case in zip(blocks,cases):
        assert all(b[k]==v for k,v in case.items())
        rows={r["arm"]:r for r in b["rows"]}
        for view in ("short","long"):
            expected=[scale([data[view][i][j] for j in b["right"]]) for i in b["left"]]
            assert all(rows[view+"_"+m]["weights"]==expected for m in ("local","greedy","exact"))
        for policy in ("target","random"):
            mixed=rows["lexical_exact"]["weights"].copy()
            for step in range(1,9):
                r=rows[policy+str(step)]
                i=r["acquire"]["index"]
                mixed[i]=rows["long_exact"]["weights"][i]
                assert mixed==r["weights"]
        for arm,r in rows.items():
            if arm.endswith(("_local","_greedy")):
                continue
            total=sum(row[j] for row,j in zip(r["weights"],r["pred"]))
            assert total==optimum(r["weights"])
            solves+=1
    worlds=[json.loads(line) for line in (HERE/"controlled/frontier_rows.jsonl").read_text().splitlines()]
    assert len({r["id"] for r in worlds})==960
    for r in worlds:
        n=r["n"]
        case=generate(n,r["world"],SETTINGS.index(r["setting"]))
        assert case["gold"]==r["gold"]
        for arm in r["arms"].values():
            assert sum(i==j for i,j in zip(r["gold"],arm["prediction"]))==arm["correct_edges"]
    return dict(blocks=len(blocks),unique_records=len(indices),dp_optima_checked=solves,
                controlled_worlds=len(worlds),controlled_predictions_checked=3*len(worlds))


if __name__=="__main__":
    print(check())
