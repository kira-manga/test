#!/usr/bin/env python3
"""Unit tests for deterministic JVM test sharding."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from shard_jvm_tests import discover_test_classes, partition_classes, render_gradle_init


class ShardJvmTestsTest(unittest.TestCase):
    def test_partition_covers_every_class_exactly_once_and_balances_heavy(self) -> None:
        classes = [
            *(f"com/ukkera/pos/app/gateway/supporting/resolver/Heavy{i:02d}Test.class" for i in range(13)),
            *(f"com/ukkera/pos/app/gateway/independent/pkg/Fast{i:02d}Test.class" for i in range(25)),
        ]
        seen: list[str] = []
        heavy_counts: list[int] = []
        for idx in range(4):
            selected, h_count, s_count = partition_classes(classes, idx, 4)
            self.assertEqual(len(selected), h_count + s_count)
            seen.extend(selected)
            heavy_counts.append(h_count)

        self.assertEqual(len(seen), len(classes))
        self.assertEqual(sorted(seen), sorted(classes))
        self.assertLessEqual(max(heavy_counts) - min(heavy_counts), 1)

    def test_isolated_outlier_shard_is_disjoint_and_complete(self) -> None:
        outlier = "com/ukkera/pos/app/gateway/supporting/resolver/CohostSealedArchiveReopenNativeSupportingTest.class"
        classes = [
            outlier,
            *(f"com/ukkera/pos/app/gateway/supporting/resolver/Heavy{i:02d}Test.class" for i in range(12)),
            *(f"com/ukkera/pos/app/gateway/independent/pkg/Fast{i:02d}Test.class" for i in range(20)),
        ]
        seen: list[str] = []
        for idx in range(4):
            selected, _, _ = partition_classes(classes, idx, 4, isolated_classes=(outlier,), mode="normal")
            self.assertNotIn(outlier, selected)
            seen.extend(selected)
        iso, _, _ = partition_classes(classes, 0, 1, isolated_classes=(outlier,), mode="isolated")
        self.assertEqual(iso, [outlier])
        seen.extend(iso)
        self.assertEqual(len(seen), len(classes))
        self.assertEqual(sorted(seen), sorted(classes))

    def test_discover_ignores_inner_classes_and_non_tests(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            pkg = root / "com/ukkera/pos/app/gateway"
            pkg.mkdir(parents=True)
            (pkg / "AlphaTest.class").write_bytes(b"")
            (pkg / "AlphaTest$Companion.class").write_bytes(b"")
            (pkg / "HelperFixture.class").write_bytes(b"")
            (pkg / "BetaTest.class").write_bytes(b"")

            found = discover_test_classes(root)
            self.assertEqual(
                found,
                [
                    "com/ukkera/pos/app/gateway/AlphaTest.class",
                    "com/ukkera/pos/app/gateway/BetaTest.class",
                ],
            )

    def test_partition_balances_three_process_database_suites(self) -> None:
        isolated = (
            "com/ukkera/pos/database/FrozenLanL02ThreeProcessNativeSupportingTest.class",
            "com/ukkera/pos/database/FrozenLanC11Lag4097ThreeProcessNativeSupportingTest.class",
        )
        classes = [
            *isolated,
            *(f"com/ukkera/pos/database/FrozenLanX{i:02d}ThreeProcessNativeSupportingTest.class" for i in range(18)),
            *(f"com/ukkera/pos/database/Unit{i:02d}Test.class" for i in range(40)),
        ]
        seen: list[str] = []
        heavy_counts: list[int] = []
        for idx in range(8):
            selected, h_count, _ = partition_classes(classes, idx, 8, isolated_classes=isolated, mode="normal")
            for iso_cls in isolated:
                self.assertNotIn(iso_cls, selected)
            seen.extend(selected)
            heavy_counts.append(h_count)
        for iso_cls in isolated:
            iso, _, _ = partition_classes(classes, 0, 1, isolated_classes=(iso_cls,), mode="isolated")
            self.assertEqual(iso, [iso_cls])
            seen.extend(iso)
        self.assertEqual(sorted(seen), sorted(classes))
        self.assertLessEqual(max(heavy_counts) - min(heavy_counts), 1)

    def test_render_gradle_init_sets_includes(self) -> None:
        script = render_gradle_init(["com/ukkera/pos/FooTest.class"])
        self.assertIn("gradle.projectsEvaluated {", script)
        self.assertIn("setIncludes([", script)
        self.assertIn("'com/ukkera/pos/FooTest.class',", script)


if __name__ == "__main__":
    unittest.main()
