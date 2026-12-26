# Continuous integration

The CI check is deliberately small on documentation-only and coordination changes.
It selects relevant checks using the current PR merge result or the push diff.
It retains the existing CI job name.

- Java source/POM changes (`java.yml`): Java 25 Maven `test` on `windows-latest`, using Maven's dependency cache. Runs the same test suite on the same platform as local development (including JavaFX and Windows tests). Test timeouts are configured in `pom.xml` so stalled tests fail promptly with diagnostics instead of hitting the job limit.
- Academic source changes (`latex.yml`): compile affected standalone TeX documents on `ubuntu-latest` for pull requests from any branch. Shared inputs (including the bibliography and preamble) invalidate all dependent PDFs conservatively. Changes to the academic build recipe verify the complete corpus.
- Publication: `main` is the automatic publication source. Pushes to other branches do not publish. Manual dispatch verifies the selected branch and, on `main` or with the explicit `publish` option on another branch, publishes its complete academic collection. That branch must contain the updated workflow and be permitted by the GitHub Pages environment. No branch-name priority or special academic-branch verification exception is used by this workflow. Automatic publication is triggered by academic inputs or the academic build recipe. The published index identifies the exact source revision.
- Unchanged PDFs are reused from the Actions cache using hashes of their source inputs and tested toolchain. PR checks can also reuse their previously compiled PDFs under Actions' normal branch/PR cache isolation; repeated unrelated updates to a PR do not require recompiling identical academic sources. A cache miss or eviction rebuilds the required PDFs; nothing generated is committed.
- The P3CTeX revision and TeX Live image are pinned to the successful academic build; update them deliberately when adopting toolchain changes. Manual dispatch performs full verification without restoring the PDF cache. Cached PDFs retain their compilation dates until rebuilt. Manual dispatch is available once the workflow is on the default branch.

The fast check is not a new acceptance gate or substitute for actual verification. No extra software packaging, model download, or installed application run is performed for minor edits. CI runs can be inspected in GitHub Actions.
