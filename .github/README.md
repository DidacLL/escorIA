# Continuous integration

The CI check is deliberately small on documentation-only and coordination changes.
It selects relevant checks using the current PR merge result or the push diff.
It retains the existing CI job name.

- Java source/POM changes: Java 25 Maven `test` on Linux, using Maven's dependency cache. The rule applies when an application POM and affected software sources exist. The reconciled baseline contains no application builds or verification scripts.
- Academic source changes: compile affected standalone TeX documents. Shared inputs (including the bibliography and preamble) invalidate all dependent PDFs conservatively. The academic Plan's own publication push checks its source, so its PR does not compile the same documents again.
- Publication: the sole automatic source is the academic Plan branch while it exists, then stage-1 while it exists, then main. These branch names reflect the existing workflow, including the paused Stage 1 branch. A change to publication authority requires a separate decision. Only academic inputs or the academic build recipe trigger publication. A successful publication includes all current documents; unchanged PDFs are reused from the Actions cache using hashes of their source inputs and tested toolchain. PR checks can also reuse their previously compiled PDFs under Actions' normal branch/PR cache isolation; repeated unrelated updates to a PR do not require recompiling identical academic sources. A cache miss or eviction rebuilds the required PDFs; nothing generated is committed.
- The P3CTeX revision and TeX Live image are pinned to the successful academic build; update them deliberately when adopting toolchain changes. The workflow's manual dispatch performs a full verification and, on the publication source, rebuilds and publishes all PDFs without restoring the PDF cache. Cached PDFs retain their compilation dates until rebuilt. Manual dispatch is available once the workflow is on the default branch.

The fast check is not a new acceptance gate or substitute for actual verification. No extra software packaging, model download, or installed application run is performed for minor edits. CI runs can be inspected in GitHub Actions.
