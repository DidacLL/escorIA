"""Frozen paired composition experiment, using the resident Core's actual Rank and Extract operations."""
from __future__ import annotations

import hashlib
import itertools
import json
import random
import statistics
import string
import re
from collections import Counter, defaultdict
from pathlib import Path

QA = "escoria.operations.extraction.OnnxQaExtract"
RANK = "escoria.operations.ranking.LexicalRank"
DATASET = Path(__file__).with_name("squad_v2_80.json")
SEED = 20261226


def normalize(text):
    text = text.lower()
    text = "".join(ch for ch in text if ch not in string.punctuation)
    text = re.sub(r"\b(a|an|the)\b", " ", text)
    return " ".join(text.split())


def quality(prediction, answers):
    p = normalize(prediction)
    pt = p.split()
    em = max(int(p == normalize(a)) for a in answers)
    scores = []
    for answer in answers:
        at = normalize(answer).split()
        if not pt or not at:
            scores.append(float(pt == at))
            continue
        overlap = sum((Counter(pt) & Counter(at)).values())
        scores.append(2 * overlap / (len(pt) + len(at)))
    return em, max(scores)


def units(text):
    return len(text.encode("utf-16-le")) // 2


def check_span(text, output):
    start, end = int(output["start"]), int(output["end"])
    value = output["value"]
    if not output["found"]:
        return start == end == -1 and value == ""
    if not 0 <= start < end <= units(text):
        return False
    try:
        return text.encode("utf-16-le")[2 * start:2 * end].decode("utf-16-le") == value
    except UnicodeDecodeError:
        return False


def qa(resident, source, item):
    return resident.run(QA, {
        "sourceText": source,
        "target": {"fieldName": "answer", "description": item["question"], "patternHint": None},
    })


def score(run, source, item, document_offset=0):
    output = run["output"]
    prediction = output["value"] if output["found"] else ""
    em, f1 = quality(prediction, item["answers"])
    span_ok = check_span(source, output)
    return {
        "run_id": run["run_id"], "ms": run["ms"], "input_utf16": units(source),
        "output": output, "prediction": prediction, "em": em, "token_f1": f1,
        "valid_span": span_ok,
        "document_start": document_offset + output["start"] if output["found"] else -1,
        "document_end": document_offset + output["end"] if output["found"] else -1,
    }


def cluster_comparison(rows, field):
    """Resample original paragraph groups together, and sign-flip paired group effects."""
    groups = defaultdict(list)
    for row in rows:
        groups[row["gold_context_index"]].append(
            row["routed"][field] - row["direct"][field]
        )
    sums = [sum(ds) for ds in groups.values()]
    sizes = [len(ds) for ds in groups.values()]
    n = len(sums)
    observed = sum(sums) / len(rows)
    rng = random.Random(SEED)
    distribution = []
    for _ in range(10000):
        draws = [rng.randrange(n) for _ in range(n)]
        distribution.append(sum(sums[i] for i in draws) / sum(sizes[i] for i in draws))
    distribution.sort()
    # Enumerate 2^16 joint group sign flips. The null requires group-level exchangeability.
    more_extreme = sum(
        abs(sum(s * d for s, d in zip(signs, sums))) >= abs(sum(sums)) - 1e-12
        for signs in itertools.product((-1, 1), repeat=n)
    )
    return {
        "routed_minus_direct": observed,
        "paragraph_cluster_bootstrap_95ci": [distribution[249], distribution[9749]],
        "paragraph_cluster_sign_flip_p": more_extreme / (2 ** n),
        "paragraph_clusters": n,
        "assumption": "Paragraph clusters exchangeable; one article only, so inferential values exploratory.",
    }


def report_arm(rows, arm):
    records = [row[arm] for row in rows]
    ms = [record["ms"] for record in records]
    return {
        "em": statistics.mean(record["em"] for record in records),
        "token_f1": statistics.mean(record["token_f1"] for record in records),
        "abstentions": sum(not record["output"]["found"] for record in records),
        "valid_spans": sum(record["valid_span"] for record in records),
        "mean_input_utf16": statistics.mean(record["input_utf16"] for record in records),
        "median_ms": statistics.median(ms), "mean_ms": statistics.mean(ms),
        "total_ms": sum(ms),
    }


def execute(resident, outdir):
    outdir = Path(outdir)
    outdir.mkdir(parents=True, exist_ok=True)
    frozen_data = DATASET.read_bytes()
    dataset = json.loads(frozen_data)
    contexts = list(dict.fromkeys(item["context"] for item in dataset))
    # Deterministic shuffle removes the association between corpus position and case order.
    random.Random(SEED).shuffle(contexts)
    items = [item for item in dataset if not item["is_impossible"]]
    random.Random(SEED + 1).shuffle(items)
    assert len(items) == 40 and len(contexts) == 16
    assert len({item["id"] for item in items}) == 40
    assert all(item["answers"] for item in items)
    separator = "\n\n"
    document = separator.join(contexts)
    offsets = []
    offset = 0
    for context in contexts:
        offsets.append(offset)
        offset += units(context) + units(separator)
    # Equal AB/BA ordering, with a second seed controlling the assignment.
    orders = ["direct_first", "routed_first"] * 20
    random.Random(SEED + 2).shuffle(orders)

    manifest = {
        "dataset": str(DATASET.relative_to(Path(__file__).resolve().parents[1])),
        "dataset_sha256": hashlib.sha256(frozen_data).hexdigest(),
        "source": "SQuAD v2.0 validation set, rajpurkar/squad_v2, local fixed slice",
        "source_url": "https://rajpurkar.github.io/SQuAD-explorer/",
        "license": "CC BY-SA 4.0 (SQuAD dataset)",
        "case_ids": [item["id"] for item in items],
        "contexts": contexts,
        "context_offsets_utf16": offsets,
        "document_separator": separator,
        "article_titles": sorted({item["title"] for item in dataset}),
        "orders": orders,
        "operations": {"direct": [QA], "routed": [RANK, QA]},
        "primary_metric": "Normalized token F1; exact match secondary.",
        "limitations": [
            "The local slice is one article, with 40 answerable questions in 16 paragraphs.",
            "Both arms have the same document content; paragraph ordering is seeded, not original.",
            "Only answerable cases scored: paragraph-local unanswerable annotations cannot establish document-level negatives.",
            "QA is evaluated solely on annotated answer strings; annotation completeness across passages is unknown.",
            "SQuAD may have been used in model development; this is not novel-domain generalization.",
            "Question/paragraph IDs and reference answers are never sent to operations.",
            "Direct QA already implements overlapping windows internally; the additional intervention is rank-based paragraph selection.",
            "Timings use client wall time through terminal MCP replies; routed time sums the two serial calls, excluding inter-call Python work.",
        ],
    }
    (outdir / "composition_manifest.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False), encoding="utf-8")

    def rank_and_extract(item):
        ranking = resident.run(RANK, {"query": item["question"], "candidates": contexts, "topK": 1})
        match = ranking["output"]["matches"][0]
        index = int(match["index"])
        assert match["text"] == contexts[index]
        extraction = qa(resident, contexts[index], item)
        result = score(extraction, contexts[index], item, offsets[index])
        result["qa_ms"] = result["ms"]
        result["ms"] += ranking["ms"]
        result["routing"] = {"run_id": ranking["run_id"], "ms": ranking["ms"], "output": ranking["output"]}
        result["chosen_context_index"] = index
        return result

    # Disjoint, neutral warm-up question and synthetic context. Same model/path for both arms.
    warmup_item = {"question": "What is the capital of Italy?", "answers": ["Rome"]}
    warmup_context = "Rome is the capital of Italy. Milan is another large city."
    warmup_qa = qa(resident, warmup_context, warmup_item)
    warmup_rank = resident.run(RANK, {"query": warmup_item["question"], "candidates": [warmup_context, "A ferry crosses Lake Garda."], "topK": 1})
    manifest["warmup_runs"] = {"qa": warmup_qa, "rank": warmup_rank}
    (outdir / "composition_manifest.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False), encoding="utf-8")

    rows = []
    with (outdir / "composition_rows.jsonl").open("w", encoding="utf-8") as stream:
        for index, (item, order) in enumerate(zip(items, orders)):
            if order == "direct_first":
                direct = score(qa(resident, document, item), document, item)
                routed = rank_and_extract(item)
            else:
                routed = rank_and_extract(item)
                direct = score(qa(resident, document, item), document, item)
            gold_context = contexts.index(item["context"])
            row = {
                "id": item["id"], "question": item["question"], "answers": item["answers"],
                "gold_context_index": gold_context, "order": order,
                "routing_hit": routed["chosen_context_index"] == gold_context,
                "direct": direct, "routed": routed,
            }
            rows.append(row)
            stream.write(json.dumps(row, ensure_ascii=False) + "\n")
            stream.flush()
            print(f"composition {index + 1}/40", flush=True)

    direct = report_arm(rows, "direct")
    routed = report_arm(rows, "routed")
    summary = {
        "experiment": "Lexical paragraph routing before extractive QA",
        "n_paired": len(rows),
        "paragraph_clusters": len(contexts),
        "direct": direct, "routed": routed,
        "bm25_gold_paragraph_recall_at_1": statistics.mean(row["routing_hit"] for row in rows),
        "paired_em": cluster_comparison(rows, "em"),
        "paired_token_f1": cluster_comparison(rows, "token_f1"),
        "em_discordance": {
            "direct_only": sum(row["direct"]["em"] and not row["routed"]["em"] for row in rows),
            "routed_only": sum(row["routed"]["em"] and not row["direct"]["em"] for row in rows),
        },
        "median_paired_latency_delta_ms": statistics.median(row["routed"]["ms"] - row["direct"]["ms"] for row in rows),
        "mean_routed_qa_input_fraction": routed["mean_input_utf16"] / direct["mean_input_utf16"],
        "note": "Lexical routing is deterministic; it is measured as a routing diagnostic rather than a standalone QA method.",
    }
    (outdir / "composition_summary.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    return summary
