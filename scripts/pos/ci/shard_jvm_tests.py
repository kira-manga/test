#!/usr/bin/env python3
"""Deterministic, balanced JVM test-class sharding for Gradle Test tasks.

Scans compiled Kotlin/JVM test `.class` files so every test class (including
multiple test classes per `.kt` file and both `commonTest` + `jvmTest` outputs)
is assigned to exactly one shard with zero overlap and zero omissions.

Heavy native SQLite/Room resolver integration tests (`supporting/resolver/`)
and lighter unit/supporting tests are round-robin distributed independently so
every shard receives an even mix of heavy and light suites.
"""

from __future__ import annotations

import argparse
from pathlib import Path


def discover_test_classes(classes_dir: Path) -> list[str]:
    """Return sorted relative POSIX paths for top-level `*Test.class` files."""
    if not classes_dir.is_dir():
        raise FileNotFoundError(f"Compiled test classes directory not found: {classes_dir}")
    discovered: list[str] = []
    for path in classes_dir.rglob("*Test.class"):
        if not path.is_file():
            continue
        if "$" in path.name:
            continue
        discovered.append(path.relative_to(classes_dir).as_posix())
    return sorted(discovered)


def partition_classes(
    classes: list[str],
    shard_index: int,
    shard_total: int,
    heavy_marker: str = "/supporting/resolver/",
) -> tuple[list[str], int, int]:
    """Select one deterministic, heavy/standard balanced shard."""
    if shard_total < 1:
        raise ValueError(f"shard_total must be >= 1, got {shard_total}")
    if not (0 <= shard_index < shard_total):
        raise ValueError(f"shard_index {shard_index} out of range [0, {shard_total})")

    heavy = sorted(c for c in classes if heavy_marker in f"/{c}")
    standard = sorted(c for c in classes if heavy_marker not in f"/{c}")

    selected_heavy = [c for idx, c in enumerate(heavy) if idx % shard_total == shard_index]
    selected_standard = [c for idx, c in enumerate(standard) if idx % shard_total == shard_index]
    selected = sorted(selected_heavy + selected_standard)
    return selected, len(selected_heavy), len(selected_standard)


def render_gradle_init(selected_classes: list[str]) -> str:
    """Render a configuration-time Gradle init script setting `Test.includes`."""
    lines = [
        "gradle.projectsEvaluated {",
        "    allprojects {",
        "        tasks.withType(org.gradle.api.tasks.testing.Test).configureEach {",
        "            setIncludes([",
    ]
    for rel in selected_classes:
        escaped = rel.replace("\\", "\\\\").replace("'", "\\'")
        lines.append(f"                '{escaped}',")
    lines.extend([
        "            ])",
        "        }",
        "    }",
        "}",
        "",
    ])
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate a balanced Gradle Test shard init script.")
    parser.add_argument("--classes-dir", required=True, type=Path)
    parser.add_argument("--shard-index", required=True, type=int)
    parser.add_argument("--shard-total", required=True, type=int)
    parser.add_argument("--output-init", required=True, type=Path)
    args = parser.parse_args()

    all_classes = discover_test_classes(args.classes_dir)
    if not all_classes:
        raise SystemExit(f"No compiled *Test.class files found under {args.classes_dir}")

    selected, heavy_count, standard_count = partition_classes(
        all_classes,
        shard_index=args.shard_index,
        shard_total=args.shard_total,
    )
    args.output_init.parent.mkdir(parents=True, exist_ok=True)
    args.output_init.write_text(render_gradle_init(selected), encoding="utf-8")
    print(
        f"POS_CI_TEST_SHARD index={args.shard_index}/{args.shard_total} "
        f"selected={len(selected)} heavy={heavy_count} standard={standard_count} "
        f"total_classes={len(all_classes)}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
