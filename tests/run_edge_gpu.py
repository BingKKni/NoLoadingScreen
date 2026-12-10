#!/usr/bin/env python3
"""Prepare/run isolated Fabric 1.21.1 immersive edge acceptance on Java 21.

Reuse exported Fabric classpaths from tests/serverAcceptance/fabric-classpath.gradle.
Preparation copies the immutable release, compiles the existing smoke frame host and
edge companion, and remaps only compile input/companion. No production source builds.
Run requires an explicitly granted GPU slot; the default suite batches all scenarios
in one client with a fresh game directory and independent case results.
"""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time
import zipfile

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location("server_acceptance", ROOT / "tests/serverAcceptance/run.py")
server = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(server)
SCENARIOS = ("all", "void", "slow", "spawn-shift", "cancel-preparing", "cancel-active", "failure-reentry")


def prepare(args):
    output = ROOT / "build/edge-acceptance/fabric-1.21.1"
    output.mkdir(parents=True, exist_ok=True)
    version = subprocess.check_output([server.java_tool(args.java_home, "java"), "-version"], stderr=subprocess.STDOUT, text=True)
    if 'version "21' not in version:
        raise ValueError("Java 21 required: " + version)
    release = output / args.artifact.name
    digest = server.digest(args.artifact)
    if release.exists() and server.digest(release) != digest:
        raise ValueError("Immutable release snapshot differs; use a clean build/edge-acceptance directory")
    if not release.exists():
        shutil.copy2(args.artifact, release)
    cp = server.classpath(args.compile_classpath)
    mappings = next((args.loom_cache / "1.21.1").glob("loom.mappings.*/mappings.tiny"))
    methods = server.method_names(mappings)
    modules = args.gradle_cache / "modules-2/files-2.1"
    tools = [server.cached(modules, g, a) for g, a in [("net.fabricmc", "tiny-remapper"), ("net.fabricmc", "mapping-io"),
             ("org.ow2.asm", "asm"), ("org.ow2.asm", "asm-commons"), ("org.ow2.asm", "asm-tree")]]

    def remap(source, target, origin, destination):
        target.unlink(missing_ok=True)
        subprocess.run([server.java_tool(args.java_home, "java"), "-cp", os.pathsep.join(map(str, tools)),
                        "net.fabricmc.tinyremapper.Main", str(source), str(target), str(mappings), origin, destination,
                        *cp, "--ignoreConflicts"], check=True)

    named_release = output / "compile-only-release.jar"
    remap(release, named_release, "intermediary", "named")
    generated, classes = output / "generated", output / "classes"
    for directory in (generated, classes):
        if directory.exists(): shutil.rmtree(directory)
        directory.mkdir()
    root = ROOT / "tests/platforms/minecraft-1.21.1/smoke/java"
    sources = []
    replacements = {
        'method = "runTick"': 'method = "' + methods[("net/minecraft/client/Minecraft", "runTick")] + '"',
        'method = "tickServer"': 'method = "' + methods[("net/minecraft/server/MinecraftServer", "tickServer")] + '"',
    }
    for source in root.rglob("*.java"):
        if source.name == "ImmersivePacketInputMixin.java": continue
        target = generated / source.relative_to(root)
        target.parent.mkdir(parents=True, exist_ok=True)
        text = source.read_text(encoding="utf-8")
        for old, new in replacements.items(): text = text.replace(old, new)
        target.write_text(text, encoding="utf-8")
        sources.append(str(target))
    subprocess.run([server.java_tool(args.java_home, "javac"), "--release", "21", "-proc:none", "-encoding", "UTF-8",
                    "-cp", os.pathsep.join([*cp, str(named_release)]), "-d", str(classes), *sources], check=True)
    named, fixture = output / "named-fixture.jar", output / "edge-fixture.jar"
    metadata = {"schemaVersion": 1, "id": "nls_world_smoke", "version": "1.0.0", "environment": "client",
                "mixins": ["nls.edge.mixins.json"], "depends": {"fabricloader": ">=0.15.0", "minecraft": "1.21.1"}}
    mixins = {"required": True, "package": "io.github.bingkkni.noloadingscreen.smoke.mixin", "compatibilityLevel": "JAVA_21",
              "client": ["WorldSmokeFrameMixin", "EdgeConnectionMixin", "EdgeStagesMixin", "EdgeServerMixin"],
              "injectors": {"defaultRequire": 1}}
    with zipfile.ZipFile(named, "w", zipfile.ZIP_DEFLATED) as jar:
        for path in classes.rglob("*.class"): jar.write(path, path.relative_to(classes).as_posix())
        jar.writestr("fabric.mod.json", json.dumps(metadata))
        jar.writestr("nls.edge.mixins.json", json.dumps(mixins))
    remap(named, fixture, "named", "intermediary")
    runtime = []
    for entry in server.classpath(args.runtime_classpath):
        normalized = entry.lower().replace("\\", "/")
        if any(token in normalized for token in ["/build/classes/", "/build/resources/", "loom.mappings", "minecraft-merged", "dev-launch-injector", "fabric-loader-"]): continue
        runtime.append(entry)
    intermediary = output / "intermediary.jar"
    with zipfile.ZipFile(intermediary, "w") as jar:
        jar.write(args.loom_cache / "1.21.1/intermediary-v2.tiny", "mappings/mappings.tiny")
    runtime += [str(server.cached(modules, "net.fabricmc", "fabric-loader")), str(intermediary),
                str(args.loom_cache / "1.21.1/minecraft-merged.jar")]
    mods = []
    for source in args.mod:
        target = output / "optimization-mods" / source.name
        target.parent.mkdir(exist_ok=True)
        if target.exists() and server.digest(target) != server.digest(source): raise ValueError("Mod snapshot changed: " + str(target))
        if not target.exists(): shutil.copy2(source, target)
        mods.append({"path": str(target), "sha256": server.digest(target)})
    launch = {"java": server.java_tool(args.java_home, "java"), "javaVersion": version, "classpath": runtime,
              "artifact": str(release), "sourceArtifact": str(args.artifact), "sha256": digest,
              "fixture": str(fixture), "fixtureSha256": server.digest(fixture), "mods": mods,
              "scenarios": list(SCENARIOS), "scope": "Fabric 1.21.1 integrated-server edge acceptance; optional mods enumerated separately"}
    (output / "launch.json").write_text(json.dumps(launch, indent=2))
    print(json.dumps(launch, indent=2))
    return output


def run(args, output):
    launch = json.loads((output / "launch.json").read_text())
    if not args.gpu_slot_granted: raise ValueError("Client launch requires --gpu-slot-granted after supervisor allocation")
    if not args.assets_dir or not args.asset_index: raise ValueError("--assets-dir and --asset-index required")
    index = args.assets_dir / "indexes" / (args.asset_index + ".json")
    for value in json.loads(index.read_text())["objects"].values():
        if not (args.assets_dir / "objects" / value["hash"][:2] / value["hash"]).exists(): raise ValueError("Incomplete assets")
    directory = output / (args.scenario + "-" + time.strftime("%Y%m%d-%H%M%S"))
    directory.mkdir()
    (directory / "mods").mkdir()
    inputs = [{"path": launch["artifact"], "sha256": launch["sha256"]},
              {"path": launch["fixture"], "sha256": launch["fixtureSha256"]}, *launch["mods"]]
    for item in inputs:
        if server.digest(Path(item["path"])) != item["sha256"]: raise ValueError("Snapshot hash changed: " + item["path"])
        shutil.copy2(item["path"], directory / "mods" / Path(item["path"]).name)
    (directory / "options.txt").write_text("pauseOnLostFocus:false\nmaxFps:60\nenableVsync:false\nonboardAccessibility:false\nrenderDistance:4\nsimulationDistance:5\n")
    command = [launch["java"], "-Xmx3G", "-Dnls.verify.worldGpu=true", "-Dnls.verify.edge=true",
               "-Dnls.edge.scenario=" + args.scenario, "-Dnls.edge.sha256=" + launch["sha256"],
               "-cp", os.pathsep.join(launch["classpath"]), "net.fabricmc.loader.impl.launch.knot.KnotClient",
               "--version", "1.21.1", "--gameDir", str(directory), "--assetsDir", str(args.assets_dir),
               "--assetIndex", args.asset_index, "--accessToken", "0", "--username", "NlsEdge", "--width", "854", "--height", "480"]
    (directory / "command.json").write_text(json.dumps(command, indent=2))
    result = {"scenario": args.scenario, "passed": False, "launch": launch, "runDirectory": str(directory)}
    try:
        with (directory / "stdout.log").open("w", encoding="utf-8") as log:
            process = subprocess.run(command, cwd=directory, stdout=log, stderr=subprocess.STDOUT, timeout=900)
        result["exitCode"] = process.returncode
        evidence = directory / "edge-result.json"
        if evidence.exists(): result["assertions"] = json.loads(evidence.read_text())
        text = (directory / "stdout.log").read_text(encoding="utf-8", errors="replace")
        result["unexpectedNlsFailures"] = server.unexpected_nls_failures(text)
        result["passed"] = process.returncode == 0 and result.get("assertions", {}).get("passed", False) and not result["unexpectedNlsFailures"]
        for item in inputs:
            result["passed"] &= server.digest(Path(item["path"])) == item["sha256"]
            result["passed"] &= server.digest(directory / "mods" / Path(item["path"]).name) == item["sha256"]
    except subprocess.TimeoutExpired:
        result["failure"] = "Client exceeded 900 seconds; no liveness PASS"
    finally:
        (directory / "result.json").write_text(json.dumps(result, indent=2))
    print(json.dumps(result, indent=2))
    return 0 if result["passed"] else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home", type=Path, required=True)
    parser.add_argument("--artifact", type=Path, required=True)
    parser.add_argument("--compile-classpath", type=Path, required=True)
    parser.add_argument("--runtime-classpath", type=Path, required=True)
    parser.add_argument("--gradle-cache", type=Path, default=Path.home() / ".gradle/caches")
    parser.add_argument("--loom-cache", type=Path)
    parser.add_argument("--mod", type=Path, action="append", default=[])
    parser.add_argument("--scenario", choices=SCENARIOS, default="all")
    parser.add_argument("--prepare-only", action="store_true")
    parser.add_argument("--gpu-slot-granted", action="store_true")
    parser.add_argument("--assets-dir", type=Path)
    parser.add_argument("--asset-index")
    args = parser.parse_args()
    args.loom_cache = args.loom_cache or args.gradle_cache / "fabric-loom"
    output = prepare(args)
    return 0 if args.prepare_only else run(args, output)


if __name__ == "__main__":
    sys.dont_write_bytecode = True
    raise SystemExit(main())
