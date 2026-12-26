"""Warm inside-Core replication of the frozen v3 QA composition observations."""
from __future__ import annotations

import argparse
import hashlib
import json
import math
import platform
import sqlite3
import statistics
import uuid
from pathlib import Path

from composition import QA, RANK, quality, check_span
from resident import Resident

HERE = Path(__file__).resolve().parent
ORIGINAL = HERE / "observations"
CLASS = "escoria.routines.custom.V3WarmQA"
BODY = HERE / "WarmQA.java.body"


def save(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def read_jsonl(path):
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]


def quantile(values, q):
    values = sorted(values)
    position = (len(values)-1)*q
    low = int(position)
    return values[low] + (values[min(low+1, len(values)-1)]-values[low])*(position-low)


def describe(values):
    q25, q75 = quantile(values, .25), quantile(values, .75)
    return {"median_ms": statistics.median(values), "q25_ms": q25, "q75_ms": q75,
            "iqr_ms": q75-q25, "p95_ms": quantile(values, .95), "mean_ms": statistics.mean(values)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--outdir", type=Path, default=HERE / "warm_results")
    args = parser.parse_args()
    out = args.outdir.resolve()
    out.mkdir(exist_ok=True)
    if any(out.iterdir()):
        raise FileExistsError(f"Result directory must be empty: {out}")
    manifest_file = ORIGINAL / "composition_manifest.json"
    original_manifest = json.loads(manifest_file.read_text(encoding="utf-8"))
    original_file = ORIGINAL / "composition_rows.jsonl"
    original = read_jsonl(original_file)
    assert len(original) == 40
    assert [r["id"] for r in original] == original_manifest["case_ids"]
    assert [r["order"] for r in original] == original_manifest["orders"]
    contexts = original_manifest["contexts"]
    document = original_manifest["document_separator"].join(contexts)
    dataset_path = HERE.parents[0] / original_manifest["dataset"]
    assert sha(dataset_path) == original_manifest["dataset_sha256"]
    dataset = json.loads(dataset_path.read_text(encoding="utf-8"))
    # Five fixed unanswerable items are excluded from quality and latency scoring.
    # Their labels are deliberately unused here: document-level answerability was not established.
    warmup = sorted((r for r in dataset if r["is_impossible"]), key=lambda r: r["id"])[:5]
    cases = [{"id": row["id"], "phase": "warmup",
              "order": "direct_first" if index % 2 == 0 else "routed_first", "question": row["question"]}
             for index, row in enumerate(warmup)]
    cases += [dict(id=row["id"], phase="measured", order=row["order"], question=row["question"])
              for row in original]
    assert len({c["id"] for c in cases}) == 45
    payload = [str(len(contexts)), *contexts]
    for case in cases:
        payload.extend([case["id"], case["phase"], case["order"], case["question"]])
    save(out / "input.json", {"operationClass": CLASS, "input": payload})
    previous_environment = json.loads((ORIGINAL / "environment.json").read_text(encoding="utf-8"))
    evidence = {
        "original_manifest_sha256": sha(manifest_file), "original_rows_sha256": sha(original_file),
        "original_summary_sha256": sha(ORIGINAL / "composition_summary.json"),
        "original_environment_sha256": sha(ORIGINAL / "environment.json"),
        "routine_body_sha256": sha(BODY), "driver_sha256": sha(Path(__file__)),
        "input_sha256": sha(out / "input.json"), "cases": cases,
        "clock": "System.nanoTime around child core.run(...).await(); rank, candidate selection and QA included in routed total.",
        "scope": "Single compiled non-resumable Routine, one shared local QA instance explicitly closed after all 45 pairs.",
        "warmup": "Five excluded full-document QA and rank+short-paragraph QA pairs, using disjoint questions from the local slice.",
    }
    save(out / "provenance.json", evidence)

    with Resident(qa=True) as rt:
        print(f"Warm QA private Core root: {rt.root}", flush=True)
        for key in ("source_revision", "source_status", "artifacts", "qa", "java_version"):
            assert rt.provenance[key] == previous_environment[key], f"Changed configuration: {key}"
        rt.provenance["os"] = platform.platform()
        rt.provenance["python"] = platform.python_version()
        rt.provenance["resources_before"] = rt.call("get_system_resources")
        compile_result = rt.call("compile_routine", dict(
            className=CLASS, title="Warm QA replication",
            description="Repeated paired extractive QA with reused native model",
            inputType="java.lang.String[]", outputType="java.lang.String[]",
            resumable=False, imports=[], sharedOperations=[],
            body=BODY.read_text(encoding="utf-8-sig")))
        save(out / "compile_result.json", compile_result)
        if not compile_result["successful"]:
            raise RuntimeError(compile_result)
        rt.restart()
        class_files = list((rt.root / "classes").rglob("*WarmQA*.class"))
        if not class_files:
            raise RuntimeError("Compiled Routine class missing")
        evidence["compiled_classes"] = {str(p.relative_to(rt.root)): sha(p) for p in class_files}
        save(out / "provenance.json", evidence)
        print("Running 5 warmup pairs and 40 measured pairs", flush=True)
        parent, wall_ms = rt.run(CLASS, payload, caller_id="v3-warm-qa", timeout_ms=300000)
        parent_sql = rt.verify(parent)
        save(out / "parent_run.json", {"run": parent, "wall_ms": wall_ms, "sqlite": parent_sql})
        if parent["exception"]:
            raise RuntimeError(parent["exception"])
        rt.provenance["resources_after"] = rt.call("get_system_resources")
        save(out / "environment.json", rt.provenance)

    with sqlite3.connect((rt.root / "escoria.db").as_uri() + "?mode=ro", uri=True) as connection:
        connection.row_factory = sqlite3.Row
        rows = [dict(row) for row in connection.execute("SELECT * FROM runs ORDER BY started_at,id")]
    with (out / "sqlite_runs.jsonl").open("w", encoding="utf-8") as file:
        for row in rows:
            print(json.dumps(row, ensure_ascii=False), file=file)
    records = {row["id"]: row for row in rows}
    assert len(records) == 136, f"Expected 135 children and one Routine: {len(records)}"
    assert all(r["finished_at"] and not r["exception"] and r["checkpoint"] is None for r in rows)
    child_ids = set()
    index_by_id = {r["id"]: r for r in original}
    assert len(parent["output"]) == 45
    measured, excluded = [], []
    for case, line in zip(cases, parent["output"]):
        (cid, phase, order, direct_id, direct_ns, rank_id, rank_ns,
         routed_id, routed_qa_ns, routed_ns, selected) = line.split("\t")
        assert (cid, phase, order) == (case["id"], case["phase"], case["order"])
        direct_ns, rank_ns, routed_qa_ns, routed_ns, selected = map(
            int, (direct_ns, rank_ns, routed_qa_ns, routed_ns, selected))
        assert min(direct_ns, rank_ns, routed_qa_ns) > 0
        assert routed_ns >= rank_ns + routed_qa_ns
        outputs = {}
        for arm, rid, operation in (("direct", direct_id, QA), ("rank", rank_id, RANK), ("routed", routed_id, QA)):
            uuid.UUID(rid)
            assert rid not in child_ids
            child_ids.add(rid)
            child = records[rid]
            assert child["operation_class"] == operation and child["caller_id"] == parent["id"]
            outputs[arm] = {"run_id": rid, "started_at": child["started_at"],
                            "finished_at": child["finished_at"], "output": json.loads(child["output"]),
                            "input": json.loads(child["input"])}
        assert outputs["direct"]["input"]["sourceText"] == document
        assert outputs["rank"]["input"] == {"query": case["question"], "candidates": contexts, "topK": 1}
        assert outputs["rank"]["output"]["matches"][0]["index"] == selected
        assert outputs["routed"]["input"]["sourceText"] == contexts[selected]
        for arm in ("direct", "routed"):
            assert outputs[arm]["input"]["target"]["description"] == case["question"]
            assert check_span(outputs[arm]["input"]["sourceText"], outputs[arm]["output"])
        result = dict(case, direct_ms=direct_ns/1e6, rank_ms=rank_ns/1e6,
                      routed_qa_ms=routed_qa_ns/1e6, routed_ms=routed_ns/1e6,
                      paired_difference_ms=(routed_ns-direct_ns)/1e6,
                      selected_context_index=selected, children=outputs)
        if phase == "warmup":
            excluded.append(result)
            continue
        baseline = index_by_id[cid]
        result["original_selected_context_index"] = baseline["routed"]["chosen_context_index"]
        result["same_route"] = selected == result["original_selected_context_index"]
        result["quality"] = {}
        for arm in ("direct", "routed"):
            value = outputs[arm]["output"]
            prior = baseline[arm]["output"]
            em, f1 = quality(value["value"] if value["found"] else "", baseline["answers"])
            result["quality"][arm] = {
                "em": em, "token_f1": f1,
                "same_answer_span": all(value[k] == prior[k] for k in ("value", "found", "start", "end")),
                "same_score": math.isclose(value["score"], prior["score"], abs_tol=1e-6, rel_tol=1e-6),
                "same_full_output": value == prior,
                "original_run_id": baseline[arm]["run_id"],
                "original_ms": baseline[arm]["ms"],
            }
        measured.append(result)
    assert len(child_ids) == 135 and set(records) == child_ids | {parent["id"]}
    save(out / "warmup_pairs.json", excluded)
    with (out / "measured_pairs.jsonl").open("w", encoding="utf-8") as file:
        for result in measured:
            print(json.dumps(result, ensure_ascii=False), file=file)
    summary = {
        "n_pairs": len(measured), "n_warmup_pairs": len(excluded), "n_child_runs": len(child_ids),
        "parent_run_id": parent["id"], "parent_wall_ms": wall_ms,
        "direct": describe([r["direct_ms"] for r in measured]),
        "routed": describe([r["routed_ms"] for r in measured]),
        "rank": describe([r["rank_ms"] for r in measured]),
        "routed_qa": describe([r["routed_qa_ms"] for r in measured]),
        "paired_delta_routed_minus_direct": describe([r["paired_difference_ms"] for r in measured]),
        "median_paired_speedup": statistics.median(r["direct_ms"]/r["routed_ms"] for r in measured),
        "routed_faster_count": sum(r["routed_ms"] < r["direct_ms"] for r in measured),
        "same_route_count": sum(r["same_route"] for r in measured),
        "quality": {arm: {field: statistics.mean(r["quality"][arm][field] for r in measured)
                            for field in ("em", "token_f1", "same_answer_span", "same_score", "same_full_output")}
                    for arm in ("direct", "routed")},
        "scope": "Inside one compiled Routine, warmed shared QA object. Core child calls and result joins timed; external MCP/DB verification excluded.",
        "checkpoint": "Routine non-resumable; every SQLite Run checkpoint NULL.",
        "original_comparison": "Identical paired cases/order/contexts; original durations are external cold-call wall durations, warm values are internal child-call durations.",
    }
    save(out / "summary.json", summary)
    save(out / "verification.json", {"all_children_persisted": True, "all_child_caller_ids_match_parent": True,
         "all_child_inputs_reconciled": True, "all_output_spans_valid": True, "all_checkpoints_null": True,
         "files_sha256": {p.name: sha(p) for p in sorted(out.iterdir()) if p.is_file()}})
    print(json.dumps(summary, indent=2), flush=True)


if __name__ == "__main__":
    main()
