"""Fetches fixed, reproducible slices of AG News (test) and SQuAD v2.0 (validation)."""

import hashlib
import json
import urllib.request
from pathlib import Path

DS_DIR = Path(r"V:\AI\escoria-mcp-experiments\experiments\datasets")
DS_DIR.mkdir(parents=True, exist_ok=True)


def fetch_json(url: str) -> dict:
    with urllib.request.urlopen(url, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest().upper()


def main() -> None:
    # 1. AG News test slice: 80 real articles per class x 4 classes = 320 unique articles
    ag_by_label = {0: [], 1: [], 2: [], 3: []}
    label_names = {0: "World", 1: "Sports", 2: "Business", 3: "SciTech"}
    offset = 0
    while any(len(v) < 80 for v in ag_by_label.values()) and offset < 1200:
        url = (
            "https://datasets-server.huggingface.co/rows"
            f"?dataset=fancyzhx/ag_news&config=default&split=test&offset={offset}&length=100"
        )
        data = fetch_json(url)
        for row in data["rows"]:
            r = row["row"]
            lbl = int(r["label"])
            if len(ag_by_label[lbl]) < 80:
                ag_by_label[lbl].append({
                    "id": f"ag_{row['row_idx']}",
                    "label": label_names[lbl],
                    "text": r["text"],
                })
        offset += 100

    ag_items = [it for k in range(4) for it in ag_by_label[k]]
    ag_path = DS_DIR / "ag_news_320.json"
    ag_path.write_text(json.dumps(ag_items, indent=2), encoding="utf-8")
    print("AG News:", {label_names[k]: len(ag_by_label[k]) for k in range(4)}, "SHA256=", sha256_file(ag_path))

    # 2. SQuAD v2.0 validation slice: 40 answerable + 40 unanswerable = 80 real Wikipedia QA items
    sq_ans, sq_unans = [], []
    offset = 0
    while (len(sq_ans) < 40 or len(sq_unans) < 40) and offset < 1200:
        url = (
            "https://datasets-server.huggingface.co/rows"
            f"?dataset=rajpurkar/squad_v2&config=squad_v2&split=validation&offset={offset}&length=100"
        )
        data = fetch_json(url)
        for row in data["rows"]:
            r = row["row"]
            answers = r["answers"]["text"]
            item = {
                "id": r["id"],
                "title": r["title"],
                "context": r["context"],
                "question": r["question"],
                "answers": answers,
                "is_impossible": len(answers) == 0,
            }
            if answers and len(sq_ans) < 40:
                sq_ans.append(item)
            elif not answers and len(sq_unans) < 40:
                sq_unans.append(item)
        offset += 100

    sq_items = sq_ans + sq_unans
    sq_path = DS_DIR / "squad_v2_80.json"
    sq_path.write_text(json.dumps(sq_items, indent=2), encoding="utf-8")
    print("SQuAD v2.0:", len(sq_ans), "answerable,", len(sq_unans), "unanswerable, SHA256=", sha256_file(sq_path))


if __name__ == "__main__":
    main()
