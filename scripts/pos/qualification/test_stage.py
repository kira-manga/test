"""Unit tests for stage_required_gateway_designs in stage.py (#453)."""

from __future__ import annotations

import hashlib
from pathlib import Path
import tempfile
import unittest

import stage as stage_mod


class StageRequiredGatewayDesignsTest(unittest.TestCase):
    def _seed_all(self, inputs: Path) -> dict[str, str]:
        digests: dict[str, str] = {}
        manifest_lines: list[str] = []
        for idx, rel in enumerate(stage_mod.REQUIRED_GATEWAY_DESIGNS):
            f = inputs / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            payload = f'{{"fixture":{idx}}}\n'.encode("utf-8")
            f.write_bytes(payload)
            sha = hashlib.sha256(payload).hexdigest()
            digests[rel] = sha
            manifest_lines.append(f"{sha}  {rel}")
        (inputs / "GATEWAY-DESIGNS-SHA256").write_text("\n".join(manifest_lines) + "\n", encoding="utf-8")
        return digests

    def test_stages_all_four_required_gateway_designs_with_exact_digests(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            inputs = root / "inputs"
            source = root / "source"
            inputs.mkdir()
            source.mkdir()
            expected = self._seed_all(inputs)
            added: list[str] = []
            verified = stage_mod.stage_required_gateway_designs(inputs, source, git_add_fn=added.append)
            self.assertEqual(verified, expected)
            self.assertEqual(added, list(stage_mod.REQUIRED_GATEWAY_DESIGNS))
            for rel, sha in expected.items():
                staged = source / rel
                self.assertTrue(staged.is_file())
                self.assertEqual(hashlib.sha256(staged.read_bytes()).hexdigest(), sha)

    def test_rejects_missing_manifest_missing_file_and_digest_mismatch(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            inputs = root / "inputs"
            source = root / "source"
            inputs.mkdir()
            source.mkdir()
            with self.assertRaises(SystemExit):
                stage_mod.stage_required_gateway_designs(inputs, source)

            self._seed_all(inputs)
            # Delete immutable-sales-documents fixture -> must fail closed.
            (inputs / "qa/pos/designs/immutable-sales-documents/fixtures.json").unlink()
            with self.assertRaises(SystemExit):
                stage_mod.stage_required_gateway_designs(inputs, source)

            # Restore tampered bytes -> digest mismatch must fail closed.
            (inputs / "qa/pos/designs/immutable-sales-documents/fixtures.json").write_text('{"tampered":true}\n', encoding="utf-8")
            with self.assertRaises(SystemExit):
                stage_mod.stage_required_gateway_designs(inputs, source)


if __name__ == "__main__":
    unittest.main()
