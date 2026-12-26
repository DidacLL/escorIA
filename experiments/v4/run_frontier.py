"""Run the controlled study in a private installation on the prebuilt Core."""
import json
import sys
from pathlib import Path
from frontier import execute

here = Path(__file__).resolve().parent
sys.path.insert(0, str(here.parent / "v3"))
from resident import Resident

out = here / sys.argv[1]
out.mkdir()
with Resident(qa=False) as rt:
    print(rt.root, flush=True)
    execute(rt, out)
    (out/"environment.json").write_text(json.dumps(rt.provenance, indent=2),encoding="utf-8")
