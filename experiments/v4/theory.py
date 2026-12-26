"""Post-hoc decision analysis of the pre-quantization Gaussian experiment."""
import math
import random
from functools import lru_cache
from statistics import mean

from frontier import DELTA, generate, SETTINGS, bootstrap_mean
from natural import HERE, read, save
import json


def local(n, delta, steps=1200):
    # Condition on the standard normal perturbation of the true edge.
    h=20/steps
    def integrand(i):
        z=-10+i*h
        return math.exp(-z*z/2)*(.5*math.erfc(-(z+delta)/math.sqrt(2)))**(n-1)
    return h*sum((1 if i in (0,steps) else 4 if i%2 else 2)*integrand(i)
                 for i in range(steps+1))/(3*math.sqrt(2*math.pi))


def inverse(n,p):
    if p>=1:
        return None
    if p<1/n:
        return None
    low,high=0,15
    for _ in range(35):
        mid=(low+high)/2
        if local(n,mid)<p:
            low=mid
        else:
            high=mid
    return (low+high)/2


def posterior(r):
    n=r["n"]
    d=DELTA[r["setting"]]
    case=generate(n,r["world"],SETTINGS.index(r["setting"]))
    rng=random.Random(case["noise_seed"])
    scores=[[d*(case["gold"][i]==j)+rng.gauss(0,1) for j in range(n)] for i in range(n)]
    assert [round(10000*x)+case["shift"] for row in scores for x in row]==case["weights"]
    w=[[math.exp(d*(x-max(row))) for x in row] for row in scores]
    # Forward and backward sums over all permutations give exact edge marginals.
    @lru_cache(None)
    def suffix(mask):
        i=mask.bit_count()
        if i==n:
            return 1.
        return sum(w[i][j]*suffix(mask | (1<<j)) for j in range(n) if not mask & (1<<j))
    prefix={0:1.}
    marg=[[0.]*n for _ in range(n)]
    for i in range(n):
        nxt={}
        for mask,prob in prefix.items():
            for j in range(n):
                if mask & (1<<j):
                    continue
                new=mask | (1<<j)
                mass=prob*w[i][j]
                nxt[new]=nxt.get(new,0.)+mass
                marg[i][j]+=mass*suffix(new)/suffix(0)
        prefix=nxt
    assert all(abs(sum(row)-1)<1e-8 for row in marg+list(zip(*marg)))
    @lru_cache(None)
    def best(mask):
        i=mask.bit_count()
        if i==n:
            return 0.
        return max(marg[i][j]+best(mask | (1<<j)) for j in range(n) if not mask & (1<<j))
    out={k:mean(marg[i][j] for i,j in enumerate(a["prediction"])) for k,a in r["arms"].items()}
    out["best_bijection"]=best(0)/n
    out["best_unrestricted"]=mean(max(row) for row in marg)
    assert out["exact"]<=out["best_bijection"]+1e-9
    return out


if __name__=="__main__":
    folder=HERE/"controlled"
    rows=[json.loads(line) for line in (folder/"frontier_rows.jsonl").read_text().splitlines()]
    result=[]
    rng=random.Random(274)
    for cell in read(folder/"frontier_summary.json")["cells"]:
        n,d=cell["n"],cell["delta"]
        if not d:
            continue
        baseline=local(n,d)
        assert abs(baseline-local(n,d,2400))<1e-9
        exact=cell["arms"]["exact"]
        eq=[inverse(n,p) for p in [exact["mean_edge_accuracy"],*exact["bootstrap_95ci"]]]
        entry=dict(n=n,delta=d,row_bayes=baseline,empirical_exact=exact["mean_edge_accuracy"],
                   equivalent_row_delta=eq[0],equivalent_row_delta_interval=eq[1:])
        if n<=8:
            stats=[posterior(r) for r in rows if r["n"]==n and r["setting"]==cell["setting"]]
            entry["expected_accuracy"]={key:mean(r[key] for r in stats) for key in stats[0]}
            gains=[r["best_bijection"]-r["exact"] for r in stats]
            entry["posterior_regret_ci"]=bootstrap_mean(gains,rng)
        result.append(entry)
    save(HERE/"decision_analysis.json",result)
