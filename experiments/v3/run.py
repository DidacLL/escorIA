"""Run from the isolated worktree with Python >= 3.11 and prebuilt Java 25 modules."""
import argparse
import hashlib
import json
import platform
import sqlite3
import winreg
from pathlib import Path

import composition
import dre
from resident import Resident


def save(path, data):
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8")


class Adapter:
    def __init__(self, runtime, directory):
        self.rt = runtime
        self.directory = directory

    def run(self, operation, payload):
        dto, ms = self.rt.run(operation, payload)
        self.rt.verify(dto)
        with (self.directory / "calls.jsonl").open("a", encoding="utf-8") as f:
            print(json.dumps(dict(run=dto,wall_ms=ms),ensure_ascii=False),file=f)
        if dto["exception"]:
            raise RuntimeError(dto["exception"])
        if dto["input"] != payload:
            raise ValueError(f"Recorded input mismatch {dto['id']}")
        return dict(run_id=dto["id"], output=dto["output"], ms=ms)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("outdir",type=Path, help="fresh result directory")
    args = parser.parse_args()
    out = args.outdir.resolve()
    out.mkdir(exist_ok=True)
    if any(out.iterdir()): raise FileExistsError(out)
    with Resident() as rt:
        print(f"Private Core: {rt.root}",flush=True)
        a = Adapter(rt,out)
        rt.provenance["os"] = platform.platform()
        rt.provenance["python"] = platform.python_version()
        with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r"HARDWARE\DESCRIPTION\System\CentralProcessor\0") as key:
            rt.provenance["cpu"] = winreg.QueryValueEx(key,"ProcessorNameString")[0]
        rt.provenance["resources_before"] = rt.call("get_system_resources")
        save(out/"environment.json",rt.provenance)
        dre.compile_routines(rt)
        rt.restart()
        save(out/"dre_summary.json", dre.execute(a, rt, rt.root, out))
        print("DRE complete",flush=True)
        composition.execute(a,out)
        print("Composition complete",flush=True)
        import assignment
        save(out/"assignment_summary.json",assignment.execute(a,out))
        rt.provenance["resources_after"] = rt.call("get_system_resources")
        save(out/"environment.json",rt.provenance)
    with sqlite3.connect((rt.root/"escoria.db").as_uri()+"?mode=ro",uri=True) as db:
        db.row_factory=sqlite3.Row
        rows = [dict(r) for r in db.execute("SELECT * FROM runs ORDER BY started_at,id")]
        with (out/"sqlite_runs.jsonl").open("w",encoding="utf-8") as f:
            for row in rows:
                print(json.dumps(row,ensure_ascii=False),file=f)
    calls = [json.loads(l)["run"] for l in (out/"calls.jsonl").read_text(encoding="utf-8").splitlines()]
    assert len({c["id"] for c in calls})==len(calls)
    persisted = {r["id"]:r for r in rows}
    for c in calls:
        r = persisted[c["id"]]
        assert r["finished_at"] and not r["exception"] and json.loads(r["output"])==c["output"]
    save(out/"verification.json",dict(calls=len(calls),persisted=len(rows),completed=sum(bool(r["finished_at"]) for r in rows),
                                     failed=sum(bool(r["exception"]) for r in rows),
                                     files_sha256={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(out.iterdir()) if p.is_file()}))


if __name__=="__main__":
    main()
