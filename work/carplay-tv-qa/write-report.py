#!/usr/bin/env python3
"""Summarize the last complete computer-side native suite and its exact inputs."""
from datetime import datetime, timezone
from hashlib import sha256
import json
from pathlib import Path
import struct
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[2]
qa = root / "work/carplay-tv-qa"
results = sorted((qa / "build/test-results/test").glob("TEST-*.xml"))
if not results:
    raise SystemExit("No JUnit test results; run the complete suite first")
suites = []
for file in results:
    suite = ET.parse(file).getroot()
    suites.append({"name": suite.attrib["name"], **{
        key: int(suite.attrib[key]) for key in ("tests", "failures", "errors", "skipped")}})
required = {"NavigationControllerRegressionTest", "TvNavigationIntegrationTest",
            "SocialMenuIntegrationTest", "TvThemeAssetTest", "Tv720VisualTest",
            "TvControlsRegressionTest", "ModalActivityRegressionTest",
            "NativeLiveControlsRegressionTest", "ProfileContentLayoutRegressionTest",
            "CompactSocialColumnRegressionTest", "HistoryContentRegressionTest",
            "HistoryFirstFrameIntegrationTest", "ExitConfirmationRegressionTest"}
if not required <= {s["name"].rsplit(".", 1)[-1] for s in suites}:
    raise SystemExit("Targeted test results are not a complete QA run")
totals = {key: sum(suite[key] for suite in suites)
          for key in ("tests", "failures", "errors", "skipped")}


def hashes(files):
    return {str(p.relative_to(root)): sha256(p.read_bytes()).hexdigest()
            for p in sorted(files)}


preview_names = ["native-desktop-chrome.png", "native-desktop-secondary-focus.png",
                 "native-desktop-primary-focus.png", "native-settings.png",
                 "native-playerbar.png", "native-tv-720.png", "native-settings-720.png"]
previews = [qa / "build/previews" / name for name in preview_names]
dimensions = {str(p.relative_to(root)): list(struct.unpack(">II", p.read_bytes()[16:24]))
              for p in previews}
report = {
    "scope": "Computer-only native Android protocol, modal, key routing, two-level TV navigation, social dispatch boundaries, layout and real-font rendering; no TV/ADB or real account/social requests",
    "generated_at_utc": datetime.now(timezone.utc).isoformat(),
    "target_apk_sha256": sha256((root / "work/carplay-install/Carplay.apk").read_bytes()).hexdigest(),
    "suites": suites,
    "totals": totals,
    "source_sha256": hashes((root / "work/carplay-tv-hook/src").rglob("*.java")),
    "test_source_sha256": hashes((qa / "src/test/java").rglob("*.java")),
    "test_result_sha256": hashes(results),
    "preview_sha256": hashes(previews),
    "preview_dimensions": dimensions,
    "production_font_asset_sha256": hashes((root / "work/carplay-tv-patch/assets/tv").glob("*")),
    "qa_asset_loading": "Gradle packageTvAssets preserves production bytes in fixtures/tv-assets.apk; TvAssetApplication registers it through Android AssetManager; TvThemeAssetTest asserts the actual U+E5D0 glyph and native Canvas pixels",
    "limitations": [
        "Native protocol/geometry fixtures do not establish physical TV decoder performance, successful login, social server acceptance or CDN playback availability.",
        "Main previews use a neutral native-player fixture; playerbar preview uses an existing retained frame, not a new TV capture.",
        "Quality/network resolver validation is maintained by the separate quality-source test suite; this report covers the native UI regression suite."]}
(qa / "build/qa-summary.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
print(json.dumps({"suites": len(suites), "totals": totals, "report": str(qa / "build/qa-summary.json")}, ensure_ascii=False))
if any(totals[k] for k in ("failures", "errors", "skipped")):
    raise SystemExit(1)
