"""Matched two-cycle graph reachability check; deterministic Core only, no model calls."""
from __future__ import annotations

import hashlib
import json
import math
import random
import statistics
import sqlite3
import sys
from collections import Counter, deque
from pathlib import Path
from typing import Any

HERE = Path(__file__).resolve().parent
OUT = HERE / "degree"
N, PAIRS = 20, 100
BASE_SEED = 58_320_000
BOOTSTRAP_DRAWS, SIGN_FLIP_DRAWS = 10_000, 49_999
ANALYSIS_SEED = 58_329_991
sys.path.insert(0, str(HERE.parent / "v3"))
from resident import Resident

CLASS = "escoria.routines.custom.TransferDecision"


def distance(edges):
    dist = [-1] * N
    dist[0] = 0
    queue = deque([0])
    while queue:
        v = queue.popleft()
        for w in edges[v]:
            if dist[w] < 0:
                dist[w] = dist[v] + 1
                if w == 1:
                    return dist[w]
                queue.append(w)
    return None


def second_successor(half, cycle_next, rng):
    while True:
        destinations = rng.sample(half, len(half))
        mapping = dict(zip(half, destinations))
        if all(mapping[v] != v and mapping[v] != cycle_next[v] for v in half):
            return mapping


def edges_from(cycle_next, second, swaps):
    return [[second[v], cycle_next[v]] if swaps[v] else [cycle_next[v], second[v]] for v in range(N)]


def pack(case):
    return [1, case["tie"], *(x for pair in case["edges"] for x in pair), *case["order"]]


def make_pair(pair_index, seed):
    rng = random.Random(seed)
    pool = list(range(2, N))
    left = [0] + rng.sample(pool, 9)
    left_set = set(left)
    right_tail = [v for v in pool if v not in left_set]
    rng.shuffle(right_tail)
    right = [1] + right_tail
    cycle_left = [0] + rng.sample(left[1:], 9)
    cycle_right = [1] + rng.sample(right[1:], 9)
    cycle_next = {cycle[i]: cycle[(i + 1) % 10] for cycle in (cycle_left, cycle_right) for i in range(10)}
    second = second_successor(left, cycle_next, rng) | second_successor(right, cycle_next, rng)

    choices = [(u, v) for u in left if u != 0 for v in right if v != 1]
    rng.shuffle(choices)
    selected = None
    for u, v in choices:
        swapped = dict(second)
        swapped[u], swapped[v] = second[v], second[u]
        neighbor_swaps = [rng.randrange(2) for _ in range(N)]
        negative_edges = edges_from(cycle_next, second, neighbor_swaps)
        positive_edges = edges_from(cycle_next, swapped, neighbor_swaps)
        positive_distance = distance(positive_edges)
        if positive_distance is not None and positive_distance >= 4:
            selected = (u, v, swapped, neighbor_swaps, negative_edges, positive_edges, positive_distance)
            break
    if selected is None:
        raise RuntimeError(f"No valid positive twin for pair {pair_index}")
    u, v, swapped, neighbor_swaps, negative_edges, positive_edges, positive_distance = selected

    pair = [
        {"id": f"degree-{pair_index:03d}-a", "member": "a", "gold": 0, "edges": negative_edges},
        {"id": f"degree-{pair_index:03d}-b", "member": "b", "gold": 1, "edges": positive_edges},
    ]
    if rng.randrange(2):
        pair.reverse()
    order = rng.sample(range(N), N)
    tie = rng.randrange(2)
    for case in pair:
        case.update({"pair_id": f"degree-pair-{pair_index:03d}", "family": "graph", "n": N,
                     "order": order, "tie": tie, "seed": seed, "distance": distance(case["edges"])})
        case["input"] = pack(case)
    metadata = {
        "pair_id": f"degree-pair-{pair_index:03d}", "seed": seed,
        "positive_member": next(x["member"] for x in pair if x["gold"] == 1),
        "randomized_member_order": [x["member"] for x in pair],
        "left_half": left, "right_half": right,
        "left_hamilton_cycle": cycle_left, "right_hamilton_cycle": cycle_right,
        "cycle_successor": [cycle_next[i] for i in range(N)],
        "negative_second_successor": [second[i] for i in range(N)],
        "positive_second_successor": [swapped[i] for i in range(N)],
        "swapped_second_edge_sources": [u, v],
        "neighbor_order_swap_bits": neighbor_swaps, "shared_random_order": order,
        "negative_distance": None, "positive_distance": positive_distance,
    }
    return pair, metadata


def validate_graph(case):
    errors = []
    edges, gold = case["edges"], case["gold"]
    dist = distance(edges)
    if gold == 1 and (dist is None or dist < 4):
        errors.append("positive-distance")
    if gold == 0 and dist is not None:
        errors.append("negative-reachable")
    if any(len(row) != 2 or row[0] == row[1] or i in row for i, row in enumerate(edges)):
        errors.append("outdegree/self-loop/duplicate")
    indegree = [sum(w == target for row in edges for w in row) for target in range(N)]
    if indegree != [2] * N:
        errors.append("indegree")
    return errors


def partial_decision(edges, known):
    visited = [False] * N
    visited[0] = True
    queue = deque([0])
    complete = True
    while queue:
        v = queue.popleft()
        if not known[v]:
            complete = False
            continue
        for w in edges[v]:
            if w == 1:
                return 1, 1
            if not visited[w]:
                visited[w] = True
                queue.append(w)
    return 0, int(complete)


def expected_target_order(edges):
    frontier = deque([0])
    queued = {0}
    known = set()
    result = []
    for _ in range(N):
        if frontier:
            chosen = frontier.popleft()
            for w in edges[chosen]:
                if w not in queued:
                    queued.add(w)
                    frontier.append(w)
        else:
            chosen = next(v for v in range(N) if v not in known)
        result.append(chosen)
        known.add(chosen)
    return result


def parse_core(run):
    output = run["output"]
    if not isinstance(output, list) or len(output) != 7:
        raise AssertionError(f"Unexpected Decision output shape: {output!r}")
    fixed = [int(x) for x in output[0].split(",")]
    if len(fixed) != 6:
        raise AssertionError("Expected six fixed result fields")
    traces = {}
    for method, pidx, ridx, aidx in (("target", 1, 2, 3), ("random", 4, 5, 6)):
        pred = json.loads(output[pidx])
        resolved = json.loads(output[ridx])
        acquisition = json.loads(output[aidx])
        if len(pred) != N + 1 or len(resolved) != N + 1 or len(acquisition) != N:
            raise AssertionError(f"Malformed {method} trace lengths")
        traces[method] = {"pred": pred, "resolved": resolved, "acquire": acquisition}
    return {"fixed": fixed, "traces": traces}


def validate_core(case, parsed):
    errors = []
    edges, gold = case["edges"], case["gold"]
    dist = distance(edges)
    full, depth5, depth3, stress, corrected, _ = parsed["fixed"]
    if full != int(dist is not None):
        errors.append("full-result")
    if depth5 != int(dist is not None and dist <= 5):
        errors.append("depth5-result")
    if depth3 != int(dist is not None and dist <= 3):
        errors.append("depth3-result")
    if stress != -1 or corrected != -1:
        errors.append("graph-sensor-fields")
    for method, trace in parsed["traces"].items():
        acquisition = trace["acquire"]
        if sorted(acquisition) != list(range(N)):
            errors.append(f"{method}-acquisition-permutation")
        if method == "random" and acquisition != case["order"]:
            errors.append("random-order-mismatch")
        if method == "target" and acquisition != expected_target_order(edges):
            errors.append("target-order-mismatch")
        known = [False] * N
        if trace["pred"][0] != 0 or trace["resolved"][0] != 0:
            errors.append(f"{method}-budget-zero")
        for budget in range(N + 1):
            pred, resolved = partial_decision(edges, known)
            if trace["pred"][budget] != pred or trace["resolved"][budget] != resolved:
                errors.append(f"{method}-partial-decision-{budget}")
            if trace["resolved"][budget] and trace["pred"][budget] != gold:
                errors.append(f"{method}-unsound-certificate-{budget}")
            if budget < N:
                known[acquisition[budget]] = True
        if any(a > b for a, b in zip(trace["resolved"], trace["resolved"][1:])):
            errors.append(f"{method}-resolution-not-monotone")
    return errors


def quantile(values, q):
    ordered = sorted(values)
    position = (len(ordered) - 1) * q
    lo, hi = math.floor(position), math.ceil(position)
    return ordered[lo] if lo == hi else ordered[lo] * (hi-position) + ordered[hi] * (position-lo)


def bootstrap_ci(values, seed):
    rng = random.Random(seed)
    sample_means = sorted(statistics.mean(rng.choices(values, k=len(values))) for _ in range(BOOTSTRAP_DRAWS))
    return [sample_means[int(.025*BOOTSTRAP_DRAWS)], sample_means[int(.975*BOOTSTRAP_DRAWS)]]


def sign_flip_p(values, seed):
    observed = abs(sum(values))
    if observed <= 1e-15:
        return 1.0
    rng = random.Random(seed)
    extreme = sum(abs(sum(x if rng.getrandbits(1) else -x for x in values)) >= observed-1e-15
                  for _ in range(SIGN_FLIP_DRAWS))
    return (extreme + 1) / (SIGN_FLIP_DRAWS + 1)


def paired(values, label, seed):
    return {"label": label, "n_pairs": len(values), "mean_difference": statistics.mean(values),
            "bootstrap_95ci": bootstrap_ci(values, seed), "two_sided_sign_flip_p": sign_flip_p(values, seed+1),
            "positive_pairs": sum(x > 1e-15 for x in values),
            "negative_pairs": sum(x < -1e-15 for x in values),
            "tied_pairs": sum(abs(x) <= 1e-15 for x in values)}


def area(values):
    return sum((values[i] + values[i+1]) / 2 for i in range(N)) / N


def summarize(cases, results, metadata):
    grouped = {}
    for case in cases:
        grouped.setdefault(case["pair_id"], []).append(case)
    pair_rows = []
    for pair_id, members in sorted(grouped.items()):
        negative = next(x for x in members if x["gold"] == 0)
        positive = next(x for x in members if x["gold"] == 1)
        pair = {"pair_id": pair_id, "positive_id": positive["id"], "negative_id": negative["id"]}
        per_case = []
        for case in (negative, positive):
            parsed = results[case["id"]]
            traces = parsed["traces"]
            per_case.append({"case": case, "parsed": parsed, "traces": traces})
        for method in ("target", "random"):
            acc_areas, resolution_areas, costs = [], [], []
            for item in per_case:
                gold, trace = item["case"]["gold"], item["traces"][method]
                acc = [int(pred == gold) for pred in trace["pred"]]
                resolved = [int(v) for v in trace["resolved"]]
                acc_areas.append(area(acc))
                resolution_areas.append(area(resolved))
                costs.append(next((k for k, v in enumerate(resolved) if v), N + 1))
            pair[f"{method}_accuracy_auc"] = statistics.mean(acc_areas)
            pair[f"{method}_resolved_auc"] = statistics.mean(resolution_areas)
            pair[f"{method}_mean_certificate_cost"] = statistics.mean(costs)
            pair[f"{method}_negative_certificate_cost"] = next(k for k,v in enumerate(per_case[0]["traces"][method]["resolved"]) if v)
            pair[f"{method}_positive_certificate_cost"] = next(k for k,v in enumerate(per_case[1]["traces"][method]["resolved"]) if v)
        pair["full_accuracy"] = statistics.mean(item["parsed"]["fixed"][0] == item["case"]["gold"] for item in per_case)
        pair["depth5_accuracy"] = statistics.mean(item["parsed"]["fixed"][1] == item["case"]["gold"] for item in per_case)
        pair_rows.append(pair)

    arm_summary = {}
    for method in ("target", "random"):
        arm_summary[method] = {
            "mean_binary_correctness_auc": statistics.mean(p[f"{method}_accuracy_auc"] for p in pair_rows),
            "mean_resolved_coverage_auc": statistics.mean(p[f"{method}_resolved_auc"] for p in pair_rows),
            "mean_certificate_cost_lists": statistics.mean(p[f"{method}_mean_certificate_cost"] for p in pair_rows),
            "negative_certificate_cost_mean": statistics.mean(p[f"{method}_negative_certificate_cost"] for p in pair_rows),
            "positive_certificate_cost_mean": statistics.mean(p[f"{method}_positive_certificate_cost"] for p in pair_rows),
            "negative_certificate_cost_median": statistics.median(p[f"{method}_negative_certificate_cost"] for p in pair_rows),
            "positive_certificate_cost_median": statistics.median(p[f"{method}_positive_certificate_cost"] for p in pair_rows),
        }
    comparisons = {
        "target_minus_random_correctness_auc": paired([p["target_accuracy_auc"]-p["random_accuracy_auc"] for p in pair_rows], "target - random binary correctness AUC", ANALYSIS_SEED),
        "target_minus_random_coverage_auc": paired([p["target_resolved_auc"]-p["random_resolved_auc"] for p in pair_rows], "target - random resolved-coverage AUC", ANALYSIS_SEED+2),
        "target_minus_random_certificate_cost": paired([p["target_mean_certificate_cost"]-p["random_mean_certificate_cost"] for p in pair_rows], "target - random certificate-list count", ANALYSIS_SEED+4),
        "full_minus_depth5_accuracy": paired([p["full_accuracy"]-p["depth5_accuracy"] for p in pair_rows], "full - depth-5 accuracy", ANALYSIS_SEED+6),
    }
    budget_curve = []
    for k in range(N+1):
        block_diffs = []
        values = {method: {"correct": 0, "resolved": 0} for method in ("target","random")}
        for pair_id, members in sorted(grouped.items()):
            pair_correct = {}
            for method in ("target","random"):
                total_correct = total_resolved = 0
                for case in members:
                    trace = results[case["id"]]["traces"][method]
                    total_correct += int(trace["pred"][k] == case["gold"])
                    total_resolved += int(trace["resolved"][k])
                values[method]["correct"] += total_correct
                values[method]["resolved"] += total_resolved
                pair_correct[method] = total_correct / 2
            block_diffs.append(pair_correct["target"] - pair_correct["random"])
        for method in ("target","random"):
            values[method]["accuracy"] = values[method]["correct"] / (2*PAIRS)
            values[method]["resolved_coverage"] = values[method]["resolved"] / (2*PAIRS)
        budget_curve.append({"budget": k, "target": values["target"], "random": values["random"],
                             "target_minus_random_accuracy_pair_bootstrap_95ci": bootstrap_ci(block_diffs, ANALYSIS_SEED+100+k)})
    full_correct = sum(results[c["id"]]["fixed"][0] == c["gold"] for c in cases)
    depth5_correct = sum(results[c["id"]]["fixed"][1] == c["gold"] for c in cases)
    depth3_correct = sum(results[c["id"]]["fixed"][2] == c["gold"] for c in cases)
    return {
        "method": "100 matched pairs: two disjoint directed Hamiltonian cycles; positive twin swaps two second-successor destinations across halves",
        "seed": BASE_SEED, "pairs": PAIRS, "cases": len(cases), "n": N,
        "directed_indegree_outdegree_each": 2, "positive_distance_min": 4,
        "full_accuracy": {"correct": full_correct, "denominator": len(cases), "accuracy": full_correct/len(cases)},
        "depth5_accuracy": {"correct": depth5_correct, "denominator": len(cases), "accuracy": depth5_correct/len(cases)},
        "depth3_accuracy": {"correct": depth3_correct, "denominator": len(cases), "accuracy": depth3_correct/len(cases)},
        "certificate_policy": {"unit": "outgoing vertex-list observations",
            "target": "FIFO from source frontier, then lowest unobserved index",
            "random": "case-specific uniform permutation shared by twins",
            "resolved": "path found or reachable frontier exhausted"},
        "target_vs_random": arm_summary, "paired_comparisons": comparisons,
        "budget_curve": budget_curve, "pair_rows": pair_rows,
        "construction_metadata": metadata, "analysis_seed": ANALYSIS_SEED,
    }


def save_json(path, value):
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False), encoding="utf-8", newline="\n")


def main():
    OUT.mkdir(exist_ok=False)
    cases, metadata = [], []
    for i in range(PAIRS):
        pair, meta = make_pair(i, BASE_SEED+i)
        cases.extend(pair)
        metadata.append(meta)
    structural_errors = [(case["id"], error) for case in cases for error in validate_graph(case)]
    if structural_errors:
        raise AssertionError(f"Pre-Core structural validation failed: {structural_errors[:10]}")
    if len({tuple(tuple(x) for x in c["edges"]) for c in cases}) != 2*PAIRS:
        raise AssertionError("Duplicate graph instances")
    for members in (cases[i:i+2] for i in range(0, len(cases), 2)):
        by_gold = {c["gold"]: c for c in members}
        neg, pos = by_gold[0], by_gold[1]
        if neg["order"] != pos["order"] or neg["tie"] != pos["tie"]:
            raise AssertionError("Twin adjacency acquisition order mismatch")
        if neg["edges"][0] != pos["edges"][0] or neg["edges"][1] != pos["edges"][1]:
            raise AssertionError("A or B outgoing row changed")
        if sum(neg["edges"][i] != pos["edges"][i] for i in range(N)) != 2:
            raise AssertionError("Expected exactly two changed second-successor rows")

    warm = []
    for i in range(5):
        pair, _ = make_pair(10_000+i, BASE_SEED+100_000+i)
        warm.extend(pair)
    parsed_results = {}
    with Resident(qa=False) as rt:
        compiled = rt.call("compile_routine", dict(className=CLASS, title="Inference transfer",
            description="Directed closure and weighted binary evidence", inputType="int[]",
            outputType="java.lang.String[]",
            body=(HERE/"Decision.java.body").read_text(encoding="utf-8-sig"),
            imports=[], sharedOperations=[], resumable=False))
        if not compiled["successful"]:
            raise RuntimeError(compiled)
        rt.restart()
        environment = dict(rt.provenance)
        environment["resources_before"] = rt.call("get_system_resources")
        save_json(OUT/"environment.json", environment)
        with (OUT/"cases.jsonl").open("x", encoding="utf-8", newline="\n") as case_file, \
             (OUT/"core.jsonl").open("x", encoding="utf-8", newline="\n") as core_file:
            for case in cases:
                case_file.write(json.dumps(case, ensure_ascii=False)+"\n")
            for i, case in enumerate(warm+cases):
                run, wall_ms = rt.run(CLASS, pack(case), caller_id="v5-degree", timeout_ms=120_000)
                if run["exception"] or run["input"] != pack(case):
                    raise AssertionError(f"Run failed or input mismatch: {run['id']}")
                core_file.write(json.dumps({"id":case["id"],"pair_id":case["pair_id"],
                    "warmup":i<len(warm),"run":run,"wall_ms":wall_ms},ensure_ascii=False)+"\n")
                parsed = parse_core(run)
                if i >= len(warm):
                    errors = validate_core(case, parsed)
                    if errors:
                        raise AssertionError(f"{case['id']}: {errors}")
                    parsed_results[case["id"]] = parsed
                if (i+1) % 40 == 0:
                    rt.verify(run, timeout=60)
        environment["resources_after"] = rt.call("get_system_resources")
        environment["compiled_routine"] = compiled
        save_json(OUT/"environment.json", environment)
        root = rt.root
    with sqlite3.connect((root/"escoria.db").as_uri()+"?mode=ro", uri=True) as db:
        db.row_factory = sqlite3.Row
        db_rows = [dict(x) for x in db.execute("SELECT * FROM runs ORDER BY started_at,id")]
    with (OUT/"sqlite_runs.jsonl").open("x", encoding="utf-8", newline="\n") as f:
        for row in db_rows:
            f.write(json.dumps(row,ensure_ascii=False)+"\n")
    records = [json.loads(x) for x in (OUT/"core.jsonl").read_text(encoding="utf-8").splitlines()]
    stored = {r["id"]:r for r in db_rows}
    for record in records:
        run = record["run"]
        row = stored.get(run["id"])
        if not row or not row["finished_at"] or row["exception"]:
            raise AssertionError(f"Unfinished/missing Run {run['id']}")
        if row["operation_class"] != CLASS or json.loads(row["input"]) != run["input"] or json.loads(row["output"]) != run["output"]:
            raise AssertionError(f"SQLite mismatch {run['id']}")
    if len(records) != 210 or len(db_rows) != 210 or len(stored) != len(records):
        raise AssertionError(f"Expected 210 top-level and persisted Runs: {len(records)}, {len(db_rows)}")
    summary = summarize(cases, parsed_results, metadata)
    save_json(OUT/"summary.json", summary)
    hashes = {p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(OUT.iterdir()) if p.is_file() and p.name!="verification.json"}
    save_json(OUT/"verification.json", {"top_level_calls":len(records),"persisted_runs":len(db_rows),
        "warmups":len(warm),"cases":len(cases),"structure_errors":0,"sqlite_reconciled":True,
        "files_sha256":hashes})
    print(json.dumps({k:v for k,v in summary.items() if k not in ("pair_rows","construction_metadata")},indent=2))


if __name__ == "__main__":
    main()
