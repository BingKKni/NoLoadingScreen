"""Verify the release saving wrapper under native Java 8/SRG before window creation.

Requires a cached Forge production launch_manifest.json, as used by run_prod_matrix.py.
Only dependency paths and launcher arguments are read from the manifest. All mod jars,
logs, and the game directory belong to this checkout's build directory.
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / "tests/shared/python"))
from nls_acceptance import project_version


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--version", default=project_version())
    args = parser.parse_args()
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    if manifest["target"] != "forge-1.16.5":
        raise ValueError("A Forge 1.16.5 production manifest is required")
    platform_build = ROOT / "platforms/forge-1.16.5/build"
    artifact = platform_build / f"libs/NoLoadingScreen-{args.version}-Forge-1.16.5.jar"
    probe = platform_build / "saving-verification/nls-saving-verification-srg.jar"
    output_root = platform_build / "saving-production-verification"
    output_root.mkdir(parents=True, exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix="run-", dir=output_root))
    (run / "mods").mkdir()
    for source in (artifact, probe):
        shutil.copy2(source, run / "mods" / source.name)
    classpath = manifest["classpath"]
    if any("mixinextras" in entry.lower() or "noloadingscreen" in Path(entry).name.lower() for entry in classpath):
        raise ValueError("Production classpath must not supply mod or MixinExtras classes")
    jvm_args = [arg for arg in manifest["jvm_args"] if not arg.startswith("-Djava.awt.headless=")]
    command = [manifest["java"], *jvm_args, "-Djava.awt.headless=true", "-Dmixin.env.remapRefMap=false",
               "-cp", os.pathsep.join(classpath), manifest["main_class"], *manifest["game_args"],
               "--gameDir", str(run)]
    log = run / "verification.log"
    with log.open("w", encoding="utf-8") as stream:
        result = subprocess.run(command, cwd=run, stdout=stream, stderr=subprocess.STDOUT, timeout=90)
    text = log.read_text(encoding="utf-8", errors="replace")
    marker = "SavingProductionVerification PASSED (SRG release, private MixinExtras, Java 8)"
    if result.returncode != 0 or marker not in text:
        raise RuntimeError(f"SRG saving verification failed ({result.returncode}); see {log}")
    print(marker)
    print(f"Evidence: {log}")


if __name__ == "__main__":
    main()
