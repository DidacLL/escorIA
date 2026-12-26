"""
Controlled TFG Experimental Runner for escorIA.

Drives the real resident escorIA Core exclusively through the stdio escoria-mcp
server (`escoria.mcp.McpServer`), recording every Run UUID, Core-side duration,
SystemResources snapshot, raw output, and ground-truth evaluation into audited
CSV/JSON artifacts under `experiments/results/`.
"""

from __future__ import annotations

import csv
import json
import math
import os
import random
import statistics
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

WORKTREE = Path(r"V:\AI\escoria-mcp-experiments")
EXP_ROOT = Path(r"V:\AI\escoria-exp-root")
RESULTS_DIR = WORKTREE / "experiments" / "results"
DATASETS_DIR = WORKTREE / "experiments" / "datasets"
MVN = r"C:\ProgramData\chocolatey\lib\maven\apache-maven-3.8.6\bin\mvn.cmd"


class McpClient:
    """Minimal stdio JSON-RPC 2.0 client for escoria.mcp.McpServer."""

    def __init__(self, mcp_cp: str, escoria_root: Path):
        self.proc = subprocess.Popen(
            [
                "java",
                f"-Descoria.root={escoria_root}",
                "-cp",
                mcp_cp,
                "escoria.mcp.McpServer",
            ],
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            encoding="utf-8",
            bufsize=1,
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
            stderr = self.proc.stderr.read() if self.proc.stderr else ""
            raise RuntimeError(f"MCP server closed stdout unexpectedly. stderr={stderr}")
        return json.loads(line)

    def tool(self, name: str, arguments: dict[str, Any] | None = None) -> Any:
        resp = self.call_raw("tools/call", {"name": name, "arguments": arguments or {}})
        if "error" in resp:
            raise RuntimeError(f"JSON-RPC error on {name}: {resp['error']}")
        result = resp["result"]
        text = result["content"][0]["text"]
        payload = json.loads(text)
        if result.get("isError"):
            raise RuntimeError(f"Tool error on {name}: {payload}")
        return payload

    def run_op(
        self,
        op_class: str,
        inp: Any,
        caller_id: str,
        await_done: bool = True,
        timeout_ms: int = 120_000,
    ) -> dict[str, Any]:
        return self.tool(
            "run_operation",
            {
                "operationClass": op_class,
                "input": inp,
                "callerId": caller_id,
                "await": await_done,
                "timeoutMs": timeout_ms,
            },
        )

    def close(self) -> None:
        try:
            if self.proc.stdin:
                self.proc.stdin.close()
            self.proc.wait(timeout=5)
        except Exception:
            self.proc.kill()


def parse_iso_ms(started: str | None, finished: str | None) -> float | None:
    if not started or not finished:
        return None
    # Python 3.11+ handles nanoseconds/Z cleanly after trimming >6 fractional digits
    def _norm(ts: str) -> datetime:
        ts = ts.replace("Z", "+00:00")
        if "." in ts:
            head, rest = ts.split(".", 1)
            frac, tz = rest.split("+", 1) if "+" in rest else (rest, "00:00")
            frac = (frac + "000000")[:6]
            ts = f"{head}.{frac}+{tz}"
        return datetime.fromisoformat(ts)

    return (_norm(finished) - _norm(started)).total_seconds() * 1000.0


def build_classpaths() -> tuple[str, str]:
    core_cp_file = WORKTREE / "core" / "target" / "cp.txt"
    mcp_cp_file = WORKTREE / "mcp" / "target" / "cp.txt"
    if not core_cp_file.exists() or not mcp_cp_file.exists():
        subprocess.run(
            [
                MVN,
                "-pl",
                "core,mcp",
                "-am",
                "test-compile",
                "dependency:build-classpath",
                "-Dmdep.outputFile=target/cp.txt",
                "-q",
            ],
            cwd=WORKTREE,
            check=True,
        )
    core_cp = (
        f"{WORKTREE / 'core' / 'target' / 'classes'};"
        f"{WORKTREE / 'local-protocol' / 'target' / 'classes'};"
        + core_cp_file.read_text(encoding="utf-8").strip()
    )
    mcp_cp = (
        f"{WORKTREE / 'mcp' / 'target' / 'classes'};"
        f"{WORKTREE / 'local-protocol' / 'target' / 'classes'};"
        + mcp_cp_file.read_text(encoding="utf-8").strip()
    )
    return core_cp, mcp_cp


def start_core(core_cp: str) -> subprocess.Popen[str]:
    import socket

    EXP_ROOT.mkdir(parents=True, exist_ok=True)
    proc = subprocess.Popen(
        [
            "java",
            f"-Descoria.root={EXP_ROOT}",
            "--enable-native-access=ALL-UNNAMED",
            "-cp",
            core_cp,
            "escoria.application.Application",
        ],
        cwd=WORKTREE,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    deadline = time.time() + 20.0
    while time.time() < deadline:
        try:
            with socket.create_connection(("127.0.0.1", 8765), timeout=0.5):
                return proc
        except OSError:
            time.sleep(0.25)
    raise RuntimeError("Core did not open TCP port 8765 within 20s")


def write_csv(path: Path, rows: list[dict[str, Any]]) -> None:
    if not rows:
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(rows)


# ---------------------------------------------------------------------------
# Experiment 1A: Structural Assignment (WeightedMatch vs GreedyWeightedMatch)
# ---------------------------------------------------------------------------
def run_exp_1a_assignment(mcp: McpClient) -> dict[str, Any]:
    print("[Exp 1A] PairAssignment: WeightedMatch vs GreedyWeightedMatch (300 instances)...", flush=True)
    rng = random.Random(20261226)
    rows: list[dict[str, Any]] = []
    sizes = [4, 8, 12, 20]
    regimes = ["distinct", "competing", "dense_noisy"]
    trials_per_cell = 25

    for n in sizes:
        for regime in regimes:
            for t in range(trials_per_cell):
                left = [f"L{i}" for i in range(n)]
                right = [f"R{j}" for j in range(n)]
                weights = []
                for i in range(n):
                    for j in range(n):
                        if regime == "distinct":
                            w = 0.85 + rng.uniform(0.0, 0.14) if i == j else rng.uniform(0.05, 0.45)
                        elif regime == "competing":
                            # Classic greedy trap: a tempting shared target R0 with slightly higher weight
                            if i == j:
                                w = 0.72 + rng.uniform(0.0, 0.08)
                            elif j == (i + 1) % n:
                                w = 0.78 + rng.uniform(0.0, 0.09)
                            else:
                                w = rng.uniform(0.10, 0.55)
                        else:  # dense_noisy
                            w = rng.uniform(0.30, 0.95)
                        weights.append({"left": left[i], "right": right[j], "weight": round(w, 6)})

                inp = {"leftItems": left, "rightItems": right, "weights": weights}
                case_id = f"assign_n{n}_{regime}_t{t:02d}"
                r_opt = mcp.run_op("escoria.operations.matching.WeightedMatch", inp, f"exp1a:{case_id}:opt")
                r_grd = mcp.run_op("escoria.operations.matching.GreedyWeightedMatch", inp, f"exp1a:{case_id}:greedy")

                w_opt = float(r_opt["output"]["totalWeight"])
                w_grd = float(r_grd["output"]["totalWeight"])
                gap_rel = (w_opt - w_grd) / w_opt if w_opt > 0 else 0.0
                opt_pairs = {(m["left"], m["right"]) for m in r_opt["output"]["matches"]}
                grd_pairs = {(m["left"], m["right"]) for m in r_grd["output"]["matches"]}
                pair_disagree = 1.0 - (len(opt_pairs & grd_pairs) / max(1, len(opt_pairs)))

                rows.append({
                    "case_id": case_id,
                    "n": n,
                    "regime": regime,
                    "opt_run_id": r_opt["id"],
                    "greedy_run_id": r_grd["id"],
                    "opt_weight": round(w_opt, 6),
                    "greedy_weight": round(w_grd, 6),
                    "rel_optimality_gap": round(gap_rel, 6),
                    "greedy_suboptimal": int(w_opt - w_grd > 1e-9),
                    "pair_disagreement_rate": round(pair_disagree, 6),
                    "opt_ms": round(parse_iso_ms(r_opt["startedAt"], r_opt["finishedAt"]) or 0.0, 3),
                    "greedy_ms": round(parse_iso_ms(r_grd["startedAt"], r_grd["finishedAt"]) or 0.0, 3),
                })

    write_csv(RESULTS_DIR / "exp1a_assignment.csv", rows)

    summary = []
    for regime in regimes:
        for n in sizes:
            cell = [r for r in rows if r["regime"] == regime and r["n"] == n]
            summary.append({
                "regime": regime,
                "n": n,
                "instances": len(cell),
                "suboptimal_pct": round(100.0 * sum(r["greedy_suboptimal"] for r in cell) / len(cell), 1),
                "mean_gap_pct": round(100.0 * statistics.mean(r["rel_optimality_gap"] for r in cell), 3),
                "max_gap_pct": round(100.0 * max(r["rel_optimality_gap"] for r in cell), 3),
                "mean_pair_disagree_pct": round(100.0 * statistics.mean(r["pair_disagreement_rate"] for r in cell), 1),
                "mean_opt_ms": round(statistics.mean(r["opt_ms"] for r in cell), 3),
                "mean_greedy_ms": round(statistics.mean(r["greedy_ms"] for r in cell), 3),
            })
    return {"total_runs": len(rows) * 2, "summary": summary}


# ---------------------------------------------------------------------------
# Experiment 1B: Retrieval & Abstention (Lexical vs Dense E5 vs Hybrid)
# ---------------------------------------------------------------------------
def build_retrieval_dataset() -> tuple[list[str], list[dict[str, Any]]]:
    domains = [
        ("databases", [
            ("SQLite WAL mode allows concurrent readers while a single writer appends pages to the write-ahead log file.",
             "SQLite WAL concurrent readers write-ahead log",
             "How can multiple read queries execute simultaneously during a write transaction in an embedded database?"),
            ("B-tree indexes accelerate range predicates and ordered scans on primary keys in relational storage engines.",
             "B-tree index range predicates ordered scans",
             "Which data structure speeds up interval lookups and sorted traversal over table identifiers?"),
            ("Foreign key constraints enforce referential integrity between parent and child tables during deletes.",
             "Foreign key referential integrity parent child deletes",
             "What database rule stops orphaned rows when removing a record referenced elsewhere?"),
            ("Vacuuming a SQLite file rebuilds the database to reclaim unused pages after bulk row deletions.",
             "SQLite vacuum rebuild reclaim unused pages deletions",
             "How do you shrink disk space occupied by freed storage blocks after erasing many records?"),
            ("Prepared statements separate SQL parsing from parameter binding to prevent injection and reduce overhead.",
             "Prepared statements SQL parsing parameter binding injection",
             "Why compile a query template once and supply values separately when executing repeated lookups?"),
            ("Checkpoint operations flush committed frames from the write-ahead log back into the main database file.",
             "Checkpoint flush frames write-ahead log main database",
             "What process transfers logged modifications permanently into the primary storage file?"),
            ("Composite indexes follow the leftmost prefix rule when matching multi-column filter clauses.",
             "Composite index leftmost prefix multi-column filter",
             "Why does column ordering matter when filtering on only the first fields of a combined lookup key?"),
            ("ACID durability guarantees that committed transactions survive sudden power loss or process crashes.",
             "ACID durability committed transactions survive power loss",
             "Which transactional property ensures saved changes remain intact after an abrupt machine shutdown?"),
            ("Query planners estimate table cardinality using histogram statistics to pick hash or nested-loop joins.",
             "Query planner cardinality histogram hash nested-loop join",
             "How does a relational engine decide which join algorithm to select from row count summaries?"),
            ("Optimistic concurrency control detects conflicting updates at commit time using version counters.",
             "Optimistic concurrency control conflicting updates version counters",
             "How can simultaneous editors avoid holding locks by verifying revision numbers before saving?"),
        ]),
        ("networking", [
            ("TCP loopback sockets on 127.0.0.1 transfer framed byte streams between local processes without external routing.",
             "TCP loopback socket 127.0.0.1 framed byte streams",
             "How do two programs on the same computer exchange ordered messages over a local network interface?"),
            ("TLS handshakes negotiate symmetric session keys using asymmetric certificates before encrypting payload bytes.",
             "TLS handshake symmetric session keys asymmetric certificates",
             "How do a client and server establish an encrypted channel and verify identity at connection start?"),
            ("DNS resolvers cache A and AAAA records according to each zone entry's time-to-live duration.",
             "DNS resolver cache AAAA records time-to-live",
             "Why does name-to-address translation stay valid locally for a bounded number of seconds?"),
            ("HTTP keep-alive reuses an existing TCP connection across sequential requests to avoid repeated handshakes.",
             "HTTP keep-alive reuse TCP connection sequential requests",
             "How do web clients avoid opening a fresh transport channel for every asset fetched from the same host?"),
            ("Exponential backoff with jitter spaces out client retry attempts to prevent synchronized server overload.",
             "Exponential backoff jitter retry attempts server overload",
             "What waiting strategy stops thousands of failed callers from hammering a recovering service together?"),
            ("Length-prefixed framing writes a four-byte integer header before each JSON message on a raw stream.",
             "Length-prefixed framing four-byte header JSON message stream",
             "How can a receiver know exact message boundaries when reading structured payloads over a continuous pipe?"),
            ("MTU path discovery determines the largest packet size that traverses routers without IP fragmentation.",
             "MTU path discovery largest packet size IP fragmentation",
             "How does a sender avoid splitting datagrams into smaller chunks across intermediate links?"),
            ("Reverse proxies terminate incoming client connections and forward requests to internal backend workers.",
             "Reverse proxy terminate client connections internal backend",
             "What edge component accepts external traffic and routes it behind the scenes to application servers?"),
            ("UDP datagrams provide low-overhead unordered delivery suited to real-time telemetry and voice packets.",
             "UDP datagram unordered delivery real-time telemetry voice",
             "Which transport protocol sacrifices retransmission guarantees to minimize delay for live streams?"),
            ("CIDR notation expresses IP subnet masks as a trailing bit-prefix count such as 192.168.1.0/24.",
             "CIDR notation IP subnet mask bit-prefix count",
             "How are network address ranges written compactly by specifying leading routing bits?"),
        ]),
        ("jvm_systems", [
            ("Java 25 ScopedValue binds immutable context across callees without the memory leaks of ThreadLocal.",
             "Java 25 ScopedValue immutable context ThreadLocal",
             "How can a runtime pass caller identity down a call stack safely without manual cleanup?"),
            ("jlink assembles a minimal custom Java runtime image containing only the required JDK modules.",
             "jlink minimal custom Java runtime image JDK modules",
             "Which tool strips unused standard library packages to shrink a bundled desktop distribution?"),
            ("jpackage wraps a JVM application image and native launchers into a per-user Windows MSI installer.",
             "jpackage native launchers per-user Windows MSI installer",
             "How do you turn a compiled Java program into an installable desktop package with executable entry points?"),
            ("Garbage collection pause times shrink when short-lived objects are reclaimed in the young generation.",
             "Garbage collection pause times short-lived young generation",
             "Why does separating newly allocated temporary data from long-lived structures reduce runtime stalls?"),
            ("ReentrantReadWriteLock permits concurrent reader threads while serializing atomic file writes.",
             "ReentrantReadWriteLock concurrent reader atomic file writes",
             "Which synchronization primitive allows simultaneous lookups while ensuring exclusive access during saves?"),
            ("ClassGraph scans bytecode metadata on the classpath to discover implementations without loading every class.",
             "ClassGraph bytecode metadata classpath discover implementations",
             "How can an application find plugin subclasses at startup without executing their static initializers?"),
            ("The JDK ToolProvider compiler API compiles generated Java source code in memory into class files.",
             "JDK ToolProvider compiler API generated Java source memory",
             "How does a running Java process turn user-written source strings into loadable bytecode at runtime?"),
            ("Platform threads map directly to operating system threads and avoid carrier pinning on blocking sockets.",
             "Platform threads operating system threads carrier pinning sockets",
             "Why might traditional OS-backed execution units outperform lightweight continuations on certain blocking I/O?"),
            ("Atomic file replacement writes to a temporary sibling path before moving it over the target file.",
             "Atomic file replacement temporary sibling path moving target",
             "How do you prevent half-written corrupted files on disk if a program crashes mid-save?"),
            ("Memory-mapped byte buffers expose file regions directly in virtual address space for fast sequential reads.",
             "Memory-mapped byte buffers virtual address space sequential reads",
             "How can a process read large binary artifacts directly through OS page tables without extra copies?"),
        ]),
        ("ml_inference", [
            ("INT8 dynamic quantization reduces ONNX transformer weight size roughly fourfold for CPU execution.",
             "INT8 dynamic quantization ONNX transformer weight size CPU",
             "How can neural network files shrink to a quarter of their float32 footprint for laptop processors?"),
            ("Mean pooling averages non-padding token hidden states before L2 normalization into a unit vector.",
             "Mean pooling non-padding token hidden states L2 normalization",
             "How are variable-length word representations collapsed into a single fixed-length direction vector?"),
            ("Cosine similarity between L2-normalized embeddings reduces to a single floating-point dot product.",
             "Cosine similarity L2-normalized embeddings dot product",
             "Why does comparing unit-length dense vectors only require multiplying and summing corresponding coordinates?"),
            ("Cross-encoder rerankers jointly attend to query and passage tokens at higher latency than bi-encoders.",
             "Cross-encoder reranker jointly attend query passage bi-encoder",
             "Why is scoring a pair together more accurate but slower than precomputing document vectors separately?"),
            ("Extractive question answering predicts start and end token logits to locate a verbatim answer span.",
             "Extractive question answering start end token logits span",
             "How does a span-prediction network highlight an exact substring inside a reference document?"),
            ("Natural language inference classifies a premise-hypothesis pair as entailment, contradiction, or neutral.",
             "Natural language inference premise hypothesis entailment contradiction neutral",
             "Which model task judges whether one statement logically follows from or conflicts with a source text?"),
            ("Multinomial Naive Bayes with Laplace smoothing estimates class posteriors from word frequency counts.",
             "Multinomial Naive Bayes Laplace smoothing word frequency counts",
             "How does a simple probabilistic text classifier avoid zero probabilities for unseen vocabulary terms?"),
            ("K-means clustering partitions dense vectors into k groups by alternating assignment and centroid updates.",
             "K-means clustering dense vectors assignment centroid updates",
             "Which iterative unsupervised algorithm groups embeddings around representative mean points?"),
            ("BM25 scores lexical relevance using term frequency saturation, inverse document frequency, and length normalization.",
             "BM25 lexical relevance term frequency saturation length normalization",
             "How does standard keyword search penalize overly long documents and very common words?"),
            ("SHA-256 content digests detect when a persisted vector index no longer matches the active encoder weights.",
             "SHA-256 digest persisted vector index active encoder weights",
             "How can a system verify that saved embeddings were generated by the exact same model file?"),
        ]),
        ("algorithms", [
            ("The Hungarian algorithm solves maximum-weight bipartite matching in cubic time for balanced graphs.",
             "Hungarian algorithm maximum-weight bipartite matching cubic time",
             "Which combinatorial method finds the globally optimal one-to-one pairing between two sets of items?"),
            ("Myers diff algorithm computes a shortest edit script between two line sequences using diagonal frontier search.",
             "Myers diff shortest edit script line sequences diagonal",
             "How do version control tools find the minimal insertions and deletions transforming one text into another?"),
            ("Levenshtein edit distance counts the minimum character insertions, deletions, and substitutions between strings.",
             "Levenshtein edit distance character insertions deletions substitutions",
             "What string metric measures how many single-letter typos separate two words?"),
            ("Connected components in a thresholded similarity graph group transitive neighbors without specifying k upfront.",
             "Connected components thresholded similarity graph transitive neighbors",
             "How can you cluster items by linking close pairs and taking each linked island as a group?"),
            ("Ordinary least squares linear regression fits slope and intercept by minimizing squared residual errors.",
             "Ordinary least squares linear regression slope intercept residuals",
             "How do you estimate a straight-line trend through noisy numeric observations?"),
            ("Median absolute deviation provides a robust dispersion estimate less sensitive to outliers than standard deviation.",
             "Median absolute deviation robust dispersion outliers standard deviation",
             "Which spread statistic resists distortion when a dataset contains extreme anomalous spikes?"),
            ("Priority queues backed by binary heaps maintain the top-k highest scoring items in O(n log k) time.",
             "Priority queue binary heap top-k scoring O(n log k)",
             "How do you retain only the best few search results from a huge stream without sorting everything?"),
            ("Trie prefix trees enable fast dictionary lookup and autocomplete proportional to query string length.",
             "Trie prefix tree dictionary lookup autocomplete string length",
             "Which branching character structure retrieves all words sharing a common beginning rapidly?"),
            ("Topological sorting orders vertices of a directed acyclic graph so every dependency precedes its dependents.",
             "Topological sorting directed acyclic graph dependency precedes",
             "How do build tools determine a valid compilation sequence when modules rely on each other?"),
            ("Reservoir sampling selects a uniform random subset of fixed size from a stream of unknown total length.",
             "Reservoir sampling uniform random subset stream unknown length",
             "How can you pick an unbiased sample of k records in a single pass when you do not know how many will arrive?"),
        ]),
    ]

    # Build 100 passages (50 core + 50 additional domain distractors across 5 more domains)
    extra_passages = [
        # 10 OS / desktop
        "Windows AppUserModelID identifies packaged Store applications independently of raw executable file paths.",
        "NTFS directory junctions can redirect filesystem traversal into sibling folders unless reparse points are checked.",
        "Desktop screen capture scales logical coordinates by per-monitor DPI factors on mixed-resolution displays.",
        "Clipboard ownership on Windows uses format identifiers for plain Unicode text, HTML fragments, and bitmap images.",
        "Subprocess stdout and stderr pipes must be drained concurrently to avoid deadlocking child commands.",
        "Scheduled background timers wake dormant tasks on wall-clock intervals without polling in a busy loop.",
        "Windows FileHandler logging appends timestamped UTF-8 records into rotating text files readable by frontends.",
        "Per-user installations under LocalAppData avoid administrator elevation prompts during application upgrades.",
        "PowerShell cmdlets pass structured .NET objects through pipelines rather than raw unformatted text streams.",
        "Process working set measures physical RAM pages currently resident, distinct from total committed private bytes.",
        # 10 audio / OCR / documents
        "Tesseract OCR segments rasterized page images into word bounding boxes with confidence scores.",
        "PDFBox extracts native embedded character streams directly from digital PDFs without rasterization.",
        "Fallback OCR triggers only on scanned PDF pages whose native extracted text is empty or negligible.",
        "Vosk offline speech recognition decodes 16 kHz mono PCM audio streams into time-aligned word tokens.",
        "Stereo 44.1 kHz WAV recordings must be downmixed and resampled to 16 kHz mono before ASR decoding.",
        "Apache POI parses OOXML Word documents into paragraphs, tables, and hyperlink targets on the JVM.",
        "JBIG2 and JPEG 2000 ImageIO plugins enable decoding compressed monochrome and archival scanned PDF pages.",
        "UTF-16 code-unit offsets in Java strings map extracted answer spans back to exact source character positions.",
        "Overlapping sliding text windows prevent long documents from truncating answers past a 512-token model limit.",
        "Deterministic regex and key-value parsers extract structured invoice fields with zero neural inference cost.",
        # 10 software architecture
        "Separating the resident Core process from JavaFX frontends allows computations to survive UI restarts.",
        "Concrete Java records for Operation inputs and outputs eliminate generic reflection hacks across the wire.",
        "Making Operation.execute protected enforces at compile time that all invocations pass through Core.run.",
        "Explicit top-level checkpoint statements let ResumableRoutines continue after restarts without parent-run replay.",
        "Shared Operation constructors allow Routines to reuse warm loaded models across repeated invocations.",
        "Owner sovereignty means local files, configuration, and execution remain strictly on the user's own hardware.",
        "An incorrect computational prediction is a normal data outcome, distinct from a runtime execution failure.",
        "Family interfaces group truly interchangeable implementations rather than unrelated operations sharing a signature.",
        "Asynchronous SQLite recording keeps JSON serialization and disk writes off computational execution threads.",
        "Static Javadoc generated at build time documents Operations, Families, and Toolkit helpers offline.",
        # 10 finance / ops distractors
        "Quarterly budget variance compares planned departmental expenditure against actual invoiced disbursements.",
        "Double-entry bookkeeping requires every debit ledger entry to balance against a corresponding credit entry.",
        "Amortization schedules split fixed-rate loan installments into declining interest and rising principal portions.",
        "Value-added tax invoices list net subtotal, applicable percentage rate, tax amount, and gross payable total.",
        "Purchase order three-way matching verifies agreement among the order, delivery receipt, and supplier bill.",
        "Depreciation spreads the acquisition cost of capital hardware evenly across its expected useful service life.",
        "Cash flow forecasting tracks expected receivables and scheduled payables over rolling thirty-day windows.",
        "Currency conversion applies the settlement-date exchange rate rather than the original quotation date.",
        "Audit trails preserve immutable timestamps and operator identities for every financial state transition.",
        "Threshold approval rules flag expense reimbursements exceeding predefined per-diem travel limits.",
        # 10 science / math distractors
        "Fourier transforms decompose time-domain waveforms into constituent sinusoidal frequency amplitudes.",
        "Bayesian posterior updates combine prior belief distributions with observed likelihood evidence.",
        "Eigenvalue decomposition diagonalizes symmetric matrices into orthogonal principal axes of variance.",
        "Monte Carlo integration approximates high-dimensional integrals by averaging randomly sampled evaluations.",
        "Shannon entropy quantifies the expected minimum bits required to encode symbols from a probability distribution.",
        "Kullback-Leibler divergence measures the asymmetric information loss when approximating one distribution with another.",
        "Convex optimization guarantees that any local minimum of a convex objective over a convex set is globally optimal.",
        "Stratified cross-validation preserves class proportions across folds when estimating classifier generalization.",
        "Precision-recall curves remain informative under severe class imbalance where accuracy becomes misleading.",
        "Area under the ROC curve equals the probability that a random positive instance outranks a random negative.",
    ]

    passages: list[str] = []
    queries: list[dict[str, Any]] = []
    # First 50 passages come from the 5 structured domains; pick 4 items per domain = 20 lexical + 20 paraphrase
    for d_idx, (domain, items) in enumerate(domains):
        for i_idx, (text, lex_q, para_q) in enumerate(items):
            p_idx = len(passages)
            passages.append(text)
            if i_idx < 4:
                queries.append({
                    "query_id": f"lex_{domain}_{i_idx}",
                    "stratum": "lexical",
                    "query": lex_q,
                    "target_idx": p_idx,
                })
                queries.append({
                    "query_id": f"para_{domain}_{i_idx}",
                    "stratum": "paraphrase",
                    "query": para_q,
                    "target_idx": p_idx,
                })
    passages.extend(extra_passages)
    assert len(passages) == 100

    # 20 genuinely out-of-domain negative queries (cooking, botany, astronomy, sports, music)
    negatives = [
        "How long should sourdough bread proof at room temperature before scoring the crust?",
        "Which Mediterranean olive cultivars tolerate prolonged summer drought in rocky limestone soil?",
        "What orbital resonance keeps Jupiter's Galilean moons Io, Europa, and Ganymede synchronized?",
        "How does a cello luthiery soundpost position alter projection on the lower C string?",
        "When should backyard apple trees be winter-pruned to maximize fruiting spurs?",
        "What causes the distinct floral aroma of freshly roasted Ethiopian Yirgacheffe coffee beans?",
        "How do migratory Arctic terns navigate between polar breeding grounds and Antarctic waters?",
        "Which chess opening variations arise after the Sicilian Najdorf pawn structure?",
        "How does fermentation temperature affect ester formation in Belgian abbey ales?",
        "What geological forces formed the limestone karst towers of Guilin in southern China?",
        "How do reef-building corals expel symbiotic zooxanthellae during marine heatwaves?",
        "Which Baroque harpsichord temperaments allow modulation across distant musical keys?",
        "How should cast-iron skillets be seasoned with polymerized flaxseed oil without flaking?",
        "What aerodynamic design allows peregrine falcons to stabilize during high-speed stoops?",
        "How do alpine glaciers carve U-shaped valleys and terminal moraines over millennia?",
        "Which watercolor pigments exhibit natural granulation on cold-pressed cotton rag paper?",
        "How does tidal locking synchronize the Moon's rotation period with its Earth orbit?",
        "What soil pH range turns bigleaf hydrangea blossoms blue instead of pink?",
        "How do marathon runners pace carbohydrate intake to avoid glycogen depletion at mile twenty?",
        "Which Renaissance fresco pigments required application onto wet lime plaster before drying?",
    ]
    for i, q in enumerate(negatives):
        queries.append({
            "query_id": f"neg_{i:02d}",
            "stratum": "negative",
            "query": q,
            "target_idx": -1,
        })

    return passages, queries


def compute_auroc(pos_scores: list[float], neg_scores: list[float]) -> float:
    if not pos_scores or not neg_scores:
        return 0.0
    wins = 0.0
    for p in pos_scores:
        for n in neg_scores:
            if p > n:
                wins += 1.0
            elif p == n:
                wins += 0.5
    return wins / (len(pos_scores) * len(neg_scores))


def run_exp_1b_retrieval(mcp: McpClient) -> dict[str, Any]:
    print("[Exp 1B] Retrieval & Abstention: Lexical vs Dense E5 vs Hybrid (100 passages x 60 queries)...", flush=True)
    passages, queries = build_retrieval_dataset()
    (DATASETS_DIR / "exp1b_retrieval.json").write_text(
        json.dumps({"passages": passages, "queries": queries}, indent=2), encoding="utf-8"
    )

    # Prepare lexical & E5 collections once so Exp 1B evaluates exact ranking quality without 60x re-encoding 100 docs
    prep_lex = mcp.run_op(
        "escoria.operations.ranking.LexicalIndexPrepare",
        {"collectionName": "exp1b_corpus", "items": passages},
        "exp1b:prep:lexical",
    )
    prep_vec = mcp.run_op(
        "escoria.operations.ranking.OnnxVectorPrepare",
        {"collectionName": "exp1b_corpus", "items": passages, "role": "PASSAGE"},
        "exp1b:prep:vector",
    )

    methods = [
        ("lexical", "escoria.operations.ranking.PreparedLexicalRank"),
        ("dense_e5", "escoria.routines.ranking.PreparedVectorRankRoutine"),
        ("hybrid", "escoria.routines.ranking.PreparedHybridRankRoutine"),
    ]

    rows: list[dict[str, Any]] = []
    for method_name, op_class in methods:
        for q in queries:
            r = mcp.run_op(
                op_class,
                {"query": q["query"], "collectionName": "exp1b_corpus", "topK": 5},
                f"exp1b:{method_name}:{q['query_id']}",
            )
            matches = r["output"]["matches"]
            top_indices = [m["index"] for m in matches]
            top1_score = matches[0]["score"] if matches else 0.0
            target = q["target_idx"]
            rank_pos = (top_indices.index(target) + 1) if (target >= 0 and target in top_indices) else 0
            rr = (1.0 / rank_pos) if rank_pos > 0 else 0.0
            rows.append({
                "method": method_name,
                "query_id": q["query_id"],
                "stratum": q["stratum"],
                "target_idx": target,
                "top1_idx": top_indices[0] if top_indices else -1,
                "top1_score": round(float(top1_score), 6),
                "rank_pos": rank_pos,
                "hit_at_1": int(rank_pos == 1),
                "hit_at_3": int(0 < rank_pos <= 3),
                "rr": round(rr, 6),
                "run_id": r["id"],
                "duration_ms": round(parse_iso_ms(r["startedAt"], r["finishedAt"]) or 0.0, 3),
            })

    write_csv(RESULTS_DIR / "exp1b_retrieval.csv", rows)

    summary = []
    for method_name, _ in methods:
        m_rows = [r for r in rows if r["method"] == method_name]
        pos_scores = [r["top1_score"] for r in m_rows if r["stratum"] != "negative"]
        neg_scores = [r["top1_score"] for r in m_rows if r["stratum"] == "negative"]
        auroc = compute_auroc(pos_scores, neg_scores)
        for stratum in ["lexical", "paraphrase", "negative"]:
            s_rows = [r for r in m_rows if r["stratum"] == stratum]
            summary.append({
                "method": method_name,
                "stratum": stratum,
                "n": len(s_rows),
                "recall_at_1": round(statistics.mean(r["hit_at_1"] for r in s_rows), 4) if stratum != "negative" else None,
                "recall_at_3": round(statistics.mean(r["hit_at_3"] for r in s_rows), 4) if stratum != "negative" else None,
                "mrr": round(statistics.mean(r["rr"] for r in s_rows), 4) if stratum != "negative" else None,
                "mean_top1_score": round(statistics.mean(r["top1_score"] for r in s_rows), 4),
                "min_top1_score": round(min(r["top1_score"] for r in s_rows), 4),
                "max_top1_score": round(max(r["top1_score"] for r in s_rows), 4),
                "pos_vs_neg_auroc": round(auroc, 4) if stratum == "negative" else None,
                "mean_ms": round(statistics.mean(r["duration_ms"] for r in s_rows), 2),
            })

    return {
        "prep_lexical_run_id": prep_lex["id"],
        "prep_lexical_ms": round(parse_iso_ms(prep_lex["startedAt"], prep_lex["finishedAt"]) or 0.0, 2),
        "prep_vector_run_id": prep_vec["id"],
        "prep_vector_ms": round(parse_iso_ms(prep_vec["startedAt"], prep_vec["finishedAt"]) or 0.0, 2),
        "total_runs": len(rows) + 2,
        "summary": summary,
    }


# ---------------------------------------------------------------------------
# Experiment 1C: Evidence Evaluation & Extraction Ablation (strictly English)
# ---------------------------------------------------------------------------
def build_evidence_dataset() -> list[dict[str, Any]]:
    # 20 structured numeric/date/boolean/unit cases + 20 unstructured English NLI cases
    def tv_num(val: float, unit: str | None = None) -> dict[str, Any]:
        return {"kind": "NUMBER", "numberValue": val, "unit": unit, "textValue": None, "booleanValue": None, "temporalValue": None}

    def tv_date(iso: str) -> dict[str, Any]:
        return {"kind": "TEMPORAL", "numberValue": None, "unit": None, "textValue": None, "booleanValue": None, "temporalValue": iso}

    def tv_bool(b: bool) -> dict[str, Any]:
        return {"kind": "BOOLEAN", "numberValue": None, "unit": None, "textValue": None, "booleanValue": b, "temporalValue": None}

    def tv_txt(s: str) -> dict[str, Any]:
        return {"kind": "TEXT", "numberValue": None, "unit": None, "textValue": s, "booleanValue": None, "temporalValue": None}

    structured = [
        # Numeric >= / <= / == / != (supported and contradicted)
        ("s01", "Invoice summary: Total: 450 EUR. Approved by finance.", "The total amount is at least 400 EUR.",
         {"factKey": "Total", "operator": "GE", "target": tv_num(400, "EUR"), "values": None},
         {"fieldName": "Total", "description": "Total amount", "patternHint": r"\d+(?:\.\d+)?\s*EUR"}, "SUPPORTED"),
        ("s02", "Invoice summary: Total: 320 EUR. Approved by finance.", "The total amount is at least 400 EUR.",
         {"factKey": "Total", "operator": "GE", "target": tv_num(400, "EUR"), "values": None},
         {"fieldName": "Total", "description": "Total amount", "patternHint": r"\d+(?:\.\d+)?\s*EUR"}, "CONTRADICTED"),
        ("s03", "Server metrics: Latency: 18 ms. Status healthy.", "The server latency is at most 25 ms.",
         {"factKey": "Latency", "operator": "LE", "target": tv_num(25, "ms"), "values": None},
         {"fieldName": "Latency", "description": "Latency", "patternHint": r"\d+(?:\.\d+)?\s*ms"}, "SUPPORTED"),
        ("s04", "Server metrics: Latency: 85 ms. Status degraded.", "The server latency is at most 25 ms.",
         {"factKey": "Latency", "operator": "LE", "target": tv_num(25, "ms"), "values": None},
         {"fieldName": "Latency", "description": "Latency", "patternHint": r"\d+(?:\.\d+)?\s*ms"}, "CONTRADICTED"),
        ("s05", "Hardware spec: RAM: 24 GB. CPU: i7-8750H.", "The machine has at least 16 GB of RAM.",
         {"factKey": "RAM", "operator": "GE", "target": tv_num(16, "GB"), "values": None},
         {"fieldName": "RAM", "description": "RAM size", "patternHint": r"\d+\s*GB"}, "SUPPORTED"),
        ("s06", "Hardware spec: RAM: 8 GB. CPU: i5-8250U.", "The machine has at least 16 GB of RAM.",
         {"factKey": "RAM", "operator": "GE", "target": tv_num(16, "GB"), "values": None},
         {"fieldName": "RAM", "description": "RAM size", "patternHint": r"\d+\s*GB"}, "CONTRADICTED"),
        ("s07", "Temperature log: CoreTemp: 92 C. Fan at maximum.", "The core temperature is below 80 C.",
         {"factKey": "CoreTemp", "operator": "LT", "target": tv_num(80, "C"), "values": None},
         {"fieldName": "CoreTemp", "description": "Core temperature", "patternHint": r"\d+\s*C"}, "CONTRADICTED"),
        ("s08", "Temperature log: CoreTemp: 64 C. Fan normal.", "The core temperature is below 80 C.",
         {"factKey": "CoreTemp", "operator": "LT", "target": tv_num(80, "C"), "values": None},
         {"fieldName": "CoreTemp", "description": "Core temperature", "patternHint": r"\d+\s*C"}, "SUPPORTED"),
        # Unit mismatch -> must be UNRESOLVED deterministically!
        ("s09", "Budget sheet: Total: 500 USD. Regional office.", "The total is at least 400 EUR.",
         {"factKey": "Total", "operator": "GE", "target": tv_num(400, "EUR"), "values": None},
         {"fieldName": "Total", "description": "Total", "patternHint": r"\d+\s*USD"}, "UNRESOLVED"),
        ("s10", "Storage check: FreeDisk: 512 MB. Warning issued.", "Available disk space is at least 10 GB.",
         {"factKey": "FreeDisk", "operator": "GE", "target": tv_num(10, "GB"), "values": None},
         {"fieldName": "FreeDisk", "description": "Free disk", "patternHint": r"\d+\s*MB"}, "UNRESOLVED"),
        # Temporal comparisons
        ("s11", "Submission record: Deadline: 2027-01-10. Draft ready.", "The deadline is after 2027-01-01.",
         {"factKey": "Deadline", "operator": "GT", "target": tv_date("2027-01-01"), "values": None},
         {"fieldName": "Deadline", "description": "Deadline date", "patternHint": r"\d{4}-\d{2}-\d{2}"}, "SUPPORTED"),
        ("s12", "Submission record: Deadline: 2026-12-20. PAC3 delivered.", "The deadline is after 2027-01-01.",
         {"factKey": "Deadline", "operator": "GT", "target": tv_date("2027-01-01"), "values": None},
         {"fieldName": "Deadline", "description": "Deadline date", "patternHint": r"\d{4}-\d{2}-\d{2}"}, "CONTRADICTED"),
        ("s13", "Certificate info: Expires: 2026-06-15. Renewal pending.", "The certificate expires before 2026-12-31.",
         {"factKey": "Expires", "operator": "LT", "target": tv_date("2026-12-31"), "values": None},
         {"fieldName": "Expires", "description": "Expiry date", "patternHint": r"\d{4}-\d{2}-\d{2}"}, "SUPPORTED"),
        ("s14", "Certificate info: Expires: 2028-03-01. Valid.", "The certificate expires before 2026-12-31.",
         {"factKey": "Expires", "operator": "LT", "target": tv_date("2026-12-31"), "values": None},
         {"fieldName": "Expires", "description": "Expiry date", "patternHint": r"\d{4}-\d{2}-\d{2}"}, "CONTRADICTED"),
        # Boolean & text equality
        ("s15", "Config audit: OfflineMode: true. Telemetry disabled.", "Offline mode is enabled.",
         {"factKey": "OfflineMode", "operator": "EQ", "target": tv_bool(True), "values": None},
         {"fieldName": "OfflineMode", "description": "Offline mode", "patternHint": r"true|false"}, "SUPPORTED"),
        ("s16", "Config audit: OfflineMode: false. Cloud sync active.", "Offline mode is enabled.",
         {"factKey": "OfflineMode", "operator": "EQ", "target": tv_bool(True), "values": None},
         {"fieldName": "OfflineMode", "description": "Offline mode", "patternHint": r"true|false"}, "CONTRADICTED"),
        ("s17", "Build manifest: Provider: CPU. Threads: 4.", "The ONNX provider is CPU.",
         {"factKey": "Provider", "operator": "EQ", "target": tv_txt("CPU"), "values": None},
         {"fieldName": "Provider", "description": "ONNX provider", "patternHint": r"CPU|CUDA|DIRECT_ML"}, "SUPPORTED"),
        ("s18", "Build manifest: Provider: CUDA. Threads: 4.", "The ONNX provider is CPU.",
         {"factKey": "Provider", "operator": "EQ", "target": tv_txt("CPU"), "values": None},
         {"fieldName": "Provider", "description": "ONNX provider", "patternHint": r"CPU|CUDA|DIRECT_ML"}, "CONTRADICTED"),
        # Missing fact -> UNRESOLVED
        ("s19", "Project notes: Meeting moved to Friday afternoon.", "The total amount is at least 400 EUR.",
         {"factKey": "Total", "operator": "GE", "target": tv_num(400, "EUR"), "values": None},
         {"fieldName": "Total", "description": "Total", "patternHint": r"\d+\s*EUR"}, "UNRESOLVED"),
        ("s20", "System log: Core startup completed cleanly in 420 ms.", "The certificate expires before 2026-12-31.",
         {"factKey": "Expires", "operator": "LT", "target": tv_date("2026-12-31"), "values": None},
         {"fieldName": "Expires", "description": "Expiry date", "patternHint": r"\d{4}-\d{2}-\d{2}"}, "UNRESOLVED"),
    ]

    # 20 strictly English linguistic NLI cases (7 SUPPORTED, 7 CONTRADICTED, 6 NEUTRAL)
    prose = [
        ("p01", "The resident Core process continues executing background runs even after the JavaFX Dashboard window is closed.",
         "Closing the Dashboard does not stop running operations in the Core.", "SUPPORTED"),
        ("p02", "All SQLite records and compiled routine classes remain stored on the owner's local disk.",
         "User data is kept locally on the owner's computer.", "SUPPORTED"),
        ("p03", "The installer bundles a trimmed Java 25 runtime built with jlink so no system JDK is required.",
         "Users do not need to install a separate JDK beforehand.", "SUPPORTED"),
        ("p04", "Each operation receives its own platform thread managed by the Core executor.",
         "Operations run on platform threads managed by Core.", "SUPPORTED"),
        ("p05", "When a routine fails to compile, the original source code remains saved in SQLite for editing.",
         "A compilation error does not erase the saved routine source.", "SUPPORTED"),
        ("p06", "The quantized E5 encoder runs locally on the CPU without contacting any external web service.",
         "Embedding computation works offline on the local processor.", "SUPPORTED"),
        ("p07", "After a Core restart, interrupted resumable routines wake from their latest recorded checkpoint.",
         "Resumable routines can continue from a checkpoint after restarting.", "SUPPORTED"),
        ("p08", "The application runs strictly on the user's local machine and never uploads personal files to a cloud API.",
         "Personal files are automatically uploaded to a remote cloud server.", "CONTRADICTED"),
        ("p09", "Closing the Dashboard disconnects the TCP socket while leaving active Core runs untouched.",
         "Closing the Dashboard immediately terminates every active run in Core.", "CONTRADICTED"),
        ("p10", "The default configuration executes ONNX Runtime models on the CPU with four threads.",
         "ONNX Runtime refuses to run without an NVIDIA CUDA GPU.", "CONTRADICTED"),
        ("p11", "The compiled routine classes are loaded at startup from the writable classes directory.",
         "Compiled routines cannot be loaded from the local filesystem.", "CONTRADICTED"),
        ("p12", "An incorrect computational prediction is returned as a normal output rather than an execution crash.",
         "Every wrong prediction throws a fatal exception and crashes Core.", "CONTRADICTED"),
        ("p13", "The Dashboard and Companion are independent processes that communicate with Core over loopback TCP.",
         "The Companion cannot start unless the Dashboard process is running.", "CONTRADICTED"),
        ("p14", "Historical run records remain accessible in SQLite across restarts without a deletion policy.",
         "All run history is wiped automatically every time Core shuts down.", "CONTRADICTED"),
        ("p15", "The Core listens on loopback TCP port 47111 for JSON requests from local frontends.",
         "The user prefers dark mode in the Dashboard editor.", "NEUTRAL"),
        ("p16", "The test laptop has an Intel Core i7-8750H processor and 24 gigabytes of system memory.",
         "The laptop battery lasts six hours during video playback.", "NEUTRAL"),
        ("p17", "Tesseract OCR extracts word bounding boxes from rasterized PNG images.",
         "The PDF document contains twelve chapters written in Catalan.", "NEUTRAL"),
        ("p18", "BM25 scores documents using term frequency saturation and inverse document frequency.",
         "The search index was rebuilt on Tuesday morning before breakfast.", "NEUTRAL"),
        ("p19", "JGraphT computes maximum-weight bipartite matchings over positive edge weights.",
         "The developer installed Maven using Chocolatey last month.", "NEUTRAL"),
        ("p20", "Routine sources are stored in SQLite tables managed by a single background writer thread.",
         "The Companion window uses a translucent circular geometry.", "NEUTRAL"),
    ]

    cases = []
    for cid, src, stmt, pred, tgt, expected in structured:
        cases.append({
            "case_id": cid,
            "stratum": "structured",
            "sourceText": src,
            "claim": {"statement": stmt, "structuredPredicate": pred, "extractionTarget": tgt},
            "nli_only_claim": {"statement": stmt, "structuredPredicate": None, "extractionTarget": None},
            "expected": expected,
        })
    for cid, src, stmt, expected in prose:
        cases.append({
            "case_id": cid,
            "stratum": "prose_nli",
            "sourceText": src,
            "claim": {"statement": stmt, "structuredPredicate": None, "extractionTarget": None},
            "nli_only_claim": {"statement": stmt, "structuredPredicate": None, "extractionTarget": None},
            "expected": expected,
        })
    return cases


def build_extraction_dataset() -> list[dict[str, Any]]:
    # 15 structured key-value + 10 unstructured English prose + 5 unanswerable negatives
    structured = [
        ("ex_s01", "Order Confirmation\nOrderID: ORD-88412\nCustomer: Elena Vidal\nTotal: 245.50 EUR", "OrderID", "What is the order ID?", r"ORD-\d+", "ORD-88412"),
        ("ex_s02", "Server Report\nHostname: workstation-01\nPort: 47111\nStatus: RUNNING", "Port", "What port is the server using?", r"\d+", "47111"),
        ("ex_s03", "Build Metadata\nCommit: 62b674f\nBranch: stage2-mcp-experiments\nJava: 25.0.5.1", "Commit", "What is the git commit hash?", r"[0-9a-f]{7,40}", "62b674f"),
        ("ex_s04", "Invoice #91\nVendor: Acme Hardware\nAmount: 1299 EUR\nDue: 2027-01-15", "Due", "What is the due date?", r"\d{4}-\d{2}-\d{2}", "2027-01-15"),
        ("ex_s05", "Hardware Inventory\nGPU: GTX 1050 Ti\nVRAM: 4096 MB\nRAM: 24 GB", "VRAM", "How much VRAM does the GPU have?", r"\d+\s*MB", "4096 MB"),
        ("ex_s06", "Release Notes\nVersion: 1.0.1\nPlatform: Windows-x64\nInstaller: MSI", "Version", "What is the release version?", r"\d+\.\d+\.\d+", "1.0.1"),
        ("ex_s07", "Calibration Log\nSensor: TMP-42\nReading: 23.4 C\nDrift: 0.02 C", "Reading", "What is the sensor reading?", r"\d+(?:\.\d+)?\s*C", "23.4 C"),
        ("ex_s08", "User Profile\nEmail: researcher@example.org\nRole: Owner\nLocale: en_US", "Email", "What is the user's email address?", r"[\w.+-]+@[\w.-]+", "researcher@example.org"),
        ("ex_s09", "Network Config\nBindAddress: 127.0.0.1\nTimeout: 1000 ms\nProtocol: JSON", "BindAddress", "What is the bind address?", r"\d+\.\d+\.\d+\.\d+", "127.0.0.1"),
        ("ex_s10", "Dataset Card\nSamples: 250\nClasses: 5\nLicense: MIT", "License", "What license covers the dataset?", r"[A-Z0-9-]+", "MIT"),
        ("ex_s11", "Benchmark Run\nThreads: 4\nProvider: CPU\nMeanLatency: 6.00 ms", "MeanLatency", "What is the mean latency?", r"\d+(?:\.\d+)?\s*ms", "6.00 ms"),
        ("ex_s12", "Backup Manifest\nArchive: backup-2026-12-26.zip\nFiles: 418\nVerified: true", "Files", "How many files are in the archive?", r"\d+", "418"),
        ("ex_s13", "Model Card\nDimensions: 384\nMaxTokens: 512\nPooling: mean", "Dimensions", "What is the embedding dimensionality?", r"\d+", "384"),
        ("ex_s14", "Task Ticket\nIssue: #160\nPriority: High\nOwner: Core", "Issue", "What is the issue number?", r"#\d+", "#160"),
        ("ex_s15", "Storage Audit\nDatabase: escoria.db\nFormat: SQLite3\nJournalMode: WAL", "JournalMode", "What journal mode is configured?", r"[A-Z]+", "WAL"),
    ]
    prose = [
        ("ex_p01", "The Open University of Catalonia is headquartered in Barcelona and offers an online Computer Engineering degree.",
         "City", "Where is the Open University of Catalonia headquartered?", None, "Barcelona"),
        ("ex_p02", "In 2017, Vaswani and colleagues introduced the Transformer architecture in a landmark neural machine translation paper.",
         "Year", "In what year was the Transformer architecture introduced?", None, "2017"),
        ("ex_p03", "The resident escorIA Core process communicates with JavaFX frontends over a local loopback TCP socket on port 47111.",
         "Port", "Which TCP port does the escorIA Core listen on?", None, "47111"),
        ("ex_p04", "JGraphT implements the Kuhn-Munkres Hungarian algorithm to solve maximum-weight bipartite matching problems exactly.",
         "Algorithm", "Which algorithm does JGraphT use to solve maximum-weight bipartite matching?", None, "Hungarian"),
        ("ex_p05", "All computational state artifacts are persisted as atomic binary files to avoid slow Jackson JSON parsing on hot paths.",
         "Format", "In what format are computational state artifacts persisted?", None, "atomic binary files"),
        ("ex_p06", "The test machine used throughout the thesis is an MSI P65 Creator laptop equipped with 24 GiB of RAM.",
         "Laptop", "Which laptop model is used throughout the thesis?", None, "MSI P65 Creator"),
        ("ex_p07", "Vosk offline speech recognition requires 16 kHz mono PCM audio input to produce word-level timestamps.",
         "SampleRate", "What audio sample rate does Vosk require?", None, "16 kHz"),
        ("ex_p08", "Before saving a prepared vector index, the encoder computes a SHA-256 digest of the model file to guarantee compatibility.",
         "Hash", "Which hash algorithm guarantees vector index compatibility?", None, "SHA-256"),
        ("ex_p09", "During startup, ClassGraph scans bytecode metadata on the classpath to discover Operation subclasses without instantiating them.",
         "Library", "Which library scans bytecode metadata during startup?", None, "ClassGraph"),
        ("ex_p10", "The PAC4 final thesis memory submission deadline is scheduled for January 10, 2027.",
         "Deadline", "When is the PAC4 final thesis submission deadline?", None, "January 10, 2027"),
    ]
    unanswerable = [
        ("ex_u01", "The resident Core listens on loopback TCP and records run metadata asynchronously in SQLite.",
         "Budget", "What is the annual cloud hosting budget in euros?", None, ""),
        ("ex_u02", "Tesseract OCR extracts text and bounding boxes from rendered PNG pages.",
         "Author", "Who painted the ceiling of the Sistine Chapel?", None, ""),
        ("ex_u03", "BM25 ranks candidate passages using term frequency saturation and inverse document frequency.",
         "Phone", "What is the customer support telephone number?", None, ""),
        ("ex_u04", "The Dashboard offers four destinations: Home, Activity, Configuration, and Playground.",
         "LicenseFee", "How much does the enterprise monthly subscription cost?", None, ""),
        ("ex_u05", "Java 25 ScopedValue propagates immutable caller identifiers down the call stack.",
         "FlightNumber", "Which flight number departs from terminal two?", None, ""),
    ]
    cases = []
    for stratum, items in [("structured", structured), ("prose", prose), ("unanswerable", unanswerable)]:
        for cid, src, field, desc, hint, expected in items:
            cases.append({
                "case_id": cid,
                "stratum": stratum,
                "sourceText": src,
                "target": {"fieldName": field, "description": desc, "patternHint": hint},
                "expected": expected,
            })
    return cases


def run_exp_1c_ablation(mcp: McpClient) -> dict[str, Any]:
    print("[Exp 1C] Evidence Evaluation & Extraction Ablation (strictly English)...", flush=True)
    ev_cases = build_evidence_dataset()
    ex_cases = build_extraction_dataset()
    (DATASETS_DIR / "exp1c_evidence.json").write_text(json.dumps(ev_cases, indent=2), encoding="utf-8")
    (DATASETS_DIR / "exp1c_extraction.json").write_text(json.dumps(ex_cases, indent=2), encoding="utf-8")

    ev_methods = [
        ("deterministic", "escoria.routines.evidence.ExtractAndEvaluateRoutine", "claim"),
        ("nli_only", "escoria.operations.evidence.OnnxNliJudge", "nli_only_claim"),
        ("composed", "escoria.routines.evidence.StructuredThenNliRoutine", "claim"),
    ]
    ev_rows: list[dict[str, Any]] = []
    for m_name, op_class, claim_key in ev_methods:
        for c in ev_cases:
            r = mcp.run_op(
                op_class,
                {"sourceText": c["sourceText"], "claim": c[claim_key]},
                f"exp1c_ev:{m_name}:{c['case_id']}",
            )
            verdict = r["output"]["verdict"]
            expected = c["expected"]
            ev_rows.append({
                "method": m_name,
                "case_id": c["case_id"],
                "stratum": c["stratum"],
                "expected": expected,
                "predicted": verdict,
                "correct": int(verdict == expected),
                "false_support": int(verdict == "SUPPORTED" and expected != "SUPPORTED"),
                "abstained": int(verdict == "UNRESOLVED"),
                "run_id": r["id"],
                "duration_ms": round(parse_iso_ms(r["startedAt"], r["finishedAt"]) or 0.0, 2),
            })
    write_csv(RESULTS_DIR / "exp1c_evidence.csv", ev_rows)

    ev_summary = []
    for m_name, _, _ in ev_methods:
        for stratum in ["structured", "prose_nli"]:
            cell = [r for r in ev_rows if r["method"] == m_name and r["stratum"] == stratum]
            ev_summary.append({
                "method": m_name,
                "stratum": stratum,
                "n": len(cell),
                "accuracy": round(statistics.mean(r["correct"] for r in cell), 4),
                "false_support_rate": round(statistics.mean(r["false_support"] for r in cell), 4),
                "unresolved_rate": round(statistics.mean(r["abstained"] for r in cell), 4),
                "mean_ms": round(statistics.mean(r["duration_ms"] for r in cell), 2),
            })

    ex_methods = [
        ("pattern", "escoria.operations.extraction.PatternExtract"),
        ("locate_extract", "escoria.routines.extraction.LocateAndExtractRoutine"),
        ("onnx_qa", "escoria.operations.extraction.OnnxQaExtract"),
    ]
    ex_rows: list[dict[str, Any]] = []
    for m_name, op_class in ex_methods:
        for c in ex_cases:
            r = mcp.run_op(
                op_class,
                {"sourceText": c["sourceText"], "target": c["target"]},
                f"exp1c_ex:{m_name}:{c['case_id']}",
            )
            out = r["output"]
            found = bool(out["found"])
            val = out["value"] or ""
            start, end = int(out["start"]), int(out["end"])
            src = c["sourceText"]
            span_valid = (not found and start == -1 and end == -1 and val == "") or (
                found and 0 <= start <= end <= len(src) and src[start:end] == val
            )
            exp = c["expected"]
            if c["stratum"] == "unanswerable":
                correct = int(not found)
                false_extract = int(found)
            else:
                norm_val = val.strip().lower()
                norm_exp = exp.strip().lower()
                correct = int(found and (norm_val == norm_exp or norm_exp in norm_val or norm_val in norm_exp))
                false_extract = 0
            ex_rows.append({
                "method": m_name,
                "case_id": c["case_id"],
                "stratum": c["stratum"],
                "expected": exp,
                "predicted": val,
                "found": int(found),
                "span_valid": int(span_valid),
                "correct": correct,
                "false_extract": false_extract,
                "run_id": r["id"],
                "duration_ms": round(parse_iso_ms(r["startedAt"], r["finishedAt"]) or 0.0, 2),
            })
    write_csv(RESULTS_DIR / "exp1c_extraction.csv", ex_rows)

    ex_summary = []
    for m_name, _ in ex_methods:
        for stratum in ["structured", "prose", "unanswerable"]:
            cell = [r for r in ex_rows if r["method"] == m_name and r["stratum"] == stratum]
            ex_summary.append({
                "method": m_name,
                "stratum": stratum,
                "n": len(cell),
                "accuracy": round(statistics.mean(r["correct"] for r in cell), 4),
                "span_valid_rate": round(statistics.mean(r["span_valid"] for r in cell), 4),
                "false_extract_rate": round(statistics.mean(r["false_extract"] for r in cell), 4) if stratum == "unanswerable" else None,
                "mean_ms": round(statistics.mean(r["duration_ms"] for r in cell), 2),
            })

    return {
        "evidence_runs": len(ev_rows),
        "extraction_runs": len(ex_rows),
        "evidence_summary": ev_summary,
        "extraction_summary": ex_summary,
    }


# ---------------------------------------------------------------------------
# Experiment 2A: Preparation Amortization & Scaling (D = 25, 100, 400)
# ---------------------------------------------------------------------------
def run_exp_2a_amortization(mcp: McpClient) -> dict[str, Any]:
    print("[Exp 2A] Temporal Amortization: Cold vs Prepared across D in {25, 100, 400}...", flush=True)
    base_passages, queries = build_retrieval_dataset()
    # Expand cleanly to 400 distinct passages with deterministic domain tags
    corpus_400 = list(base_passages)
    for rep in range(1, 4):
        for i, p in enumerate(base_passages):
            corpus_400.append(f"[Archive-{rep}.{i:02d}] {p}")

    sample_queries = [q["query"] for q in queries if q["stratum"] == "lexical"][:10]
    rows: list[dict[str, Any]] = []
    summary = []

    for d in [25, 100, 400]:
        sub = corpus_400[:d]
        col = f"exp2a_d{d}"

        # Lexical: prepare + 10 prepared queries vs 10 cold queries
        r_pl = mcp.run_op("escoria.operations.ranking.LexicalIndexPrepare", {"collectionName": col, "items": sub}, f"exp2a:prep_lex:{d}")
        t_prep_lex = parse_iso_ms(r_pl["startedAt"], r_pl["finishedAt"]) or 0.0
        lex_bin = EXP_ROOT / "information" / "computational-state" / "lexical" / f"{col}.bin"
        lex_bytes = lex_bin.stat().st_size if lex_bin.exists() else 0

        cold_lex_ms, prep_lex_ms = [], []
        for idx, q in enumerate(sample_queries):
            rc = mcp.run_op("escoria.operations.ranking.LexicalRank", {"query": q, "candidates": sub, "topK": 5}, f"exp2a:cold_lex:{d}:{idx}")
            rp = mcp.run_op("escoria.operations.ranking.PreparedLexicalRank", {"query": q, "collectionName": col, "topK": 5}, f"exp2a:prep_lex_q:{d}:{idx}")
            tc = parse_iso_ms(rc["startedAt"], rc["finishedAt"]) or 0.0
            tp = parse_iso_ms(rp["startedAt"], rp["finishedAt"]) or 0.0
            cold_lex_ms.append(tc)
            prep_lex_ms.append(tp)
            rows.append({"family": "lexical", "D": d, "query_idx": idx, "cold_ms": round(tc, 3), "prepared_ms": round(tp, 3), "cold_run_id": rc["id"], "prepared_run_id": rp["id"]})

        mean_cold_l = statistics.mean(cold_lex_ms)
        mean_prep_l = statistics.mean(prep_lex_ms)
        n_star_l = math.ceil(t_prep_lex / (mean_cold_l - mean_prep_l)) if mean_cold_l > mean_prep_l else None
        summary.append({
            "family": "lexical",
            "D": d,
            "prep_ms": round(t_prep_lex, 2),
            "artifact_bytes": lex_bytes,
            "cold_mean_ms": round(mean_cold_l, 3),
            "prepared_mean_ms": round(mean_prep_l, 3),
            "breakeven_N": n_star_l,
        })

        # Vector (E5): prepare + 4 prepared queries vs 4 cold queries
        r_pv = mcp.run_op("escoria.operations.ranking.OnnxVectorPrepare", {"collectionName": col, "items": sub, "role": "PASSAGE"}, f"exp2a:prep_vec:{d}")
        t_prep_vec = parse_iso_ms(r_pv["startedAt"], r_pv["finishedAt"]) or 0.0
        vec_bin = EXP_ROOT / "information" / "computational-state" / "vector" / f"{col}.bin"
        vec_bytes = vec_bin.stat().st_size if vec_bin.exists() else 0

        cold_vec_ms, prep_vec_ms = [], []
        for idx, q in enumerate(sample_queries[:4]):
            rc = mcp.run_op("escoria.routines.ranking.VectorRankRoutine", {"query": q, "candidates": sub, "topK": 5}, f"exp2a:cold_vec:{d}:{idx}")
            rp = mcp.run_op("escoria.routines.ranking.PreparedVectorRankRoutine", {"query": q, "collectionName": col, "topK": 5}, f"exp2a:prep_vec_q:{d}:{idx}")
            tc = parse_iso_ms(rc["startedAt"], rc["finishedAt"]) or 0.0
            tp = parse_iso_ms(rp["startedAt"], rp["finishedAt"]) or 0.0
            cold_vec_ms.append(tc)
            prep_vec_ms.append(tp)
            rows.append({"family": "vector_e5", "D": d, "query_idx": idx, "cold_ms": round(tc, 3), "prepared_ms": round(tp, 3), "cold_run_id": rc["id"], "prepared_run_id": rp["id"]})

        mean_cold_v = statistics.mean(cold_vec_ms)
        mean_prep_v = statistics.mean(prep_vec_ms)
        n_star_v = math.ceil(t_prep_vec / (mean_cold_v - mean_prep_v)) if mean_cold_v > mean_prep_v else None
        summary.append({
            "family": "vector_e5",
            "D": d,
            "prep_ms": round(t_prep_vec, 2),
            "artifact_bytes": vec_bytes,
            "cold_mean_ms": round(mean_cold_v, 2),
            "prepared_mean_ms": round(mean_prep_v, 2),
            "breakeven_N": n_star_v,
        })

    write_csv(RESULTS_DIR / "exp2a_amortization.csv", rows)
    return {"total_runs": len(rows) * 2 + 6, "summary": summary}


# ---------------------------------------------------------------------------
# Experiment 2B: Learning Curves from Retained Examples (5 classes, k=1..20)
# ---------------------------------------------------------------------------
def build_classification_dataset() -> list[dict[str, str]]:
    templates = {
        "database": [
            "SQLite write-ahead log checkpoint flushed {x} pending frames to disk",
            "B-tree index scan reduced query latency on {x} million table rows",
            "Foreign key constraint blocked orphaned row deletion in table {x}",
            "Vacuum operation reclaimed {x} megabytes of unused database pages",
            "Prepared SQL statement bound parameters safely for query batch {x}",
            "Composite index leftmost prefix matched multi-column filter {x}",
            "Transaction commit guaranteed durability across power loss event {x}",
            "Query planner selected hash join using histogram stats for view {x}",
            "Optimistic concurrency version counter caught conflicting update {x}",
            "Relational schema migration added non-null column to ledger {x}",
        ],
        "network": [
            "Loopback TCP socket on 127.0.0.1 delivered framed JSON packet {x}",
            "TLS handshake negotiated symmetric session keys for endpoint {x}",
            "DNS resolver cached AAAA record until time-to-live expired for {x}",
            "HTTP keep-alive reused persistent connection across {x} requests",
            "Exponential backoff with jitter spaced retry attempts to host {x}",
            "Length-prefixed stream framing decoded payload boundary number {x}",
            "MTU path discovery avoided IP packet fragmentation across hop {x}",
            "Reverse proxy forwarded external HTTPS traffic to worker pool {x}",
            "UDP datagram stream carried low-latency telemetry frame {x}",
            "CIDR subnet mask routed internal traffic inside block {x}",
        ],
        "graphics": [
            "JavaFX scene graph rendered translucent companion window frame {x}",
            "Canvas radial geometry unfolded procedural petals at angle {x}",
            "Per-monitor DPI scaling adjusted logical pixel coordinates for {x}",
            "Anti-aliased vector stroke drew smooth circular border radius {x}",
            "Opacity animation interpolated alpha channel smoothly over {x} ms",
            "Hardware prism pipeline composited layered transparent stage {x}",
            "Screen capture saved lossless PNG region from display monitor {x}",
            "Font metrics measured baseline alignment for dashboard label {x}",
            "CSS stylesheet applied dark surface tokens to navigation bar {x}",
            "Offscreen buffered image rasterized vector glyph sequence {x}",
        ],
        "finance": [
            "Quarterly budget variance compared forecast against invoice {x}",
            "Double-entry ledger balanced debit and credit posting batch {x}",
            "Loan amortization split monthly installment {x} into principal",
            "Supplier invoice listed net subtotal and VAT rate for order {x}",
            "Three-way purchase order match verified delivery receipt {x}",
            "Capital hardware depreciation schedule recorded period {x}",
            "Rolling thirty-day cash flow forecast updated receivables {x}",
            "Foreign currency conversion applied settlement rate on bill {x}",
            "Immutable financial audit trail logged reimbursement claim {x}",
            "Expense policy check flagged per-diem travel receipt {x}",
        ],
        "biology": [
            "Mitochondrial oxidative phosphorylation synthesized ATP cycle {x}",
            "CRISPR Cas9 guide RNA targeted genomic exon locus {x}",
            "Photosynthetic chloroplasts converted sunlight inside leaf {x}",
            "Ribosomal translation assembled polypeptide amino chain {x}",
            "Ecological food web tracked alpine predator population {x}",
            "Botanical taxonomy classified Mediterranean conifer specimen {x}",
            "Marine coral reef symbiosis responded to ocean temperature {x}",
            "Cell membrane ion channels regulated potassium gradient {x}",
            "Enzyme kinetics measured substrate affinity constant {x}",
            "Phylogenetic tree aligned conserved ribosomal RNA sequence {x}",
        ],
    }
    variants = [
        "alpha", "beta", "gamma", "delta", "epsilon"
    ]
    items = []
    for label, tpls in templates.items():
        for v_idx, var in enumerate(variants):
            for t_idx, tpl in enumerate(tpls):
                items.append({
                    "id": f"{label}_{v_idx}_{t_idx}",
                    "label": label,
                    "text": tpl.format(x=f"{var}-{t_idx + 1}"),
                })
    assert len(items) == 250
    return items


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


def run_exp_2b_learning(mcp: McpClient) -> dict[str, Any]:
    print("[Exp 2B] Learning Curves: NaiveBayes vs NearestExample vs Centroid(E5) across k in {1,2,5,10,20}...", flush=True)
    items = build_classification_dataset()
    (DATASETS_DIR / "exp2b_classification.json").write_text(json.dumps(items, indent=2), encoding="utf-8")
    labels = sorted({it["label"] for it in items})
    by_label = {lbl: [it for it in items if it["label"] == lbl] for lbl in labels}

    ks = [1, 2, 5, 10, 20]
    seeds = [101, 202, 303]
    rows: list[dict[str, Any]] = []
    total_runs = 0

    for seed in seeds:
        rng = random.Random(seed)
        train_pool: dict[str, list[dict[str, str]]] = {}
        test_set: list[dict[str, str]] = []
        centroid_test: list[dict[str, str]] = []
        for lbl in labels:
            shuffled = list(by_label[lbl])
            rng.shuffle(shuffled)
            train_pool[lbl] = shuffled[:30]
            test_set.extend(shuffled[30:50])       # 20 per class = 100 held-out items
            centroid_test.extend(shuffled[30:33])  # 3 per class = 15 held-out items for E5 Centroid

        for k in ks:
            examples = []
            for lbl in labels:
                for ex in train_pool[lbl][:k]:
                    examples.append({"text": ex["text"], "label": lbl})
            model_name = f"exp2b_s{seed}_k{k}"

            # 1. FittedNaiveBayesClassify
            r_fit_nb = mcp.run_op("escoria.operations.classification.NaiveBayesFit", {"modelName": model_name, "examples": examples}, f"exp2b:fit_nb:{model_name}")
            total_runs += 1
            fit_nb_ms = parse_iso_ms(r_fit_nb["startedAt"], r_fit_nb["finishedAt"]) or 0.0

            nb_preds, nb_true, nb_ms, nb_abs = [], [], [], 0
            for item in test_set:
                r = mcp.run_op("escoria.operations.classification.FittedNaiveBayesClassify", {"text": item["text"], "modelName": model_name}, f"exp2b:nb:{model_name}")
                total_runs += 1
                out = r["output"]
                nb_true.append(item["label"])
                nb_preds.append("" if out["abstained"] else out["label"])
                nb_abs += int(out["abstained"])
                nb_ms.append(parse_iso_ms(r["startedAt"], r["finishedAt"]) or 0.0)

            rows.append({
                "method": "fitted_naive_bayes",
                "seed": seed,
                "k_per_class": k,
                "test_n": len(test_set),
                "accuracy": round(sum(1 for yt, yp in zip(nb_true, nb_preds) if yt == yp) / len(test_set), 4),
                "macro_f1": round(macro_f1(nb_true, nb_preds, labels), 4),
                "abstention_rate": round(nb_abs / len(test_set), 4),
                "fit_ms": round(fit_nb_ms, 2),
                "mean_infer_ms": round(statistics.mean(nb_ms), 3),
            })

            # 2. NearestExampleClassifyRoutine
            ne_preds, ne_true, ne_ms, ne_abs = [], [], [], 0
            for item in test_set:
                r = mcp.run_op("escoria.routines.classification.NearestExampleClassifyRoutine", {"text": item["text"], "examples": examples}, f"exp2b:ne:{model_name}")
                total_runs += 1
                out = r["output"]
                ne_true.append(item["label"])
                ne_preds.append("" if out["abstained"] else out["label"])
                ne_abs += int(out["abstained"])
                ne_ms.append(parse_iso_ms(r["startedAt"], r["finishedAt"]) or 0.0)

            rows.append({
                "method": "nearest_example",
                "seed": seed,
                "k_per_class": k,
                "test_n": len(test_set),
                "accuracy": round(sum(1 for yt, yp in zip(ne_true, ne_preds) if yt == yp) / len(test_set), 4),
                "macro_f1": round(macro_f1(ne_true, ne_preds, labels), 4),
                "abstention_rate": round(ne_abs / len(test_set), 4),
                "fit_ms": 0.0,
                "mean_infer_ms": round(statistics.mean(ne_ms), 3),
            })

            # 3. OnnxVectorPrepare + VectorCentroidFit + CentroidClassifyRoutine (E5 ONNX)
            r_prep_c = mcp.run_op(
                "escoria.operations.ranking.OnnxVectorPrepare",
                {
                    "collectionName": f"{model_name}_vecs",
                    "items": [ex["text"] for ex in examples],
                    "role": "PASSAGE",
                },
                f"exp2b:prep_cent:{model_name}",
            )
            total_runs += 1
            if r_prep_c.get("exception"):
                raise RuntimeError(f"OnnxVectorPrepare failed: {r_prep_c['exception']}")
            prep_c_ms = parse_iso_ms(r_prep_c["startedAt"], r_prep_c["finishedAt"]) or 0.0

            r_fit_c = mcp.run_op(
                "escoria.operations.classification.VectorCentroidFit",
                {
                    "modelName": model_name,
                    "vectorCollectionName": f"{model_name}_vecs",
                    "labels": [ex["label"] for ex in examples],
                },
                f"exp2b:fit_cent:{model_name}",
            )
            total_runs += 1
            if r_fit_c.get("exception"):
                raise RuntimeError(f"VectorCentroidFit failed: {r_fit_c['exception']}")
            fit_c_ms = prep_c_ms + (parse_iso_ms(r_fit_c["startedAt"], r_fit_c["finishedAt"]) or 0.0)

            c_preds, c_true, c_ms, c_abs = [], [], [], 0
            for item in centroid_test:
                r = mcp.run_op("escoria.routines.classification.CentroidClassifyRoutine", {"text": item["text"], "modelName": model_name}, f"exp2b:cent:{model_name}")
                total_runs += 1
                if r.get("exception") or r.get("output") is None:
                    raise RuntimeError(f"CentroidClassifyRoutine failed: {r.get('exception')}")
                out = r["output"]
                c_true.append(item["label"])
                c_preds.append("" if out["abstained"] else out["label"])
                c_abs += int(out["abstained"])
                c_ms.append(parse_iso_ms(r["startedAt"], r["finishedAt"]) or 0.0)

            rows.append({
                "method": "centroid_e5",
                "seed": seed,
                "k_per_class": k,
                "test_n": len(centroid_test),
                "accuracy": round(sum(1 for yt, yp in zip(c_true, c_preds) if yt == yp) / len(centroid_test), 4),
                "macro_f1": round(macro_f1(c_true, c_preds, labels), 4),
                "abstention_rate": round(c_abs / len(centroid_test), 4),
                "fit_ms": round(fit_c_ms, 2),
                "mean_infer_ms": round(statistics.mean(c_ms), 2),
            })

    write_csv(RESULTS_DIR / "exp2b_learning_curves.csv", rows)

    summary = []
    for method in ["fitted_naive_bayes", "nearest_example", "centroid_e5"]:
        for k in ks:
            cell = [r for r in rows if r["method"] == method and r["k_per_class"] == k]
            summary.append({
                "method": method,
                "k_per_class": k,
                "seeds": len(cell),
                "test_n_per_seed": cell[0]["test_n"],
                "mean_acc": round(statistics.mean(r["accuracy"] for r in cell), 4),
                "std_acc": round(statistics.stdev(r["accuracy"] for r in cell), 4) if len(cell) > 1 else 0.0,
                "mean_f1": round(statistics.mean(r["macro_f1"] for r in cell), 4),
                "mean_abstention": round(statistics.mean(r["abstention_rate"] for r in cell), 4),
                "mean_fit_ms": round(statistics.mean(r["fit_ms"] for r in cell), 2),
                "mean_infer_ms": round(statistics.mean(r["mean_infer_ms"] for r in cell), 2),
            })

    return {"total_runs": total_runs, "summary": summary}


# ---------------------------------------------------------------------------
# Experiment 3A: Concurrent Multi-Run Isolation & Resident Resource Envelope
# ---------------------------------------------------------------------------
def run_exp_3a_concurrency(mcp_cp: str) -> dict[str, Any]:
    print("[Exp 3A] Resident Concurrency: C in {1, 4, 8} simultaneous MCP clients...", flush=True)
    passages, _ = build_retrieval_dataset()
    rows = []
    summary = []

    for c in [1, 4, 8]:
        def _worker(idx: int) -> dict[str, Any]:
            client = McpClient(mcp_cp, EXP_ROOT)
            try:
                t0 = time.perf_counter()
                r = client.run_op(
                    "escoria.operations.ranking.LexicalRank",
                    {"query": f"SQLite WAL concurrent readers {idx}", "candidates": passages, "topK": 5},
                    f"exp3a:c{c}:w{idx}",
                )
                wall_ms = (time.perf_counter() - t0) * 1000.0
                return {
                    "concurrency": c,
                    "worker": idx,
                    "run_id": r["id"],
                    "failed": int(r["exception"] is not None),
                    "core_ms": round(parse_iso_ms(r["startedAt"], r["finishedAt"]) or 0.0, 3),
                    "wall_ms": round(wall_ms, 3),
                }
            finally:
                client.close()

        t_batch_start = time.perf_counter()
        with ThreadPoolExecutor(max_workers=c) as ex:
            batch_results = list(ex.map(_worker, range(c)))
        batch_wall_ms = (time.perf_counter() - t_batch_start) * 1000.0
        rows.extend(batch_results)
        summary.append({
            "concurrency": c,
            "failures": sum(r["failed"] for r in batch_results),
            "batch_wall_ms": round(batch_wall_ms, 2),
            "mean_core_ms": round(statistics.mean(r["core_ms"] for r in batch_results), 3),
            "max_core_ms": round(max(r["core_ms"] for r in batch_results), 3),
        })

    write_csv(RESULTS_DIR / "exp3a_concurrency.csv", rows)
    return {"total_runs": len(rows), "summary": summary}


def main() -> None:
    only = set(sys.argv[1].split(",")) if len(sys.argv) > 1 else {"1a", "1b", "1c", "2a", "2b", "3a"}
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    DATASETS_DIR.mkdir(parents=True, exist_ok=True)
    core_cp, mcp_cp = build_classpaths()

    core_proc = start_core(core_cp)
    mcp = McpClient(mcp_cp, EXP_ROOT)
    t_all = time.perf_counter()
    try:
        sys_before = mcp.tool("get_system_resources")
        ops_count = len(mcp.tool("get_operations"))
        fams_count = len(mcp.tool("get_families"))

        summary_path = RESULTS_DIR / "summary.json"
        res: dict[str, Any] = json.loads(summary_path.read_text(encoding="utf-8")) if summary_path.exists() else {}
        res["timestamp_utc"] = datetime.now(timezone.utc).isoformat()
        res["discovered_operations"] = ops_count
        res["discovered_families"] = fams_count
        res["system_resources_before"] = sys_before
        if "1a" in only:
            res["exp1a_assignment"] = run_exp_1a_assignment(mcp)
        if "1b" in only:
            res["exp1b_retrieval"] = run_exp_1b_retrieval(mcp)
        if "1c" in only:
            res["exp1c_ablation"] = run_exp_1c_ablation(mcp)
        if "2a" in only:
            res["exp2a_amortization"] = run_exp_2a_amortization(mcp)
        if "2b" in only:
            res["exp2b_learning"] = run_exp_2b_learning(mcp)
        if "3a" in only:
            res["exp3a_concurrency"] = run_exp_3a_concurrency(mcp_cp)
        res["system_resources_after"] = mcp.tool("get_system_resources")
        res["last_run_elapsed_seconds"] = round(time.perf_counter() - t_all, 2)

        summary_path.write_text(json.dumps(res, indent=2), encoding="utf-8")
        print(f"[DONE] Selected experiments {sorted(only)} completed in {res['last_run_elapsed_seconds']}s -> {summary_path}", flush=True)
        mcp.tool("stop_core")
    finally:
        mcp.close()
        time.sleep(0.5)
        if core_proc.poll() is None:
            core_proc.kill()


if __name__ == "__main__":
    main()
