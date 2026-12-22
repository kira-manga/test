#!/usr/bin/env python3
"""Unit tests for scripts/pos/ci/affected_modules.py against real apps/pos."""

from __future__ import annotations

import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import affected_modules as am  # noqa: E402

REPO_ROOT = pathlib.Path(__file__).resolve().parents[3]


class AffectedModulesTest(unittest.TestCase):
    def test_docs_only_skips_ci(self) -> None:
        impact = am.compute_impact(REPO_ROOT, ["docs/pos/CURRENT-STATUS.md", "README.md"])
        self.assertFalse(impact["run_ci"])
        self.assertEqual(impact["fast_tasks"], [])
        self.assertEqual(impact["component_modules"], [])
        self.assertFalse(impact["run_desktop_compile"])
        self.assertFalse(impact["run_android_compile"])

    def test_queue_app_change_skips_pos_ci(self) -> None:
        impact = am.compute_impact(REPO_ROOT, ["apps/queue/src/Main.kt"])
        self.assertFalse(impact["run_ci"])

    def test_leaf_domain_pricing_targeted_fanout(self) -> None:
        impact = am.compute_impact(
            REPO_ROOT,
            ["apps/pos/domain/pricing/src/commonMain/kotlin/com/ukkera/pos/pricing/Price.kt"],
        )
        self.assertTrue(impact["run_ci"])
        self.assertFalse(impact["full_rebuild"])
        fast = set(impact["fast_tasks"])
        # Pricing -> Sales -> Sales-store -> Catalog-store
        self.assertIn(":domain:pricing:jvmTest", fast)
        self.assertIn(":domain:sales:jvmTest", fast)
        self.assertIn(":adapters:sales-store:jvmTest", fast)
        self.assertIn(":adapters:catalog-store:jvmTest", fast)
        # Unrelated modules must NOT be scheduled
        self.assertNotIn(":core:types:jvmTest", fast)
        self.assertNotIn(":core:recovery:jvmTest", fast)
        self.assertNotIn(":core:security:jvmTest", fast)
        self.assertNotIn(":domain:inventory:jvmTest", fast)
        self.assertNotIn(":domain:catalog:jvmTest", fast)
        self.assertNotIn(":adapters:recovery-store:jvmTest", fast)
        self.assertNotIn(":adapters:local-rpc:jvmTest", fast)
        # Component modules affected: app-gateway (main dep) & database (jvmTest dep)
        self.assertEqual(set(impact["component_modules"]), {":adapters:app-gateway", ":core:database"})
        self.assertTrue(impact["run_desktop_compile"])
        self.assertTrue(impact["run_android_compile"])

    def test_core_database_test_deps_do_not_pollute_main_deps(self) -> None:
        graph = am.load_module_graph(REPO_ROOT)
        db = graph[":core:database"]
        self.assertIn(":core:types", db.main_deps)
        self.assertIn(":core:security", db.main_deps)
        self.assertIn(":core:recovery", db.main_deps)
        self.assertNotIn(":adapters:app-gateway", db.main_deps)
        self.assertNotIn(":adapters:sales-store", db.main_deps)
        self.assertIn(":adapters:app-gateway", db.test_deps)
        self.assertIn(":adapters:sales-store", db.test_deps)

    def test_test_only_edit_in_gateway_avoids_downstream_and_fast_lane(self) -> None:
        impact = am.compute_impact(
            REPO_ROOT,
            [
                "apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/SomeTest.kt"
            ],
        )
        self.assertTrue(impact["run_ci"])
        self.assertEqual(impact["fast_tasks"], [])
        self.assertEqual(impact["component_modules"], [":adapters:app-gateway"])
        self.assertFalse(impact["run_desktop_compile"])
        self.assertFalse(impact["run_android_compile"])
        self.assertFalse(impact["run_ios_compile"])

    def test_android_only_change_skips_jvm_and_desktop(self) -> None:
        impact = am.compute_impact(
            REPO_ROOT,
            ["apps/pos/apps/android/src/main/kotlin/com/ukkera/pos/android/MainActivity.kt"],
        )
        self.assertTrue(impact["run_ci"])
        self.assertEqual(impact["fast_tasks"], [])
        self.assertEqual(impact["component_modules"], [])
        self.assertFalse(impact["run_desktop_compile"])
        self.assertTrue(impact["run_android_compile"])
        self.assertFalse(impact["run_ios_compile"])

    def test_desktop_only_change_skips_android_and_ios(self) -> None:
        impact = am.compute_impact(
            REPO_ROOT,
            ["apps/pos/apps/desktop/src/main/kotlin/com/ukkera/pos/desktop/Main.kt"],
        )
        self.assertTrue(impact["run_ci"])
        self.assertEqual(impact["fast_tasks"], [])
        self.assertEqual(impact["component_modules"], [])
        self.assertTrue(impact["run_desktop_compile"])
        self.assertFalse(impact["run_android_compile"])
        self.assertFalse(impact["run_ios_compile"])

    def test_root_version_catalog_triggers_full_rebuild(self) -> None:
        impact = am.compute_impact(REPO_ROOT, ["apps/pos/gradle/libs.versions.toml"])
        self.assertTrue(impact["run_ci"])
        self.assertTrue(impact["full_rebuild"])
        self.assertIn(":core:types:jvmTest", impact["fast_tasks"])
        self.assertIn(":domain:pricing:jvmTest", impact["fast_tasks"])
        self.assertEqual(set(impact["component_modules"]), {":adapters:app-gateway", ":core:database"})
        self.assertTrue(impact["run_desktop_compile"])
        self.assertTrue(impact["run_android_compile"])
        self.assertTrue(impact["run_ios_compile"])

    def test_smoke_lane_skips_heavy_component_and_platform_lanes(self) -> None:
        impact = am.compute_impact(
            REPO_ROOT,
            ["apps/pos/domain/pricing/src/commonMain/kotlin/com/ukkera/pos/pricing/Price.kt"],
            force_lane="smoke",
        )
        self.assertTrue(impact["run_ci"])
        self.assertIn(":domain:pricing:jvmTest", impact["fast_tasks"])
        self.assertEqual(impact["component_modules"], [])
        self.assertFalse(impact["run_desktop_compile"])
        self.assertFalse(impact["run_android_compile"])
        self.assertFalse(impact["run_ios_compile"])


if __name__ == "__main__":
    unittest.main()
