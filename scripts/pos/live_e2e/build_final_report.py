#!/usr/bin/env python3
"""Organize Ukkera POS Live Cross-Platform E2E screenshots and generate HTML + Markdown + ZIP report.

Organizes screenshots into:
  <out_dir>/screenshots/{windows,macos,linux,android,ios,cross-os}/<feature>/

Generates:
  <out_dir>/index.html          - Self-contained interactive gallery + matrix + TCP-9100 + PR ledger
  <out_dir>/LIVE-E2E-REPORT.md  - Full Markdown campaign report
  <zip_path>                    - Complete zip archive
"""

from __future__ import annotations

import argparse
import html
import json
from pathlib import Path
import shutil
import time
import zipfile


PLATFORMS = ("windows", "macos", "linux", "android", "ios", "cross-os")


def _safe_read_json(path: Path) -> dict | list | None:
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except Exception:
        return None


def collect_screenshots(raw_dir: Path, out_dir: Path) -> tuple[list[dict], dict[str, dict]]:
    """Copy screenshots from downloaded run artifacts into organized platform/feature folders."""
    screenshots_root = out_dir / "screenshots"
    for plat in PLATFORMS:
        (screenshots_root / plat).mkdir(parents=True, exist_ok=True)

    gallery: list[dict] = []
    run_summaries: dict[str, dict] = {}

    if not raw_dir.exists():
        return gallery, run_summaries

    for run_folder in sorted(p for p in raw_dir.iterdir() if p.is_dir()):
        run_key = run_folder.name
        summary: dict = {
            "key": run_key,
            "steps": [],
            "tcp9100": [],
            "relay_stats": [],
            "screenshot_count": 0,
        }

        for step_file in sorted(run_folder.rglob("steps-*.json")):
            data = _safe_read_json(step_file)
            if isinstance(data, list):
                summary["steps"].extend(data)

        for tcp_file in sorted(run_folder.rglob("tcp9100*.json")):
            data = _safe_read_json(tcp_file)
            if isinstance(data, dict):
                summary["tcp9100"].append({"file": tcp_file.name, **data})

        for relay_file in sorted(run_folder.rglob("relay-stats*.json")):
            data = _safe_read_json(relay_file)
            if isinstance(data, dict):
                summary["relay_stats"].append({"file": relay_file.name, **data})

        is_cross = any(tok in run_key.lower() for tok in ("cross", "3way", "3-way"))
        captions: dict[str, str] = {}
        for meta_file in sorted(run_folder.rglob("screenshots-*.json")):
            meta = _safe_read_json(meta_file)
            if isinstance(meta, list):
                for item in meta:
                    if isinstance(item, dict) and item.get("file"):
                        captions[Path(item["file"]).name] = str(item.get("caption") or "")

        for png in sorted(run_folder.rglob("*.png")):
            parts = png.parts
            path_lower = "/".join(parts).lower()
            is_cross_png = is_cross or any(tok in path_lower for tok in ("cross-os", "cross_os", "3way", "3-way"))
            plat_bucket = "cross-os" if is_cross_png else "linux"
            feature_bucket = png.parent.name
            if not is_cross_png:
                for cand in ("windows", "macos", "linux", "android", "ios"):
                    if cand in parts or cand in path_lower:
                        plat_bucket = cand
                        break
            else:
                artifact_hint = next(
                    (p for p in parts if any(t in p.lower() for t in ("cross-os", "3way", "master", "client"))),
                    run_key,
                )
                feature_bucket = f"{artifact_hint}_{png.parent.name}" if png.parent.name != artifact_hint else artifact_hint

            dest_dir = screenshots_root / plat_bucket / feature_bucket
            dest_dir.mkdir(parents=True, exist_ok=True)
            dest_name = png.name
            dest_file = dest_dir / dest_name
            if dest_file.exists():
                dest_file = dest_dir / f"{run_key}_{dest_name}"
            shutil.copy2(png, dest_file)
            rel = dest_file.relative_to(out_dir).as_posix()
            summary["screenshot_count"] += 1
            gallery.append({
                "platform": plat_bucket,
                "feature": feature_bucket,
                "run_key": run_key,
                "filename": dest_file.name,
                "rel_path": rel,
                "size_bytes": dest_file.stat().st_size,
                "caption": captions.get(png.name, f"{plat_bucket} / {feature_bucket} / {png.stem}"),
            })

        run_summaries[run_key] = summary

    return gallery, run_summaries


def render_markdown(manifest: dict, gallery: list[dict], run_summaries: dict[str, dict]) -> str:
    lines: list[str] = []
    lines.append("# Ukkera POS — Live Interactive Cross-Platform E2E Report")
    lines.append("")
    lines.append(f"- **Generated (UTC):** {time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())}")
    lines.append(f"- **Production HEAD (`ukkera/kmp-apps`):** `{manifest.get('prod_head', 'N/A')}`")
    lines.append(f"- **Harness HEAD (`kira-manga/test`):** `{manifest.get('harness_head', 'N/A')}`")
    lines.append(f"- **Verified 5-Way `apps/pos` Tree Parity SHA:** `{manifest.get('apps_pos_tree', 'N/A')}`")
    lines.append(f"- **Total Organized Screenshots:** {len(gallery)}")
    lines.append("")

    lines.append("## 1. 5-OS Live 13-Feature E2E Matrix (PART 2)")
    lines.append("")
    lines.append("| OS | Run | Conclusion | Steps Passed | TCP-9100 Bytes | ESC p Kicks | Training Bytes | Screenshots |")
    lines.append("|---|---|---|---|---:|---:|---:|---:|")
    for row in manifest.get("feature_runs", []):
        lines.append(
            f"| {row['platform']} | [{row['run_id']}]({row['url']}) | **{row['conclusion']}** | "
            f"{row.get('steps_summary', '')} | {row.get('tcp9100_bytes', 0)} | "
            f"{row.get('drawer_kicks', 0)} | {row.get('training_bytes', 0)} | {row.get('screenshots', 0)} |"
        )
    lines.append("")

    lines.append("## 2. Live Cross-OS & 3-Way Multi-Device Matrix (PART 1)")
    lines.append("")
    lines.append("| Pair / Topology | Run | Conclusion | Highlights |")
    lines.append("|---|---|---|---|")
    for row in manifest.get("cross_os_runs", []):
        lines.append(
            f"| {row['pair']} | [{row['run_id']}]({row['url']}) | **{row['conclusion']}** | {row.get('notes', '')} |"
        )
    lines.append("")

    lines.append("## 3. Production Bugs Found Live, Fixed & Neon-Audited (PART 3)")
    lines.append("")
    lines.append("| PR | Summary | Neon Audit Verdict | Merged Commit |")
    lines.append("|---|---|---|---|")
    for pr in manifest.get("prs", []):
        lines.append(f"| #{pr['number']} | {pr['summary']} | **{pr['neon_verdict']}** | `{pr['commit']}` |")
    lines.append("")

    lines.append("## 4. Organized Screenshot Inventory")
    lines.append("")
    by_plat: dict[str, int] = {}
    for item in gallery:
        by_plat[item["platform"]] = by_plat.get(item["platform"], 0) + 1
    for plat in PLATFORMS:
        lines.append(f"- `screenshots/{plat}/`: **{by_plat.get(plat, 0)}** screenshots")
    lines.append("")

    lines.append("## 5. Hardware-Only Limits (Honest Boundary)")
    lines.append("")
    lines.append("- Physical camera QR optical lens capture (exercised via live `UKK1-...` pairing code payload & UI paste/apply path)")
    lines.append("- Physical USB/Bluetooth thermal printer paper feed & physical RS-232 CAS / Mettler-Toledo weighing scale serial bus (exercised via real TCP-9100 ESC/POS loopback capture + `\x1b\x70` RJ-11 drawer kick + live EAN-13 `20–29` scale label decoding)")
    lines.append("- Physical NFC / Secure Enclave biometrics on physical iPhone/iPad & physical Android hardware (exercised on hosted KVM Android emulator API 35 + hosted `macos-15` iOS Simulator + genuine macOS 26 Tahoe / Windows 2025 / Linux Desktop native custody)")
    lines.append("")
    return "\n".join(lines)


def render_html(manifest: dict, gallery: list[dict]) -> str:
    cards_html: list[str] = []
    for idx, item in enumerate(gallery):
        plat = html.escape(item["platform"])
        feat = html.escape(item["feature"])
        rel = html.escape(item["rel_path"])
        cap = html.escape(item["caption"])
        fname = html.escape(item["filename"])
        cards_html.append(
            f'<div class="card" data-platform="{plat}" data-feature="{feat}">'
            f'<a href="{rel}" target="_blank"><img loading="lazy" src="{rel}" alt="{cap}"></a>'
            f'<div class="meta"><span class="badge">{plat}</span> <span class="feat">{feat}</span>'
            f'<div class="cap">{cap}</div><div class="fname">{fname}</div></div></div>'
        )

    feat_rows = "".join(
        f"<tr><td>{html.escape(r['platform'])}</td>"
        f"<td><a href=\"{html.escape(r['url'])}\">{html.escape(str(r['run_id']))}</a></td>"
        f"<td class=\"ok\">{html.escape(r['conclusion'])}</td>"
        f"<td>{html.escape(str(r.get('steps_summary', '')))}</td>"
        f"<td>{r.get('tcp9100_bytes', 0)}</td>"
        f"<td>{r.get('drawer_kicks', 0)}</td>"
        f"<td>{r.get('training_bytes', 0)}</td>"
        f"<td>{r.get('screenshots', 0)}</td></tr>"
        for r in manifest.get("feature_runs", [])
    )
    cross_rows = "".join(
        f"<tr><td>{html.escape(r['pair'])}</td>"
        f"<td><a href=\"{html.escape(r['url'])}\">{html.escape(str(r['run_id']))}</a></td>"
        f"<td class=\"ok\">{html.escape(r['conclusion'])}</td>"
        f"<td>{html.escape(str(r.get('notes', '')))}</td></tr>"
        for r in manifest.get("cross_os_runs", [])
    )
    pr_rows = "".join(
        f"<tr><td>#{p['number']}</td><td>{html.escape(p['summary'])}</td>"
        f"<td class=\"ok\">{html.escape(p['neon_verdict'])}</td>"
        f"<td><code>{html.escape(p['commit'])}</code></td></tr>"
        for p in manifest.get("prs", [])
    )

    return f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Ukkera POS — Live Cross-Platform E2E Report</title>
<style>
  body {{ font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 0; background: #0f1419; color: #e6edf3; }}
  header {{ background: #161b22; padding: 20px 28px; border-bottom: 1px solid #30363d; }}
  h1 {{ margin: 0 0 8px 0; font-size: 22px; }}
  .sub {{ color: #8b949e; font-size: 13px; }}
  main {{ padding: 24px 28px; max-width: 1500px; margin: 0 auto; }}
  h2 {{ margin-top: 28px; border-bottom: 1px solid #30363d; padding-bottom: 6px; font-size: 17px; }}
  table {{ width: 100%; border-collapse: collapse; margin: 12px 0 20px 0; font-size: 13px; }}
  th, td {{ border: 1px solid #30363d; padding: 8px 10px; text-align: left; }}
  th {{ background: #161b22; }}
  .ok {{ color: #3fb950; font-weight: 600; }}
  a {{ color: #58a6ff; text-decoration: none; }}
  .filters {{ display: flex; gap: 8px; flex-wrap: wrap; margin: 14px 0; }}
  .filters button {{ background: #21262d; color: #e6edf3; border: 1px solid #30363d; border-radius: 6px; padding: 6px 12px; cursor: pointer; }}
  .filters button.active {{ background: #238636; border-color: #2ea043; }}
  .grid {{ display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 14px; }}
  .card {{ background: #161b22; border: 1px solid #30363d; border-radius: 10px; overflow: hidden; }}
  .card img {{ width: 100%; height: 210px; object-fit: contain; background: #0d1117; display: block; }}
  .meta {{ padding: 10px 12px; font-size: 12px; }}
  .badge {{ background: #1f6feb; color: #fff; padding: 2px 6px; border-radius: 4px; font-weight: 600; text-transform: uppercase; font-size: 10px; }}
  .feat {{ color: #8b949e; margin-left: 4px; }}
  .cap {{ margin-top: 6px; color: #e6edf3; }}
  .fname {{ margin-top: 4px; color: #6e7681; font-family: monospace; font-size: 11px; }}
</style>
</head>
<body>
<header>
  <h1>Ukkera POS — Live Interactive Cross-Platform E2E Report</h1>
  <div class="sub">Production HEAD: <code>{html.escape(str(manifest.get('prod_head', 'N/A')))}</code> · 5-Way <code>apps/pos</code> Tree: <code>{html.escape(str(manifest.get('apps_pos_tree', 'N/A')))}</code> · Screenshots: {len(gallery)}</div>
</header>
<main>
  <h2>1. 5-OS Live 13-Feature E2E Matrix</h2>
  <table><thead><tr><th>OS</th><th>Run</th><th>Status</th><th>Steps</th><th>TCP-9100 Bytes</th><th>ESC p Kicks</th><th>Training Bytes</th><th>Screenshots</th></tr></thead><tbody>{feat_rows}</tbody></table>

  <h2>2. Live Cross-OS &amp; 3-Way Multi-Device Matrix</h2>
  <table><thead><tr><th>Pair / Topology</th><th>Run</th><th>Status</th><th>Highlights</th></tr></thead><tbody>{cross_rows}</tbody></table>

  <h2>3. Production Bugs Found Live, Fixed &amp; Neon-Audited</h2>
  <table><thead><tr><th>PR</th><th>Summary</th><th>Neon Audit</th><th>Commit</th></tr></thead><tbody>{pr_rows}</tbody></table>

  <h2>4. Visual Screenshot Gallery ({len(gallery)} images)</h2>
  <div class="filters">
    <button class="active" onclick="filterPlat('all', this)">All ({len(gallery)})</button>
    <button onclick="filterPlat('windows', this)">Windows</button>
    <button onclick="filterPlat('macos', this)">macOS</button>
    <button onclick="filterPlat('linux', this)">Linux</button>
    <button onclick="filterPlat('android', this)">Android</button>
    <button onclick="filterPlat('ios', this)">iOS</button>
    <button onclick="filterPlat('cross-os', this)">Cross-OS &amp; 3-Way</button>
  </div>
  <div class="grid" id="gallery">{"".join(cards_html)}</div>
</main>
<script>
function filterPlat(plat, btn) {{
  document.querySelectorAll('.filters button').forEach(b => b.classList.remove('active'));
  btn.classList.add('active');
  document.querySelectorAll('.card').forEach(c => {{
    c.style.display = (plat === 'all' || c.dataset.platform === plat) ? '' : 'none';
  }});
}}
</script>
</body>
</html>
"""


def main() -> int:
    parser = argparse.ArgumentParser(description="Build Ukkera POS Live E2E visual report & zip")
    parser.add_argument("--manifest", required=True)
    parser.add_argument("--raw-dir", required=True)
    parser.add_argument("--out-dir", required=True)
    parser.add_argument("--zip-path", required=True)
    args = parser.parse_args()

    manifest = json.loads(Path(args.manifest).read_text(encoding="utf-8"))
    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    gallery, run_summaries = collect_screenshots(Path(args.raw_dir), out_dir)
    md = render_markdown(manifest, gallery, run_summaries)
    (out_dir / "LIVE-E2E-REPORT.md").write_text(md, encoding="utf-8")
    (out_dir / "index.html").write_text(render_html(manifest, gallery), encoding="utf-8")
    (out_dir / "gallery-index.json").write_text(json.dumps(gallery, indent=2), encoding="utf-8")

    zip_path = Path(args.zip_path)
    zip_path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for file_path in sorted(out_dir.rglob("*")):
            if file_path.is_file():
                zf.write(file_path, file_path.relative_to(out_dir))

    print(f"Built report in {out_dir} ({len(gallery)} screenshots) -> {zip_path} ({zip_path.stat().st_size} bytes)", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
