"""Exercise the three startup analysis tools with synthetic data, without launching a game.

Run python scripts/tests/test_startup_tools.py with JAVA_HOME set to a JDK >= 17.
"""

import hashlib
import json
import os
from pathlib import Path
import re
import runpy
import subprocess
import sys
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]
SCRIPTS = ROOT / "scripts"
WORK = ROOT / "build" / "plan-implementation" / "tool-tests"
PAIR = runpy.run_path(str(SCRIPTS / "paired-startup.py"))
HASH = hashlib.sha256(b"stable").hexdigest()
ITEM = "minecraft:iron_ingot"


def trace(raw="legacy-get"):
    """Match StartupTrace's escaped TSV, including declared subtotals."""
    rows = [
        ("format", 1, 7),
        ("plugin", "Registering recipes", "minecraft:vanilla", "VanillaPlugin"),
        ("station", "minecraft:crafting", "Item", HASH),
        ("batch", "minecraft:crafting", 1),
        ("input", 1, "minecraft:vanilla", "minecraft:crafting", "example:ingot", "Recipe", 1),
        ("slot", 1, "INPUT", 0, 1, "false"),
        ("options", 1, "INPUT", 0, HASH, 0),
        ("role", 1, "INPUT", 1, HASH, 0),
        ("write", 1, "INPUT", 1, HASH),
        ("accept", 1, "accepted"),
        ("plugin-result", "Registering recipes", "minecraft:vanilla", "ok"),
        ("category-decision", "minecraft:crafting", "true"),
        ("category-list", 1),
        ("category-entry", "minecraft:crafting"),
        ("initial-visibility", 0, "true", "Item", HASH),
        ("settings", "query-start", 60, "false", 10, 10, "zh_cn", HASH, "true", "false", "#", 2),
    ]
    for label in ("first", "last"):
        for index in (1, 0):
            rows.extend([("catalog", label, index, 1, 1, HASH, 0),
                         ("stack", f"{label}/{index}", 0, ITEM + "/1", HASH, HASH),
                         ("query", label, index, HASH, 1, HASH, HASH, HASH, HASH)])
        rows.append(("focus-pass", label))
        for role in ("INPUT", "OUTPUT"):
            rows.extend([("focus", ITEM, role, HASH),
                         (raw, ITEM, role, "minecraft:crafting", HASH, 1),
                         (raw + "-entry", ITEM, role, "minecraft:crafting", 0, "row/1"),
                         ("result", ITEM, role, "minecraft:crafting", "null", 1),
                         ("result-entry", ITEM, role, "minecraft:crafting", 0, "row/1"),
                         ("focus-total", ITEM, role, 1, 0)])
    rows.append(("end", "complete", 1))
    return "".join("\t".join(map(str, row)) + "\n" for row in rows)


def trials():
    for number, order in enumerate(("AB", "BA", "AB"), 1):
        for position, side in enumerate(order, 1):
            item = PAIR["template"]()
            item.update({name: "fixed" for name in PAIR["IDENTITY"]})
            item.update({name: True for name in PAIR["GATES"] + PAIR["NATIVE_GATES"]})
            item.update(run=f"{number}{side}", position=position, side=side, pair=number, jar_sha256=HASH,
                        variable=side, scenario="cold", evidence="test.jfr")
            item["metrics"] = {name: (100 if side == "A" else 80) + number for name in item["metrics"]}
            yield item


def setUpModule():
    WORK.mkdir(parents=True, exist_ok=True)


class Tools(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory(dir=WORK)
        self.addCleanup(temp.cleanup)
        self.temp = Path(temp.name)

    def cli(self, script, args, status):
        result = subprocess.run([sys.executable, str(SCRIPTS / script), *args], cwd=self.temp,
                                capture_output=True, text=True, encoding="utf-8", errors="replace")
        self.assertEqual(result.returncode, status, result.stderr + result.stdout[-600:])
        self.assertNotIn("Traceback", result.stderr)
        return [json.loads(line) for line in result.stdout.splitlines()] if script.startswith("paired") else (
            json.loads(result.stdout) if result.stdout else {})

    def compare(self, *runs, scope="recipes", status=0, require_all_stacks=False):
        files = []
        for index, contents in enumerate(runs):
            path = self.temp / f"trace-{index}.tsv"
            path.write_bytes(contents.encode())
            files.append(str(path))
        return self.cli("compare-jet-traces.py", files + ["--scope", scope]
                        + (["--require-all-stacks"] if require_all_stacks else []), status)

    def paired(self, data, *args, status=0):
        path = self.temp / "runs.jsonl"
        path.write_text("".join(json.dumps(row) + "\n" for row in data), encoding="utf-8")
        return self.cli("paired-startup.py", [str(path), *args], status)

    def test_all_readers_and_scopes(self):
        for reader in ("legacy-get", "exact-get", "grouped-get"):
            example = trace(reader)
            for scope in ("recipes", "category", "order", "projection"):
                with self.subTest(scope=scope, reader=reader):
                    self.assertEqual(self.compare(example, example, scope=scope)["A/A"], "matching observed rows")

    def test_a_a_and_first_stage(self):
        sample = trace()
        changed = sample.replace("example:ingot", "example:other").replace("accepted", "rejected")
        unstable = self.compare(sample, changed, sample, status=1)
        self.assertEqual(unstable["A/A"]["first_group"], "registration")
        self.assertNotIn("A/B", unstable)
        report = self.compare(sample, sample, changed, status=1)
        self.assertEqual(report["A/B"]["groups"], ["registration", "acceptance"])
        self.compare(sample, changed, scope="category")

    def test_failed_control_reports_diagnostic_difference_only(self):
        # Synthetic CLI inputs. A malformed candidate proves that B is never read.
        sample = trace()
        failed = sample.replace("vanilla\tok", "vanilla\tjava.lang.IllegalStateException")
        changed = failed.replace("example:ingot", "example:other")
        for a1, a2, group in ((failed, sample, "plugins"), (failed, changed, "registration"),
                              (sample, failed, "plugins"), (failed, failed, None)):
            with self.subTest(group=group):
                report = self.compare(a1, a2, "must not be read\n", status=2)
                self.assertEqual(len(report["runs"]), 2)
                self.assertTrue(report["control_errors"])
                self.assertNotIn("A/B", report)
                self.assertEqual(report["decision"], "incomplete coverage or recorded failure")
                if group:
                    self.assertEqual(report["A/A"]["first_group"], group)
                else:
                    self.assertEqual(report["A/A"], "matching observed rows")

    def test_missing_batch_input_by_category(self):
        sample = trace()
        bad = sample.replace("batch\tminecraft:crafting\t1", "batch\texample:missing\t1")
        report = self.compare(bad, bad, status=2)
        self.assertEqual(report["runs"][0]["declared_minus_inputs"], {"example:missing": 1, "minecraft:crafting": -1})

    def test_unresolved(self):
        sample = trace().replace("example:ingot", "unresolved/class")
        self.assertEqual(self.compare(sample, sample, status=3)["runs"][0]["unresolved"], {"input": 1})

    def test_isolated_projection(self):
        sample = trace()
        broken = sample.replace("vanilla\tok", "vanilla\tjava.lang.IllegalStateException").replace(ITEM + "/1", ITEM + "/2", 1)
        result = self.compare(sample, broken, scope="projection")
        self.assertIn("only", result["decision"])
        self.assertIn("No global equivalence", result["limitation"])
        self.assertEqual(result["runs"][1]["outside_scope_failures"][0][-1], "java.lang.IllegalStateException")
        self.assertEqual(result["runs"][1]["category_passes"], [{"decisions": 1, "entries": 1}])
        self.compare(broken, broken, status=2)
        changed = sample.replace("crafting\ttrue", "crafting\tfalse")
        self.compare(sample, sample, changed, scope="projection", status=1)
        self.compare(sample, sample.replace("category-list\t1", "category-list\t2"), scope="projection", status=2)
        self.compare(sample, sample.replace("crafting\ttrue", "crafting\tunknown"), scope="projection", status=2)
        self.compare(sample, sample.replace("zh_cn", "en_us"), scope="projection", status=1)

    def test_projection_boundaries(self):
        event = "category-decision\tminecraft:crafting\ttrue\n"
        visible = "category-list\t1\ncategory-entry\tminecraft:crafting\n"
        a = trace().replace(event + visible, event * 2 + visible + event + visible)
        b = trace().replace(event + visible, event + visible + event * 2 + visible)
        report = self.compare(a, b, scope="projection", status=1)
        self.assertEqual(report["A/A"]["first_group"], "projection-boundaries")

    def test_full_stack_coverage(self):
        sample = trace().replace("#\t2\n", "#\t12\n")
        for label in ("first", "last"):
            rows = [row for row in sample.splitlines() if row.startswith(
                (f"catalog\t{label}\t0\t", f"stack\t{label}/0\t", f"query\t{label}\t0\t"))]
            extra = []
            for index in range(2, 12):
                for row in rows:
                    extra.append(row.replace(f"{label}/0\t", f"{label}/{index}\t")
                                 .replace(f"{label}\t0\t", f"{label}\t{index}\t"))
            marker = f"focus-pass\t{label}"
            sample = sample.replace(marker, "\n".join(extra) + "\n" + marker)
        self.assertEqual(self.compare(sample, sample)["runs"][0]["stack_queries"], list(range(12)))
        legacy = "".join(row for row in sample.splitlines(True)
                         if not row.startswith("stack\t") or row.split("\t")[1].split("/")[1] in ("0", "1"))
        self.compare(legacy, legacy)
        self.compare(legacy, legacy, status=2, require_all_stacks=True)
        bad = sample.replace(f"last/9\t0\t{ITEM}/1\t{HASH}", f"last/9\t0\t{ITEM}/1\t" + "e" * 64)
        report = self.compare(bad, bad, status=2)["runs"][0]
        self.assertIn("first and last ordered stacks differ for query 9", report["errors"])
        self.assertEqual(report["first_last_stack_changes"]["9"]["examples"][0]["changed"], ["stack_hash"])
        missing = "".join(row for row in sample.splitlines(True) if not row.startswith("stack\tlast/10\t"))
        self.compare(missing, missing, status=2)

    def test_missing_and_truncated(self):
        sample = trace()
        for bad in (sample[:-1], sample.split("end\t")[0], sample.replace("complete", "cancelled"),
                    sample.replace("format\t1", "format\t2"), sample.replace("accepted", "exception"),
                    sample.replace("focus-pass\tlast", "focus-pass\tfirst")):
            with self.subTest(tail=bad[-20:]):
                self.compare(sample, bad, status=2)

    def test_first_last_divergence(self):
        sample = trace()
        for old, new in (("catalog\tfirst\t1\t1\t1", "catalog\tfirst\t1\t1\t2"),
                         ("query\tlast\t1\t" + HASH, "query\tlast\t1\t" + "f" * 64),
                         ("result-entry\t" + ITEM, "result-entry\tminecraft:stone"),
                         (ITEM + "/1", ITEM + "/2")):
            with self.subTest(stage=old):
                bad = sample.replace(old, new, 1)
                self.compare(bad, bad, status=2)

    def test_inconsistent_complete_trace(self):
        sample = trace()
        for old, new, scope in (("category-list\t1", "category-list\t2", "category"),
                                ("focus-total\t" + ITEM + "\tOUTPUT\t1", "focus-total\t" + ITEM + "\tOUTPUT\t2", "recipes"),
                                ("crafting\tnull\t1", "crafting\tnull\t2", "order"),
                                ("legacy-get-entry\t" + ITEM, "legacy-get-entry\tminecraft:stone", "recipes"),
                                ("\t0\trow/1", "\t1\trow/1", "recipes")):
            with self.subTest(stage=old, scope=scope):
                bad = sample.replace(old, new)
                self.compare(bad, bad, scope=scope, status=2)

    def test_pairing(self):
        result = self.paired(list(trials()))[0]
        self.assertEqual(result["order"], ["AB", "BA", "AB"])
        self.assertEqual(result["open_checks"], [])
        measure = result["metrics"]["game_to_usable_ms"]
        self.assertEqual(measure["median_delta_b_minus_a"], -20)
        self.assertEqual(measure["control_range"], 2)
        self.assertFalse(measure["observation_only"])

    def test_uncontrolled_runs(self):
        for mismatch in ({"position": 2}, {"position": True}, {"common_flags": "changed"}, {"mode": "diagnostic"},
                         {"run": "2B"}, {"jar_sha256": "x"}, {"side": "B"}):
            with self.subTest(mismatch=mismatch):
                data = list(trials())
                data[0].update(mismatch)
                self.paired(data, status=1)
        data = list(trials())
        for row in data:
            if row["side"] == "B":
                row["jar_sha256"] = "b" * 64
        self.paired(data, status=1)
        self.paired(data, "--batch")

    def test_mislabeled_diagnostic_probe(self):
        for field, flag in (("probe", "-Djet.benchmark.detail=true"), ("common_flags", "-Djet.benchmark.traceStages=true"),
                            ("variable", "-Djet.benchmark.traceIron=true")):
            with self.subTest(field=field):
                data = list(trials())
                for row in data:
                    row[field] += " " + flag
                self.paired(data, status=1)
        data = list(trials())
        for row in data:
            row["probe"] = "-Djet.benchmark.profile=true -Djet.benchmark.traceStages=false"
        self.paired(data)

    def test_insufficient_and_noisy(self):
        self.assertEqual(self.paired(list(trials())[:-1])[0]["decision"], "observation only")
        data = list(trials())
        for row in data:
            row["metrics"]["sidebar_ms"] = 100 + row["pair"] + (row["side"] == "B")
        self.assertTrue(self.paired(data)[0]["metrics"]["sidebar_ms"]["observation_only"])
        data[0]["equivalent"] = False
        self.assertIn("equivalent", self.paired(data)[0]["open_checks"])
        for row in data:
            row["equivalent"] = True
            row["metrics"] = {key: row["metrics"]["sidebar_ms"] for key in row["metrics"]}
        self.assertEqual(self.paired(data)[0]["decision"], "observation only")

    def test_native_scenarios(self):
        report = self.paired(list(trials()), "--native")[0]
        self.assertIn("missing cache scenarios", report["decision"])
        data = []
        for scenario in sorted(PAIR["SCENARIOS"]):
            for row in trials():
                row.update(run=scenario + row["run"], scenario=scenario)
                data.append(row)
        self.assertTrue(all(not r["open_checks"] for r in self.paired(data, "--native")))

    def test_jfr(self):
        java = Path(os.environ["JAVA_HOME"]) / "bin"
        subprocess.run([str(java / "javac"), "--release", "17", "-d", str(self.temp),
                        str(SCRIPTS / "StructuralProfile.java"), str(SCRIPTS / "tests" / "StartupProfileFixture.java")],
                       check=True)
        cmd = [str(java / "java"), "-Xmx192m", f"-Djava.io.tmpdir={self.temp}", "-cp", str(self.temp)]
        jfr = str(self.temp / "mixed.jfr")
        subprocess.run([*cmd, "StartupProfileFixture", jfr], check=True)
        result = subprocess.run([*cmd, "StructuralProfile", jfr], check=True, capture_output=True, text=True)
        output = result.stdout
        self.assertEqual(output.count("frames n=1 over50=1 excessMs=4.000"), 2)
        self.assertIn("count=11 frame=1", output)
        self.assertIn("count=12 frame=2", output)
        self.assertNotIn("count=999", output)
        rows = re.findall(r"extra intervalMs=([\d.]+) stepUnionMs=([\d.]+).*?extractOverlapMs=([\d.]+) residualMs=([\d.]+)", output)
        self.assertEqual(len(rows), 2)
        for wall, step, extract, residual in (map(float, row) for row in rows):
            self.assertGreater(step, extract)
            self.assertGreater(extract, 0)
            self.assertGreater(residual, 0)
            self.assertAlmostEqual(wall - step, residual, delta=0.002)


if __name__ == "__main__":
    unittest.main()
