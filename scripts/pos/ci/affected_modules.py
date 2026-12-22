#!/usr/bin/env python3
"""Deterministic module dependency & CI impact resolver for apps/pos.

Parses apps/pos/settings.gradle.kts and each subproject's build.gradle.kts to
compute the minimal exact set of compile and test tasks impacted by a list of
changed repository paths.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
from collections import deque
from dataclasses import dataclass, field
from pathlib import Path
from typing import Iterable


POS_ROOT_REL = "apps/pos"
CI_CONTROL_PREFIXES = (
    "scripts/pos/ci/",
    ".github/workflows/pos-ci.yml",
)
ROOT_BUILD_FILES = {
    "apps/pos/build.gradle.kts",
    "apps/pos/settings.gradle.kts",
    "apps/pos/gradle.properties",
    "apps/pos/gradle/libs.versions.toml",
    "apps/pos/gradle/wrapper/gradle-wrapper.properties",
    "apps/pos/gradle/wrapper/gradle-wrapper.jar",
    "apps/pos/gradlew",
    "apps/pos/gradlew.bat",
}

# Heavy SQLite / end-to-end JVM native test modules run in parallel in the
# component lane rather than blocking the fast unit-test lane.
COMPONENT_TEST_MODULES = {
    ":core:database",
    ":adapters:app-gateway",
}

INCLUDE_RE = re.compile(r'include\(([^)]+)\)')
QUOTED_STR_RE = re.compile(r'"([^"]+)"')
PROJECT_DEP_RE = re.compile(
    r'\b(?:api|implementation|compileOnly|runtimeOnly|testImplementation|androidTestImplementation)\s*\(\s*project\(\s*"([^"]+)"\s*\)\s*\)'
)


@dataclass
class ModuleInfo:
    name: str
    rel_dir: str  # relative to repo root, e.g. apps/pos/core/types
    main_deps: set[str] = field(default_factory=set)
    test_deps: set[str] = field(default_factory=set)
    has_jvm_test: bool = False
    has_android: bool = False
    has_ios: bool = False
    is_desktop_app: bool = False
    is_android_app: bool = False


def parse_settings_modules(pos_root: Path) -> list[str]:
    settings_path = pos_root / "settings.gradle.kts"
    text = settings_path.read_text(encoding="utf-8")
    modules: list[str] = []
    for match in INCLUDE_RE.finditer(text):
        for proj in QUOTED_STR_RE.findall(match.group(1)):
            if proj.startswith(":"):
                modules.append(proj)
    return sorted(set(modules))


def _split_main_vs_test_deps(build_text: str) -> tuple[set[str], set[str]]:
    """Extract project(":...") dependencies split into main vs test blocks."""
    main_deps: set[str] = set()
    test_deps: set[str] = set()

    # Track brace nesting of *Test*.dependencies / testImplementation blocks.
    lines = build_text.splitlines()
    block_stack: list[bool] = []  # True if current brace block is test-only
    pending_test_block = False
    brace_depth = 0
    test_depths: set[int] = set()

    for raw_line in lines:
        line = raw_line.split("//", 1)[0]
        if not line.strip():
            continue

        is_test_header = bool(
            re.search(
                r"\b(commonTest|jvmTest|androidHostTest|androidInstrumentedTest|iosTest|test)\b.*\.dependencies\b",
                line,
            )
            or re.search(r"\b(testImplementation|androidTestImplementation)\b", line)
        )
        if is_test_header and "{" in line:
            pending_test_block = True

        # Check project() references on this line before updating depth if inline
        in_test = bool(test_depths) or is_test_header
        for dep in PROJECT_DEP_RE.findall(line):
            if in_test:
                test_deps.add(dep)
            else:
                main_deps.add(dep)

        for ch in line:
            if ch == "{":
                brace_depth += 1
                if pending_test_block:
                    test_depths.add(brace_depth)
                    pending_test_block = False
                block_stack.append(brace_depth in test_depths)
            elif ch == "}":
                test_depths.discard(brace_depth)
                if block_stack:
                    block_stack.pop()
                brace_depth = max(0, brace_depth - 1)

    return main_deps, test_deps


def load_module_graph(repo_root: Path) -> dict[str, ModuleInfo]:
    pos_root = repo_root / POS_ROOT_REL
    modules: dict[str, ModuleInfo] = {}
    for mod in parse_settings_modules(pos_root):
        rel_sub = mod.lstrip(":").replace(":", "/")
        mod_dir = pos_root / rel_sub
        build_file = mod_dir / "build.gradle.kts"
        build_text = build_file.read_text(encoding="utf-8") if build_file.exists() else ""
        main_deps, test_deps = _split_main_vs_test_deps(build_text)

        has_jvm_test = (
            (mod_dir / "src" / "jvmTest").is_dir()
            or (mod_dir / "src" / "commonTest").is_dir()
            or "jvmTest" in build_text
            or "commonTest" in build_text
        ) and mod not in (":apps:android", ":apps:android-runtime-tests", ":adapters:android-native-files")
        has_android = (
            "android.application" in build_text
            or "android.library" in build_text
            or "android.kmp.library" in build_text
            or "android {" in build_text
        )
        has_ios = "iosArm64" in build_text or "iosSimulatorArm64" in build_text
        modules[mod] = ModuleInfo(
            name=mod,
            rel_dir=f"{POS_ROOT_REL}/{rel_sub}",
            main_deps=main_deps,
            test_deps=test_deps,
            has_jvm_test=has_jvm_test,
            has_android=has_android,
            has_ios=has_ios,
            is_desktop_app=(mod == ":apps:desktop"),
            is_android_app=(mod == ":apps:android"),
        )
    return modules


def _is_test_only_path(rel_path: str, mod_rel_dir: str) -> bool:
    suffix = rel_path[len(mod_rel_dir) :].lstrip("/")
    return (
        suffix.startswith("src/jvmTest/")
        or suffix.startswith("src/commonTest/")
        or suffix.startswith("src/androidTest/")
        or suffix.startswith("src/androidHostTest/")
        or suffix.startswith("src/iosTest/")
    )


def _is_platform_specific_path(rel_path: str, mod_rel_dir: str) -> str | None:
    suffix = rel_path[len(mod_rel_dir) :].lstrip("/")
    if suffix.startswith("src/androidMain/") or suffix.startswith("src/androidTest/"):
        return "android"
    if suffix.startswith("src/iosMain/") or suffix.startswith("src/iosTest/"):
        return "ios"
    if suffix.startswith("src/jvmMain/"):
        return "jvm"
    return None


def compute_impact(
    repo_root: Path,
    changed_files: Iterable[str],
    force_lane: str = "auto",
) -> dict[str, object]:
    modules = load_module_graph(repo_root)
    normalized = sorted({f.strip().lstrip("./") for f in changed_files if f.strip()})

    # Build reverse dependency maps
    rev_main: dict[str, set[str]] = {m: set() for m in modules}
    rev_test: dict[str, set[str]] = {m: set() for m in modules}
    for name, info in modules.items():
        for dep in info.main_deps:
            if dep in rev_main:
                rev_main[dep].add(name)
        for dep in info.test_deps:
            if dep in rev_test:
                rev_test[dep].add(name)

    if force_lane == "full":
        all_fast = sorted(
            f"{m}:jvmTest"
            for m, info in modules.items()
            if info.has_jvm_test and m not in COMPONENT_TEST_MODULES
        )
        all_comp = sorted(m for m in COMPONENT_TEST_MODULES if m in modules)
        return {
            "run_ci": True,
            "reason": "Forced full lane",
            "full_rebuild": True,
            "changed_modules": sorted(modules.keys()),
            "affected_compile_modules": sorted(modules.keys()),
            "fast_tasks": all_fast,
            "component_modules": all_comp,
            "run_desktop_compile": True,
            "run_android_compile": True,
            "run_ios_compile": True,
        }

    # Filter to POS-relevant changes
    pos_files = [
        f
        for f in normalized
        if f.startswith(f"{POS_ROOT_REL}/")
        or any(f == p or f.startswith(p) for p in CI_CONTROL_PREFIXES)
    ]

    if not pos_files:
        return {
            "run_ci": False,
            "reason": "No apps/pos or POS CI files changed (docs-only or non-POS change)",
            "full_rebuild": False,
            "changed_modules": [],
            "affected_compile_modules": [],
            "fast_tasks": [],
            "component_modules": [],
            "run_desktop_compile": False,
            "run_android_compile": False,
            "run_ios_compile": False,
        }

    # Check if root build / CI workflow / version catalog changed
    full_rebuild = any(
        f in ROOT_BUILD_FILES or any(f == p or f.startswith(p) for p in CI_CONTROL_PREFIXES)
        for f in pos_files
    )

    # Map each file to longest matching module directory
    sorted_mods = sorted(modules.values(), key=lambda m: len(m.rel_dir), reverse=True)
    main_changed: set[str] = set()
    test_only_changed: set[str] = set()
    android_specific_touch = False
    ios_specific_touch = False
    non_android_touch = False
    non_ios_touch = False

    for path in pos_files:
        if path in ROOT_BUILD_FILES or any(path == p or path.startswith(p) for p in CI_CONTROL_PREFIXES):
            android_specific_touch = True
            ios_specific_touch = True
            non_android_touch = True
            non_ios_touch = True
            continue
        matched = next((m for m in sorted_mods if path.startswith(m.rel_dir + "/")), None)
        if matched is None:
            # Unknown root file directly inside apps/pos/
            full_rebuild = True
            android_specific_touch = True
            ios_specific_touch = True
            non_android_touch = True
            non_ios_touch = True
            continue

        if _is_test_only_path(path, matched.rel_dir):
            test_only_changed.add(matched.name)
            plat = _is_platform_specific_path(path, matched.rel_dir)
            if plat == "android":
                android_specific_touch = True
            elif plat == "ios":
                ios_specific_touch = True
            else:
                non_android_touch = True
                non_ios_touch = True
        else:
            main_changed.add(matched.name)
            plat = _is_platform_specific_path(path, matched.rel_dir)
            if plat == "android":
                android_specific_touch = True
            elif plat == "ios":
                ios_specific_touch = True
            elif matched.name in (":apps:android", ":apps:android-runtime-tests", ":adapters:android-native-files"):
                android_specific_touch = True
            else:
                non_android_touch = True
                non_ios_touch = True

    if full_rebuild:
        affected_compile = set(modules.keys())
        affected_tests = {m for m, info in modules.items() if info.has_jvm_test}
    else:
        # Transitive closure over main_deps for compile & main-dependent tests
        affected_compile: set[str] = set(main_changed)
        queue = deque(main_changed)
        while queue:
            cur = queue.popleft()
            for parent in rev_main.get(cur, ()):
                if parent not in affected_compile:
                    affected_compile.add(parent)
                    queue.append(parent)

        # Affected tests: modules whose main code changed/depends on changed main,
        # modules whose test_deps include any affected_compile module, and test_only_changed.
        affected_tests = {m for m in affected_compile if modules[m].has_jvm_test}
        for mod in list(affected_compile):
            for test_parent in rev_test.get(mod, ()):
                if modules[test_parent].has_jvm_test:
                    affected_tests.add(test_parent)
        for mod in test_only_changed:
            if modules[mod].has_jvm_test:
                affected_tests.add(mod)

        # If ONLY Android-specific sources changed (e.g. apps/android or src/androidMain),
        # don't run JVM tests for untouched JVM targets unless jvm/common files also changed.
        if android_specific_touch and not non_android_touch:
            affected_tests.clear()
        if ios_specific_touch and not non_ios_touch and not android_specific_touch:
            affected_tests.clear()

    fast_tasks = sorted(
        f"{m}:jvmTest"
        for m in affected_tests
        if m not in COMPONENT_TEST_MODULES
    )
    component_modules = sorted(m for m in affected_tests if m in COMPONENT_TEST_MODULES)

    run_desktop_compile = (
        full_rebuild
        or (":apps:desktop" in affected_compile and non_android_touch)
    )
    run_android_compile = (
        full_rebuild
        or (":apps:android" in affected_compile)
        or (":apps:android-runtime-tests" in main_changed)
        or (":adapters:android-native-files" in affected_compile)
        or android_specific_touch
    )
    # Trigger iOS compile when iosMain/shared KMP iOS-enabled code or root build files change
    run_ios_compile = (
        full_rebuild
        or ios_specific_touch
        or any(modules[m].has_ios for m in affected_compile if m in modules)
    )

    if force_lane == "smoke":
        # Fastest-Platform-First single-runner JVM unit smoke: keep only fast JVM unit tasks
        # (or default lightweight smoke tasks when no specific fast module was impacted).
        component_modules = []
        run_desktop_compile = False
        run_android_compile = False
        run_ios_compile = False
        if not fast_tasks:
            fast_tasks = [":core:types:jvmTest", ":domain:pricing:jvmTest"]
    elif force_lane == "fast":
        component_modules = []
        run_desktop_compile = False
        run_android_compile = False
        run_ios_compile = False
    elif force_lane == "component":
        fast_tasks = []
        run_desktop_compile = False
        run_android_compile = False
        run_ios_compile = False
    elif force_lane == "platform":
        fast_tasks = []
        component_modules = []

    changed_modules = sorted(main_changed | test_only_changed)
    any_work = bool(
        fast_tasks
        or component_modules
        or run_desktop_compile
        or run_android_compile
        or run_ios_compile
    )
    return {
        "run_ci": any_work,
        "reason": (
            "Root POS build/CI files changed — full POS verification"
            if full_rebuild
            else f"Targeted POS impact for modules: {', '.join(changed_modules) or 'none'}"
        ),
        "full_rebuild": full_rebuild,
        "changed_modules": changed_modules,
        "affected_compile_modules": sorted(affected_compile),
        "fast_tasks": fast_tasks,
        "component_modules": component_modules,
        "run_desktop_compile": run_desktop_compile,
        "run_android_compile": run_android_compile,
        "run_ios_compile": run_ios_compile,
    }


def git_changed_files(repo_root: Path, base_ref: str, head_ref: str) -> list[str]:
    proc = subprocess.run(
        ["git", "-C", str(repo_root), "diff", "--name-only", f"{base_ref}...{head_ref}"],
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        # Fallback to two-dot diff (e.g. shallow clone or first commit)
        proc = subprocess.run(
            ["git", "-C", str(repo_root), "diff", "--name-only", base_ref, head_ref],
            capture_output=True,
            text=True,
            check=True,
        )
    return [line.strip() for line in proc.stdout.splitlines() if line.strip()]


def write_github_outputs(impact: dict[str, object], output_path: Path) -> None:
    lines = [
        f"run_ci={'true' if impact['run_ci'] else 'false'}",
        f"reason={impact['reason']}",
        f"full_rebuild={'true' if impact['full_rebuild'] else 'false'}",
        f"fast_tasks={' '.join(impact['fast_tasks'])}",  # type: ignore[arg-type]
        f"component_modules_json={json.dumps(impact['component_modules'])}",
        f"has_component_modules={'true' if impact['component_modules'] else 'false'}",
        f"run_desktop_compile={'true' if impact['run_desktop_compile'] else 'false'}",
        f"run_android_compile={'true' if impact['run_android_compile'] else 'false'}",
        f"run_ios_compile={'true' if impact['run_ios_compile'] else 'false'}",
        f"changed_modules={' '.join(impact['changed_modules'])}",  # type: ignore[arg-type]
    ]
    with output_path.open("a", encoding="utf-8") as fh:
        for line in lines:
            fh.write(line + "\n")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Compute affected POS CI tasks")
    parser.add_argument("--repo-root", default=".", help="Repository root directory")
    parser.add_argument("--base", help="Base Git ref for diff")
    parser.add_argument("--head", default="HEAD", help="Head Git ref for diff")
    parser.add_argument("--files", nargs="*", help="Explicit list of changed files")
    parser.add_argument(
        "--lane",
        choices=["auto", "smoke", "fast", "component", "platform", "full"],
        default="auto",
    )
    parser.add_argument("--github-output", help="Path to $GITHUB_OUTPUT file")
    args = parser.parse_args(argv)

    repo_root = Path(args.repo_root).resolve()
    if args.files is not None:
        files = args.files
    elif args.base:
        files = git_changed_files(repo_root, args.base, args.head)
    else:
        parser.error("Provide either --files or --base")
        return 2

    impact = compute_impact(repo_root, files, force_lane=args.lane)
    print(json.dumps(impact, indent=2))
    if args.github_output:
        write_github_outputs(impact, Path(args.github_output))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
