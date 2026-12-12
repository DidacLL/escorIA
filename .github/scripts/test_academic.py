"""Small regression checks for the CI document selection and cache inputs."""
import os
from pathlib import Path
import tempfile
import unittest

from academic import (dependencies, entries_and_inputs, fingerprint, publication_allowed,
                      select, software_input, valid_pdf)


class AcademicSelectionTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.previous = Path.cwd()
        os.chdir(self.temp.name)
        self.addCleanup(self.temp.cleanup)
        self.addCleanup(os.chdir, self.previous)
        self.a = self.write("documentation/tex/A/a.tex", r"\input{../shared}\begin{document}A")
        self.b = self.write("documentation/tex/B/b.tex", r"\begin{document}B")
        self.shared = self.write("documentation/tex/shared.tex", "Shared")
        self.bib = self.write("documentation/tex/references.bib", "Bibliography")
        self.readme = self.write("documentation/tex/README.md", "Index")
        self.paths = {self.a, self.b, self.shared, self.bib, self.readme}

    def write(self, name, text):
        path = Path(name)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        return path

    def test_select_independent_and_shared_inputs(self):
        entries, shared = entries_and_inputs(self.paths)
        self.assertEqual(select(entries, shared, {self.a}, False), [self.a])
        self.assertEqual(select(entries, shared, {self.bib}, False), [self.a, self.b])
        self.assertEqual(select(entries, shared, {self.readme}, False), [])
        self.assertEqual(select(entries, shared, {Path("README.md")}, False), [])
        self.assertEqual(select(entries, shared, {Path("documentation/tex/deleted.tex")}, False), [self.a, self.b])
        self.assertEqual(select(entries, shared, set(), True), [self.a, self.b])

    def test_fingerprints_and_cross_entry_inclusion(self):
        entries, shared = entries_and_inputs(self.paths)
        before_a = fingerprint(dependencies(self.a, entries, shared), "toolchain")
        before_b = fingerprint(dependencies(self.b, entries, shared), "toolchain")
        self.b.write_text(r"\begin{document}B changed", encoding="utf-8")
        self.assertEqual(before_a, fingerprint(dependencies(self.a, entries, shared), "toolchain"))
        self.assertNotEqual(before_b, fingerprint(dependencies(self.b, entries, shared), "toolchain"))
        self.a.write_text(r"\begin{document}\pxInput[section={X}]{../B/b.tex}", encoding="utf-8")
        self.assertIn(self.b, dependencies(self.a, entries, shared))
        self.assertEqual(select(entries, shared, {self.b}, False), [self.a, self.b])
        self.assertNotEqual(fingerprint(dependencies(self.a, entries, shared), "toolchain"),
                            fingerprint(dependencies(self.a, entries, shared), "new toolchain"))

    def test_publication_authority(self):
        main = "refs/heads/main"
        working = "refs/heads/any-working-branch"
        for requested in (False, True):
            with self.subTest(requested=requested):
                self.assertTrue(publication_allowed("push", main, requested))
                self.assertFalse(publication_allowed("push", working, requested))
                self.assertFalse(publication_allowed("pull_request", main, requested))
                self.assertFalse(publication_allowed("pull_request", "refs/pull/42/merge", requested))
                self.assertTrue(publication_allowed("workflow_dispatch", main, requested))
                self.assertEqual(publication_allowed("workflow_dispatch", working, requested),
                                 requested)
                self.assertFalse(publication_allowed("workflow_dispatch", "refs/tags/example", requested))
                self.assertFalse(publication_allowed("schedule", main, requested))

    def test_software_and_pdf_checks(self):
        for module in ("core", "local-protocol", "dashboard", "companion"):
            with self.subTest(module=module):
                self.assertTrue(software_input(Path(module) / "src/main/java/X.java"))
                self.assertTrue(software_input(Path(module) / "pom.xml"))
        self.assertFalse(software_input(Path("callable-api/src/main/java/X.java")))
        self.assertTrue(software_input(Path("pom.xml")))
        self.assertFalse(software_input(Path("documentation/tex/A/a.tex")))
        self.assertFalse(valid_pdf(Path("missing.pdf")))
        self.assertFalse(valid_pdf(self.write("wrong.pdf", "not PDF")))
        self.assertTrue(valid_pdf(self.write("right.pdf", "%PDF-1.7\n")))


if __name__ == "__main__":
    unittest.main()
