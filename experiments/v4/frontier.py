"""Synthetic noisy-score frontier on the actual escorIA assignment Operations."""
from __future__ import annotations

import hashlib
import itertools
import json
import math
import platform
import random
import sqlite3
import statistics
import time
from collections import Counter
from pathlib import Path

CLASS = "escoria.routines.custom.V4Frontier"
EXACT = "escoria.operations.matching.WeightedMatch"
GREEDY = "escoria.operations.matching.GreedyWeightedMatch"
SIZES = (4, 8, 16, 32)
SETTINGS = ("blind", "delta2", "delta3_5", "no_noise")
DELTA = {"blind": 0.0, "delta2": 2.0, "delta3_5": 3.5, "no_noise": None}
METHODS = ("rowmax", "greedy", "exact")
ORDERS = list(itertools.permutations(METHODS))
SEED = 2026122604
WORLDS = 60
BOOTSTRAPS = 5000

BODY = r"""
int n = Integer.parseInt(input[0]);
var left = java.util.stream.IntStream.range(0,n).mapToObj(i -> "L" + i).toList();
var right = java.util.stream.IntStream.range(0,n).mapToObj(i -> "R" + i).toList();
var rows = new java.util.ArrayList<String>();
for (int sample = 1; sample < input.length; sample++) {
    var fields = input[sample].split("\\|");
    String id = fields[0];
    String order = fields[1];
    var tokens = fields[2].split(",");
    if (tokens.length != n*n) throw new IllegalArgumentException("Expected square matrix");
    var matrix = new int[n][n];
    var edges = new java.util.ArrayList<escoria.families.PairAssignment.PairWeight>(n*n);
    for (int i=0; i<n; i++) {
        for (int j=0; j<n; j++) {
            matrix[i][j] = Integer.parseInt(tokens[i*n+j]);
            if (matrix[i][j] <= 0) throw new IllegalArgumentException("Nonpositive score");
            edges.add(new escoria.families.PairAssignment.PairWeight(left.get(i), right.get(j), matrix[i][j]));
        }
    }
    var graph = new escoria.families.PairAssignment.Input(left,right,edges);
    for (String arm : order.split(",")) {
        var choices = new int[n];
        String childId = "";
        long elapsed;
        if (arm.equals("rowmax")) {
            long start = System.nanoTime();
            for (int i=0; i<n; i++) {
                int best = 0;
                for (int j=1; j<n; j++) if (matrix[i][j] > matrix[i][best]) best = j;
                choices[i] = best;
            }
            elapsed = System.nanoTime()-start;
        } else {
            long start = System.nanoTime();
            var run = arm.equals("exact")
                ? core.run(escoria.operations.matching.WeightedMatch.class, graph)
                : core.run(escoria.operations.matching.GreedyWeightedMatch.class, graph);
            escoria.families.PairAssignment.Result result = run.await();
            elapsed = System.nanoTime()-start;
            childId = run.getId().toString();
            java.util.Arrays.fill(choices,-1);
            for (var pair : result.matches()) {
                int i = Integer.parseInt(pair.left().substring(1));
                int j = Integer.parseInt(pair.right().substring(1));
                if (choices[i] != -1) throw new IllegalStateException("Duplicate row");
                choices[i] = j;
            }
        }
        var encoded = new java.util.StringJoiner(",");
        for (int choice : choices) encoded.add(Integer.toString(choice));
        rows.add(String.join("\t",id,arm,childId,Long.toString(elapsed),encoded.toString()));
    }
}
return rows.toArray(String[]::new);
"""


def save(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


def sha(raw):
    return hashlib.sha256(raw).hexdigest()


def generate(n, world, level_index, warmup=False):
    # Seeding is independent of observed performance or scheduling.
    world_seed = SEED + n * 100000 + (1000 if warmup else 0) + world
    noise_seed = world_seed * 10 + level_index
    gold = list(range(n))
    random.Random(world_seed).shuffle(gold)
    rng = random.Random(noise_seed)
    level = SETTINGS[level_index]
    delta = DELTA[level]
    integers = []
    for i in range(n):
        for j in range(n):
            signal = int(gold[i] == j)
            raw = float(signal) if delta is None else delta * signal + rng.gauss(0, 1)
            integers.append(round(10000 * raw))
    shift = 1 - min(integers)
    weights = [w + shift for w in integers]
    return {
        "id": f"{'warm' if warmup else 'world'}_{n}_{level}_{world:02d}",
        "n": n, "world": world, "setting": level, "world_seed": world_seed,
        "noise_seed": noise_seed, "gold": gold, "shift": shift, "weights": weights,
    }


def order_cases(n):
    rng = random.Random(SEED + n)
    measured = []
    for level_index in range(len(SETTINGS)):
        orders = list(ORDERS) * (WORLDS // len(ORDERS))
        rng.shuffle(orders)
        for world, order in enumerate(orders):
            case = generate(n, world, level_index)
            case["method_order"] = order
            measured.append(case)
    rng.shuffle(measured)
    warmups = []
    for i, order in enumerate(ORDERS):
        case = generate(n, i, 1 + i % 2, warmup=True)
        case["method_order"] = order
        warmups.append(case)
    return warmups, measured


def encoded(case):
    return "|".join((case["id"], ",".join(case["method_order"]), ",".join(map(str, case["weights"]))))


def payload_from_case(case):
    n = case["n"]
    left = [f"L{i}" for i in range(n)]
    right = [f"R{j}" for j in range(n)]
    return {"leftItems": left, "rightItems": right, "weights": [
        {"left": left[i], "right": right[j], "weight": case["weights"][i*n+j]}
        for i in range(n) for j in range(n)]}


def rowmax(case):
    n, weights = case["n"], case["weights"]
    return [max(range(n), key=lambda j: weights[i*n+j]) for i in range(n)]


def objective(case, assignment):
    n, weights = case["n"], case["weights"]
    return sum(weights[i*n+j] for i, j in enumerate(assignment))


def read_children(rt, parent_id, ids):
    database = (rt.root / "escoria.db").as_uri() + "?mode=ro"
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        with sqlite3.connect(database, uri=True) as db:
            db.row_factory = sqlite3.Row
            records = {r["id"]: dict(r) for r in db.execute(
                "SELECT * FROM runs WHERE caller_id = ?", (parent_id,))}
        if set(records) == ids and all(r["finished_at"] for r in records.values()):
            return records
        time.sleep(.05)
    raise RuntimeError(f"Child persistence did not converge for {parent_id}: {len(records)}/{len(ids)}")


def run_batch(rt, cases):
    n = cases[0]["n"]
    assert all(c["n"] == n for c in cases)
    input_payload = [str(n), *(encoded(c) for c in cases)]
    parent, wall_ms = rt.run(CLASS, input_payload, caller_id="v4-frontier", timeout_ms=300000)
    if parent["exception"]:
        raise RuntimeError(parent["exception"])
    persisted_parent = rt.verify(parent)
    assert persisted_parent["input"] == input_payload and persisted_parent["checkpoint"] is None
    lines = parent["output"]
    assert len(lines) == len(cases) * len(METHODS)
    decoded = {}
    child_ids = set()
    for line in lines:
        cid, method, child_id, elapsed, choices = line.split("\t")
        assert (cid, method) not in decoded
        decoded[cid, method] = dict(child_id=child_id, ns=int(elapsed), prediction=list(map(int, choices.split(","))))
        if method != "rowmax":
            assert child_id and child_id not in child_ids
            child_ids.add(child_id)
        else:
            assert not child_id
    expected_order = [(c["id"], m) for c in cases for m in c["method_order"]]
    assert list(decoded) == expected_order
    children = read_children(rt, parent["id"], child_ids)
    rows = []
    for case in cases:
        full_input = payload_from_case(case)
        arms = {}
        for method in METHODS:
            result = decoded[case["id"], method]
            predicted = result["prediction"]
            assert len(predicted) == n and all(0 <= j < n for j in predicted)
            assert result["ns"] >= 0
            result["input_sha256"] = sha(json.dumps(full_input, separators=(",", ":"), sort_keys=True).encode())
            if method == "rowmax":
                assert predicted == rowmax(case)
            else:
                record = children[result["child_id"]]
                assert record["operation_class"] == (EXACT if method == "exact" else GREEDY)
                assert record["caller_id"] == parent["id"] and not record["exception"] and record["checkpoint"] is None
                assert json.loads(record["input"]) == full_input
                assert len(set(predicted)) == n
                output = json.loads(record["output"])
                assert not output["unmatchedLeft"] and not output["unmatchedRight"]
                assert len(output["matches"]) == n
                pairs = {(pair["left"], pair["right"]): pair["weight"] for pair in output["matches"]}
                expected = {(f"L{i}", f"R{j}"): case["weights"][i*n+j] for i, j in enumerate(predicted)}
                assert pairs == expected and output["totalWeight"] == objective(case, predicted)
                result["persisted_input_raw_sha256"] = sha(record["input"].encode("utf-8"))
                result["persisted_output_raw_sha256"] = sha(record["output"].encode("utf-8"))
                result["started_at"] = record["started_at"]
                result["finished_at"] = record["finished_at"]
            result["correct_edges"] = sum(j == g for j, g in zip(predicted, case["gold"]))
            result["edge_accuracy"] = result["correct_edges"] / n
            result["whole_recovery"] = predicted == case["gold"]
            result["collisions"] = n - len(set(predicted))
            result["objective"] = objective(case, predicted)
            arms[method] = result
        assert arms["exact"]["objective"] >= arms["greedy"]["objective"]
        if n == 4:
            assert arms["exact"]["objective"] == max(objective(case, p) for p in itertools.permutations(range(n)))
        row = {k: v for k,v in case.items() if k != "weights"}
        row.update(matrix_sha256=sha(",".join(map(str, case["weights"])).encode()),
                   parent_id=parent["id"], arms=arms)
        rows.append(row)
    batch = {"id": parent["id"], "wall_ms": wall_ms, "n": n, "cases": [c["id"] for c in cases],
             "parent_input_sha256": sha(json.dumps(input_payload, separators=(",", ":")).encode()),
             "child_count": len(children), "started_at": persisted_parent["started_at"],
             "finished_at": persisted_parent["finished_at"]}
    return rows, batch


def quantile(values, q):
    values = sorted(values)
    position = q * (len(values)-1)
    lo = int(position)
    return values[lo] + (values[min(lo+1, len(values)-1)]-values[lo])*(position-lo)


def bootstrap_mean(values, rng):
    n = len(values)
    means = [sum(rng.choices(values,k=n))/n for _ in range(BOOTSTRAPS)]
    return [quantile(means,.025), quantile(means,.975)]


def sign_flip_p(counts):
    # Exact randomization distribution of the integer edge-count differences.
    distribution = {0: 1}
    for difference in counts:
        next_distribution = Counter()
        for value, frequency in distribution.items():
            next_distribution[value+difference] += frequency
            next_distribution[value-difference] += frequency
        distribution = next_distribution
    threshold = abs(sum(counts))
    return sum(f for v,f in distribution.items() if abs(v) >= threshold) / 2**len(counts)


def latency(ns):
    ms = [v/1e6 for v in ns]
    return {"median_ms": quantile(ms,.5), "iqr_ms": quantile(ms,.75)-quantile(ms,.25),
            "p95_ms": quantile(ms,.95), "mean_ms": statistics.mean(ms)}


def summarize(rows):
    summaries, tests = [], []
    rng = random.Random(SEED + 99)
    for n in SIZES:
        for setting in SETTINGS:
            cell = [r for r in rows if r["n"] == n and r["setting"] == setting]
            assert len(cell) == WORLDS
            arms = {}
            for method in METHODS:
                records = [r["arms"][method] for r in cell]
                accuracies = [r["edge_accuracy"] for r in records]
                arms[method] = {
                    "mean_edge_accuracy": statistics.mean(accuracies),
                    "bootstrap_95ci": bootstrap_mean(accuracies, rng),
                    "whole_recovery_count": sum(r["whole_recovery"] for r in records),
                    "mean_collisions": statistics.mean(r["collisions"] for r in records),
                    "latency": latency([r["ns"] for r in records]),
                }
            paired = {}
            for first, second in (("greedy","rowmax"),("exact","rowmax"),("exact","greedy")):
                counts = [r["arms"][first]["correct_edges"] - r["arms"][second]["correct_edges"] for r in cell]
                diffs = [c/n for c in counts]
                test = {"difference_mean_edge_accuracy": statistics.mean(diffs),
                        "paired_bootstrap_95ci": bootstrap_mean(diffs, rng),
                        "sign_flip_p": sign_flip_p(counts),
                        "first_better": sum(d>0 for d in diffs), "second_better": sum(d<0 for d in diffs),
                        "ties": sum(d==0 for d in diffs)}
                paired[first+"_minus_"+second] = test
                tests.append(test)
            summaries.append({"n": n, "setting": setting, "delta": DELTA[setting],
                              "n_worlds": len(cell), "arms": arms, "paired": paired})
    previous = 0.0
    for rank, test in enumerate(sorted(tests,key=lambda t:t["sign_flip_p"])):
        previous = max(previous, min(1.0, (len(tests)-rank)*test["sign_flip_p"]))
        test["holm_p_across_cells_and_comparisons"] = previous

    frontiers = {}
    for n in SIZES:
        cells = [row for row in summaries if row["n"] == n]
        frontiers[str(n)] = {}
        for method in METHODS:
            attained = [c["setting"] for c in cells if c["arms"][method]["mean_edge_accuracy"] >= .9]
            supported = [c["setting"] for c in cells if c["arms"][method]["bootstrap_95ci"][0] >= .9]
            frontiers[str(n)][method] = {
                "weakest_tested_setting_mean_ge_90pct": attained[0] if attained else None,
                "weakest_tested_setting_lower_ci_ge_90pct": supported[0] if supported else None,
                "settings_attaining_mean_threshold": attained, "settings_attaining_lower_ci_threshold": supported,
            }
    return {"n_cases": len(rows), "cells": summaries, "frontiers": frontiers,
            "primary_endpoint": "mean fraction of hidden true edges recovered per world",
            "interpretation": "Discrete tested settings, not interpolated thresholds; bootstrap over independent worlds within cells. Across settings gold permutations repeat while Gaussian noises are independent."}


def execute(rt, out):
    """Compile and run the real resident Routine. rt must be an active v3 Resident."""
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    metadata = {
        "seed": SEED, "worlds_per_cell": WORLDS, "sizes": list(SIZES), "level_order": list(SETTINGS),
        "delta": DELTA, "python_version": platform.python_version(),
        "routine_class": CLASS, "routine_body": BODY, "routine_body_sha256": sha(BODY.encode()),
        "driver_sha256": sha(Path(__file__).read_bytes()), "bootstrap_iterations": BOOTSTRAPS,
    }
    save(out/"frontier_manifest.json", metadata)
    compiled = rt.call("compile_routine", dict(
        className=CLASS, title="V4 score capability frontier",
        description="Paired batch of independent selection and two assignment operations",
        inputType="java.lang.String[]", outputType="java.lang.String[]",
        resumable=False, imports=[], sharedOperations=[], body=BODY))
    save(out/"frontier_compile.json", compiled)
    if not compiled["successful"]:
        raise RuntimeError(compiled)
    rt.restart()
    classes = list((rt.root/"classes").rglob("*V4Frontier*.class"))
    assert classes
    metadata["class_sha256"] = {str(c.relative_to(rt.root)): sha(c.read_bytes()) for c in classes}
    save(out/"frontier_manifest.json", metadata)
    all_rows, warm_rows, batches = [], [], []
    with (out/"frontier_rows.jsonl").open("w",encoding="utf-8") as file:
        for n in SIZES:
            warm, measured = order_cases(n)
            warm_result, batch = run_batch(rt, warm)
            warm_rows.extend(warm_result)
            batches.append(batch)
            for start in range(0,len(measured),20):
                rows, batch = run_batch(rt, measured[start:start+20])
                all_rows.extend(rows)
                batches.append(batch)
                for row in rows:
                    print(json.dumps(row,separators=(",",":")),file=file)
                file.flush()
            print(f"Frontier n={n}: {len(measured)} measured and {len(warm)} warmup worlds",flush=True)
    save(out/"frontier_warmups.json",warm_rows)
    save(out/"frontier_batches.json",batches)
    assert len(all_rows) == len(SIZES)*len(SETTINGS)*WORLDS
    assert len(warm_rows) == len(SIZES)*len(ORDERS)
    child_uuids = [r["arms"][m]["child_id"] for r in all_rows+warm_rows for m in ("exact","greedy")]
    assert len(child_uuids)==len(set(child_uuids))
    summary = summarize(all_rows)
    summary.update(warmup_worlds=len(warm_rows), persisted_child_runs=len(child_uuids),
                   batch_runs=len(batches), all_inputs_and_outputs_reconciled=True)
    save(out/"frontier_summary.json",summary)
    return summary
