# Resident evaluation

Run from the isolated experiment checkout with `py -3.13 -B experiments/v3/run.py experiments/v3/results` (use a new directory for replication). All experimental scripts, Routine bodies and outputs are local. Prebuilt Core, MCP and protocol classes, their Maven classpath files, the configured model and the tokenizer native DLL must be installed as identified by resident.py. A fresh private temporary installation is created for each invocation. The hardware probe reads the Windows processor registry. Port 8765 must be available. The driver logs actual input, output, UUID and monotonic wall time for each invocation, independently reads the private SQLite row and exports all rows after shutdown. All `ms` fields returned by the adapter are client wall time over MCP including terminal-status polling; SQLite verification is outside timing. JVM timestamps are also available. No model is downloaded.

* Change prediction tests PAC0 deferred work and PAC1 OE1/2/4/7. See dre_protocol.md.
* Extractive QA tests PAC0 decomposition and specialization and PAC1 OE2/3/6/7. Hypothesis: lexical selection reduces average text passed to the fixed QA component and increases mean reference token F1 relative to its direct sliding-window scan. Report both outcomes separately. Fixed document, checkpoint, 40 answerable questions and paired order in composition.py. Test paired F1 using original source paragraphs as clusters. The measurable resource proxy is UTF-16 input length; processing time is separately observed. Normalize against all annotated answer strings and report exact match, valid offsets, routing and conditional errors. Neither passage-local unanswerables nor arbitrary prompts enter the experiment.
* Assignment tests PAC0 structural optimization and PAC1 OE2/3/6/7. Fixed graph weights and exhaustive objective, greedy vs global solver. Hypothesis: global assignment more frequently achieves optimal weight. The controlled distribution, sample and oracle are specified in assignment.py. These synthetic mathematical instances do not have learned labels or a training split.

Each primary hypothesis addresses a separate mechanism. Report two-sided exploratory p-values and intervals conditional on the specified units. Different benchmarks and clocks cannot be pooled. The independent binary reproduction is recorded in build_evidence.json.

## Additional resident measurements

Run the following sequentially from the isolated checkout. The warm and release-policy scripts replay the archived case manifest. Each command creates a separate private Core root. Select fresh result directories for another replication.

~~~powershell
py -3.13 -B experiments/v3/warm_qa.py --outdir experiments/v3/warm-repeat
py -3.13 -B experiments/v3/deferred.py experiments/v3/deferred-repeat
py -3.13 -B experiments/v3/check.py experiments/v3/observations
py -3.13 -B experiments/v3/check_release.py experiments/v3/deferred_results
~~~

The warm replication checks the QA result using one resident model instance and an internal monotonic clock. The release-policy experiment adds the deferred-inference question from PAC0 and PAC1 OE1/3/4/6/7. Its causal contrast varies publication of the provisional answer while keeping both model calls fixed. A third arm skips provisional computation. See [the release protocol](deferred_protocol.md). The first external-call manifest predates a clock-label correction. All original external timings use MCP client wall time. The archived quality data and downstream timing replication retain their original bytes for verification.

On a development machine, the prebuilt class directories are under each module's target/classes, and core/target/cp.txt and mcp/target/cp.txt list the dependencies. The parent POM, module POMs and build_evidence.json specify versions and hashes. For a new installation, prepare these as ordinary Maven build artifacts in a dedicated checkout before measuring. The experiment runner itself does not build the modules. The recorded experiment data includes a byte-identical frozen copy of the pre-existing SQuAD slice. It originates from SQuAD 2.0 validation via the project's fetch_benchmarks.py. The warm replication verifies the source slice's archived byte digest; on a system with different checkout line endings, use the frozen v3 copy for that file in the dedicated reproduction checkout.
