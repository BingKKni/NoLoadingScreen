#!/usr/bin/env python3
"""Real dedicated-server lifecycle for one NeoForge release on Java 21.

Prepare client metadata with client.gradle first, and export Fabric classpaths
with fabric-classpath.gradle in the corresponding Fabric platform project.
Example (replace <version> and paths):
  gradlew -p platforms/neoforge-<version> -I ../../tests/serverAcceptance/client.gradle -PacceptanceJar=/path/release.jar prepareServerAcceptance
  gradlew -p platforms/fabric-<version> -I ../../tests/serverAcceptance/fabric-classpath.gradle exportServerAcceptanceClasspath
  python tests/serverAcceptance/run.py --minecraft <version> --java-home /path/jdk21 --artifact /path/release.jar
Explicit --server-compile-classpath/--server-runtime-classpath overrides accept
one resolved path per line. The isolated test server accepts the Minecraft EULA.
All generated code, jars, logs and isolated saves stay under project build/.
Use --prepare-only to compile the server without starting a graphical client.
Default mode exercises protocol reconfiguration. Use --proxy for actual Velocity
backend A->B->A transfer in both modes, or --proxy --services-only for server-only
preparation. Proxy held-key input uses targeted Windows messages to its own window.
"""
import argparse
import hashlib
import json
import os
import re
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import time
import zipfile

ROOT = Path(__file__).resolve().parents[2]
sys.pycache_prefix = str(ROOT / "build/server-acceptance/python-cache")
SOURCE = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT / "tests/shared/python"))
from nls_acceptance import unexpected_nls_failures


def java_tool(home, name):
    return str(home / "bin" / (name + (".exe" if os.name == "nt" else "")))


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def classpath(path):
    return [line.strip() for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def cached(modules, group, artifact):
    candidates = [p for p in (modules / group / artifact).glob("*/*/*.jar")
                  if not p.name.endswith(("-sources.jar", "-javadoc.jar"))]
    if not candidates:
        raise FileNotFoundError(f"Missing cached {group}:{artifact}")
    return max(candidates, key=lambda p: tuple(int(n) for n in re.findall(r"\d+", p.parent.parent.name)))


def method_names(mappings):
    owner = None
    result = {}
    lines = mappings.read_text(encoding="utf-8").splitlines()
    namespaces = lines[0].split("\t")[3:]
    named, intermediary = namespaces.index("named"), namespaces.index("intermediary")
    for line in lines[1:]:
        parts = line.split("\t")
        if parts[0] == "c":
            owner = parts[1 + named]
        elif len(parts) > 4 and parts[1] == "m":
            result[(owner, parts[3 + named])] = parts[3 + intermediary]
    return result


def build_server(args, output):
    work = output / "server-fixture"
    generated, classes = work / "src", work / "classes"
    for directory in (generated, classes):
        if directory.exists(): shutil.rmtree(directory)
    classes.mkdir(parents=True, exist_ok=True)
    mappings = next((args.loom_cache / args.minecraft).glob("loom.mappings.*/mappings.tiny"))
    methods = method_names(mappings)
    replacements = {
        "tickServer(": methods[("net/minecraft/server/MinecraftServer", "tickServer")] + "(",
        "startConfiguration()V": methods[("net/minecraft/server/network/ServerConfigurationPacketListenerImpl", "startConfiguration")] + "()V",
    }
    sources = []
    for layer in ["common", "v" + args.minecraft.replace(".", "_")]:
        for source in (SOURCE / "server" / layer).rglob("*.java"):
            target = generated / source.relative_to(SOURCE / "server" / layer)
            target.parent.mkdir(parents=True, exist_ok=True)
            text = source.read_text(encoding="utf-8")
            if source.name.endswith("Mixin.java"):
                for old, new in replacements.items():
                    text = text.replace(old, new)
            target.write_text(text, encoding="utf-8")
            sources.append(str(target))
    cp = classpath(args.server_compile_classpath)
    subprocess.run([java_tool(args.java_home, "javac"), "--release", "21", "-proc:none", "-encoding", "UTF-8",
                    "-cp", os.pathsep.join(cp), "-d", str(classes), *sources], check=True)
    metadata = {"schemaVersion": 1, "id": "nls_mpserver", "version": "1.0.0", "environment": "server",
                "mixins": ["nls_mpserver.mixins.json"], "depends": {"fabricloader": ">=0.15.0"}}
    mixins = {"required": True, "minVersion": "0.8.5", "package": "io.github.bingkkni.noloadingscreen.mpserver.mixin",
              "compatibilityLevel": "JAVA_21", "mixins": ["ProdServerTickMixin", "ConfigurationHoldMixin"],
              "injectors": {"defaultRequire": 1}}
    named, remapped = work / "named.jar", work / "server-controller.jar"
    with zipfile.ZipFile(named, "w", zipfile.ZIP_DEFLATED) as jar:
        for file in classes.rglob("*.class"):
            jar.write(file, file.relative_to(classes).as_posix())
        jar.writestr("fabric.mod.json", json.dumps(metadata))
        jar.writestr("nls_mpserver.mixins.json", json.dumps(mixins))
    modules = args.gradle_cache / "modules-2/files-2.1"
    tools = [cached(modules, g, a) for g, a in [("net.fabricmc", "tiny-remapper"), ("net.fabricmc", "mapping-io"),
             ("org.ow2.asm", "asm"), ("org.ow2.asm", "asm-commons"), ("org.ow2.asm", "asm-tree")]]
    remapped.unlink(missing_ok=True)
    subprocess.run([java_tool(args.java_home, "java"), "-cp", os.pathsep.join(map(str, tools)),
                    "net.fabricmc.tinyremapper.Main", str(named), str(remapped), str(mappings), "named", "intermediary",
                    *cp, "--ignoreConflicts"], check=True)
    with zipfile.ZipFile(remapped, "a", zipfile.ZIP_DEFLATED) as jar:
        if "fabric.mod.json" not in jar.namelist(): jar.writestr("fabric.mod.json", json.dumps(metadata))
        if "nls_mpserver.mixins.json" not in jar.namelist(): jar.writestr("nls_mpserver.mixins.json", json.dumps(mixins))
    intermediary = work / "intermediary.jar"
    with zipfile.ZipFile(intermediary, "w") as jar:
        jar.write(args.loom_cache / args.minecraft / "intermediary-v2.tiny", "mappings/mappings.tiny")
    runtime = []
    for entry in classpath(args.server_runtime_classpath):
        normalized = entry.lower().replace("\\", "/")
        if any(token in normalized for token in ["/build/classes/", "/build/resources/", "loom.mappings", "minecraft-merged", "dev-launch-injector", "fabric-loader-"]):
            continue
        runtime.append(entry)
    runtime += [str(cached(modules, "net.fabricmc", "fabric-loader")), str(intermediary),
                str(args.loom_cache / args.minecraft / "minecraft-extracted_server.jar")]
    return remapped, os.pathsep.join(runtime)


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def control(port, command):
    with socket.create_connection(("127.0.0.1", port), timeout=3) as sock:
        sock.sendall((command + "\n").encode())
        return sock.makefile("r").readline().strip()


def run(args, output, fixture, server_cp):
    release = args.artifact.resolve(strict=True)
    launch = json.loads((output / "client-launch.json").read_text())
    if Path(launch["artifact"]).resolve() != release:
        raise ValueError("Re-run prepareServerAcceptance with this exact release JAR")
    java = java_tool(args.java_home, "java")
    version = subprocess.check_output([java, "-version"], stderr=subprocess.STDOUT, text=True)
    if not ('version "21' in version or 'openjdk 21' in version): raise ValueError(version)
    run_dir = output / ("run-" + time.strftime("%Y%m%d-%H%M%S"))
    server_dir, client_dir = run_dir / "server", run_dir / "client"
    server_dir.mkdir(parents=True); (client_dir / "config").mkdir(parents=True)
    port, ctrl_port = free_port(), free_port()
    (server_dir / "eula.txt").write_text("eula=true\n")
    (server_dir / "server.properties").write_text(f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={port}\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\nenforce-secure-profile=false\n")
    (client_dir / "config/fml.toml").write_text("earlyWindowControl=false\n")
    (client_dir / "config/neoforge-client.toml").write_text("enableB3DValidationLayer=false\n")
    (client_dir / "options.txt").write_text("pauseOnLostFocus:false\nmaxFps:60\nenableVsync:false\nonboardAccessibility:false\nrenderDistance:4\nsimulationDistance:4\n")
    sha = digest(release)
    result = {"minecraft": args.minecraft, "artifact": str(release), "sha256": sha, "java": version,
              "coverage": "NeoForge client / Fabric dedicated server; protocol reconfiguration (not backend transfer)",
              "runDirectory": str(run_dir), "passed": False}
    server_cmd = [java, "-Xmx2G", "-Dfile.encoding=UTF-8", f"-Dnls.server.ctrlPort={ctrl_port}", f"-Dfabric.addMods={fixture}",
                  "-cp", server_cp, "net.fabricmc.loader.impl.launch.knot.KnotServer", "--nogui"]
    vm = [v.strip('"') for v in launch["jvmArgs"]]
    arguments = [v.strip('"') for v in launch["args"]]
    for option in ("--gameDir", "--accessToken", "--username", "--width", "--height"):
        while option in arguments:
            index = arguments.index(option)
            del arguments[index:index + 2]
    client_cmd = [java, "-Xmx3G", *vm, "-Dfile.encoding=UTF-8", "-Djava.awt.headless=false", f"-Dnls.server.port={port}",
                  f"-Dnls.server.ctrlPort={ctrl_port}", f"-Dnls.acceptance.artifact={release}", f"-Dnls.acceptance.sha256={sha}",
                  "-cp", os.pathsep.join(launch["classpath"]), launch["mainClass"], *arguments,
                  "--gameDir", str(client_dir), "--accessToken", "0", "--username", "NlsAcceptance", "--width", "854", "--height", "480"]
    # Persist exact arguments for independent review, including the separate fixture MOD_CLASSES.
    (run_dir / "commands.json").write_text(json.dumps({"server": server_cmd, "client": client_cmd, "MOD_CLASSES": launch["modClasses"]}, indent=2))
    with (server_dir / "stdout.log").open("w", encoding="utf-8") as server_log:
        server = subprocess.Popen(server_cmd, cwd=server_dir, stdout=server_log, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 120
            while True:
                if server.poll() is not None: raise RuntimeError("Dedicated server exited; see " + str(server_dir / "stdout.log"))
                try:
                    if control(ctrl_port, "PING") == "OK READY": break
                except OSError: pass
                if time.monotonic() > deadline: raise TimeoutError("Dedicated server readiness")
                time.sleep(.5)
            with (client_dir / "stdout.log").open("w", encoding="utf-8") as log:
                client = subprocess.run(client_cmd, cwd=client_dir, env=dict(os.environ, MOD_CLASSES=launch["modClasses"]), stdout=log, stderr=subprocess.STDOUT, timeout=360)
            result["exitCode"] = client.returncode
            log_text = (client_dir / "stdout.log").read_text(encoding="utf-8", errors="replace")
            result["unexpectedNlsFailures"] = unexpected_nls_failures(log_text)
            result["passed"] = (client.returncode == 0 and (client_dir / "result.txt").is_file()
                                and not result["unexpectedNlsFailures"] and digest(release) == sha)
        except Exception as error:
            result["error"] = str(error)
        finally:
            try: control(ctrl_port, "STOP")
            except OSError: pass
            try: server.wait(timeout=15)
            except subprocess.TimeoutExpired: server.kill(); server.wait()
            (run_dir / "result.json").write_text(json.dumps(result, indent=2))
            (output / "latest-result.json").write_text(json.dumps(result, indent=2))
    print(json.dumps(result, indent=2))
    return 0 if result["passed"] else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--minecraft", choices=["1.21.1", "1.21.11"], required=True)
    parser.add_argument("--java-home", type=Path, required=True)
    parser.add_argument("--artifact", type=Path, required=True)
    parser.add_argument("--server-compile-classpath", type=Path)
    parser.add_argument("--server-runtime-classpath", type=Path)
    parser.add_argument("--gradle-cache", type=Path, default=Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches")
    parser.add_argument("--loom-cache", type=Path)
    parser.add_argument("--prepare-only", action="store_true")
    parser.add_argument("--proxy", action="store_true", help="Run real Velocity backend-transfer acceptance")
    parser.add_argument("--services-only", action="store_true", help="With --proxy, verify services without a graphical client")
    args = parser.parse_args()
    args.java_home = args.java_home.resolve()
    args.gradle_cache = args.gradle_cache.resolve()
    args.loom_cache = (args.loom_cache or args.gradle_cache / "fabric-loom").resolve()
    output = ROOT / "build/server-acceptance" / args.minecraft
    output.mkdir(parents=True, exist_ok=True)
    args.server_compile_classpath = args.server_compile_classpath or output / "fabric-compile-classpath.txt"
    args.server_runtime_classpath = args.server_runtime_classpath or output / "fabric-runtime-classpath.txt"
    if args.services_only and not args.proxy: parser.error("--services-only requires --proxy")
    fixture, cp = build_server(args, output)
    if args.proxy:
        from proxy_run import run_proxy
        return run_proxy(args, output, fixture, cp)
    return 0 if args.prepare_only else run(args, output, fixture, cp)


if __name__ == "__main__":
    raise SystemExit(main())
