"""Frozen 6x6 assignment comparison against an exhaustive permutation oracle."""
from __future__ import annotations

import csv
import itertools
import json
import math
import random
import statistics
from pathlib import Path
from typing import Any

WEIGHTED = "escoria.operations.matching.WeightedMatch"
GREEDY = "escoria.operations.matching.GreedyWeightedMatch"
N = 6
CASES = 80
SEED = 2026122701
BOOTSTRAPS = 10_000


def _oracle(matrix: list[list[int]]) -> tuple[int, tuple[int, ...]]:
    """Independent exact optimum for complete square matrices (6! candidates)."""
    best_weight = -1
    best_permutation: tuple[int, ...] | None = None
    for permutation in itertools.permutations(range(len(matrix))):
        total = sum(matrix[i][permutation[i]] for i in range(len(matrix)))
        if total > best_weight:
            best_weight = total
            best_permutation = permutation
    assert best_permutation is not None
    return best_weight, best_permutation


def _validate(output: dict[str, Any], matrix: list[list[int]], left: list[str], right: list[str], expected: int) -> dict[str, Any]:
    matches = output.get("matches")
    if not isinstance(matches, list):
        raise AssertionError("Result matches must be a list")
    seen_left: set[str] = set()
    seen_right: set[str] = set()
    selected_sum = 0
    for pair in matches:
        l, r = pair.get("left"), pair.get("right")
        if l not in left or r not in right:
            raise AssertionError(f"Unknown assignment endpoint: {pair}")
        if l in seen_left or r in seen_right:
            raise AssertionError(f"Assignment is not one-to-one: {pair}")
        seen_left.add(l)
        seen_right.add(r)
        weight = matrix[left.index(l)][right.index(r)]
        if float(pair.get("weight")) != float(weight):
            raise AssertionError(f"Returned pair weight disagrees with input matrix: {pair}")
        selected_sum += weight
    if len(matches) != N or seen_left != set(left) or seen_right != set(right):
        raise AssertionError("Positive complete matrix must yield a perfect assignment")
    if float(output.get("totalWeight")) != float(selected_sum):
        raise AssertionError("Reported totalWeight differs from independently summed pair weights")
    unmatched_left = output.get("unmatchedLeft", [])
    unmatched_right = output.get("unmatchedRight", [])
    if unmatched_left or unmatched_right:
        raise AssertionError("Perfect assignment unexpectedly reports unmatched items")
    return {"weight": selected_sum, "optimal": selected_sum == expected, "matches": matches}


def _wilson(successes: int, n: int) -> list[float]:
    z = 1.959963984540054
    p = successes / n
    denominator = 1 + z * z / n
    center = (p + z * z / (2 * n)) / denominator
    half = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / denominator
    return [max(0.0, center - half), min(1.0, center + half)]


def _bootstrap_ci(values: list[float], rng: random.Random, statistic=statistics.mean) -> list[float]:
    samples = sorted(statistic(rng.choices(values, k=len(values))) for _ in range(BOOTSTRAPS))
    return [samples[int(0.025 * BOOTSTRAPS)], samples[min(BOOTSTRAPS - 1, int(0.975 * BOOTSTRAPS))]]


def _percentile(values: list[float], probability: float) -> float:
    ordered = sorted(values)
    position = (len(ordered) - 1) * probability
    lower = math.floor(position)
    upper = math.ceil(position)
    if lower == upper:
        return ordered[lower]
    return ordered[lower] * (upper - position) + ordered[upper] * (position - lower)


def _latency(values: list[float]) -> dict[str, float]:
    q1, median, q3 = (_percentile(values, q) for q in (0.25, 0.5, 0.75))
    return {
        "median_ms": median,
        "iqr_ms": q3 - q1,
        "p95_ms": _percentile(values, 0.95),
        "mean_ms": statistics.mean(values),
    }


def _exact_mcnemar(b: int, c: int) -> float:
    """Two-sided exact binomial test conditional on the discordant paired cases."""
    n = b + c
    if n == 0:
        return 1.0
    tail = sum(math.comb(n, k) for k in range(min(b, c) + 1)) / (2 ** n)
    return min(1.0, 2 * tail)


def _resident_result(resident: Any, operation: str, input_value: dict[str, Any]) -> dict[str, Any]:
    """Accept the parent runner contract: resident.run(op, input) -> dict."""
    result = resident.run(operation, input_value)
    if not isinstance(result, dict) or "output" not in result or "run_id" not in result or "ms" not in result:
        raise TypeError("resident.run must return {'output', 'run_id', 'ms'}")
    return result


def execute(resident: Any, outdir: str | Path) -> dict[str, Any]:
    """Run the frozen paired experiment; no data-dependent tuning or trap injection."""
    outdir = Path(outdir)
    outdir.mkdir(parents=True, exist_ok=True)
    rng = random.Random(SEED)
    left = [f"L{i}" for i in range(N)]
    right = [f"R{i}" for i in range(N)]

    # Warmups are separate and excluded from every estimate.
    warm_matrix = [[1 + ((i * N + j) % 100) for j in range(N)] for i in range(N)]
    warm_input = {
        "leftItems": left,
        "rightItems": right,
        "weights": [
            {"left": left[i], "right": right[j], "weight": warm_matrix[i][j]}
            for i in range(N) for j in range(N)
        ],
    }
    warmups = []
    for repetition in range(5):
        for operation in (WEIGHTED, GREEDY):
            result = _resident_result(resident, operation, warm_input)
            checked = _validate(result["output"], warm_matrix, left, right, _oracle(warm_matrix)[0])
            warmups.append({"operation": operation, "run_id": result["run_id"], "ms": result["ms"], "weight": checked["weight"]})

    cases = []
    unit_rows = []
    paired_gaps = []
    by_operation: dict[str, list[dict[str, Any]]] = {WEIGHTED: [], GREEDY: []}
    for index in range(CASES):
        matrix = [[rng.randint(1, 100) for _ in range(N)] for _ in range(N)]
        optimum, oracle_permutation = _oracle(matrix)
        if not N <= optimum <= 100 * N:
            raise AssertionError(f"Oracle optimum outside positive-weight bounds: {optimum}")
        input_value = {
            "leftItems": left,
            "rightItems": right,
            "weights": [
                {"left": left[i], "right": right[j], "weight": matrix[i][j]}
                for i in range(N) for j in range(N)
            ],
        }
        order = [WEIGHTED, GREEDY]
        rng.shuffle(order)
        case_id = f"assignment6_iid_{index:03d}"
        results = {}
        for operation in order:
            result = _resident_result(resident, operation, input_value)
            checked = _validate(result["output"], matrix, left, right, optimum)
            row = {
                "case_id": case_id,
                "operation": operation,
                "run_id": result["run_id"],
                "ms": float(result["ms"]),
                "weight": checked["weight"],
                "optimal": int(checked["optimal"]),
                "relative_gap": (optimum - checked["weight"]) / optimum,
            }
            results[operation] = {"run": result, "checked": checked, "row": row}
            by_operation[operation].append(row)
            unit_rows.append(row)
        paired_gaps.append(results[GREEDY]["row"]["relative_gap"] - results[WEIGHTED]["row"]["relative_gap"])
        cases.append({
            "case_id": case_id,
            "matrix": matrix,
            "input": input_value,
            "oracle": {"weight": optimum, "permutation": list(oracle_permutation)},
            "arm_order": order,
            "arms": {
                operation: {
                    "run_id": results[operation]["run"]["run_id"],
                    "ms": float(results[operation]["run"]["ms"]),
                    "output": results[operation]["run"]["output"],
                    "validation": results[operation]["checked"],
                }
                for operation in (WEIGHTED, GREEDY)
            },
        })

    for row in unit_rows:
        row["relative_gap"] = round(row["relative_gap"], 10)
        row["ms"] = round(row["ms"], 6)
    with (outdir / "cases.json").open("w", encoding="utf-8", newline="\n") as stream:
        json.dump({"seed": SEED, "n": N, "cases": cases}, stream, indent=2, ensure_ascii=False)
        stream.write("\n")
    with (outdir / "warmups.json").open("w", encoding="utf-8", newline="\n") as stream:
        json.dump(warmups, stream, indent=2, ensure_ascii=False)
        stream.write("\n")
    with (outdir / "units.csv").open("w", encoding="utf-8", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=["case_id", "operation", "run_id", "ms", "weight", "optimal", "relative_gap"])
        writer.writeheader()
        writer.writerows(unit_rows)

    stats = {}
    boot_rng = random.Random(SEED + 1)
    for operation in (WEIGHTED, GREEDY):
        rows = by_operation[operation]
        optimal_count = sum(row["optimal"] for row in rows)
        gaps = [row["relative_gap"] for row in rows]
        latencies = [row["ms"] for row in rows]
        stats[operation] = {
            "n": len(rows),
            "optimal_count": optimal_count,
            "optimal_rate": optimal_count / len(rows),
            "optimal_rate_wilson_95ci": _wilson(optimal_count, len(rows)),
            "mean_relative_gap": statistics.mean(gaps),
            "mean_relative_gap_bootstrap_95ci": _bootstrap_ci(gaps, boot_rng),
            "client_wall_latency": _latency(latencies),
            "median_latency_bootstrap_95ci": _bootstrap_ci(latencies, boot_rng, statistics.median),
        }
    weighted_by_case = {row["case_id"]: row for row in by_operation[WEIGHTED]}
    greedy_by_case = {row["case_id"]: row for row in by_operation[GREEDY]}
    b = sum(weighted_by_case[key]["optimal"] == 1 and greedy_by_case[key]["optimal"] == 0 for key in weighted_by_case)
    c = sum(weighted_by_case[key]["optimal"] == 0 and greedy_by_case[key]["optimal"] == 1 for key in weighted_by_case)
    summary = {
        "seed": SEED,
        "n": N,
        "cases": CASES,
        "weights": "iid discrete Uniform{1,...,100}; complete square matrices; no injected traps",
        "paired_order": "Within each case, arm order independently randomized by the preregistered PRNG stream; calls are adjacent/interleaved.",
        "paired_optimality_exact_mcnemar": {"weighted_only_correct": b, "greedy_only_correct": c, "two_sided_p": _exact_mcnemar(b, c)},
        "paired_relative_gap_difference_greedy_minus_weighted": statistics.mean(paired_gaps),
        "paired_relative_gap_difference_bootstrap_95ci": _bootstrap_ci(paired_gaps, boot_rng),
        "methods": stats,
        "checks": {"all_outputs_valid": True, "oracle": "Independent exhaustive enumeration of all 720 permutations per case."},
    }
    with (outdir / "summary.json").open("w", encoding="utf-8", newline="\n") as stream:
        json.dump(summary, stream, indent=2, ensure_ascii=False)
        stream.write("\n")
    return summary
