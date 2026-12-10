#!/usr/bin/env python3
"""Run the launch exported by prepareWorldGpu against its unchanged release JAR.

Example:
  gradlew -PworldVerificationJar=/path/release.jar prepareWorldGpu
  python tests/run_world_gpu.py --launch build/world-acceptance-launch/launch.json --assets-dir /path/assets --asset-index <index-id>

Uses a new directory under build/world-acceptance for every run. The optional
--disable-tiered-compilation flag is a test JVM workaround, never a mod setting.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tests/shared/python'))
from nls_acceptance import unexpected_nls_failures


def audit_packets(path, enforce_cadence):
    records = [json.loads(line) for line in path.read_text(encoding='utf-8').splitlines() if line]
    movement = [record for record in records if 'invalidNumericValues' in record]
    invalid = [record['sequence'] for record in movement if record['invalidNumericValues']]
    early = [record['sequence'] for record in movement
             if (record.get('send') or record.get('wirePlayer', {})).get('stage', 'INACTIVE') != 'INACTIVE']
    duplicates = [record['sequence'] for record in movement if record.get('duplicatePosition')]
    return {'records': len(records), 'movementPackets': len(movement), 'invalidNumeric': invalid,
            'earlyMovement': early, 'duplicatePositions': duplicates, 'cadenceEnforced': enforce_cadence,
            'passed': bool(movement) and not invalid and not early and (not enforce_cadence or not duplicates)}


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run(args):
    launch = json.loads(args.launch.read_text(encoding="utf-8"))
    artifact = Path(launch["artifact"]).resolve(strict=True)
    assets = args.assets_dir.resolve(strict=True)
    index_path = assets / "indexes" / (args.asset_index + ".json")
    if not index_path.is_file():
        raise FileNotFoundError("Missing asset index: " + str(index_path))
    missing = [name for name, value in json.loads(index_path.read_text())["objects"].items()
               if not (assets / "objects" / value["hash"][:2] / value["hash"]).is_file()]
    if missing:
        raise FileNotFoundError(f"Incomplete asset cache ({len(missing)} objects missing): {missing[:5]}")
    target = launch["loader"].lower() + "-" + launch["minecraft"]
    directory = ROOT / "build/world-acceptance" / target / time.strftime("run-%Y%m%d-%H%M%S")
    (directory / "config").mkdir(parents=True)
    (directory / "config/fml.toml").write_text("earlyWindowControl=false\n")
    (directory / "config/neoforge-client.toml").write_text("enableB3DValidationLayer=false\n")
    (directory / "options.txt").write_text("pauseOnLostFocus:false\nmaxFps:120\nenableVsync:false\nonboardAccessibility:false\nrenderDistance:6\nsimulationDistance:5\n")
    if launch["loader"] == "Forge":
        (directory / "mods").mkdir()
        for source in (artifact, Path(launch["fixtureJar"])):
            shutil.copy2(source, directory / "mods" / source.name)
    command = [launch["java"], *launch["jvmArgs"]]
    if args.disable_tiered_compilation:
        command.append("-XX:-TieredCompilation")
    if args.trace_packets:
        command.append("-Dnls.verify.worldPackets=true")
    command += ["-cp", os.pathsep.join(launch["classpath"]), launch["mainClass"], *launch["args"],
                "--version", launch["minecraft"], "--gameDir", str(directory), "--assetsDir", str(assets),
                "--assetIndex", args.asset_index, "--accessToken", "0", "--username", "NlsWorldSmoke", "--width", "854", "--height", "480"]
    env = dict(os.environ)
    if launch["loader"] == "NeoForge":
        env["MOD_CLASSES"] = launch["modClasses"]
    digest = sha256(artifact)
    java_version = subprocess.check_output([launch["java"], "-version"], stderr=subprocess.STDOUT, text=True)
    evidence = {"target": target, "artifact": str(artifact), "sha256": digest, "java": java_version,
                "runDirectory": str(directory), "tieredCompilationDisabled": args.disable_tiered_compilation,
                "packetTrace": args.trace_packets, "passed": False}
    (directory / "commands.json").write_text(json.dumps({"command": command, "MOD_CLASSES": env.get("MOD_CLASSES")}, indent=2))
    started = time.monotonic()
    try:
        with (directory / "stdout.log").open("w", encoding="utf-8") as log:
            process = subprocess.run(command, cwd=directory, env=env, stdout=log, stderr=subprocess.STDOUT, timeout=360)
        text = (directory / "stdout.log").read_text(encoding="utf-8", errors="replace")
        log_path = directory / "logs/latest.log"
        if log_path.exists(): text += "\n" + log_path.read_text(encoding="utf-8", errors="replace")
        evidence["exitCode"] = process.returncode
        evidence["failures"] = list(dict.fromkeys(
            [line for line in text.splitlines() if "AssertionError:" in line or "Client disconnected with reason:" in line]
            + unexpected_nls_failures(text)))
        if args.trace_packets:
            evidence['packetAudit'] = audit_packets(directory / 'world-packets.jsonl', launch['minecraft'] == '26.3')
        evidence["observations"] = list(dict.fromkeys(line for line in text.splitlines() if "[world-gpu]" in line or "Verified release runtime:" in line or "[immersive] stages=" in line))
        evidence["passed"] = (process.returncode == 0 and sha256(artifact) == digest
            and not evidence['failures'] and evidence.get('packetAudit', {'passed': True})['passed']
            and "WorldImmersiveGpuSmoke PASSED" in text and "[world-gpu] transitions=[1, 2, 3, 4, 5, 6, 7]" in text
            and "[world-gpu] real save captured, installed, released" in text and "Verified release runtime:" in text)
    except subprocess.TimeoutExpired:
        evidence["error"] = "Client exceeded 360-second lifecycle timeout"
    finally:
        evidence["elapsedSeconds"] = round(time.monotonic() - started, 2)
        (directory / "result.json").write_text(json.dumps(evidence, indent=2))
        (directory.parent / "latest-result.json").write_text(json.dumps(evidence, indent=2))
    print(json.dumps(evidence, indent=2))
    return 0 if evidence["passed"] else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--launch", type=Path, required=True)
    parser.add_argument("--assets-dir", type=Path, required=True)
    parser.add_argument("--asset-index", required=True)
    parser.add_argument("--disable-tiered-compilation", action="store_true")
    parser.add_argument("--trace-packets", action="store_true", help="Observe outgoing packets without modifying them")
    return run(parser.parse_args())


if __name__ == "__main__":
    raise SystemExit(main())
