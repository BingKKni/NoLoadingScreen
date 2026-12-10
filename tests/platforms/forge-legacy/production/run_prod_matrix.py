"""Run cached SRG Forge clients; requires launch_manifest.json from the existing build cache.

These probes assert selected lifecycle scenarios, not complete renderer scheduling
or third-party feature correctness. Results and isolated saves stay under build/.
"""
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
import zipfile
from pathlib import Path

WORKSPACE = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(WORKSPACE / "tests/shared/python"))
from nls_acceptance import unexpected_nls_failures

PROD_ROOT = WORKSPACE / "build" / "prod-forge-compat"
COMPAT_CACHE = WORKSPACE / "build" / "compat-cache"
SCRATCH = WORKSPACE / "build" / "forge-acceptance" / "production"
SCRATCH.mkdir(parents=True, exist_ok=True)


def sha256_of(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def extract_mod_ids_from_jar(jar_path: Path) -> list:
    mod_ids = []
    with zipfile.ZipFile(jar_path, "r") as z:
        if "META-INF/mods.toml" in z.namelist():
            toml = z.read("META-INF/mods.toml").decode("utf-8", "replace")
            # Match [[mods]] blocks modId="..."
            in_mods = False
            for raw in toml.splitlines():
                line = raw.split("#", 1)[0].strip()
                if line.startswith("[[") and line.endswith("]]"):
                    in_mods = (line == "[[mods]]")
                elif in_mods and line.startswith("modId"):
                    m = re.search(r'modId\s*=\s*"([^"]+)"', line)
                    if m:
                        mod_ids.append(m.group(1))
    return mod_ids


def prepare_run_dir(target_key: str, run_name: str, mod_jars: list, include_nls: bool = True, include_probe: bool = True) -> Path:
    manifest = json.loads((PROD_ROOT / target_key / "launch_manifest.json").read_text(encoding="utf-8"))
    run_dir = PROD_ROOT / target_key / "runs" / ("acceptance_" + run_name + "_" + str(time.time_ns()))
    if run_dir.exists():
        shutil.rmtree(run_dir)
    mods_dir = run_dir / "mods"
    cfg_dir = run_dir / "config"
    mods_dir.mkdir(parents=True, exist_ok=True)
    cfg_dir.mkdir(parents=True, exist_ok=True)

    if target_key != "forge-1.16.5":
        (cfg_dir / "fml.toml").write_text("earlyWindowControl = false\nsplashscreen = false\n", encoding="utf-8")
    else:
        (cfg_dir / "fml.toml").write_text("splashscreen = false\n", encoding="utf-8")

    # Keep Dynamic FPS enabled while setting unfocused/invisible target FPS to 60 so background test windows render frames
    (cfg_dir / "dynamic_fps.json").write_text(
        json.dumps({
            "enabled": True,
            "idle_time": 0,
            "uncap_menu_frame_rate": True,
            "states": {
                "hovered": {"frame_rate_target": 60},
                "unfocused": {"frame_rate_target": 60},
                "invisible": {"frame_rate_target": 60},
                "abandoned": {"frame_rate_target": 60},
            },
        }, indent=2),
        encoding="utf-8",
    )

    (run_dir / "options.txt").write_text(
        "pauseOnLostFocus:false\nmaxFps:120\nenableVsync:false\nonboardAccessibility:false\nrenderDistance:4\nsimulationDistance:4\nsoundCategory_master:0.0\n",
        encoding="utf-8",
    )

    if include_nls:
        nls_jar = Path(manifest["nls_jar"])
        shutil.copy2(nls_jar, mods_dir / nls_jar.name)
    if include_probe:
        probe_jar = SCRATCH / f"nls-prod-probe-{target_key}.jar"
        shutil.copy2(probe_jar, mods_dir / probe_jar.name)
    for mj in mod_jars:
        shutil.copy2(mj, mods_dir / mj.name)

    return run_dir


def run_client(target_key: str, run_dir: Path, extra_props: dict, timeout_sec: int = 240, standalone_menu_exit: bool = False) -> dict:
    manifest = json.loads((PROD_ROOT / target_key / "launch_manifest.json").read_text(encoding="utf-8"))
    cmd = [manifest["java"]] + list(manifest["jvm_args"])
    for k, v in extra_props.items():
        cmd.append(f"-D{k}={v}")
    if manifest["classpath"]:
        cmd.extend(["-cp", os.pathsep.join(manifest["classpath"])])
    cmd.append(manifest["main_class"])
    cmd.extend(manifest["game_args"])
    cmd.extend(["--gameDir", str(run_dir), "--username", "NlsProdRunner"])

    stdout_log = run_dir / "stdout.log"
    stderr_log = run_dir / "stderr.log"
    latest_log = run_dir / "logs" / "latest.log"

    t0 = time.time()
    with open(stdout_log, "w", encoding="utf-8") as fout, open(stderr_log, "w", encoding="utf-8") as ferr:
        proc = subprocess.Popen(cmd, cwd=str(run_dir), stdout=fout, stderr=ferr)
        reached_menu_standalone = False
        try:
            while True:
                rc = proc.poll()
                if rc is not None:
                    break
                elapsed = time.time() - t0
                if elapsed > timeout_sec:
                    proc.kill()
                    rc = -999
                    break
                if standalone_menu_exit and latest_log.is_file():
                    txt = latest_log.read_text(encoding="utf-8", errors="replace")
                    if "Created: " in txt and "atlas" in txt and elapsed > 12:
                        # Give 4 extra seconds after texture atlas Stitch to ensure TitleScreen renders without crash
                        time.sleep(4.0)
                        if proc.poll() is None:
                            reached_menu_standalone = True
                            proc.kill()
                            rc = 0
                            break
                time.sleep(0.5)
        finally:
            if proc.poll() is None:
                proc.kill()
            proc.wait(timeout=15)

    duration = round(time.time() - t0, 2)
    out_txt = stdout_log.read_text(encoding="utf-8", errors="replace") if stdout_log.is_file() else ""
    err_txt = stderr_log.read_text(encoding="utf-8", errors="replace") if stderr_log.is_file() else ""
    log_txt = latest_log.read_text(encoding="utf-8", errors="replace") if latest_log.is_file() else ""
    combined = out_txt + "\n" + log_txt + "\n" + err_txt

    immersive_lines = [line for line in log_txt.splitlines() if "[immersive]" in line or "Immersive stage" in line]
    compat_lines = [line for line in log_txt.splitlines() if "Applying compatibility mixin" in line
                    or "Enabled EntityCulling" in line or "Enabled WaveyCapes" in line
                    or "Prepared " in line and "first-join classes" in line
                    or "[NLS-PROD-" in line]
    nls_refmap_warns = [line for line in log_txt.splitlines() if "Reference map" in line and "could not be read" in line and "noloadingscreen" in line]
    upstream_refmap_warns = [line for line in log_txt.splitlines() if "Reference map" in line and "could not be read" in line and "noloadingscreen" not in line]
    nls_failures = unexpected_nls_failures(combined)

    return {
        "exit_code": rc,
        "process_exit_code": proc.returncode,
        "duration_sec": duration,
        "reached_menu_standalone": reached_menu_standalone,
        "mandatory_passed": "[NLS-PROD-MANDATORY-PASS]" in combined and rc == 0 and not nls_failures,
        "compat_passed": "[NLS-PROD-COMPAT-PASS]" in combined and rc == 0 and not nls_failures,
        "unexpected_nls_failures": nls_failures,
        "refmap_warnings": nls_refmap_warns,
        "upstream_refmap_warnings": upstream_refmap_warns,
        "immersive_logs": immersive_lines,
        "compat_logs": compat_lines,
        "run_dir": str(run_dir),
        "java": manifest["java"],
        "command": cmd,
        "probe_sha256": {p.name: sha256_of(p) for p in (run_dir / "mods").glob("nls-prod-probe-*.jar")},
        "stdout_tail": out_txt.splitlines()[-25:],
        "stderr_tail": err_txt.splitlines()[-25:],
        "log_tail": log_txt.splitlines()[-35:],
    }


def run_mandatory(targets_filter=None):
    results = {}
    targets = ["forge-1.16.5", "forge-1.18.2", "forge-1.19.2", "forge-1.20.1"]
    if targets_filter:
        targets = [t for t in targets if t in targets_filter]

    for t in targets:
        manifest = json.loads((PROD_ROOT / t / "launch_manifest.json").read_text(encoding="utf-8"))
        nls_jar = Path(manifest["nls_jar"])
        sha_before = sha256_of(nls_jar)
        print(f"=== [MANDATORY] Running {t} on {manifest['java']} (NLS SHA256={sha_before[:16]}...) ===", flush=True)
        run_dir = prepare_run_dir(t, "mandatory_suite", [], include_nls=True, include_probe=True)
        res = run_client(t, run_dir, {"nls.probe.mode": "mandatory"}, timeout_sec=300)
        sha_after = sha256_of(nls_jar)
        assert sha_before == sha_after, f"NLS release JAR mutated! {sha_before} != {sha_after}"
        res["nls_sha256"] = sha_after
        results[t] = res
        status = "PASS" if res["mandatory_passed"] and not res["refmap_warnings"] else "FAIL"
        print(f"  -> [{status}] {t} exit={res['exit_code']} time={res['duration_sec']}s refmap_warns={len(res['refmap_warnings'])}", flush=True)
        for cl in res["compat_logs"]:
            print("    ", cl, flush=True)
        for il in res["immersive_logs"]:
            if "[immersive]" in il:
                print("    ", il, flush=True)
        if status != "PASS":
            print("  --- STDERR TAIL ---", "\n".join(res["stderr_tail"]), flush=True)
            print("  --- LOG TAIL ---", "\n".join(res["log_tail"]), flush=True)

    out_file = SCRATCH / "mandatory_results.json"
    recorded = json.loads(out_file.read_text(encoding="utf-8")) if out_file.is_file() else {}
    recorded.update(results)
    out_file.write_text(json.dumps(recorded, indent=2, ensure_ascii=False), encoding="utf-8")
    return results


def run_cohorts(targets_filter=None, cohort_filter=None, mandatory=False):
    results = {}
    cohort_files = sorted(COMPAT_CACHE.glob("forge-*/cohorts/*.json"))
    for cf in cohort_files:
        cdata = json.loads(cf.read_text(encoding="utf-8"))
        target = cdata["target"]
        cohort_id = cdata["cohort_id"]
        if targets_filter and target not in targets_filter:
            continue
        if cohort_filter and cohort_filter not in cohort_id:
            continue

        manifest = json.loads((PROD_ROOT / target / "launch_manifest.json").read_text(encoding="utf-8"))
        nls_jar = Path(manifest["nls_jar"])
        sha_before = sha256_of(nls_jar)

        mod_jars = []
        expected_mod_ids = []
        for entry in cdata["files"]:
            jp = Path(entry["abs_path"])
            if not jp.is_file():
                jp = COMPAT_CACHE / entry["rel_path_from_compat_cache"]
            assert jp.is_file(), f"Missing cohort JAR: {jp}"
            mod_jars.append(jp)
            ids = extract_mod_ids_from_jar(jp)
            for mid in ids:
                if mid not in expected_mod_ids:
                    expected_mod_ids.append(mid)

        print(f"=== [COHORT] {cohort_id} ({len(mod_jars)} jars, mods={expected_mod_ids}) on {manifest['java']} ===", flush=True)
        run_dir = prepare_run_dir(target, f"cohort__{cohort_id}", mod_jars, include_nls=True, include_probe=True)
        res = run_client(
            target,
            run_dir,
            {
                "nls.probe.mode": "mandatory" if mandatory else "compat",
                "nls.probe.expectedMods": ",".join(expected_mod_ids),
            },
            timeout_sec=300,
        )
        sha_after = sha256_of(nls_jar)
        assert sha_before == sha_after, f"NLS release JAR mutated! {sha_before} != {sha_after}"
        res["nls_sha256"] = sha_after
        res["cohort_id"] = cohort_id
        res["target"] = target
        res["jars"] = [{"name": j.name, "sha256": sha256_of(j)} for j in mod_jars]
        res["expected_mod_ids"] = expected_mod_ids

        if res["mandatory_passed" if mandatory else "compat_passed"] and not res["refmap_warnings"]:
            print(f"  -> [PASS] {cohort_id} in {res['duration_sec']}s", flush=True)
            for cl in res["compat_logs"]:
                print("    ", cl, flush=True)
            for il in res["immersive_logs"]:
                if "[immersive]" in il:
                    print("    ", il, flush=True)
        else:
            print(f"  -> [INVESTIGATING FAILURE] {cohort_id} exit={res['exit_code']} ({res['duration_sec']}s)", flush=True)
            print("  --- STDERR TAIL ---\n" + "\n".join(res["stderr_tail"]), flush=True)
            print("  --- LOG TAIL ---\n" + "\n".join(res["log_tail"]), flush=True)
            # Automatically test standalone WITHOUT NLS and WITHOUT probe to check upstream Java/mod limitation!
            print(f"  -> Running standalone upstream baseline (WITHOUT NLS) for {cohort_id}...", flush=True)
            base_dir = prepare_run_dir(target, f"standalone_no_nls__{cohort_id}", mod_jars, include_nls=False, include_probe=False)
            base_res = run_client(target, base_dir, {}, timeout_sec=90, standalone_menu_exit=True)
            res["standalone_without_nls"] = base_res
            print(f"  -> Standalone without NLS: exit={base_res['exit_code']} reached_menu={base_res['reached_menu_standalone']}", flush=True)
            if not base_res["reached_menu_standalone"]:
                print("  --- STANDALONE STDERR TAIL ---\n" + "\n".join(base_res["stderr_tail"]), flush=True)
                print("  --- STANDALONE LOG TAIL ---\n" + "\n".join(base_res["log_tail"]), flush=True)

        results[cohort_id] = res
        checkpoint = SCRATCH / ("cohort_mandatory_results.json" if mandatory else "cohort_results.json")
        previous = json.loads(checkpoint.read_text(encoding="utf-8")) if checkpoint.is_file() else {}
        previous.update(results)
        checkpoint.write_text(json.dumps(previous, indent=2, ensure_ascii=False), encoding="utf-8")

    out_file = SCRATCH / ("cohort_mandatory_results.json" if mandatory else "cohort_results.json")
    recorded = json.loads(out_file.read_text(encoding="utf-8")) if out_file.is_file() else {}
    recorded.update(results)
    out_file.write_text(json.dumps(recorded, indent=2, ensure_ascii=False), encoding="utf-8")
    return results


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["mandatory", "cohorts", "cohort-mandatory", "all"])
    parser.add_argument("targets", nargs="?", default="all")
    parser.add_argument("cohort_filter", nargs="?")
    args = parser.parse_args()
    targets = None if args.targets == "all" else args.targets.split(",")
    outcomes = []
    if args.mode in ("mandatory", "all"):
        outcomes.extend((r, "mandatory_passed") for r in run_mandatory(targets).values())
    if args.mode in ("cohorts", "all", "cohort-mandatory"):
        mandatory = args.mode == "cohort-mandatory"
        outcomes.extend((r, "mandatory_passed" if mandatory else "compat_passed")
                        for r in run_cohorts(targets, args.cohort_filter, mandatory).values())
    sys.exit(0 if outcomes and all(r[key] and not r["refmap_warnings"] for r, key in outcomes) else 1)
