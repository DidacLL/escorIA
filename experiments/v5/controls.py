"""Exploratory controls for initial access, signal equivalence and implementation fidelity."""
from math import comb
from fractions import Fraction
import random
from combine import lines, graph_check, vote, save, merge_core
from analyze import _budget_analysis


def majority(n, delta):
    h=n//3
    def chance(m,p,k):
        return comb(m,k)*p**k*(1-p)**(m-k)
    return sum(chance(h,.8+delta,a)*chance(2*h,.6+delta,b)
               for a in range(h+1) for b in range(2*h+1) if 2*(a+b)>n)


def match(n):
    h=n//3
    def chance(m,p,k):
        return comb(m,k)*p**k*(1-p)**(m-k)
    target=sum(chance(h,Fraction(4,5),a)*chance(2*h,Fraction(3,5),b)
               for a in range(h+1) for b in range(2*h+1)
               if Fraction(4)**(2*a-h)*Fraction(3,2)**(2*b-2*h)>1)
    lo,hi=0.,.2
    assert majority(n,lo)<target<majority(n,hi)
    for _ in range(50):
        mid=(lo+hi)/2
        if majority(n,mid)<target:
            lo=mid
        else:
            hi=mid
    return dict(target=str(target),weighted=float(target),majority=majority(n,0),
                increment=mid,matched=majority(n,mid))


def main():
    source={r["id"]:r for r in lines("cases.jsonl")}
    data=merge_core()
    results={}
    rng=random.Random(9162)
    for r in data:
        s=source[r["id"]]
        n=r["n"]
        if r["family"]=="sensor":
            assert r["baseline"]==int(sum(v for q,v in s["reports"])>n//2)
            high=[i for i,(q,v) in enumerate(s["reports"]) if q==8]
            low=[i for i,(q,v) in enumerate(s["reports"]) if q==6]
            assert r["stress"]==vote(s,low+[high[0]]*len(high))
            assert r["corrected"]==vote(s,low+high[:1])
        else:
            limit=3 if n==8 else 5
            assert r["baseline"]==int(bool(s["distance"]) and s["distance"]<=limit)
            assert r["shallow"]==0
            prefix=[0]+s["edges"][0]
            order=prefix+[i for i in s["order"] if i not in prefix]
            curve,_=graph_check(s,order)
            r["random"],r["resolved_random"]=map(list,zip(*curve))
            assert r["targeted"][:4]==r["random"][:4]
    for n in (8,20):
        rows=[r for r in data if r["n"]==n]
        results["graph_"+str(n)]=_budget_analysis(rows,n,"graph",rng)
    for n in (9,27):
        results["sensor_"+str(n)]=match(n)
    save("controls.json",results)


if __name__=="__main__":
    main()
