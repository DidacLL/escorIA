"""Post-hoc sensitivity to random ordering and assignment ties, using the observed rows."""
from functools import lru_cache
from statistics import mean
import random

from natural import HERE, read, save
from frontier import bootstrap_mean, sign_flip_p
from math import comb, lcm


def bounds(matrix, gold):
    # For equal objective scores propagate both extremes of correct-edge count.
    @lru_cache(None)
    def solve(mask):
        i=mask.bit_count()
        if i==8:
            return 0,0,0
        best=-1
        for j in range(8):
            if mask & (1<<j):
                continue
            weight,lo,hi=solve(mask | (1<<j))
            weight+=matrix[i][j]
            correct=int(j==gold[i])
            if weight>best:
                best,low,high=weight,lo+correct,hi+correct
            elif weight==best:
                low=min(low,lo+correct)
                high=max(high,hi+correct)
        return best,low,high
    return solve(0)[1:]


def curve(block):
    rows={r["arm"]:r for r in block["rows"]}
    gold=block["gold"]
    groups=[[] for _ in range(9)]
    for mask in range(256):
        matrix=[rows["long_exact" if mask & (1<<i) else "lexical_exact"]["weights"][i] for i in range(8)]
        groups[mask.bit_count()].append(bounds(matrix,gold))
    return [dict(uniform_lower=mean(a for a,b in group)/8,uniform_upper=mean(b for a,b in group)/8,
                 target=sum(x==y for x,y in zip(gold,rows[f"target{k}"]["pred"]))/8,
                 ambiguous=sum(a!=b for a,b in group)) for k,group in enumerate(groups)]


if __name__=="__main__":
    curves=[curve(b) for b in read(HERE/"natural/blocks.json")]
    summary=[{key:mean(r[k][key] for r in curves) for key in ("uniform_lower","uniform_upper","target")}
             for k in range(9)]
    # Uniform permutations induce equal probability on each k-subset.
    unit=8*16*lcm(*(comb(8,k) for k in range(9)))
    diffs=[sum((p["target"]-p["uniform_upper"])*(1 if k in (0,8) else 2)
               for k,p in enumerate(row))/16 for row in curves]
    save(HERE/"subset_analysis.json",dict(summary=summary,blocks=curves,
        tie_sensitive_subsets=sum(p["ambiguous"] for r in curves for p in r),
        conservative_mean_area_gain=mean(diffs),bootstrap_ci=bootstrap_mean(diffs,random.Random(163)),
        sign_flip_p=sign_flip_p([round(d*unit) for d in diffs])))
