"""Independent reference labels and fixed one-shot requests."""
import json
import random
from pathlib import Path

HERE=Path(__file__).resolve().parent
CELLS=[("graph",8),("graph",20),("sensor",9),("sensor",27)]


def graph(rng,n,gold):
    minimum=2 if n==8 else 4
    attempts=0
    while True:
        attempts+=1
        edges=[rng.sample([j for j in range(n) if j!=i],2) for i in range(n)]
        # Floyd-Warshall uses the whole graph. The tested solver traverses lists.
        dist=[[0 if i==j else 1 if j in edges[i] else n for j in range(n)] for i in range(n)]
        for k in range(n):
            for i in range(n):
                if dist[i][k]<n:
                    for j in range(n):
                        dist[i][j]=min(dist[i][j],dist[i][k]+dist[k][j])
        d=dist[0][1]
        if (gold and minimum<=d<n) or (not gold and d==n):
            break
    return dict(edges=edges,distance=d if gold else None,attempts=attempts)


def generate(family,n,index):
    seed=5630000+n*10000+index
    rng=random.Random(seed)
    gold=index%2
    if family=="graph":
        obs=graph(rng,n,gold)
    else:
        reports=[(q,gold if rng.randrange(10)<q else 1-gold) for q in [8]*(n//3)+[6]*(2*n//3)]
        rng.shuffle(reports)
        obs=dict(reports=reports)
    return dict(id=f"{family}-{n}-{index}",family=family,n=n,gold=gold,seed=seed,
                order=rng.sample(range(n),n),tie=rng.randrange(2),**obs)


def prompt(r):
    if r["family"]=="graph":
        def name(i):
            return chr(65+i)
        edges="; ".join(f"{name(i)}: {name(j)}, {name(k)}" for i,(j,k) in enumerate(r["edges"]))
        return ("Can you reach B from A by following one or more directed edges? "
                "Each vertex lists its two outgoing neighbors. Start at A, follow all reachable "
                "neighbors, and ignore already visited vertices. Cycles are allowed. "
                "Answer Yes or No only.\n"+edges)
    observations=", ".join(f"{'Y' if v else 'N'}({10*q}%)" for q,v in r["reports"])
    return ("A hidden answer is equally likely to be Yes or No. Each independent report says Y for Yes "
            "or N for No, followed by its probability of being correct for either answer. "
            "Which hidden answer is more probable? Count each 80% report as 3.419 votes "
            "and each 60% report as one vote. Choose the larger weighted total. "
            "Answer Yes or No only.\n"+observations)


if __name__=="__main__":
    with (HERE/"cases.jsonl").open("x",encoding="utf-8") as f:
        for family,n in CELLS:
            for i in range(400):
                print(json.dumps(generate(family,n,i)),file=f)
