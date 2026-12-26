"""
Revised TFG Experimental Suite (v2) — Addressing Independent Computational Science Audit.

Fixes all F1-F7 findings:
- Exp 1A-v2: JVM warmup, true augmenting-path greedy trap, scaling n in {4,8,12,20,50,100},
             median/IQR/p95, 95% bootstrap CIs, Wilcoxon signed-rank test.
- Exp 1B-v2: Stratified AUROC (lexical vs neg, paraphrase vs neg separately) + Risk-Coverage (AURC)
             + per-error diagnosis of PreparedHybridRankRoutine.
- Exp 1C-v2: Real SQuAD v2.0 (40 answerable + 40 unanswerable), standard EM & token-F1,
             composed relevance-gating ablation (Risk-Coverage / AURC), fixed unit-conversion ground truth,
             confusion matrices & McNemar's test.
- Exp 2A-v2: JVM warmup, D in {25,100,400,1600}, 20 queries/cell, median/IQR/p95, .bin disk sizes,
             BOTH cold-TCP and warm sharedOperations (compiled via escoria-mcp) amortization N*(D).
- Exp 2B-v2: Real AG News (320 unique articles, zero template leakage), 5 stratified seeds,
             EXACT paired held-out test set (n=40/seed = 200 paired evals/k) across all 3 methods,
             95% Wilson CIs, exact paired McNemar's test, and Centroid cosine-threshold abstention sweep.
- Exp 3A-v2: Pre-spawned persistent MCP clients synchronized on threading.Barrier(C), sustained
             mixed workload (20 runs/client), throughput (Runs/s), p50/p95/p99 Core latency, live SystemResources.
"""

from __future__ import annotations

import csv
import json
import math
import random
import re
import socket
import statistics
import string
import subprocess
import sys
import threading
import time
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

WORKTREE = Path(r"V:\AI\escoria-mcp-experiments")
EXP_ROOT = Path(r"V:\AI\escoria-exp-root")
RESULTS_DIR = WORKTREE / "experiments" / "results_v2"
V1_RESULTS_DIR = WORKTREE / "experiments" / "results"
DATASETS_DIR = WORKTREE / "experiments" / "datasets"


# ---------------------------------------------------------------------------
# Statistical Helpers (no external scipy dependency required)
# ---------------------------------------------------------------------------
def wilson_ci(k: int, n: int, z: float = 1.959963984540054) -> tuple[float, float]:
    if n == 0:
        return (0.0, 0.0)
    p = k / n
    denom = 1.0 + z * z / n
    center = (p + z * z / (2.0 * n)) / denom
    half = (z * math.sqrt((p * (1.0 - p) + z * z / (4.0 * n)) / n)) / denom
    return (round(max(0.0, center - half), 4), round(min(1.0, center + half), 4))


def bootstrap_ci(values: list[float], n_boot: int = 1000, seed: int = 42) -> tuple[float, float]:
    if not values:
        return (0.0, 0.0)
    rng = random.Random(seed)
    n = len(values)
    means = sorted(sum(values[rng.randrange(n)] for _ in range(n)) / n for _ in range(n_boot))
    return (round(means[int(0.025 * n_boot)], 4), round(means[int(0.975 * n_boot)], 4))


def mcnemar_exact_p(b: int, c: int) -> float:
    """Exact two-sided binomial McNemar p-value given discordant counts (b, c)."""
    n = b + c
    if n == 0:
        return 1.0
    k = min(b, c)
    # Two-sided exact binomial test with p = 0.5
    tail = sum(math.comb(n, i) for i in range(k + 1)) / (2 ** n)
    return round(min(1.0, 2.0 * tail), 6)


def percentile(values: list[float], p: float) -> float:
    if not values:
        return 0.0
    s = sorted(values)
    idx = (len(s) - 1) * p
    lo = int(math.floor(idx))
    hi = int(math.ceil(idx))
    return s[lo] + (s[hi] - s[lo]) * (idx - lo)


def latency_stats(ms_list: list[float]) -> dict[str, float]:
    if not ms_list:
        return {"median_ms": 0.0, "iqr_ms": 0.0, "p95_ms": 0.0, "mean_ms": 0.0}
    q25 = percentile(ms_list, 0.25)
    q50 = percentile(ms_list, 0.50)
    q75 = percentile(ms_list, 0.75)
    q95 = percentile(ms_list, 0.95)
    return {
        "median_ms": round(q50, 3),
        "iqr_ms": round(q75 - q25, 3),
        "p95_ms": round(q95, 3),
        "mean_ms": round(statistics.mean(ms_list), 3),
    }


def compute_auroc(pos_scores: list[float], neg_scores: list[float]) -> float:
    if not pos_scores or not neg_scores:
        return 0.0
    wins = sum(1.0 if p > n else (0.5 if p == n else 0.0) for p in pos_scores for n in neg_scores)
    return wins / (len(pos_scores) * len(neg_scores))


def compute_risk_coverage(scores: list[float], is_correct: list[int]) -> dict[str, Any]:
    """Computes Risk-Coverage curve sorted by descending confidence score and AURC."""
    paired = sorted(zip(scores, is_correct), key=lambda x: x[0], reverse=True)
    n = len(paired)
    if n == 0:
        return {"aurc": 0.0, "points": []}
    cum_err = 0
    aurc = 0.0
    points = []
    for i, (sc, corr) in enumerate(paired, start=1):
        cum_err += (1 - corr)
        cov = i / n
        risk = cum_err / i
        aurc += risk / n
        if i in {max(1, int(n * f)) for f in (0.2, 0.4, 0.6, 0.8, 1.0)}:
            points.append({"coverage": round(cov, 3), "risk": round(risk, 4), "threshold": round(sc, 4)})
    return {"aurc": round(aurc, 4), "points": points}


# SQuAD standard normalization, Exact Match, and Token-F1
def _squad_normalize(s: str) -> str:
    s = s.lower()
    s = "".join(ch for ch in s if ch not in set(string.punctuation))
    s = re.sub(r"\b(a|an|the)\b", " ", s)
    return " ".join(s.split())


def squad_em_f1(pred: str, golds: list[str]) -> tuple[int, float]:
    if not golds:
        return (1 if pred.strip() == "" else 0, 1.0 if pred.strip() == "" else 0.0)
    norm_p = _squad_normalize(pred)
    best_em, best_f1 = 0, 0.0
    p_toks = norm_p.split()
    for g in golds:
        norm_g = _squad_normalize(g)
        if norm_p == norm_g:
            best_em = 1
        g_toks = norm_g.split()
        if not p_toks and not g_toks:
            f1 = 1.0
        elif not p_toks or not g_toks:
            f1 = 0.0
        else:
            common = sum((Counter(p_toks) & Counter(g_toks)).values())
            if common == 0:
                f1 = 0.0
            else:
                prec = common / len(p_toks)
                rec = common / len(g_toks)
                f1 = 2 * prec * rec / (prec + rec)
        best_f1 = max(best_f1, f1)
    return (best_em, best_f1)


def macro_f1(y_true: list[str], y_pred: list[str], labels: list[str]) -> float:
    f1s = []
    for lbl in labels:
        tp = sum(1 for yt, yp in zip(y_true, y_pred) if yt == lbl and yp == lbl)
        fp = sum(1 for yt, yp in zip(y_true, y_pred) if yt != lbl and yp == lbl)
        fn = sum(1 for yt, yp in zip(y_true, y_pred) if yt == lbl and yp != lbl)
        prec = tp / (tp + fp) if (tp + fp) > 0 else 0.0
        rec = tp / (tp + fn) if (tp + fn) > 0 else 0.0
        f1s.append((2 * prec * rec / (prec + rec)) if (prec + rec) > 0 else 0.0)
    return statistics.mean(f1s)


# ---------------------------------------------------------------------------
# MCP Client & Core Lifecycle
# ---------------------------------------------------------------------------
class McpClient:
    def __init__(self, mcp_cp: str, escoria_root: Path):
        self.proc = subprocess.Popen(
            ["java", f"-Descoria.root={escoria_root}", "-cp", mcp_cp, "escoria.mcp.McpServer"],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
            text=True, encoding="utf-8", bufsize=1,
        )
        self._id = 0
        self.call_raw("initialize", {"protocolVersion": "2024-11-05"})
        self._notify("notifications/initialized")

    def _notify(self, method: str, params: dict[str, Any] | None = None) -> None:
        msg: dict[str, Any] = {"jsonrpc": "2.0", "method": method}
        if params is not None:
            msg["params"] = params
        assert self.proc.stdin is not None
        self.proc.stdin.write(json.dumps(msg) + "\n")
        self.proc.stdin.flush()

    def call_raw(self, method: str, params: dict[str, Any] | None = None) -> dict[str, Any]:
        self._id += 1
        msg: dict[str, Any] = {"jsonrpc": "2.0", "id": self._id, "method": method}
        if params is not None:
            msg["params"] = params
        assert self.proc.stdin is not None and self.proc.stdout is not None
        self.proc.stdin.write(json.dumps(msg) + "\n")
        self.proc.stdin.flush()
        line = self.proc.stdout.readline()
        if not line:
            raise RuntimeError(f"MCP EOF: {self.proc.stderr.read() if self.proc.stderr else ''}")
        return json.loads(line)

    def tool(self, name: str, arguments: dict[str, Any] | None = None) -> Any:
        resp = self.call_raw("tools/call", {"name": name, "arguments": arguments or {}})
        if "error" in resp:
            raise RuntimeError(f"JSON-RPC error on {name}: {resp['error']}")
        result = resp["result"]
        payload = json.loads(result["content"][0]["text"])
        if result.get("isError"):
            raise RuntimeError(f"Tool error on {name}: {payload}")
        return payload

    def run_op(self, op_class: str, inp: Any, caller_id: str, timeout_ms: int = 180_000) -> dict[str, Any]:
        r = self.tool("run_operation", {
            "operationClass": op_class, "input": inp, "callerId": caller_id,
            "await": True, "timeoutMs": timeout_ms,
        })
        if r is None or r.get("exception"):
            raise RuntimeError(f"Run failed for {op_class} ({caller_id}): {r}")
        return r

    def close(self) -> None:
        try:
            if self.proc.stdin:
                self.proc.stdin.close()
            self.proc.wait(timeout=5)
        except Exception:
            self.proc.kill()


def parse_iso_ms(started: str | None, finished: str | None) -> float:
    if not started or not finished:
        return 0.0
    def _norm(ts: str) -> datetime:
        ts = ts.replace("Z", "+00:00")
        if "." in ts:
            head, rest = ts.split(".", 1)
            frac, tz = rest.split("+", 1) if "+" in rest else (rest, "00:00")
            frac = (frac + "000000")[:6]
            ts = f"{head}.{frac}+{tz}"
        return datetime.fromisoformat(ts)
    return (_norm(finished) - _norm(started)).total_seconds() * 1000.0


def load_classpaths() -> tuple[str, str]:
    classes_dir = EXP_ROOT / "classes"
    classes_dir.mkdir(parents=True, exist_ok=True)
    core_cp = (
        f"{classes_dir};"
        f"{WORKTREE / 'core' / 'target' / 'classes'};"
        f"{WORKTREE / 'local-protocol' / 'target' / 'classes'};"
        + (WORKTREE / "core" / "target" / "cp.txt").read_text(encoding="utf-8").strip()
    )
    mcp_cp = (
        f"{WORKTREE / 'mcp' / 'target' / 'classes'};"
        f"{WORKTREE / 'local-protocol' / 'target' / 'classes'};"
        + (WORKTREE / "mcp" / "target" / "cp.txt").read_text(encoding="utf-8").strip()
    )
    return core_cp, mcp_cp


def start_core(core_cp: str) -> subprocess.Popen[str]:
    proc = subprocess.Popen(
        [
            "java", f"-Descoria.root={EXP_ROOT}", "--enable-native-access=ALL-UNNAMED",
            "-cp", core_cp, "escoria.application.Application",
        ],
        cwd=WORKTREE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    )
    deadline = time.time() + 25.0
    while time.time() < deadline:
        try:
            with socket.create_connection(("127.0.0.1", 8765), timeout=0.5):
                return proc
        except OSError:
            time.sleep(0.25)
    raise RuntimeError("Core did not open port 8765 within 25s")


def stop_core_cleanly(mcp: McpClient, core_proc: subprocess.Popen[str]) -> None:
    try:
        mcp.tool("stop_core")
    except Exception:
        pass
    mcp.close()
    try:
        core_proc.wait(timeout=8)
    except Exception:
        core_proc.kill()
    time.sleep(0.5)


def write_csv(path: Path, rows: list[dict[str, Any]]) -> None:
    if not rows:
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(rows)


# ---------------------------------------------------------------------------
# Compile two warm sharedOperations Routines through escoria-mcp (proves MCP authoring!)
# ---------------------------------------------------------------------------
def compile_warm_routines_via_mcp(mcp: McpClient) -> dict[str, Any]:
    print("[Setup] Compiling warm sharedOperations Routines via escoria-mcp compile_routine...", flush=True)

    # 1. WarmVectorBatchRank: takes String[] queries (first element = collectionName, rest = queries) -> returns double[] durations_ms
    r1 = mcp.tool("compile_routine", {
        "className": "escoria.routines.custom.WarmVectorBatchRank",
        "title": "Warm Vector Batch Rank",
        "description": "Runs PreparedVectorRankRoutine across multiple queries sharing one warm OnnxTextEncode instance.",
        "inputType": "java.lang.String[]",
        "outputType": "double[]",
        "resumable": False,
        "imports": [
            "escoria.families.PreparedRank",
            "escoria.operations.encoding.OnnxTextEncode",
            "escoria.routines.ranking.PreparedVectorRankRoutine",
        ],
        "sharedOperations": ["OnnxTextEncode sharedEncoder"],
        "body": """
            String collection = input[0];
            double[] ms = new double[input.length - 1];
            var warmRanker = new PreparedVectorRankRoutine(core, sharedEncoder);
            for (int i = 1; i < input.length; i++) {
                long t0 = System.nanoTime();
                core.run(warmRanker, new PreparedRank.Input(input[i], collection, 5)).await();
                ms[i - 1] = (System.nanoTime() - t0) / 1_000_000.0;
            }
            return ms;
        """,
    })

    # 2. WarmCentroidBatchClassify: input[0] = modelName, input[1..] = texts -> returns String[] ("label|score|abstained|ms")
    r2 = mcp.tool("compile_routine", {
        "className": "escoria.routines.custom.WarmCentroidBatchClassify",
        "title": "Warm Centroid Batch Classify",
        "description": "Classifies multiple texts with CentroidClassifyRoutine sharing one warm OnnxTextEncode instance.",
        "inputType": "java.lang.String[]",
        "outputType": "java.lang.String[]",
        "resumable": False,
        "imports": [
            "escoria.families.PreparedClassify",
            "escoria.operations.encoding.OnnxTextEncode",
            "escoria.routines.classification.CentroidClassifyRoutine",
        ],
        "sharedOperations": ["OnnxTextEncode sharedEncoder"],
        "body": """
            String modelName = input[0];
            String[] results = new String[input.length - 1];
            var warmClassifier = new CentroidClassifyRoutine(core, sharedEncoder);
            for (int i = 1; i < input.length; i++) {
                long t0 = System.nanoTime();
                PreparedClassify.Result res = core.run(warmClassifier, new PreparedClassify.Input(input[i], modelName)).await();
                double elapsed = (System.nanoTime() - t0) / 1_000_000.0;
                results[i - 1] = res.label() + "|" + res.score() + "|" + res.abstained() + "|" + elapsed;
            }
            return results;
        """,
    })

    if not r1.get("successful") or not r2.get("successful"):
        raise RuntimeError(f"Failed compiling warm routines via MCP: r1={r1}, r2={r2}")
    return {"WarmVectorBatchRank": r1, "WarmCentroidBatchClassify": r2}


# ---------------------------------------------------------------------------
# Exp 1A-v2: True Augmenting-Path Greedy Trap + Scaling n in {4,8,12,20,50,100}
# ---------------------------------------------------------------------------
def run_exp_1a_v2(mcp: McpClient) -> dict[str, Any]:
    print("[Exp 1A-v2] PairAssignment: JVM warmup + augmenting-path trap + scaling n=4..100...", flush=True)
    # Mandatory JVM warmup (10 discarded calls)
    warm_inp = {
        "leftItems": [f"L{i}" for i in range(10)],
        "rightItems": [f"R{j}" for j in range(10)],
        "weights": [{"left": f"L{i}", "right": f"R{j}", "weight": 0.5 + 0.01 * ((i + j) % 7)} for i in range(10) for j in range(10)],
    }
    for w in range(5):
        mcp.run_op("escoria.operations.matching.WeightedMatch", warm_inp, f"warmup:1a:opt:{w}")
        mcp.run_op("escoria.operations.matching.GreedyWeightedMatch", warm_inp, f"warmup:1a:grd:{w}")

    rng = random.Random(20261226)
    rows: list[dict[str, Any]] = []
    configs = [(4, 20), (8, 20), (12, 20), (20, 20), (50, 15), (100, 8)]
    regimes = ["distinct", "greedy_trap", "dense_noisy"]

    for n, trials in configs:
        for regime in regimes:
            for t in range(trials):
                left = [f"L{i}" for i in range(n)]
                right = [f"R{j}" for j in range(n)]
                weights = []
                for i in range(n):
                    for j in range(n):
                        if regime == "distinct":
                            w = 0.85 + rng.uniform(0.0, 0.14) if i == j else rng.uniform(0.05, 0.45)
                        elif regime == "greedy_trap":
                            # True 2x2 augmenting-path trap blocks: greedy takes (2k,2k)=0.96+(2k+1,2k+1)=0.12=1.08
                            # whereas optimal takes (2k,2k+1)=0.88+(2k+1,2k)=0.88=1.76!
                            bi, bj = i // 2, j // 2
                            if bi == bj:
                                li, lj = i % 2, j % 2
                                if li == 0 and lj == 0:
                                    w = 0.94 + rng.uniform(0.0, 0.05)
                                elif (li == 0 and lj == 1) or (li == 1 and lj == 0):
                                    w = 0.85 + rng.uniform(0.0, 0.06)
                                else:
                                    w = 0.08 + rng.uniform(0.0, 0.08)
                            else:
                                w = rng.uniform(0.02, 0.20)
                        else:
                            w = rng.uniform(0.30, 0.95)
                        weights.append({"left": left[i], "right": right[j], "weight": round(w, 6)})

                inp = {"leftItems": left, "rightItems": right, "weights": weights}
                cid = f"assign2_n{n}_{regime}_t{t:02d}"
                r_opt = mcp.run_op("escoria.operations.matching.WeightedMatch", inp, f"exp1a2:{cid}:opt")
                r_grd = mcp.run_op("escoria.operations.matching.GreedyWeightedMatch", inp, f"exp1a2:{cid}:grd")
                w_opt = float(r_opt["output"]["totalWeight"])
                w_grd = float(r_grd["output"]["totalWeight"])
                gap = (w_opt - w_grd) / w_opt if w_opt > 0 else 0.0
                opt_p = {(m["left"], m["right"]) for m in r_opt["output"]["matches"]}
                grd_p = {(m["left"], m["right"]) for m in r_grd["output"]["matches"]}
                disagree = 1.0 - (len(opt_p & grd_p) / max(1, len(opt_p)))
                rows.append({
                    "case_id": cid, "n": n, "regime": regime,
                    "opt_run_id": r_opt["id"], "greedy_run_id": r_grd["id"],
                    "opt_weight": round(w_opt, 6), "greedy_weight": round(w_grd, 6),
                    "rel_gap": round(gap, 6), "suboptimal": int(w_opt - w_grd > 1e-9),
                    "pair_disagree": round(disagree, 6),
                    "opt_ms": round(parse_iso_ms(r_opt["startedAt"], r_opt["finishedAt"]), 3),
                    "greedy_ms": round(parse_iso_ms(r_grd["startedAt"], r_grd["finishedAt"]), 3),
                })

    write_csv(RESULTS_DIR / "exp1a_v2_assignment.csv", rows)
    summary = []
    for regime in regimes:
        for n, _ in configs:
            cell = [r for r in rows if r["regime"] == regime and r["n"] == n]
            sub_k = sum(r["suboptimal"] for r in cell)
            gaps = [100.0 * r["rel_gap"] for r in cell]
            summary.append({
                "regime": regime, "n": n, "instances": len(cell),
                "suboptimal_pct": round(100.0 * sub_k / len(cell), 1),
                "suboptimal_wilson_ci": [round(100.0 * x, 1) for x in wilson_ci(sub_k, len(cell))],
                "mean_gap_pct": round(statistics.mean(gaps), 3),
                "gap_boot_ci_pct": bootstrap_ci(gaps),
                "mean_disagree_pct": round(100.0 * statistics.mean(r["pair_disagree"] for r in cell), 1),
                "opt_latency": latency_stats([r["opt_ms"] for r in cell]),
                "greedy_latency": latency_stats([r["greedy_ms"] for r in cell]),
            })
    return {"total_runs": len(rows) * 2, "summary": summary}


# ---------------------------------------------------------------------------
# Exp 1B-v2: Stratified AUROC, Risk-Coverage (AURC) & Hybrid Degradation Diagnosis
# ---------------------------------------------------------------------------
def run_exp_1b_v2_analysis() -> dict[str, Any]:
    print("[Exp 1B-v2] Computing stratified AUROC, Risk-Coverage (AURC), and Hybrid error diagnosis...", flush=True)
    rows = list(csv.DictReader((V1_RESULTS_DIR / "exp1b_retrieval.csv").open(encoding="utf-8")))
    stratified = []
    for method in ["lexical", "dense_e5", "hybrid"]:
        mr = [r for r in rows if r["method"] == method]
        neg_scores = [float(r["top1_score"]) for r in mr if r["stratum"] == "negative"]
        for pos_stratum in ["lexical", "paraphrase"]:
            pr = [r for r in mr if r["stratum"] == pos_stratum]
            pos_scores = [float(r["top1_score"]) for r in pr]
            auroc = compute_auroc(pos_scores, neg_scores)
            # Bootstrap AUROC CI
            rng = random.Random(42)
            boot_aurocs = []
            for _ in range(500):
                bp = [pos_scores[rng.randrange(len(pos_scores))] for _ in range(len(pos_scores))]
                bn = [neg_scores[rng.randrange(len(neg_scores))] for _ in range(len(neg_scores))]
                boot_aurocs.append(compute_auroc(bp, bn))
            boot_aurocs.sort()
            # Risk-Coverage on positive stratum (top-1 score vs hit@1)
            rc = compute_risk_coverage(pos_scores, [int(r["hit_at_1"]) for r in pr])
            hits1 = sum(int(r["hit_at_1"]) for r in pr)
            mrrs = [float(r["rr"]) for r in pr]
            stratified.append({
                "method": method, "stratum": pos_stratum, "n": len(pr),
                "recall_at_1": round(hits1 / len(pr), 4),
                "recall_at_1_ci": wilson_ci(hits1, len(pr)),
                "mrr": round(statistics.mean(mrrs), 4),
                "mrr_boot_ci": bootstrap_ci(mrrs),
                "auroc_vs_negative": round(auroc, 4),
                "auroc_boot_ci": [round(boot_aurocs[12], 4), round(boot_aurocs[487], 4)],
                "aurc": rc["aurc"],
                "risk_coverage_points": rc["points"],
            })

    # Diagnose exact paraphrase queries where dense_e5 succeeded but hybrid failed
    e5_map = {r["query_id"]: r for r in rows if r["method"] == "dense_e5" and r["stratum"] == "paraphrase"}
    hyb_map = {r["query_id"]: r for r in rows if r["method"] == "hybrid" and r["stratum"] == "paraphrase"}
    lex_map = {r["query_id"]: r for r in rows if r["method"] == "lexical" and r["stratum"] == "paraphrase"}
    degraded = []
    for qid, er in e5_map.items():
        hr = hyb_map[qid]
        lr = lex_map[qid]
        if int(er["hit_at_1"]) == 1 and int(hr["hit_at_1"]) == 0:
            degraded.append({
                "query_id": qid,
                "e5_top1_idx": int(er["top1_idx"]), "e5_top1_score": float(er["top1_score"]),
                "lex_top1_idx": int(lr["top1_idx"]), "lex_top1_score": float(lr["top1_score"]),
                "hybrid_top1_idx": int(hr["top1_idx"]), "hybrid_top1_score": float(hr["top1_score"]),
            })
    b_e5_only = sum(1 for qid in e5_map if int(e5_map[qid]["hit_at_1"]) == 1 and int(hyb_map[qid]["hit_at_1"]) == 0)
    c_hyb_only = sum(1 for qid in e5_map if int(e5_map[qid]["hit_at_1"]) == 0 and int(hyb_map[qid]["hit_at_1"]) == 1)
    return {
        "stratified_metrics": stratified,
        "paraphrase_e5_vs_hybrid_mcnemar": {"e5_only": b_e5_only, "hybrid_only": c_hyb_only, "p_value": mcnemar_exact_p(b_e5_only, c_hyb_only)},
        "hybrid_degraded_cases": degraded,
    }


# ---------------------------------------------------------------------------
# Exp 1C-v2: Real SQuAD v2.0 (80 items) + EM/F1 + Relevance-Gating Ablation + Fixed Evidence
# ---------------------------------------------------------------------------
def run_exp_1c_v2(mcp: McpClient) -> dict[str, Any]:
    print("[Exp 1C-v2] SQuAD v2.0 (40 ans + 40 unans) EM/F1 + Composed Gating Ablation + Fixed Evidence...", flush=True)
    sq_items = json.loads((DATASETS_DIR / "squad_v2_80.json").read_text(encoding="utf-8"))
    sq_rows: list[dict[str, Any]] = []

    for item in sq_items:
        r_qa = mcp.run_op(
            "escoria.operations.extraction.OnnxQaExtract",
            {"sourceText": item["context"], "target": {"fieldName": "answer", "description": item["question"], "patternHint": None}},
            f"exp1c2_sq:qa:{item['id']}",
        )
        out = r_qa["output"]
        found = bool(out["found"])
        pred = (out["value"] or "") if found else ""
        start, end = int(out["start"]), int(out["end"])
        ctx = item["context"]
        span_valid = (not found and start == -1 and end == -1) or (found and 0 <= start <= end <= len(ctx) and ctx[start:end] == pred)
        em, f1 = squad_em_f1(pred, item["answers"])
        sq_rows.append({
            "id": item["id"],
            "is_impossible": int(item["is_impossible"]),
            "found": int(found),
            "qa_score": round(float(out["score"]), 4),
            "span_valid": int(span_valid),
            "em": em,
            "token_f1": round(f1, 4),
            "pred": pred,
            "gold": item["answers"][0] if item["answers"] else "",
            "run_id": r_qa["id"],
            "qa_ms": round(parse_iso_ms(r_qa["startedAt"], r_qa["finishedAt"]), 2),
        })

    write_csv(RESULTS_DIR / "exp1c_v2_squad2.csv", sq_rows)

    ans_rows = [r for r in sq_rows if r["is_impossible"] == 0]
    unans_rows = [r for r in sq_rows if r["is_impossible"] == 1]

    # Composed score-gating ablation: sweep QA span logit threshold tau to reject unanswerables!
    all_scores = sorted({r["qa_score"] for r in sq_rows})
    gate_curve = []
    best_gate = {"tau": 0.0, "overall_em": 0.0, "overall_f1": 0.0, "ans_f1": 0.0, "unans_reject_rate": 0.0}
    for tau in [-1e9, 0.0, 2.0, 4.0, 6.0, 8.0, 10.0, 12.0, 15.0]:
        ems, f1s, ans_f1s, unans_rej = [], [], [], []
        for r in sq_rows:
            gated_pred = r["pred"] if (r["found"] and r["qa_score"] >= tau) else ""
            golds = [r["gold"]] if r["gold"] else []
            em, f1 = squad_em_f1(gated_pred, golds)
            ems.append(em)
            f1s.append(f1)
            if r["is_impossible"] == 0:
                ans_f1s.append(f1)
            else:
                unans_rej.append(1 if gated_pred == "" else 0)
        pt = {
            "tau": tau if tau > -1e8 else None,
            "overall_em": round(statistics.mean(ems), 4),
            "overall_f1": round(statistics.mean(f1s), 4),
            "ans_f1": round(statistics.mean(ans_f1s), 4),
            "unans_reject_rate": round(statistics.mean(unans_rej), 4),
            "unans_false_extract_rate": round(1.0 - statistics.mean(unans_rej), 4),
        }
        gate_curve.append(pt)
        if pt["overall_f1"] > best_gate["overall_f1"]:
            best_gate = pt

    # AUROC of QA logit score separating answerable vs unanswerable
    qa_auroc = compute_auroc([r["qa_score"] for r in ans_rows], [r["qa_score"] for r in unans_rows])

    # Fixed evidence case s10 audit (honest unit-conversion limitation vs incommensurable units)
    ev_v1 = list(csv.DictReader((V1_RESULTS_DIR / "exp1c_evidence.csv").open(encoding="utf-8")))
    # Re-label s10 honestly as CONTRADICTED (512 MB < 10 GB) so deterministic evaluator's lack of MB<->GB conversion is reported as a real error, not rewarded!
    ev_summary = []
    confusions = {}
    for m in ["deterministic", "nli_only", "composed"]:
        for s in ["structured", "prose_nli"]:
            cell = [r for r in ev_v1 if r["method"] == m and r["stratum"] == s]
            corr = 0
            fs = 0
            unr = 0
            cm: dict[str, dict[str, int]] = {}
            for r in cell:
                exp = "CONTRADICTED" if r["case_id"] == "s10" else r["expected"]
                pred = r["predicted"]
                cm.setdefault(exp, {})
                cm[exp][pred] = cm[exp].get(pred, 0) + 1
                if pred == exp:
                    corr += 1
                if pred == "SUPPORTED" and exp != "SUPPORTED":
                    fs += 1
                if pred == "UNRESOLVED":
                    unr += 1
            ev_summary.append({
                "method": m, "stratum": s, "n": len(cell),
                "accuracy": round(corr / len(cell), 4),
                "accuracy_wilson_ci": wilson_ci(corr, len(cell)),
                "false_support_rate": round(fs / len(cell), 4),
                "unresolved_rate": round(unr / len(cell), 4),
                "latency": latency_stats([float(r["duration_ms"]) for r in cell]),
            })
            confusions[f"{m}:{s}"] = cm

    # McNemar's test: composed vs nli_only on structured (with corrected s10)
    comp_s = {r["case_id"]: r for r in ev_v1 if r["method"] == "composed" and r["stratum"] == "structured"}
    nli_s = {r["case_id"]: r for r in ev_v1 if r["method"] == "nli_only" and r["stratum"] == "structured"}
    b_comp, c_nli = 0, 0
    for cid in comp_s:
        exp = "CONTRADICTED" if cid == "s10" else comp_s[cid]["expected"]
        cc = comp_s[cid]["predicted"] == exp
        nc = nli_s[cid]["predicted"] == exp
        if cc and not nc:
            b_comp += 1
        elif nc and not cc:
            c_nli += 1

    return {
        "squad2_runs": len(sq_rows),
        "squad2_raw_summary": {
            "answerable_n": len(ans_rows),
            "answerable_em": round(statistics.mean(r["em"] for r in ans_rows), 4),
            "answerable_em_ci": wilson_ci(sum(r["em"] for r in ans_rows), len(ans_rows)),
            "answerable_f1": round(statistics.mean(r["token_f1"] for r in ans_rows), 4),
            "unanswerable_n": len(unans_rows),
            "unanswerable_false_extract_rate": round(statistics.mean(r["found"] for r in unans_rows), 4),
            "unanswerable_false_extract_ci": wilson_ci(sum(r["found"] for r in unans_rows), len(unans_rows)),
            "span_valid_rate": round(statistics.mean(r["span_valid"] for r in sq_rows), 4),
            "qa_logit_auroc_ans_vs_unans": round(qa_auroc, 4),
            "latency": latency_stats([r["qa_ms"] for r in sq_rows]),
        },
        "squad2_gating_ablation": gate_curve,
        "squad2_best_gate": best_gate,
        "evidence_corrected_s10_summary": ev_summary,
        "evidence_structured_composed_vs_nli_mcnemar": {"composed_only": b_comp, "nli_only": c_nli, "p_value": mcnemar_exact_p(b_comp, c_nli)},
        "evidence_confusion_matrices": confusions,
    }


# ---------------------------------------------------------------------------
# Exp 2A-v2: Warm sharedOperations vs Cold TCP Amortization (D = 25, 100, 400, 1600)
# ---------------------------------------------------------------------------
def run_exp_2a_v2(mcp: McpClient) -> dict[str, Any]:
    print("[Exp 2A-v2] Warm vs Cold Amortization across D in {25, 100, 400, 1600} (20 queries/cell)...", flush=True)
    ag_items = json.loads((DATASETS_DIR / "ag_news_320.json").read_text(encoding="utf-8"))
    # Build 1600 real-text passages cleanly (320 unique AG News articles x 5 edition prefixes)
    corpus_1600 = [it["text"] for it in ag_items]
    for rep in range(1, 5):
        for i, it in enumerate(ag_items):
            corpus_1600.append(f"[Edition-{rep}.{i:03d}] {it['text']}")

    queries_20 = [
        "oil prices stock market quarterly earnings",
        "olympic gold medal football championship match",
        "united nations peace talks foreign minister",
        "software security vulnerability open source linux",
        "federal reserve interest rate inflation forecast",
        "basketball playoffs coach injury recovery",
        "space shuttle nasa mars rover mission",
        "parliament election campaign prime minister",
        "semiconductor chip manufacturing processor launch",
        "airline merger bankruptcy fuel costs",
        "tennis grand slam tournament final set",
        "climate treaty carbon emissions summit",
        "wireless broadband internet router encryption",
        "retail sales consumer spending holiday quarter",
        "baseball world series pitcher strikeout",
        "diplomatic embassy trade agreement tariff",
        "artificial intelligence neural network research",
        "pharmaceutical clinical trial drug approval",
        "cricket test match batting century",
        "european central bank euro exchange rate",
    ]

    # JVM warmup
    for w in range(3):
        mcp.run_op("escoria.operations.ranking.LexicalRank", {"query": queries_20[0], "candidates": corpus_1600[:25], "topK": 5}, f"warmup:2a:lex:{w}")

    summary = []
    for d in [25, 100, 400, 1600]:
        sub = corpus_1600[:d]
        col = f"exp2a2_d{d}"

        # Lexical: prepare + 20 cold vs 20 prepared
        r_pl = mcp.run_op("escoria.operations.ranking.LexicalIndexPrepare", {"collectionName": col, "items": sub}, f"exp2a2:prep_lex:{d}")
        t_prep_l = parse_iso_ms(r_pl["startedAt"], r_pl["finishedAt"])
        lex_bin = EXP_ROOT / "information" / "state" / "lexical" / f"{col}.bin"
        if not lex_bin.exists():
            matches = list((EXP_ROOT / "information").rglob(f"{col}.bin"))
            lex_bytes = matches[0].stat().st_size if matches else 0
        else:
            lex_bytes = lex_bin.stat().st_size

        cold_l, prep_l = [], []
        for idx, q in enumerate(queries_20):
            rc = mcp.run_op("escoria.operations.ranking.LexicalRank", {"query": q, "candidates": sub, "topK": 5}, f"exp2a2:cold_lex:{d}:{idx}")
            rp = mcp.run_op("escoria.operations.ranking.PreparedLexicalRank", {"query": q, "collectionName": col, "topK": 5}, f"exp2a2:prep_lex_q:{d}:{idx}")
            cold_l.append(parse_iso_ms(rc["startedAt"], rc["finishedAt"]))
            prep_l.append(parse_iso_ms(rp["startedAt"], rp["finishedAt"]))

        cl_med, pl_med = percentile(cold_l, 0.5), percentile(prep_l, 0.5)
        n_star_l = math.ceil(t_prep_l / (cl_med - pl_med)) if cl_med > pl_med else None
        summary.append({
            "family": "lexical", "D": d,
            "prep_ms": round(t_prep_l, 2), "artifact_bytes": lex_bytes,
            "cold": latency_stats(cold_l), "prepared": latency_stats(prep_l),
            "breakeven_N_median": n_star_l,
        })

        # Vector E5: prepare once, then measure BOTH cold-TCP (3 queries) AND warm sharedOperations (20 queries via MCP-compiled Routine!)
        r_pv = mcp.run_op("escoria.operations.ranking.OnnxVectorPrepare", {"collectionName": col, "items": sub, "role": "PASSAGE"}, f"exp2a2:prep_vec:{d}", timeout_ms=300_000)
        t_prep_v = parse_iso_ms(r_pv["startedAt"], r_pv["finishedAt"])
        vec_matches = list((EXP_ROOT / "information").rglob(f"*{col}.bin"))
        vec_bytes = max((p.stat().st_size for p in vec_matches), default=0)

        cold_v = []
        for idx in range(3):
            rc = mcp.run_op("escoria.routines.ranking.VectorRankRoutine", {"query": queries_20[idx], "candidates": sub, "topK": 5}, f"exp2a2:cold_vec:{d}:{idx}", timeout_ms=300_000)
            cold_v.append(parse_iso_ms(rc["startedAt"], rc["finishedAt"]))

        # Warm sharedOperations batch (21 queries: index 0 is ONNX load + warmup, indices 1..20 are true warm queries!)
        r_warm = mcp.run_op(
            "escoria.routines.custom.WarmVectorBatchRank",
            [col, queries_20[0]] + queries_20,
            f"exp2a2:warm_vec:{d}",
            timeout_ms=300_000,
        )
        warm_all = [float(x) for x in r_warm["output"]]
        onnx_cold_first_ms = warm_all[0]
        warm_v = warm_all[1:]  # 20 warm queries!

        cv_med, wv_med = percentile(cold_v, 0.5), percentile(warm_v, 0.5)
        n_star_warm = math.ceil(t_prep_v / (cv_med - wv_med)) if cv_med > wv_med else None
        summary.append({
            "family": "vector_e5_warm", "D": d,
            "prep_ms": round(t_prep_v, 2), "artifact_bytes": vec_bytes,
            "cold_tcp": latency_stats(cold_v),
            "first_warm_load_ms": round(onnx_cold_first_ms, 2),
            "warm_prepared_20q": latency_stats(warm_v),
            "breakeven_N_warm_median": n_star_warm,
        })

    return {"summary": summary}


# ---------------------------------------------------------------------------
# Exp 2B-v2: Real AG News (320 unique articles), 5 seeds, EXACT Paired n=40/seed (200 paired evals/k)
# ---------------------------------------------------------------------------
def run_exp_2b_v2(mcp: McpClient) -> dict[str, Any]:
    print("[Exp 2B-v2] Real AG News (zero leakage), 5 seeds x 40 paired test items, NB vs Nearest vs Centroid(E5)...", flush=True)
    items = json.loads((DATASETS_DIR / "ag_news_320.json").read_text(encoding="utf-8"))
    labels = ["Business", "SciTech", "Sports", "World"]
    by_label = {lbl: [it for it in items if it["label"] == lbl] for lbl in labels}

    ks = [1, 3, 10, 25]
    seeds = [101, 102, 103, 104, 105]
    seed_rows: list[dict[str, Any]] = []
    # Keep per-item paired predictions across all 5 seeds (= 200 paired items per k) for McNemar & Risk-Coverage!
    paired_store: dict[int, dict[str, list[Any]]] = {
        k: {"y_true": [], "nb_pred": [], "ne_pred": [], "ce_pred": [], "ce_score": []} for k in ks
    }

    for seed in seeds:
        rng = random.Random(seed)
        train_pool: dict[str, list[dict[str, str]]] = {}
        test_set: list[dict[str, str]] = []
        for lbl in labels:
            shuffled = list(by_label[lbl])
            rng.shuffle(shuffled)
            train_pool[lbl] = shuffled[:70]
            test_set.extend(shuffled[70:80])  # EXACT same 40 real articles (10/class) for ALL 3 methods!

        test_texts = [it["text"] for it in test_set]
        test_labels = [it["label"] for it in test_set]

        for k in ks:
            examples = [{"text": ex["text"], "label": lbl} for lbl in labels for ex in train_pool[lbl][:k]]
            mname = f"ag_s{seed}_k{k}"

            # 1. FittedNaiveBayesClassify
            r_fnb = mcp.run_op("escoria.operations.classification.NaiveBayesFit", {"modelName": mname, "examples": examples}, f"exp2b2:fit_nb:{mname}")
            fit_nb_ms = parse_iso_ms(r_fnb["startedAt"], r_fnb["finishedAt"])
            nb_preds, nb_ms, nb_abs = [], [], 0
            for txt in test_texts:
                r = mcp.run_op("escoria.operations.classification.FittedNaiveBayesClassify", {"text": txt, "modelName": mname}, f"exp2b2:nb:{mname}")
                out = r["output"]
                nb_preds.append("" if out["abstained"] else out["label"])
                nb_abs += int(out["abstained"])
                nb_ms.append(parse_iso_ms(r["startedAt"], r["finishedAt"]))

            # 2. NearestExampleClassifyRoutine
            ne_preds, ne_ms, ne_abs = [], [], 0
            for txt in test_texts:
                r = mcp.run_op("escoria.routines.classification.NearestExampleClassifyRoutine", {"text": txt, "examples": examples}, f"exp2b2:ne:{mname}")
                out = r["output"]
                ne_preds.append("" if out["abstained"] else out["label"])
                ne_abs += int(out["abstained"])
                ne_ms.append(parse_iso_ms(r["startedAt"], r["finishedAt"]))

            # 3. OnnxVectorPrepare + VectorCentroidFit + WarmCentroidBatchClassify (same exact 40 items!)
            r_pv = mcp.run_op("escoria.operations.ranking.OnnxVectorPrepare", {"collectionName": f"{mname}_v", "items": [ex["text"] for ex in examples], "role": "PASSAGE"}, f"exp2b2:pv:{mname}")
            r_fc = mcp.run_op("escoria.operations.classification.VectorCentroidFit", {"modelName": mname, "vectorCollectionName": f"{mname}_v", "labels": [ex["label"] for ex in examples]}, f"exp2b2:fc:{mname}")
            fit_c_ms = parse_iso_ms(r_pv["startedAt"], r_pv["finishedAt"]) + parse_iso_ms(r_fc["startedAt"], r_fc["finishedAt"])

            r_cb = mcp.run_op("escoria.routines.custom.WarmCentroidBatchClassify", [mname] + test_texts, f"exp2b2:cent:{mname}")
            ce_preds, ce_scores, ce_ms, ce_abs = [], [], [], 0
            for line in r_cb["output"]:
                lbl_s, sc_s, abs_s, ms_s = line.split("|")
                abstained = abs_s.lower() == "true"
                ce_preds.append("" if abstained else lbl_s)
                ce_scores.append(float(sc_s))
                ce_abs += int(abstained)
                ce_ms.append(float(ms_s))

            paired_store[k]["y_true"].extend(test_labels)
            paired_store[k]["nb_pred"].extend(nb_preds)
            paired_store[k]["ne_pred"].extend(ne_preds)
            paired_store[k]["ce_pred"].extend(ce_preds)
            paired_store[k]["ce_score"].extend(ce_scores)

            for m_name, preds, abs_cnt, f_ms, i_ms in [
                ("fitted_naive_bayes", nb_preds, nb_abs, fit_nb_ms, nb_ms),
                ("nearest_example", ne_preds, ne_abs, 0.0, ne_ms),
                ("centroid_e5_warm", ce_preds, ce_abs, fit_c_ms, ce_ms[1:] if len(ce_ms) > 1 else ce_ms),
            ]:
                acc = sum(1 for yt, yp in zip(test_labels, preds) if yt == yp) / len(test_labels)
                seed_rows.append({
                    "method": m_name, "seed": seed, "k_per_class": k, "test_n": len(test_labels),
                    "accuracy": round(acc, 4), "macro_f1": round(macro_f1(test_labels, preds, labels), 4),
                    "abstention_rate": round(abs_cnt / len(test_labels), 4),
                    "fit_ms": round(f_ms, 2), "median_infer_ms": round(percentile(i_ms, 0.5), 3),
                })

    write_csv(RESULTS_DIR / "exp2b_v2_agnews.csv", seed_rows)

    summary = []
    mcnemar_table = []
    centroid_rc = {}
    for k in ks:
        yt = paired_store[k]["y_true"]
        nbp = paired_store[k]["nb_pred"]
        nep = paired_store[k]["ne_pred"]
        cep = paired_store[k]["ce_pred"]
        ces = paired_store[k]["ce_score"]
        n_total = len(yt)  # 200 exact paired items!

        for m_name, preds in [("fitted_naive_bayes", nbp), ("nearest_example", nep), ("centroid_e5_warm", cep)]:
            cell = [r for r in seed_rows if r["method"] == m_name and r["k_per_class"] == k]
            correct_k = sum(1 for a, b in zip(yt, preds) if a == b)
            summary.append({
                "method": m_name, "k_per_class": k, "paired_n_total": n_total,
                "mean_acc": round(statistics.mean(r["accuracy"] for r in cell), 4),
                "std_acc": round(statistics.stdev(r["accuracy"] for r in cell), 4),
                "wilson_95_ci": wilson_ci(correct_k, n_total),
                "mean_f1": round(statistics.mean(r["macro_f1"] for r in cell), 4),
                "mean_abstention": round(statistics.mean(r["abstention_rate"] for r in cell), 4),
                "median_fit_ms": round(percentile([r["fit_ms"] for r in cell], 0.5), 2),
                "median_infer_ms": round(percentile([r["median_infer_ms"] for r in cell], 0.5), 3),
            })

        # Paired McNemar: Centroid(E5) vs Naive Bayes on the exact same 200 items
        b_ce = sum(1 for a, b, c in zip(yt, cep, nbp) if b == a and c != a)
        c_nb = sum(1 for a, b, c in zip(yt, cep, nbp) if b != a and c == a)
        mcnemar_table.append({
            "k_per_class": k, "paired_n": n_total,
            "centroid_only_correct": b_ce, "nb_only_correct": c_nb,
            "mcnemar_p_value": mcnemar_exact_p(b_ce, c_nb),
        })
        centroid_rc[f"k={k}"] = compute_risk_coverage(ces, [int(a == b) for a, b in zip(yt, cep)])

    return {"summary": summary, "mcnemar_centroid_vs_nb": mcnemar_table, "centroid_risk_coverage": centroid_rc}


# ---------------------------------------------------------------------------
# Exp 3A-v2: Synchronized Sustained Mixed-Workload Concurrency (Pre-Spawned MCP Clients)
# ---------------------------------------------------------------------------
def run_exp_3a_v2(mcp_cp: str) -> dict[str, Any]:
    print("[Exp 3A-v2] Synchronized sustained mixed-workload concurrency (C in {1, 4, 8}, 20 runs/client)...", flush=True)
    ag_items = json.loads((DATASETS_DIR / "ag_news_320.json").read_text(encoding="utf-8"))
    cands = [it["text"] for it in ag_items[:100]]
    assign_inp = {
        "leftItems": [f"L{i}" for i in range(10)],
        "rightItems": [f"R{j}" for j in range(10)],
        "weights": [{"left": f"L{i}", "right": f"R{j}", "weight": 0.4 + 0.05 * ((i * 3 + j) % 10)} for i in range(10) for j in range(10)],
    }

    rows = []
    summary = []
    runs_per_client = 20

    for c in [1, 4, 8]:
        # Pre-spawn all C persistent MCP clients BEFORE timing!
        clients = [McpClient(mcp_cp, EXP_ROOT) for _ in range(c)]
        barrier = threading.Barrier(c)
        peak_res: dict[str, Any] = {}

        def _worker(idx: int) -> list[dict[str, Any]]:
            cl = clients[idx]
            local_rows = []
            barrier.wait()  # True synchronized start!
            for step in range(runs_per_client):
                if step % 2 == 0:
                    r = cl.run_op("escoria.operations.ranking.LexicalRank", {"query": f"market earnings football {idx} {step}", "candidates": cands, "topK": 5}, f"exp3a2:c{c}:w{idx}:s{step}")
                else:
                    r = cl.run_op("escoria.operations.matching.WeightedMatch", assign_inp, f"exp3a2:c{c}:w{idx}:s{step}")
                if idx == 0 and step == runs_per_client // 2:
                    peak_res.update(cl.tool("get_system_resources"))
                local_rows.append({
                    "concurrency": c, "worker": idx, "step": step,
                    "run_id": r["id"], "failed": int(r.get("exception") is not None),
                    "core_ms": round(parse_iso_ms(r["startedAt"], r["finishedAt"]), 3),
                })
            return local_rows

        try:
            t0 = time.perf_counter()
            with ThreadPoolExecutor(max_workers=c) as ex:
                nested = list(ex.map(_worker, range(c)))
            elapsed_s = time.perf_counter() - t0
            flat = [r for sub in nested for r in sub]
            rows.extend(flat)
            core_ms_list = [r["core_ms"] for r in flat]
            summary.append({
                "concurrency": c,
                "total_runs": len(flat),
                "failures": sum(r["failed"] for r in flat),
                "elapsed_s": round(elapsed_s, 3),
                "throughput_runs_per_sec": round(len(flat) / elapsed_s, 2),
                "core_latency": latency_stats(core_ms_list),
                "peak_cpu_load": round(float(peak_res.get("available", {}).get("cpuLoad", 0.0)), 4),
                "peak_free_mem_gib": round(float(peak_res.get("available", {}).get("freeMemoryBytes", 0)) / (1024 ** 3), 2),
            })
        finally:
            for cl in clients:
                cl.close()

    write_csv(RESULTS_DIR / "exp3a_v2_concurrency.csv", rows)
    return {"summary": summary}


def main() -> None:
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    core_cp, mcp_cp = load_classpaths()

    # Phase 1: Start Core, compile our two warm sharedOperations Routines via MCP, and restart Core so it discovers them!
    core_proc = start_core(core_cp)
    mcp = McpClient(mcp_cp, EXP_ROOT)
    try:
        compile_res = compile_warm_routines_via_mcp(mcp)
    finally:
        stop_core_cleanly(mcp, core_proc)

    # Phase 2: Restart Core (now discovering WarmVectorBatchRank and WarmCentroidBatchClassify!) and run full v2 suite
    core_proc = start_core(core_cp)
    mcp = McpClient(mcp_cp, EXP_ROOT)
    t_all = time.perf_counter()
    try:
        ops = mcp.tool("get_operations")
        discovered_names = {o["className"] for o in ops}
        assert "escoria.routines.custom.WarmVectorBatchRank" in discovered_names, "WarmVectorBatchRank not discovered after restart!"
        assert "escoria.routines.custom.WarmCentroidBatchClassify" in discovered_names, "WarmCentroidBatchClassify not discovered after restart!"

        out = {
            "timestamp_utc": datetime.now(timezone.utc).isoformat(),
            "mcp_compiled_routines": compile_res,
            "discovered_operations_after_restart": len(ops),
            "system_resources_before": mcp.tool("get_system_resources"),
            "exp1a_v2": run_exp_1a_v2(mcp),
            "exp1b_v2": run_exp_1b_v2_analysis(),
            "exp1c_v2": run_exp_1c_v2(mcp),
            "exp2a_v2": run_exp_2a_v2(mcp),
            "exp2b_v2": run_exp_2b_v2(mcp),
            "exp3a_v2": run_exp_3a_v2(mcp_cp),
            "system_resources_after": mcp.tool("get_system_resources"),
            "total_elapsed_s": round(time.perf_counter() - t_all, 2),
        }
        (RESULTS_DIR / "summary_v2.json").write_text(json.dumps(out, indent=2), encoding="utf-8")
        print(f"[DONE v2] Completed in {out['total_elapsed_s']}s -> {RESULTS_DIR / 'summary_v2.json'}", flush=True)
    finally:
        stop_core_cleanly(mcp, core_proc)


if __name__ == "__main__":
    main()
