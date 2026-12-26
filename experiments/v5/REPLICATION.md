# Reproducing the transfer study

Run from experiments/v5 with 64-bit Python 3.13.3 and assertions enabled. Only the standard library is needed for offline analysis. Use a disposable copy for regeneration. Output writers for new measurements use exclusive creation.

## Offline

```powershell
py -3.13 -B verify.py
py -3.13 -B bayes.py
py -3.13 -B combine.py
py -3.13 -B controls.py
py -3.13 -B diagnose.py
```

[verify.py](verify.py) regenerates the primary cases, verifies identical inputs, checks FIFO and random traces against repeated closure, confirms the two-edge matched intervention and verifies the four model case sets and prompt text. [combine.py](combine.py) also compares the main Core decisions with the initial preflight, checks every sensor prefix using rational odds and produces primary.json, forced_summary.json and certificates.json. [controls.py](controls.py) verifies the depth, majority and copied-report controls. [diagnose.py](diagnose.py) checks runtime file identities and the decision equivalence of the supplied rounded weight for all full tallies. The degree study's archived summary can also be regenerated in memory from its Core records.

```powershell
py -3.13 -B -c "import degree as d,json; from combine import lines; s=json.loads((d.OUT/'summary.json').read_text()); runs={r['id']:d.parse_core(r['run']) for r in lines('degree/core.jsonl') if not r['warmup']}; assert d.summarize(lines('degree/cases.jsonl'),runs,s['construction_metadata'])==s"
```

## New measurements

Use a fresh sibling directory of v5 under experiments with just the Python files, Decision.java.body and a copy of the archived preflight.jsonl for the original deterministic output check. Keep experiments/v3/resident.py available. Start with the study tree at the revision containing this report. The underlying application base is recorded in host.json. The prebuilt Core and MCP classes, local-protocol classes and dependency lists core/target/cp.txt and mcp/target/cp.txt must already be present. Compare class hashes with environment.json. The prebuilt binaries carry no independent Git revision attestation. Use Java 25 with port 8765 free. The harness compiles only the experimental Routine under a new temporary root and restarts the isolated JVM. No model is loaded in Core for these computations.

For the chat arms provide the GGUF and llama.cpp distribution at the locations in llm.py, or adjust those two paths and compare all hashes in llama.json. The client starts a private offline one-slot loopback server per condition. No pre-existing model service is required. Run each command to completion in order, then run the offline analysis above.

```powershell
py -3.13 -B cases.py
py -3.13 -B core_study.py
py -3.13 -B degree.py
py -3.13 -B direct.py
py -3.13 -B forced.py
py -3.13 -B runtime_probe.py
py -3.13 -B counts.py
py -3.13 -B polarity.py
```

The archived measurements include overlapping host activity. Sequential replication reduces contention. Timing, Run IDs, transient paths, system snapshots and model outputs may vary. Each main Core record contains the input and output as returned via MCP. Output field zero encodes full decision, baseline, shallow control, copied, corrected and full-call nanoseconds. The next two triples are predictions, resolved flags and access order for targeted and uniform policies. Sensor flags denote availability of a decision only. Warmups and preflight are never pooled. The original preflight shutdown timed out after output capture. The measured run adds persistence checks every 40 calls and reconciles every UUID and payload against SQLite after shutdown.

## Secondary analysis history

The primary [protocol](PROTOCOL.md) was written before scoring locally. There was no external preregistration. The [grammar and certificate checks](SENSITIVITY.md) followed early observations. All further checks are exploratory.

* To isolate output availability, repeat the same prompts under a binary grammar. Separately inspect the first case of each class per cell without a grammar or newline stop and with a 256-token limit. The latter diagnostic accepts a terminal Yes/No, falling back to the original parser. Its eight observations change multiple settings and cannot estimate a general recovery rate.
* To test a division of labour, give the grammar-constrained model only the four sufficient counts instead of the report list, preserving the instructions, label set and weight. Counts are computed without truth or predicted class. This changes presentation and length as well as work delegated. Compare to the grammar condition with Holm across the two sensor sizes.
* To assess sensitivity to the acquisition comparator, start both graph strategies with the same three observations. To remove the degree shortcut, repeat the Core computation on 100 pairs with one destination swap per pair. Block inference by pair. These checks use no additional chat responses.
* To translate sensor accuracy into elementary evidence quality, raise both conditional reliabilities by the same increment under majority until it matches the original weighted rule. This is a population calculation under the generator. Sampling intervals are unnecessary for it.
* After seeing a strong Yes bias, check both polarities with four number-equality prompts in both modes. These are diagnostic requests only and excluded from every task score and timing estimate.
