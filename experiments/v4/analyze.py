"""Offline analysis of frozen v4 natural correspondence blocks."""
from __future__ import annotations

import math
import random
import statistics
from collections import Counter
from typing import Any, Callable

BLOCK_SIZE = 8
BOOTSTRAP_DRAWS = 10_000
SIGN_FLIP_DRAWS = 49_999
ANALYSIS_SEED = 2026122804
FIXED_ARMS = tuple(
    f"{prefix}_{method}"
    for prefix in ("short", "long", "lexical", "invalid")
    for method in ("exact", "greedy", "local")
)
TRACE_ARMS = tuple(f"{method}{budget}" for method in ("target", "random") for budget in range(9))
ALL_ARMS = set(FIXED_ARMS + TRACE_ARMS)


def _quantile(values: list[float], probability: float) -> float:
    ordered = sorted(values)
    position = (len(ordered) - 1) * probability
    lower = math.floor(position)
    upper = math.ceil(position)
    if lower == upper:
        return ordered[lower]
    return ordered[lower] * (upper - position) + ordered[upper] * (position - lower)


def _accuracy(gold: list[int], prediction: list[int]) -> float:
    return sum(actual == predicted for actual, predicted in zip(gold, prediction)) / BLOCK_SIZE


def _bootstrap_mean_ci(values: list[float], rng: random.Random) -> list[float]:
    draws = sorted(statistics.mean(rng.choices(values, k=len(values))) for _ in range(BOOTSTRAP_DRAWS))
    return [draws[int(0.025 * BOOTSTRAP_DRAWS)], draws[int(0.975 * BOOTSTRAP_DRAWS)]]


def _bootstrap_mean_lower95(values: list[float], rng: random.Random) -> float:
    draws = sorted(statistics.mean(rng.choices(values, k=len(values))) for _ in range(BOOTSTRAP_DRAWS))
    return draws[int(0.05 * BOOTSTRAP_DRAWS)]


def _sign_flip_p(values: list[float], rng: random.Random) -> float:
    observed = abs(sum(values))
    if observed <= 1e-15:
        return 1.0
    extreme = 0
    for _ in range(SIGN_FLIP_DRAWS):
        candidate = abs(sum(value if rng.getrandbits(1) else -value for value in values))
        if candidate >= observed - 1e-15:
            extreme += 1
    return (extreme + 1) / (SIGN_FLIP_DRAWS + 1)


def _holm(p_values: dict[str, float]) -> dict[str, float]:
    ordered = sorted(p_values.items(), key=lambda item: (item[1], item[0]))
    adjusted: dict[str, float] = {}
    running = 0.0
    count = len(ordered)
    for rank, (name, p_value) in enumerate(ordered):
        running = max(running, min(1.0, (count - rank) * p_value))
        adjusted[name] = running
    return adjusted


def _paired_summary(
    left: list[float], right: list[float], bootstrap_rng: random.Random, sign_rng: random.Random
) -> dict[str, Any]:
    if len(left) != len(right):
        raise ValueError("Paired comparisons must have the same number of blocks")
    differences = [a - b for a, b in zip(left, right)]
    wins = sum(d > 1e-15 for d in differences)
    losses = sum(d < -1e-15 for d in differences)
    ties = len(differences) - wins - losses
    return {
        "n_blocks": len(differences),
        "left_minus_right_mean": statistics.mean(differences),
        "paired_block_bootstrap_95ci": _bootstrap_mean_ci(differences, bootstrap_rng),
        "two_sided_block_sign_flip_p": _sign_flip_p(differences, sign_rng),
        "block_wins": wins,
        "block_losses": losses,
        "block_ties": ties,
        "differences": differences,
    }


def _arm_summary(
    records: list[dict[str, Any]], golds: list[list[int]], bootstrap_rng: random.Random
) -> dict[str, Any]:
    accuracies = [_accuracy(gold, record["pred"]) for gold, record in zip(golds, records)]
    correct = sum(sum(a == b for a, b in zip(gold, record["pred"])) for gold, record in zip(golds, records))
    wins = sum(accuracy >= 1.0 - 1e-15 for accuracy in accuracies)
    times = [float(record["ms"]) for record in records]
    return {
        "n_blocks": len(records),
        "correct_identities": correct,
        "identity_denominator": BLOCK_SIZE * len(records),
        "mean_identity_accuracy": statistics.mean(accuracies),
        "mean_identity_accuracy_block_bootstrap_95ci": _bootstrap_mean_ci(accuracies, bootstrap_rng),
        "perfect_blocks": wins,
        "perfect_block_rate": wins / len(records),
        "block_accuracies": accuracies,
        "timing_ms": {
            "n": len(times),
            "min": min(times),
            "q25": _quantile(times, 0.25),
            "median": statistics.median(times),
            "q75": _quantile(times, 0.75),
            "iqr": _quantile(times, 0.75) - _quantile(times, 0.25),
            "p90": _quantile(times, 0.90),
            "p95": _quantile(times, 0.95),
            "max": max(times),
            "mean": statistics.mean(times),
            "population_sd": statistics.pstdev(times),
        },
    }


def _identity_pair_outcomes(
    golds: list[list[int]], left: list[list[int]], right: list[list[int]]
) -> dict[str, int]:
    wins = losses = ties = 0
    for gold, a, b in zip(golds, left, right):
        for actual, pred_a, pred_b in zip(gold, a, b):
            a_ok, b_ok = pred_a == actual, pred_b == actual
            if a_ok and not b_ok:
                wins += 1
            elif b_ok and not a_ok:
                losses += 1
            else:
                ties += 1
    return {"left_only_correct_identities": wins, "right_only_correct_identities": losses, "identity_ties": ties}


def _taxonomy(golds: list[list[int]], predictions: list[list[int]]) -> dict[str, int]:
    counts = Counter()
    for gold, prediction in zip(golds, predictions):
        gold_set, predicted_set = set(gold), set(prediction)
        for actual, predicted in zip(gold, prediction):
            if predicted == actual:
                counts["correct"] += 1
            elif predicted in gold_set:
                counts["wrongly_assigned_another_gold_target"] += 1
            else:
                counts["wrongly_assigned_non_gold_target"] += 1
        counts["duplicate_prediction_excess"] += BLOCK_SIZE - len(predicted_set)
        counts["unclaimed_distinct_gold_targets"] += len(gold_set - predicted_set)
    return dict(counts)


def _trace_curve(
    indexed: list[dict[str, dict[str, Any]]], golds: list[list[int]], trace: str, bootstrap_rng: random.Random
) -> dict[str, Any]:
    curves = []
    for budget in range(9):
        arm = f"{trace}{budget}"
        accuracy = [_accuracy(gold, block[arm]["pred"]) for gold, block in zip(golds, indexed)]
        correct = sum(sum(a == b for a, b in zip(gold, block[arm]["pred"])) for gold, block in zip(golds, indexed))
        curves.append({
            "budget": budget,
            "correct_identities": correct,
            "identity_denominator": BLOCK_SIZE * len(indexed),
            "mean_identity_accuracy": statistics.mean(accuracy),
            "block_bootstrap_95ci": _bootstrap_mean_ci(accuracy, bootstrap_rng),
            "block_accuracies": accuracy,
        })
    area_by_block = []
    for block_index in range(len(indexed)):
        area = sum((curves[b]["block_accuracies"][block_index] + curves[b + 1]["block_accuracies"][block_index]) / 2 for b in range(8)) / 8
        area_by_block.append(area)
    transitions = []
    for budget in range(1, 9):
        gained = regressed = retained_correct = retained_incorrect = changed = 0
        queried_changed = collateral_changed = 0
        queried_gained = queried_regressed = collateral_gained = collateral_regressed = 0
        affected_blocks = blocks_with_gain = blocks_with_regression = 0
        acquired_indices = []
        for gold, block in zip(golds, indexed):
            previous_row = block[f"{trace}{budget - 1}"]
            current_row = block[f"{trace}{budget}"]
            previous, current = previous_row["pred"], current_row["pred"]
            acquire = current_row.get("acquire")
            if not isinstance(acquire, dict) or type(acquire.get("index")) is not int or not 0 <= acquire["index"] < BLOCK_SIZE:
                raise ValueError(f"{trace}{budget} requires acquire.index in 0..7")
            acquired = acquire["index"]
            acquired_indices.append(acquired)
            block_gain = block_regression = 0
            block_changed = False
            for row_index, (actual, before, after) in enumerate(zip(gold, previous, current)):
                before_ok, after_ok = before == actual, after == actual
                did_change = before != after
                changed += int(did_change)
                block_changed |= did_change
                if row_index == acquired:
                    queried_changed += int(did_change)
                else:
                    collateral_changed += int(did_change)
                if not before_ok and after_ok:
                    gained += 1
                    block_gain += 1
                    if row_index == acquired:
                        queried_gained += 1
                    else:
                        collateral_gained += 1
                elif before_ok and not after_ok:
                    regressed += 1
                    block_regression += 1
                    if row_index == acquired:
                        queried_regressed += 1
                    else:
                        collateral_regressed += 1
                elif before_ok:
                    retained_correct += 1
                else:
                    retained_incorrect += 1
            affected_blocks += int(block_changed)
            blocks_with_gain += int(block_gain > 0)
            blocks_with_regression += int(block_regression > 0)
        transitions.append({
            "from_budget": budget - 1,
            "to_budget": budget,
            "acquired_row_index_counts": {str(i): acquired_indices.count(i) for i in range(BLOCK_SIZE)},
            "identity_gains": gained,
            "identity_regressions": regressed,
            "queried_row_gains": queried_gained,
            "queried_row_regressions": queried_regressed,
            "collateral_row_gains": collateral_gained,
            "collateral_row_regressions": collateral_regressed,
            "retained_correct_identities": retained_correct,
            "retained_incorrect_identities": retained_incorrect,
            "assignment_rows_changed": changed,
            "queried_assignment_rows_changed": queried_changed,
            "collateral_assignment_rows_changed": collateral_changed,
            "mean_assignment_rows_changed_per_block": changed / len(indexed),
            "mean_collateral_rows_changed_per_block": collateral_changed / len(indexed),
            "blocks_with_any_assignment_change": affected_blocks,
            "blocks_with_any_gain": blocks_with_gain,
            "blocks_with_any_regression": blocks_with_regression,
        })
    return {
        "accuracy_curve": [{k: v for k, v in point.items() if k != "block_accuracies"} for point in curves],
        "normalized_trapezoid_auc_by_block": area_by_block,
        "mean_normalized_trapezoid_auc": statistics.mean(area_by_block),
        "auc_block_bootstrap_95ci": _bootstrap_mean_ci(area_by_block, bootstrap_rng),
        "transitions": transitions,
    }


def analyze(blocks: list[dict[str, Any]]) -> dict[str, Any]:
    """Analyze precomputed block predictions; this function performs no inference calls."""
    if not isinstance(blocks, list) or not blocks:
        raise ValueError("blocks must be a non-empty list")
    boot = random.Random(ANALYSIS_SEED)
    signs = random.Random(ANALYSIS_SEED + 1)
    indexed: list[dict[str, dict[str, Any]]] = []
    golds: list[list[int]] = []
    invalid_golds: list[list[int]] = []
    block_ids: list[str] = []
    for index, block in enumerate(blocks):
        gold = block.get("gold")
        if not isinstance(gold, list) or len(gold) != BLOCK_SIZE or any(type(x) is not int or not 0 <= x < BLOCK_SIZE for x in gold):
            raise ValueError(f"block {index}: gold must be eight integer candidate indices")
        if sorted(gold) != list(range(BLOCK_SIZE)):
            raise ValueError(f"block {index}: valid natural gold must be a permutation of 0..7")
        rows = block.get("rows")
        if not isinstance(rows, list):
            raise ValueError(f"block {index}: rows must be a list")
        by_arm: dict[str, dict[str, Any]] = {}
        for row in rows:
            if not isinstance(row, dict):
                raise ValueError(f"block {index}: row must be an object")
            arm, pred, ms, run_id = row.get("arm"), row.get("pred"), row.get("ms"), row.get("run_id")
            if arm not in ALL_ARMS:
                raise ValueError(f"block {index}: unknown arm {arm!r}")
            if arm in by_arm:
                raise ValueError(f"block {index}: duplicate arm {arm}")
            if not isinstance(pred, list) or len(pred) != BLOCK_SIZE or any(type(x) is not int or not 0 <= x < BLOCK_SIZE for x in pred):
                raise ValueError(f"block {index}, {arm}: pred must be eight candidate indices")
            if not isinstance(ms, (int, float)) or not math.isfinite(ms) or ms < 0:
                raise ValueError(f"block {index}, {arm}: ms must be finite and nonnegative")
            if not isinstance(run_id, str) or not run_id:
                raise ValueError(f"block {index}, {arm}: run_id must be a nonempty string")
            if arm.startswith(("target", "random")) and arm[-1] != "0":
                acquire = row.get("acquire")
                if not isinstance(acquire, dict) or type(acquire.get("index")) is not int or not 0 <= acquire["index"] < BLOCK_SIZE:
                    raise ValueError(f"block {index}, {arm}: acquire.index must be an integer in 0..7")
            by_arm[arm] = row
        for trace in ("target", "random"):
            acquired_indices = [by_arm[f"{trace}{budget}"].get("acquire", {}).get("index") for budget in range(1, 9)]
            if len(set(acquired_indices)) != BLOCK_SIZE:
                raise ValueError(f"block {index}: {trace} acquisition indices must visit each row once")
        missing = ALL_ARMS - set(by_arm)
        if missing:
            raise ValueError(f"block {index}: missing arms {sorted(missing)}")
        indexed.append(by_arm)
        golds.append(gold)
        invalid_golds.append(gold[:6] + gold[:2])
        block_ids.append(str(block.get("block_id", index)))

    records = {arm: [block[arm] for block in indexed] for arm in sorted(ALL_ARMS)}
    summaries = {arm: _arm_summary(records[arm], invalid_golds if arm.startswith("invalid_") else golds, boot) for arm in sorted(ALL_ARMS)}
    comparisons: dict[str, Any] = {}

    def compare(name: str, left_arm: str, right_arm: str, left_gold: list[list[int]] | None = None, right_gold: list[list[int]] | None = None) -> dict[str, Any]:
        lg, rg = left_gold or golds, right_gold or golds
        left = summaries[left_arm]["block_accuracies"]
        right = summaries[right_arm]["block_accuracies"]
        result = _paired_summary(left, right, boot, signs)
        result.update({
            "left_arm": left_arm,
            "right_arm": right_arm,
            "left_mean_accuracy": statistics.mean(left),
            "right_mean_accuracy": statistics.mean(right),
            "identity_pair_outcomes": _identity_pair_outcomes(lg, [r["pred"] for r in records[left_arm]], [r["pred"] for r in records[right_arm]]),
        })
        result.pop("differences")
        comparisons[name] = result
        return result

    h1 = compare("H1_short_exact_vs_greedy", "short_exact", "short_greedy")
    h1_long = compare("H1_long_exact_vs_greedy_secondary", "long_exact", "long_greedy")
    compare("short_exact_vs_local", "short_exact", "short_local")
    compare("short_exact_vs_lexical_exact", "short_exact", "lexical_exact")
    compare("long_exact_vs_local", "long_exact", "long_local")
    h2 = compare("H2_target4_vs_full_budget_greedy", "target4", "long_greedy")
    h2_full = compare("H2_target4_vs_full_budget_exact_secondary", "target4", "long_exact")
    target_curve = _trace_curve(indexed, golds, "target", boot)
    random_curve = _trace_curve(indexed, golds, "random", boot)
    h3_differences = [a - b for a, b in zip(target_curve["normalized_trapezoid_auc_by_block"], random_curve["normalized_trapezoid_auc_by_block"])]
    h3 = _paired_summary(target_curve["normalized_trapezoid_auc_by_block"], random_curve["normalized_trapezoid_auc_by_block"], boot, signs)
    h3.pop("differences")
    h3.update({
        "target_mean_auc": target_curve["mean_normalized_trapezoid_auc"],
        "random_mean_auc": random_curve["mean_normalized_trapezoid_auc"],
        "mean_auc_gain": statistics.mean(h3_differences),
    })
    comparisons["H3_target_vs_random_auc"] = h3
    h4 = compare("H4_invalid_exact_vs_local", "invalid_exact", "invalid_local", invalid_golds, invalid_golds)

    invalid_effects = {}
    for method in ("exact", "greedy", "local"):
        valid_arm, invalid_arm = f"short_{method}", f"invalid_{method}"
        valid = summaries[valid_arm]["block_accuracies"]
        invalid = summaries[invalid_arm]["block_accuracies"]
        delta = [i - v for i, v in zip(invalid, valid)]
        invalid_effects[method] = {
            "valid_arm": valid_arm,
            "invalid_arm": invalid_arm,
            "valid_mean_accuracy": statistics.mean(valid),
            "invalid_mean_accuracy": statistics.mean(invalid),
            "invalid_minus_valid_mean": statistics.mean(delta),
            "paired_block_bootstrap_95ci": _bootstrap_mean_ci(delta, boot),
            "block_wins_invalid": sum(x > 1e-15 for x in delta),
            "block_losses_invalid": sum(x < -1e-15 for x in delta),
            "block_ties": sum(abs(x) <= 1e-15 for x in delta),
        }

    # H2 is a non-inferiority-style criterion: lower endpoint must clear -5 percentage points.
    h2_lower_seed = ANALYSIS_SEED + 2
    h2_lower = _bootstrap_mean_lower95(
        [a - b for a, b in zip(summaries["target4"]["block_accuracies"], summaries["long_greedy"]["block_accuracies"])],
        random.Random(h2_lower_seed),
    )
    h2["margin"] = -0.05
    h2["lower_95_bound"] = h2_lower
    h2["lower_bound_type"] = "one-sided 95% whole-block bootstrap percentile (5th percentile)"
    h2["lower_bound_bootstrap_seed"] = h2_lower_seed
    h2["meets_predeclared_margin"] = h2_lower > -0.05
    h2["comparison_to_full_budget_exact"] = {
        "mean_accuracy_difference": h2_full["left_minus_right_mean"],
        "paired_block_bootstrap_95ci": h2_full["paired_block_bootstrap_95ci"],
    }

    primary_p = {
        "H1_short_exact_vs_greedy": h1["two_sided_block_sign_flip_p"],
        "H3_target_vs_random_auc": h3["two_sided_block_sign_flip_p"],
        "H4_invalid_exact_vs_local": h4["two_sided_block_sign_flip_p"],
    }
    adjusted = _holm(primary_p)
    for name in primary_p:
        comparisons[name]["holm_adjusted_p"] = adjusted[name]

    taxonomy = {}
    for arm in sorted(ALL_ARMS):
        arm_golds = invalid_golds if arm.startswith("invalid_") else golds
        taxonomy[arm] = _taxonomy(arm_golds, [record["pred"] for record in records[arm]])

    return {
        "analysis": {
            "unit": "whole eight-identity block",
            "blocks": len(blocks),
            "block_ids": block_ids,
            "identity_denominator_per_arm": BLOCK_SIZE * len(blocks),
            "bootstrap_draws": BOOTSTRAP_DRAWS,
            "sign_flip_draws": SIGN_FLIP_DRAWS,
            "analysis_seed": ANALYSIS_SEED,
            "holm_family": list(primary_p),
            "holm_raw_p": primary_p,
            "holm_adjusted_p": adjusted,
            "metric": "fraction of row identities whose predicted candidate index equals its gold index",
            "invalid_gold_rule": "gold[:6] + gold[:2]; duplicate labels mean at most six correct identities for a bijective solver",
        },
        "arms": summaries,
        "comparisons": comparisons,
        "H1": {
            "primary": "short_exact_vs_greedy",
            "primary_comparison": comparisons["H1_short_exact_vs_greedy"],
            "long_word_secondary": comparisons["H1_long_exact_vs_greedy_secondary"],
            "references": {name: summaries[name] for name in ("short_local", "long_local", "lexical_exact", "lexical_greedy", "lexical_local")},
        },
        "H2": {
            "four_query_vs_full_greedy": h2,
            "four_query_vs_full_exact_secondary": h2_full,
        },
        "H3": {
            "target": target_curve,
            "random": random_curve,
            "comparison": comparisons["H3_target_vs_random_auc"],
            "transition_note": "Reports queried-row and collateral assignment changes, correctness gains/regressions, and acquired-row counts at every budget using each row's acquire.index.",
        },
        "H4": {
            "invalid_exact_vs_local": h4,
            "valid_vs_invalid_by_method": invalid_effects,
            "invalid_identity_taxonomy": {arm: taxonomy[arm] for arm in ("invalid_exact", "invalid_greedy", "invalid_local")},
        },
        "error_taxonomy": taxonomy,
    }
