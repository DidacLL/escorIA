"""Prespecified paired analysis for the v5 cross-family frozen protocol."""
from __future__ import annotations

import itertools
import math
import random
import statistics
from collections import Counter

CELLS = (("graph", 8), ("graph", 20), ("sensor", 9), ("sensor", 27))
SEED = 2026122605
BOOTSTRAP_DRAWS = 10_000
SIGN_FLIP_DRAWS = 49_999


def _quantile(values, q):
    ordered = sorted(values)
    position = q * (len(ordered) - 1)
    lower = int(position)
    upper = min(lower + 1, len(ordered) - 1)
    return ordered[lower] + (ordered[upper] - ordered[lower]) * (position - lower)


def _wilson(k, n):
    if n == 0:
        return None
    z = 1.959963984540054
    p = k / n
    denominator = 1 + z*z/n
    center = (p + z*z/(2*n)) / denominator
    half = z * math.sqrt(p*(1-p)/n + z*z/(4*n*n)) / denominator
    return [max(0., center-half), min(1., center+half)]


def _proportion(k, n):
    return {"count": k, "n": n, "proportion": k/n, "wilson_95ci": _wilson(k,n)}


def _latency(values):
    return {
        "n": len(values), "median_ms": _quantile(values,.5),
        "iqr_ms": _quantile(values,.75)-_quantile(values,.25),
        "p95_ms": _quantile(values,.95), "mean_ms": statistics.mean(values),
    }


def _prediction(row, method):
    return row["llm"]["pred"] if method == "llm" else row[method]


def _diagnostic(rows, method):
    counts = {name: 0 for name in ("TP","TN","FP","FN","invalid_positive","invalid_negative")}
    for row in rows:
        gold, pred = row["gold"], _prediction(row, method)
        if pred is None:
            counts["invalid_positive" if gold else "invalid_negative"] += 1
        else:
            assert pred in (0,1)
            key = ("TP" if gold else "TN") if pred == gold else ("FN" if gold else "FP")
            counts[key] += 1
    n = len(rows)
    correct = counts["TP"] + counts["TN"]
    invalid = counts["invalid_positive"] + counts["invalid_negative"]
    positives = counts["TP"]+counts["FN"]+counts["invalid_positive"]
    negatives = counts["TN"]+counts["FP"]+counts["invalid_negative"]
    return {
        "accuracy": correct/n, "accuracy_wilson_95ci": _wilson(correct,n),
        "correct": correct, "n": n, "confusion": counts,
        "invalid": _proportion(invalid,n),
        "sensitivity": _proportion(counts["TP"],positives),
        "specificity": _proportion(counts["TN"],negatives),
        "invalid_counted_incorrect": True,
    }


def _mcnemar_exact(b, c):
    n = b+c
    if n == 0:
        return 1.0
    return min(1.0, 2 * sum(math.comb(n,i) for i in range(min(b,c)+1)) / 2**n)


def _stratified_bootstrap(values, gold, rng):
    """Sample complete case-index pairs within each reference-label stratum."""
    groups = [[x for x,g in zip(values,gold) if g==label] for label in (0,1)]
    samples = [
        sum(rng.choices(groups[0], k=len(groups[0]))) +
        sum(rng.choices(groups[1], k=len(groups[1])))
        for _ in range(BOOTSTRAP_DRAWS)
    ]
    n = len(values)
    samples.sort()
    return [_quantile(samples,.025)/n, _quantile(samples,.975)/n]


def _paired_correctness(rows, first, second, rng=None):
    """Correctness contingency, including invalid predictions as incorrect."""
    table = Counter({"both_correct": 0, "first_only": 0, "second_only": 0, "neither": 0})
    by_gold = {str(label): dict(table) for label in (0,1)}
    ids = {"first_only": [], "second_only": []}
    differences = []
    for row in rows:
        a = _prediction(row, first) == row["gold"]
        b = _prediction(row, second) == row["gold"]
        key = "both_correct" if a and b else "first_only" if a else "second_only" if b else "neither"
        table[key] += 1
        by_gold[str(row["gold"])][key] += 1
        if key in ids:
            ids[key].append(row["id"])
        differences.append(int(a)-int(b))
    result = {
        "first": first, "second": second, "n": len(rows),
        "paired_correctness": dict(table), "paired_correctness_by_gold": by_gold,
        "discordant_case_ids": ids,
        "accuracy_difference_first_minus_second": statistics.mean(differences),
        "mcnemar_exact_two_sided_p": _mcnemar_exact(table["first_only"],table["second_only"]),
    }
    if rng is not None:
        result["stratified_paired_bootstrap_95ci"] = _stratified_bootstrap(
            differences,[r["gold"] for r in rows],rng)
    return result


def _area_integer(values, gold):
    """Twice the trapezoidal area numerator. Divide by 2*n for normalized area."""
    correct = [int(value==gold) for value in values]
    return correct[0]+correct[-1]+2*sum(correct[1:-1])


def _sign_flip_area(differences,rng):
    # A group of m equally sized absolute differences has binomial signs.
    # getrandbits(m).bit_count() generates exactly m independent fair signs,
    # reducing the Python loop to one term per distinct absolute magnitude.
    counts = Counter(abs(d) for d in differences if d)
    observed = abs(sum(differences))
    if observed==0:
        return 1.0
    extreme = 0
    for _ in range(SIGN_FLIP_DRAWS):
        signed = sum(magnitude*(2*rng.getrandbits(count).bit_count()-count)
                     for magnitude,count in counts.items())
        extreme += abs(signed) >= observed
    return (extreme+1)/(SIGN_FLIP_DRAWS+1)


def _budget_analysis(rows,n,family,rng=None):
    arms = {}
    areas = {}
    for method in ("targeted","random"):
        individual = [_area_integer(r[method],r["gold"]) for r in rows]
        areas[method] = individual
        curve = [_proportion(sum(r[method][k]==r["gold"] for r in rows),len(rows)) for k in range(n+1)]
        result = {
            "curve": [dict(budget=k,**point) for k,point in enumerate(curve)],
            "normalized_trapezoidal_area": statistics.mean(individual)/(2*n),
        }
        if family=="graph":
            resolved = [_proportion(sum(r["resolved_"+method][k] for r in rows),len(rows)) for k in range(n+1)]
            result["logically_resolved_curve"] = [dict(budget=k,**point) for k,point in enumerate(resolved)]
            result["normalized_resolved_area"] = (
                resolved[0]["proportion"]+resolved[-1]["proportion"]+
                2*sum(point["proportion"] for point in resolved[1:-1]))/(2*n)
        arms[method] = result
    differences = [a-b for a,b in zip(areas["targeted"],areas["random"])]
    paired = {"targeted_minus_random_area": statistics.mean(differences)/(2*n),
              "targeted_better": sum(d>0 for d in differences), "random_better": sum(d<0 for d in differences),
              "equal_area": sum(d==0 for d in differences)}
    if rng is not None:
        interval = _stratified_bootstrap(differences,[r["gold"] for r in rows],rng)
        paired["stratified_paired_bootstrap_95ci"] = [v/(2*n) for v in interval]
        paired["sign_flip_two_sided_p"] = _sign_flip_area(differences,rng)
    return {"arms":arms,"paired":paired}


def _binomial(k,p):
    return [math.comb(k,c)*p**c*(1-p)**(k-c) for c in range(k+1)]


def _sensor_expected(high,low,weighted=True):
    """Conditional on either true bit, count correct and incorrect independent reports."""
    wh = math.log(.8/.2) if weighted else 1.
    wl = math.log(.6/.4) if weighted else 1.
    result = 0.
    for a,pa in enumerate(_binomial(high,.8)):
        for b,pb in enumerate(_binomial(low,.6)):
            margin = wh*(2*a-high) + wl*(2*b-low)
            chance = .5 if abs(margin)<1e-12 else float(margin>0)
            result += chance*pa*pb
    return result


def _sensor_analytic(n):
    high = n//3
    low = n-high
    expected = {(h,l):_sensor_expected(h,l) for h in range(high+1) for l in range(low+1)}
    targeted,rand = [],[]
    for k in range(n+1):
        chosen_high = min(k,high)
        targeted.append(expected[chosen_high,k-chosen_high])
        total = math.comb(n,k)
        mixture = 0.
        for h in range(max(0,k-low),min(k,high)+1):
            mixture += (math.comb(high,h)*math.comb(low,k-h)/total)*expected[h,k-h]
        rand.append(mixture)
    def area(values):
        return (values[0]+values[-1]+2*sum(values[1:-1]))/(2*n)
    # Copied high slots: one Bernoulli event with correctness .8 determines all slots.
    stress,corrected = 0.,0.
    wh = math.log(.8/.2)
    wl = math.log(.6/.4)
    for a,pa in enumerate(_binomial(1,.8)):
        for b,pb in enumerate(_binomial(low,.6)):
            for multiplier,method in ((high,"stress"),(1,"corrected")):
                margin = wh*multiplier*(2*a-1)+wl*(2*b-low)
                chance = .5 if abs(margin)<1e-12 else float(margin>0)
                if method=="stress":
                    stress += chance*pa*pb
                else:
                    corrected += chance*pa*pb
    return {
        "high_count": high, "low_count": low,
        "weighted_full_accuracy": expected[high,low],
        "unweighted_majority_accuracy": _sensor_expected(high,low,False),
        "budget_curves": {"targeted":targeted,"random":rand},
        "normalized_trapezoidal_area": {"targeted":area(targeted),"random":area(rand),
                                        "targeted_minus_random":area(targeted)-area(rand)},
        "copied_report_stress_accuracy": stress,"copied_report_corrected_accuracy":corrected,
        "method": "binomial convolution by reliability type and hypergeometric mixing over random subsets",
    }


def _usage(rows):
    results = {}
    for field in ("prompt_tokens","completion_tokens","total_tokens"):
        values = [r["llm"]["usage"].get(field) for r in rows]
        observed = [v for v in values if isinstance(v,(int,float))]
        results[field] = {
            "n_reported":len(observed),
            "total":sum(observed) if observed else None,
            "mean":statistics.mean(observed) if observed else None,
            "median":statistics.median(observed) if observed else None,
            "p95":_quantile(observed,.95) if observed else None,
        }
    finish = Counter(str(r["llm"].get("finish_reason","unavailable")) for r in rows)
    results["finish_reason_counts"] = dict(finish)
    return results


def _validate(rows):
    assert isinstance(rows,list) and len(rows)==1600
    assert len({r["id"] for r in rows})==1600
    assert {(r["family"],r["n"]) for r in rows}==set(CELLS)
    for family,n in CELLS:
        cell = [r for r in rows if (r["family"],r["n"])==(family,n)]
        assert len(cell)==400 and Counter(r["gold"] for r in cell)=={0:200,1:200}
        subset = [r for r in cell if r["llm"] is not None]
        assert len(subset)==40 and Counter(r["gold"] for r in subset)=={0:20,1:20}
        for row in cell:
            assert all(row[field] in (0,1) for field in ("gold","full","baseline"))
            assert isinstance(row["ms"],(int,float)) and math.isfinite(row["ms"]) and row["ms"]>=0
            for method in ("targeted","random"):
                seq = row[method]
                assert len(seq)==n+1 and all(v in (0,1) for v in seq)
                assert seq[-1]==row["full"]
                if family=="graph":
                    resolved = row["resolved_"+method]
                    assert len(resolved)==n+1 and all(v in (0,1) for v in resolved)
                    assert all(a<=b for a,b in zip(resolved,resolved[1:]))
                    assert resolved[-1]==1
                    assert all(not flag or pred==row["gold"] for flag,pred in zip(resolved,seq))
            if family=="graph":
                assert row["shallow"] in (0,1)
            else:
                assert row["stress"] in (0,1) and row["corrected"] in (0,1)
            if row["llm"] is not None:
                llm = row["llm"]
                assert llm["pred"] in (0,1,None)
                assert isinstance(llm["usage"],dict)
                assert math.isfinite(llm["ms"]) and llm["ms"]>=0


def analyze(rows):
    """Analyze the fixed 1,600-case table. Return a JSON-serializable summary."""
    _validate(rows)
    rng = random.Random(SEED)
    cells = {}
    primary = []
    for family,n in CELLS:
        label = f"{family}_{n}"
        population = [r for r in rows if (r["family"],r["n"])==(family,n)]
        subset = [r for r in population if r["llm"] is not None]
        base_methods = ["full","baseline"]
        other_methods = ["shallow"] if family=="graph" else ["stress","corrected"]
        methods = base_methods+other_methods
        full_diagnostics = {m:_diagnostic(population,m) for m in methods}
        subset_diagnostics = {m:_diagnostic(subset,m) for m in methods+["llm"]}
        comparison = _paired_correctness(population,"full","baseline",rng)
        primary.append({"id":label+("_full_vs_depth_min_plus_1" if family=="graph" else "_weighted_vs_majority"),
                        "raw_p":comparison["mcnemar_exact_two_sided_p"],"test":"exact McNemar"})
        budget = _budget_analysis(population,n,family,rng)
        primary.append({"id":label+"_targeted_vs_random_area",
                        "raw_p":budget["paired"]["sign_flip_two_sided_p"],"test":"paired sign flips"})
        direct = _paired_correctness(subset,"full","llm",rng)
        primary.append({"id":label+"_engineered_vs_direct",
                        "raw_p":direct["mcnemar_exact_two_sided_p"],"test":"exact McNemar"})
        # Other subset paired tables use original observations except the labelled copied-report stress scenario.
        same_observation_methods = ["full","baseline","llm"]+(["shallow"] if family=="graph" else [])
        subset_tables = {}
        for first,second in itertools.combinations(same_observation_methods,2):
            key = first+"_vs_"+second
            subset_tables[key] = direct if key=="full_vs_llm" else _paired_correctness(subset,first,second)
        cell = {
            "family":family,"n":n,"population_size":len(population),
            "method_meanings": ({"full":"unbounded traversal","baseline":"minimum + 1 depth",
                                "shallow":"minimum - 1 depth; diagnostic"} if family=="graph" else
                               {"full":"summed log likelihood ratios","baseline":"unweighted majority",
                                "stress":"copied reports incorrectly counted independently",
                                "corrected":"same copied observations, counted once"}),
            "population": {"methods":full_diagnostics, "full_vs_baseline":comparison,"budgets":budget,
                           "full_latency":_latency([r["ms"] for r in population])},
            "direct_subset": {
                "n":len(subset),"case_ids":[r["id"] for r in subset],"methods":subset_diagnostics,
                "paired_tables":subset_tables,"engineered_vs_direct":direct,
                "budgets":_budget_analysis(subset,n,family),
                "latency":{"full":_latency([r["ms"] for r in subset]),
                           "llm":_latency([r["llm"]["ms"] for r in subset]),
                           "paired_direct_minus_engineered":_latency([r["llm"]["ms"]-r["ms"] for r in subset])},
                "llm_usage":_usage(subset),
                "clock_note":"Warmed Core full-algorithm clock and local LLM HTTP elapsed request clock; only these two timings are supplied.",
            },
        }
        if family=="sensor":
            cell["copied_report_exploratory"] = {
                "full_population":_paired_correctness(population,"corrected","stress",rng),
                "direct_subset_cases":_paired_correctness(subset,"corrected","stress"),
                "note":"Both arms receive copied observations. The direct LLM uses original independent observations.",
            }
            cell["analytic_expected_accuracy"] = _sensor_analytic(n)
        cells[label] = cell
    assert len(primary)==12
    adjusted = 0.
    for index,test in enumerate(sorted(primary,key=lambda t:t["raw_p"])):
        adjusted = max(adjusted,min(1.,(len(primary)-index)*test["raw_p"]))
        test["holm_adjusted_p"] = adjusted
    return {
        "n_population":len(rows),"n_direct_subset":sum(r["llm"] is not None for r in rows),
        "cells":cells,"primary_comparisons":primary,
        "inference":{
            "seed":SEED,"bootstrap_draws":BOOTSTRAP_DRAWS,"sign_flip_draws":SIGN_FLIP_DRAWS,
            "bootstrap":"stratified by gold label, paired at case level, 95% percentile intervals",
            "sign_flips":"two-sided paired area differences, plus-one Monte Carlo correction",
            "multiplicity":"Holm adjustment across the twelve prespecified primary tests",
            "confidence_interval_scope":"conditional repeated draws from the specified balanced generators",
            "analytic_model_assumption":"sensor bit-balanced independent symmetric reports, shared fair tie-break",
        },
    }
