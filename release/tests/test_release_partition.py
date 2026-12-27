"""Reject incomplete, stale and altered distributed release verification without service writes."""
import json
import importlib.util
import contextlib
import io
import os
import shutil
from pathlib import Path
import sys
import tempfile
import threading
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).parents[1]))
import partition
import verification as v

spec = importlib.util.spec_from_file_location("comparison", Path(__file__).parents[1] / "compare-verification.py")
comparison = importlib.util.module_from_spec(spec)
spec.loader.exec_module(comparison)


class PartitionTest(unittest.TestCase):
    def setUp(self):
        self.identity = dict(schemaVersion=1, scope="rehearsal", sourceCommit="a" * 40, controllerCommit="b" * 40,
                             tagObject="", runId=123, runAttempt=1)
        paths = [":check", ":api:check", ":new-module:check", ":koverHtmlReport", ":koverXmlReport",
                 ":runtime:minecraft-fabric-1.20:check", ":integration:minecraft-fabric-1.20:check",
                 ":integration:minecraft-fabric-1.20:runClientGameTest",
                 ":integration:minecraft-fabric-1.20:runProductionClientGameTest", *partition.WEB_CHECKS]
        self.tasks = [dict(root=".", build="strata", path=path) for path in paths]
        self.plan = dict(self.identity, **partition.make_plan(self.tasks, ["1.20"]))

    def fixture(self, root):
        """Write successful distinct owners; shared prerequisites may appear in several shards."""
        v.write_json(root / "plan/plan.json", self.plan)
        inventory = partition.INVENTORY_TASKS - {":koverVerify"} | {":api:checkKotlinAbi"} if any(
            shard["kind"] == "inventory" for shard in self.plan["shards"]) else set()
        for shard in self.plan["shards"]:
            tasks = [t for t in self.tasks if (t["path"].startswith(":integration:minecraft-fabric-")
                                             or t["path"].startswith(":runtime:minecraft-fabric-")) == (shard["kind"] == "minecraft")
                     and (t["root"] == "." and t["path"] in inventory) == (shard["kind"] == "inventory")
                     and (shard["id"] == "common-web" or
                          (t["path"] in partition.WEB_CHECKS | {":performance-testkit:check"}) == (shard["kind"] == "web"))
                     and (t["root"] == "build-logic") == (shard["kind"] == "build-logic")]
            directory = root / "shards" / shard["id"]
            v.write_json(directory / "shard.json", dict(self.identity, shard=shard,
                         planDigest=v.digest(root / "plan/plan.json"), tasks=tasks))
            for phase in partition.phases(shard):
                v.write_json(directory / f"{phase}.json", dict(self.identity, command=partition.command(shard), exitCode=0))

    def test_new_checks_are_owned_without_a_current_module_allowlist(self):
        common, web, native = self.plan["shards"]
        self.assertIn(":new-module:check", common["arguments"])
        self.assertNotIn(":integration:minecraft-fabric-1.20:check", common["arguments"])
        self.assertIn("-Pkover", common["arguments"])
        self.assertNotIn(":build-logic:check", common["arguments"])
        self.assertIn("-Pstrata.webOnly=true", web["arguments"])
        self.assertNotIn("-Pstrata.webOnly=true", common["arguments"])
        self.assertIn(":api:check", web["arguments"])
        self.assertIn(":runtime:core:check", web["arguments"])
        self.assertNotIn(":api:check", common["arguments"])
        self.assertEqual("1.20", native["version"])
        self.assertIn("-Pstrata.minecraftVersions=1.20", native["arguments"])

    def test_published_inventory_owns_root_abi_checks_and_the_complete_model(self):
        extra = partition.INVENTORY_TASKS | {":new-module:koverHtmlReport", ":new-module:koverXmlReport",
                                               ":performance-testkit:check", ":api:checkKotlinAbi", ":api:wasmJsBrowserTest"}
        self.tasks.extend(dict(root=".", build="strata", path=p) for p in sorted(extra - {":check"}))
        self.tasks.append(dict(root="build-logic", build="strata-build-logic", path=":check"))
        self.plan = dict(self.identity, **partition.make_plan(self.tasks, ["1.20"]))
        owners = {s["kind"]: s for s in self.plan["shards"]}
        inventory, common = (owners[k]["arguments"] for k in ("inventory", "common"))
        self.assertEqual(["check"], partition.phases(owners["inventory"]))
        self.assertTrue(partition.INVENTORY_CHECKS <= set(inventory))
        self.assertNotIn("--configure-on-demand", inventory)
        self.assertNotIn("checkKotlinAbi", inventory)
        self.assertEqual(["-x", ":koverVerify", "-x", ":build-logic:check"], inventory[-4:])
        self.assertTrue(partition.INVENTORY_CHECKS.isdisjoint(common))
        self.assertIn("--configure-on-demand", common)
        self.assertIn(":koverVerify", common)
        self.assertNotIn(":build-logic:check", common)
        self.assertIn(":performance-testkit:check", owners["web"]["arguments"])
        self.assertNotIn(":performance-testkit:check", common)
        for task in (":performance-testkit:jsBrowserTest", ":performance-testkit:jsNodeTest", ":api:wasmJsBrowserTest", "checkKotlinAbi"):
            self.assertEqual("-x", common[common.index(task) - 1])
        for kind in ("Html", "Xml"):
            self.assertIn(f":new-module:kover{kind}Report", common)
            self.assertIn(f":kover{kind}Report", common)
            self.assertNotIn(f"kover{kind}Report", common)
        with self.aggregation(lambda _: None) as (source, output, _):
            partition.aggregate(Path("product"))
            self.assertTrue((output / "shards/inventory/shard.json").is_file())
            path = source / "shards/inventory/shard.json"
            value = json.loads(path.read_text())
            value["tasks"] = [t for t in value["tasks"] if t["path"] != ":api:checkKotlinAbi"]
            v.write_json(path, value)
            with self.assertRaisesRegex(ValueError, "omitted 1 full-command tasks"):
                partition.validate_shards(source, self.identity)
            path.unlink()
            with self.assertRaises(FileNotFoundError):
                partition.validate_shards(source, self.identity)

    def test_web_and_coverage_share_one_fresh_test_graph_and_require_browser_evidence(self):
        extra = partition.INVENTORY_TASKS | partition.WEB_COVERAGE_TASKS | {":api:checkKotlinAbi", ":integration:web:verifyWeb"}
        paths = {t["path"] for t in self.tasks}
        self.tasks.extend(dict(root=".", build="strata", path=p) for p in sorted(extra - paths))
        self.tasks.append(dict(root="build-logic", build="strata-build-logic", path=":check"))
        self.plan = dict(self.identity, **partition.make_plan(self.tasks, ["1.20"]))
        combined = self.plan["shards"][0]
        self.assertEqual(["common-web", "inventory", "build-logic", "minecraft-1-20"], [s["id"] for s in self.plan["shards"]])
        self.assertEqual(["check", "npm", "browsers"], partition.phases(combined))
        args = combined["arguments"]
        self.assertTrue(partition.WEB_CHECKS | {":performance-testkit:check", ":new-module:check", "-Pkover",
                                                "--configure-on-demand", ":koverVerify"} <= set(args))
        self.assertNotIn("-Pstrata.webOnly=true", args)
        self.assertEqual(["checkKotlinAbi"], [task for flag, task in zip(args, args[1:]) if flag == "-x"])
        self.assertTrue(partition.INVENTORY_CHECKS.isdisjoint(args))
        for path in extra:
            if path.endswith(("koverHtmlReport", "koverXmlReport")):
                self.assertEqual(1, args.count(path))
        with self.aggregation(lambda _: None) as (source, output, _):
            partition.aggregate(Path("product"))
            v.validate_receipt(output, self.identity)
            (source / "shards/common-web/browsers.json").unlink()
            with self.assertRaises(FileNotFoundError):
                partition.validate_shards(source, self.identity)

    def test_incomplete_coverage_or_inventory_keeps_separate_web_checks(self):
        paths = {t["path"] for t in self.tasks} | partition.INVENTORY_TASKS | {":api:checkKotlinAbi", ":koverJvmTests"}
        for module in ("api", "runtime:core", "performance-testkit", "integration:web"):
            paths.update(f":{module}:{task}" for task in ("check", "jvmTest", "allTests", "koverHtmlReport", "koverXmlReport"))
        for absent in sorted(paths - {t["path"] for t in self.tasks} | {":koverHtmlReport", ":koverXmlReport"}):
            with self.subTest(absent=absent):
                tasks = [dict(root=".", build="strata", path=p) for p in sorted(paths - {absent})]
                common, web = partition.make_plan(tasks, ["1.20"])["shards"][:2]
                self.assertEqual(("common", "web"), (common["id"], web["id"]))
                self.assertIn("-Pstrata.webOnly=true", web["arguments"])
                self.assertIn(":api:check", web["arguments"])
                self.assertIn(":api:jsNodeTest", common["arguments"])
                self.assertNotIn(":api:check", common["arguments"])

    def test_only_move_runtime_tests_and_abi_checks_with_a_complete_owner(self):
        runtime = ":runtime:minecraft-fabric-1.20"
        abi = runtime + ":checkKotlinAbi"
        coverage = {runtime + ":" + task for task in ("test", "koverVerify", "koverHtmlReport", "koverXmlReport")}
        extra = partition.INVENTORY_TASKS | coverage | {abi, ":api:checkKotlinAbi"}
        for absent in (None, abi, ":api:checkKotlinAbi", ":verifyPublishedPerformanceInventory", *sorted(coverage)):
            with self.subTest(absent=absent):
                tasks = self.tasks + [dict(root=".", build="strata", path=p) for p in sorted(extra - {":check", absent})]
                plan = partition.make_plan(tasks, ["1.20"])
                owners = {s["kind"]: s["arguments"] for s in plan["shards"]}
                native = owners["minecraft"]
                inventory = "inventory" in owners
                self.assertEqual(inventory and absent != ":api:checkKotlinAbi", "checkKotlinAbi" in owners["web"])
                excluded = {task for flag, task in zip(native, native[1:]) if flag == "-x"}
                self.assertEqual(inventory and absent != abi, abi in excluded)
                for task in (runtime + ":test", runtime + ":koverVerify"):
                    moved = inventory and absent not in coverage
                    self.assertEqual(moved, task in excluded)
                    self.assertEqual(moved, task in owners["common"])
                    if moved:
                        self.assertNotEqual("-x", owners["common"][owners["common"].index(task) - 1])

    def test_missing_host_inventory_keeps_full_common_configuration(self):
        owners = partition.INVENTORY_TASKS | {":api:checkKotlinAbi"}
        for absent in owners - {":check"}:
            paths = owners - {absent}
            tasks = self.tasks + [dict(root=".", build="strata", path=p) for p in paths]
            common, web, native = partition.make_plan(tasks, ["1.20"])["shards"]
            self.assertIn(":check", common["arguments"])
            self.assertNotIn("--configure-on-demand", common["arguments"])
            self.assertNotIn("checkKotlinAbi", common["arguments"])

    def test_only_cold_plans_resolve_additional_game_test_modules(self):
        for seed in ("false", "true"):
            with self.subTest(seed=seed), patch.dict(os.environ, SEED_MODULES=seed), patch.object(v, "phase", return_value=1) as phase:
                with self.assertRaisesRegex(ValueError, "Full release graph planning failed"):
                    partition.plan(Path("product"))
                warmup = ["--init-script", "../gradle/resolve-verification-dependencies.gradle"] if seed == "true" else []
                self.assertEqual(v.check_command() + ["--dry-run"] + warmup, phase.call_args.args[2])

    def test_bootstrap_only_inventory_is_completed_before_shard_selection(self):
        product = Path("product")
        bootstrap, check, test = [dict(root="build-logic", build="strata-build-logic", path=path)
                                  for path in (":jar", ":check", ":test")]
        initial = self.tasks + [bootstrap]
        with patch.object(partition, "graph", side_effect=[initial, [bootstrap, check, test]]), patch.object(v, "phase", return_value=0) as phase:
            self.assertEqual(initial + [check, test], partition.complete_graph(product))
            self.assertEqual("plan-build-logic", phase.call_args.args[0])
            self.assertIn("--dry-run", phase.call_args.args[2])
        for unchanged in (self.tasks, initial + [check, test]):
            with patch.object(partition, "graph", return_value=unchanged), patch.object(v, "phase") as phase:
                self.assertEqual(unchanged, partition.complete_graph(product))
                phase.assert_not_called()
        for result, reported in ((1, []), (0, [check]), (0, [bootstrap]), (0, [{**bootstrap, "build": "other"}, check])):
            with patch.object(partition, "graph", side_effect=[initial, reported]), patch.object(v, "phase", return_value=result):
                with self.assertRaises(ValueError):
                    partition.complete_graph(product)

    def test_included_build_moves_only_when_present_and_remains_required_by_the_full_graph(self):
        self.tasks.extend(dict(root="build-logic", build="strata-build-logic", path=task)
                          for task in (":check", ":test", ":validatePlugins"))
        self.plan = dict(self.identity, **partition.make_plan(self.tasks, ["1.20"]))
        common, _, logic, _ = self.plan["shards"]
        self.assertEqual(["-x", ":build-logic:check"], common["arguments"][-2:])
        self.assertEqual("build-logic", logic["id"])
        self.assertEqual(["-p", "build-logic", "check"], logic["arguments"][:3])
        self.assertEqual(["check"], partition.phases(logic))
        self.assertEqual(["--init-script", "../../release/verification-tasks.gradle"], partition.command(logic)[-2:])
        self.assertEqual(["--init-script", "../release/verification-tasks.gradle"], partition.command(common)[-2:])
        with self.aggregation(lambda _: None) as (source, output, _):
            partition.aggregate(Path("product"))
            self.assertEqual(partition.keys(self.tasks), partition.keys(json.loads((output / "receipt.json").read_text())["tasks"]))
            path = source / "shards/build-logic/shard.json"
            value = json.loads(path.read_text())
            value["tasks"] = [task for task in value["tasks"] if task["path"] != ":test"]
            v.write_json(path, value)
            with self.assertRaisesRegex(ValueError, "omitted 1 full-command tasks"):
                partition.validate_shards(source, self.identity)

    def test_web_workspace_flag_applies_to_partitioned_npm_only(self):
        for options in ([], ["--web-only"]):
            with patch.object(sys, "argv", ["verification.py", "npm", *options]), patch.object(v, "phase", return_value=0) as phase:
                with self.assertRaises(SystemExit) as done:
                    v.main()
                self.assertEqual(0, done.exception.code)
                self.assertEqual(bool(options), "-Pstrata.webOnly=true" in phase.call_args.args[2])
        with patch.object(sys, "argv", ["verification.py", "check", "--web-only"]), patch.object(v, "phase") as phase:
            with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit) as error:
                v.main()
            self.assertNotEqual(0, error.exception.code)
            phase.assert_not_called()

    def test_missing_native_owner_is_rejected_during_planning(self):
        with self.assertRaises(ValueError):
            partition.make_plan(self.tasks, ["1.20", "26.3"])

    def test_successful_shards_from_an_earlier_same_run_attempt_remain_attributable(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            self.fixture(root)
            actual = partition.validate_shards(root, dict(self.identity, runAttempt=2), write_report=True)
            self.assertEqual(partition.keys(self.tasks), partition.keys(actual))
            parity = json.loads((root / "parity.json").read_text())
            self.assertEqual([1, 1, 1], [p["runAttempt"] for p in parity["producers"]])

    def test_validation_preserves_existing_receipt_bytes_across_platform_newlines(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            self.fixture(root)
            path = root / "parity.json"
            original = b'{"retained": "original producer bytes"}\n'
            path.write_bytes(original)
            partition.validate_shards(root, self.identity)
            self.assertEqual(original, path.read_bytes())

    def test_missing_shard_cannot_produce_an_aggregate(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            self.fixture(root)
            (root / "shards/web/shard.json").unlink()
            with self.assertRaises(FileNotFoundError):
                partition.validate_shards(root, self.identity, write_report=True)

    @contextlib.contextmanager
    def aggregation(self, before_download):
        """Expose real aggregation with local immutable archives in place of the Actions API."""
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source, output = root / "source", root / "aggregate"
            self.fixture(source)
            labels = ["plan"] + [s["id"] for s in self.plan["shards"]]
            artifacts = [dict(id=index, name=f"rehearsal-partition-{label}-1", digest="sha256:" + "d" * 64)
                         for index, label in enumerate(labels, start=1)]

            def download(artifact, destination, *_):
                label = labels[artifact["id"] - 1]
                if label != "plan":
                    before_download(label)
                shutil.copytree(source / ("plan" if label == "plan" else "shards/" + label), destination)

            with patch.object(v, "identity", return_value=self.identity), patch.object(v, "EVIDENCE", output), \
                    patch.dict(os.environ, GITHUB_REPOSITORY="owner/repo"), \
                    patch.object(v.subprocess, "check_output", return_value=json.dumps([dict(artifacts=artifacts)])), \
                    patch.object(v, "download_artifact", side_effect=download):
                yield source, output, artifacts

    def test_aggregate_retains_nested_receipts_in_its_digest_inventory(self):
        started = threading.Barrier(len(self.plan["shards"]), timeout=15)
        with self.aggregation(lambda _: started.wait()) as (source, output, artifacts):
            nested = source / "shards/web/diagnostics/integration/web/build/parity/receipt.json"
            v.write_json(nested, dict(fresh=True))
            partition.aggregate(Path("product"))
            receipt = v.validate_receipt(output, self.identity)
            self.assertIn("shards/web/diagnostics/integration/web/build/parity/receipt.json", receipt["files"])
            self.assertIn("artifact-producers.json", receipt["files"])
            self.assertEqual(json.loads((output / "artifact-producers.json").read_text()), artifacts)

    def test_parallel_download_failure_cannot_seal_a_receipt(self):
        def fail_browser(label):
            if label == "web":
                raise ValueError("Missing browser diagnostics")

        with self.aggregation(fail_browser) as (_, output, artifacts):
            with self.assertRaisesRegex(ValueError, "Missing browser diagnostics"):
                partition.aggregate(Path("product"))
            self.assertFalse((output / "receipt.json").exists())
            self.assertEqual(json.loads((output / "artifact-producers.json").read_text()), artifacts[:2])

    def test_overlapping_or_invalid_destinations_are_rejected_before_parallel_downloads(self):
        for label in ("common", "../other", "web/nested"):
            with self.subTest(label=label), self.aggregation(self.fail) as (source, output, _):
                plan = source / "plan/plan.json"
                changed = json.loads(plan.read_text())
                changed["shards"][1]["id"] = label
                v.write_json(plan, changed)
                with self.assertRaisesRegex(ValueError, "distinct release shard directories"):
                    partition.aggregate(Path("product"))
                self.assertFalse((output / "shards").exists())

    def test_real_failed_shard_retains_its_console_and_cannot_be_sealed(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            output = root / "evidence"
            shard = self.plan["shards"][0]
            command = [sys.executable, "-c", "import sys; print('AssertionError: late browser failure'); sys.exit(7)"]
            with patch.object(v, "identity", return_value=self.identity), \
                    patch.object(v, "EVIDENCE", output), patch.object(partition, "selected", return_value=(self.plan, shard)), \
                    patch.object(partition, "command", return_value=command), contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(7, v.phase("check", root, command, output))
                with self.assertRaisesRegex(ValueError, "did not succeed"):
                    partition.seal(root)
            self.assertIn("late browser failure", (output / "check.log").read_text())
            self.assertFalse((output / "shard.json").exists())

    def test_failed_cancelled_wrong_revision_or_altered_shard_cannot_pass(self):
        for field, value in (("exitCode", 7), ("exitCode", None), ("sourceCommit", "c" * 40),
                             ("controllerCommit", "c" * 40), ("runId", 124), ("runAttempt", 2), ("command", ["help"])):
            with self.subTest(field=field, value=value), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                self.fixture(root)
                path = root / "shards/web/check.json"
                record = json.loads(path.read_text())
                record[field] = value
                v.write_json(path, record)
                with self.assertRaises(ValueError):
                    partition.validate_shards(root, self.identity)

    def test_transitively_required_production_client_cannot_be_omitted(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            self.fixture(root)
            path = root / "shards/minecraft-1-20/shard.json"
            record = json.loads(path.read_text())
            record["tasks"] = [t for t in record["tasks"] if not t["path"].endswith(":runProductionClientGameTest")]
            v.write_json(path, record)
            with self.assertRaisesRegex(ValueError, "omitted 1"):
                partition.validate_shards(root, self.identity, write_report=True)
            self.assertIn("runProductionClientGameTest", (root / "parity.json").read_text())

    def test_a_shard_cannot_substitute_a_different_plan_or_future_producer(self):
        for change in (dict(planDigest="d" * 64), dict(runAttempt=0), dict(runAttempt=2), dict(scope="production")):
            with self.subTest(change=change), tempfile.TemporaryDirectory() as temporary:
                root = Path(temporary)
                self.fixture(root)
                path = root / "shards/web/shard.json"
                record = json.loads(path.read_text())
                record.update(change)
                v.write_json(path, record)
                with self.assertRaises(ValueError):
                    partition.validate_shards(root, self.identity)

    def test_comparison_requires_original_test_cases_and_transitive_tasks(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            baseline, candidate = root / "baseline", root / "candidate"
            for directory in (baseline, candidate):
                result = directory / "diagnostics/api/build/test-results/test/TEST-fixture.xml"
                result.parent.mkdir(parents=True)
                result.write_text('<testsuite><testcase classname="Fixture" name="required case"/></testsuite>', encoding="utf-8")
                v.write_json(directory / "receipt.json", dict(self.identity, command=v.FULL_CHECK, tasks=self.tasks,
                             files={result.relative_to(directory).as_posix(): v.digest(result)}))
            complete = comparison.compare(baseline, candidate)
            self.assertEqual([], complete["missingTests"])
            path = candidate / "receipt.json"
            receipt = json.loads(path.read_text())
            receipt["tasks"] = self.tasks[1:]
            v.write_json(path, receipt)
            incomplete = comparison.compare(baseline, candidate)
            self.assertEqual(1, len(incomplete["missingTasks"]))
            result = candidate / "diagnostics/api/build/test-results/test/TEST-fixture.xml"
            result.write_text('<testsuite><testcase classname="Fixture" name="other case"/></testsuite>', encoding="utf-8")
            receipt["files"][result.relative_to(candidate).as_posix()] = v.digest(result)
            v.write_json(path, receipt)
            self.assertEqual(1, len(comparison.compare(baseline, candidate)["missingTests"]))
            result.write_text('<testsuite><testcase classname="Fixture" name="required case"><skipped/></testcase></testsuite>', encoding="utf-8")
            receipt["files"][result.relative_to(candidate).as_posix()] = v.digest(result)
            v.write_json(path, receipt)
            self.assertEqual(1, len(comparison.compare(baseline, candidate)["missingTests"]))

    def test_different_karma_browsers_cannot_substitute_for_matching_test_evidence(self):
        with tempfile.TemporaryDirectory() as temporary:
            baseline, candidate = Path(temporary) / "baseline", Path(temporary) / "candidate"
            report = "diagnostics/api/build/test-results/jsBrowserTest/TEST-fixture.xml"
            for root, major in ((baseline, 158), (candidate, 159)):
                result = root / report
                result.parent.mkdir(parents=True)
                case = f"required case[js, browser, ChromeHeadless{major}.0.0.0, Linux0.0.0]"
                result.write_text(f'<testsuite><testcase classname="Fixture" name="{case}"/></testsuite>', encoding="utf-8")
                v.write_json(root / "receipt.json", dict(self.identity, command=v.FULL_CHECK, tasks=self.tasks,
                                                         files={report: v.digest(result)}))
            missing = comparison.compare(baseline, candidate)["missingTests"]
            self.assertEqual(1, len(missing))
            self.assertIn("ChromeHeadless158.", missing[0][2])

    def test_diagnostic_inventory_keeps_duplicate_test_runs_and_reports_failures(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            for shard in ("common", "native"):
                path = root / shard / "diagnostics/api/build/test-results/test/TEST-fixture.xml"
                path.parent.mkdir(parents=True)
                path.write_text('<testsuite><testcase classname="Fixture" name="case"><failure/></testcase></testsuite>', encoding="utf-8")
            files, cases, failures = comparison.inventory(root)
            self.assertEqual(1, len(files))
            self.assertEqual(2, sum(cases.values()))
            self.assertEqual(2, len(failures))


if __name__ == "__main__":
    unittest.main()
