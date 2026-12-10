"""Velocity backend-transfer runner. Imported only by run.py --proxy.

Pinned official distribution, public-API plugin, two isolated Fabric servers.
--services-only starts and checks services without opening a graphical client.
"""
import json
import os
from pathlib import Path
import shutil
import subprocess
import time
import urllib.request
import zipfile
from contextlib import ExitStack

from run import ROOT, SOURCE, java_tool, digest, control, unexpected_nls_failures
from proxy_evidence import inspect_evidence

VERSION = "3.4.0-SNAPSHOT"
BUILD = 563
SHA256 = "fe53021f3168322cb6cb68f78699866fd098df3c306e4359847a10b0d02689ef"
URL = f"https://fill-data.papermc.io/v1/objects/{SHA256}/velocity-{VERSION}-{BUILD}.jar"
API = f"https://fill.papermc.io/v3/projects/velocity/versions/{VERSION}/builds/{BUILD}"


def download(url, destination):
    request = urllib.request.Request(url, headers={"User-Agent": "NLSAcceptance/1.0 (local integration test)"})
    with urllib.request.urlopen(request, timeout=60) as response:
        destination.write_bytes(response.read())


def prepare(args, output):
    work = ROOT / "build/proxy-acceptance"
    work.mkdir(parents=True, exist_ok=True)
    jar = work / f"velocity-{VERSION}-{BUILD}.jar"
    if not jar.exists(): download(URL + "?download=1", jar)
    if digest(jar) != SHA256: raise ValueError("Velocity checksum differs from pinned official distribution")
    metadata = work / "velocity-build.json"
    if not metadata.exists(): download(API, metadata)
    build = json.loads(metadata.read_text())
    if build["id"] != BUILD or build["downloads"]["server:default"]["checksums"]["sha256"] != SHA256:
        raise ValueError("Official API metadata differs from pinned distribution")
    # The official distribution includes its public API and compile dependencies.
    plugin_work = output / "proxy-fixture"
    plugin_work.mkdir(parents=True, exist_ok=True)
    classes = plugin_work / "classes"
    classes.mkdir(exist_ok=True)
    subprocess.run([java_tool(args.java_home, "javac"), "--release", "21", "-proc:none", "-cp", str(jar),
                    "-d", str(classes), str(SOURCE / "proxy/ProxyControl.java")], check=True)
    plugin = plugin_work / "proxy-controller.jar"
    with zipfile.ZipFile(plugin, "w", zipfile.ZIP_DEFLATED) as archive:
        for file in classes.rglob("*.class"): archive.write(file, file.relative_to(classes).as_posix())
        archive.writestr("velocity-plugin.json", json.dumps({"id": "nls_acceptance", "name": "NLS acceptance",
            "version": "1.0", "main": "io.github.bingkkni.noloadingscreen.proxy.ProxyControl", "authors": []}))
    provenance = {"version": VERSION, "build": BUILD, "sha256": SHA256, "source": URL,
                  "api": API, "commits": build["commits"], "pluginSha256": digest(plugin),
                  "apiSource": "https://github.com/PaperMC/Velocity/tree/" + build["commits"][0]["sha"] + "/api"}
    (plugin_work / "provenance.json").write_text(json.dumps(provenance, indent=2))
    return jar, plugin, provenance


def wait_ready(process, port, log):
    deadline = time.monotonic() + 180
    while time.monotonic() < deadline:
        if process.poll() is not None: raise RuntimeError("Service exited: " + str(log))
        try:
            if control(port, "PING") == "OK READY": return
        except OSError: pass
        time.sleep(.5)
    raise TimeoutError("Service readiness: " + str(log))


def run_proxy(args, output, fixture, server_cp):
    proxy_jar, plugin, provenance = prepare(args, output)
    if args.prepare_only: return 0
    release = args.artifact.resolve(strict=True)
    java = java_tool(args.java_home, "java")
    version = subprocess.check_output([java, "-version"], stderr=subprocess.STDOUT, text=True)
    if not ('version "21' in version or 'openjdk 21' in version): raise ValueError(version)
    run_dir = output / ("proxy-" + time.strftime("%Y%m%d-%H%M%S"))
    run_dir.mkdir()
    harness = run_dir / "harness"
    harness.mkdir()
    for name in ("run.py", "proxy_run.py", "proxy_evidence.py"):
        shutil.copy2(SOURCE / name, harness / name)
    sha = digest(release)
    artifact = run_dir / release.name
    shutil.copy2(release, artifact)
    copied_fixture = run_dir / "server-controller.jar"
    shutil.copy2(fixture, copied_fixture)
    fixture = copied_fixture
    (run_dir / "proxy-provenance.json").write_text(json.dumps(provenance, indent=2))
    result = {"minecraft": args.minecraft, "sourceArtifact": str(release), "artifact": str(artifact), "sha256": sha,
              "proxy": provenance, "java": version, "coverage": "real Velocity backend transfer / two Fabric dedicated servers",
              "runDirectory": str(run_dir), "passed": False, "servicesOnly": args.services_only}
    processes, commands = [], {}
    ports = {}
    # Reserve distinct ports together to avoid duplicate ephemeral choices.
    import socket
    with ExitStack() as sockets:
        for name in ("a", "b", "proxy", "backend.a.ctrl", "backend.b.ctrl", "proxy.ctrl"):
            sock = sockets.enter_context(socket.socket())
            sock.bind(("127.0.0.1", 0)); ports[name] = sock.getsockname()[1]
    try:
        with ExitStack() as logs:
            for name in ("a", "b"):
                directory = run_dir / ("backend-" + name); directory.mkdir()
                (directory / "eula.txt").write_text("eula=true\n")
                (directory / "server.properties").write_text(f"online-mode=false\nserver-ip=127.0.0.1\nserver-port={ports[name]}\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\nview-distance=4\nsimulation-distance=4\nenforce-secure-profile=false\nmotd=NLS_BACKEND_{name}\n")
                cmd = [java, "-Xmx1G", "-Dfile.encoding=UTF-8", f"-Dnls.server.ctrlPort={ports['backend.'+name+'.ctrl']}",
                       f"-Dnls.server.identity={name}", f"-Dfabric.addMods={fixture}", "-cp", server_cp,
                       "net.fabricmc.loader.impl.launch.knot.KnotServer", "--nogui"]
                commands[name] = cmd
                log = directory / "stdout.log"
                process = subprocess.Popen(cmd, cwd=directory, stdout=logs.enter_context(log.open("w", encoding="utf-8")), stderr=subprocess.STDOUT)
                processes.append((process, ports['backend.'+name+'.ctrl']))
                wait_ready(process, processes[-1][1], log)
            directory = run_dir / "proxy"; (directory / "plugins").mkdir(parents=True)
            shutil.copy2(plugin, directory / "plugins" / plugin.name)
            shutil.copy2(proxy_jar, directory / proxy_jar.name)
            (directory / "velocity.toml").write_text(f'''config-version = "2.7"
bind = "127.0.0.1:{ports['proxy']}"
motd = "NLS acceptance"
show-max-players = 4
online-mode = false
force-key-authentication = false
player-info-forwarding-mode = "NONE"
announce-forge = true
[servers]
a = "127.0.0.1:{ports['a']}"
b = "127.0.0.1:{ports['b']}"
try = ["a"]
[forced-hosts]
[advanced]
login-ratelimit = 0
failover-on-unexpected-server-disconnect = false
read-timeout = 60000
''')
            cmd = [java, "-Xmx512M", f"-Dnls.proxy.ctrlPort={ports['proxy.ctrl']}", "-jar", str(directory / proxy_jar.name)]
            commands["proxy"] = cmd
            log = directory / "stdout.log"
            process = subprocess.Popen(cmd, cwd=directory, stdin=subprocess.DEVNULL,
                stdout=logs.enter_context(log.open("w", encoding="utf-8")), stderr=subprocess.STDOUT)
            processes.append((process, ports["proxy.ctrl"]))
            wait_ready(process, ports["proxy.ctrl"], log)
            result["servicesReady"] = True
            if not args.services_only:
                launch = json.loads((output / "client-launch.json").read_text())
                if Path(launch["artifact"]).resolve() != release: raise ValueError("Client metadata release path mismatch")
                directory = run_dir / "client"; (directory / "config").mkdir(parents=True)
                (directory / "config/fml.toml").write_text("earlyWindowControl=false\n")
                (directory / "config/neoforge-client.toml").write_text("enableB3DValidationLayer=false\n")
                (directory / "options.txt").write_text("pauseOnLostFocus:false\nmaxFps:60\nenableVsync:false\nonboardAccessibility:false\nrenderDistance:4\nsimulationDistance:4\n")
                arguments = [v.strip('"') for v in launch["args"]]
                for option in ("--gameDir", "--accessToken", "--username", "--width", "--height"):
                    while option in arguments:
                        i = arguments.index(option); del arguments[i:i+2]
                vm = [v.strip('"') for v in launch["jvmArgs"]]
                mod_entries = []
                for index, entry in enumerate(launch["modClasses"].split(os.pathsep)):
                    mod_id, path = entry.split("%%", 1)
                    if mod_id == "noloadingscreen":
                        copied = artifact
                    else:
                        source = Path(path)
                        copied = run_dir / "client-fixture" / str(index)
                        if source.is_dir(): shutil.copytree(source, copied)
                        elif source.is_file():
                            copied.parent.mkdir(parents=True, exist_ok=True)
                            shutil.copy2(source, copied)
                        else: raise FileNotFoundError(source)
                    mod_entries.append(mod_id + "%%" + str(copied))
                mod_classes = os.pathsep.join(mod_entries)
                if str(artifact) not in mod_classes: raise ValueError("Copied artifact absent from MOD_CLASSES")
                cmd = [java, "-Xmx3G", *vm, "-Dfile.encoding=UTF-8", "-Djava.awt.headless=false", "-Dnls.proxy.enabled=true",
                       f"-Dnls.server.port={ports['proxy']}", f"-Dnls.acceptance.artifact={artifact}", f"-Dnls.acceptance.sha256={sha}",
                       *[f"-Dnls.{name}.ctrlPort={ports[name+'.ctrl']}" for name in ("proxy", "backend.a", "backend.b")],
                       "-cp", os.pathsep.join(launch["classpath"]), launch["mainClass"], *arguments,
                       "--gameDir", str(directory), "--accessToken", "0", "--username", "NlsAcceptance", "--width", "854", "--height", "480"]
                commands["client"] = cmd; commands["MOD_CLASSES"] = mod_classes
                (run_dir / "commands.json").write_text(json.dumps(commands, indent=2))
                log = directory / "stdout.log"
                client = subprocess.run(cmd, cwd=directory, env=dict(os.environ, MOD_CLASSES=mod_classes),
                    stdout=logs.enter_context(log.open("w", encoding="utf-8")), stderr=subprocess.STDOUT, timeout=480)
                result["exitCode"] = client.returncode
                failures = directory / "failures.tsv"
                result["behaviorFailures"] = failures.read_text().splitlines() if failures.exists() else []
                text = log.read_text(encoding="utf-8", errors="replace")
                result["unexpectedNlsFailures"] = unexpected_nls_failures(text)
                result["passed"] = (client.returncode == 0 and (directory / "result.txt").exists()
                    and not result["unexpectedNlsFailures"] and digest(artifact) == sha and digest(release) == sha)
    except Exception as error:
        result["error"] = str(error)
    finally:
        for process, port in reversed(processes):
            try: control(port, "STOP")
            except OSError: pass
            try: process.wait(timeout=15)
            except subprocess.TimeoutExpired: process.kill(); process.wait()
        if not args.services_only:
            evidence = inspect_evidence(run_dir)
            (run_dir / "transfer-evidence.json").write_text(json.dumps(evidence, indent=2))
            result["evidenceChecks"] = evidence["checks"]
            result["passed"] = result["passed"] and evidence["passed"]
        (run_dir / "commands.json").write_text(json.dumps(commands, indent=2))
        result["files"] = {str(p.relative_to(run_dir)): digest(p) for p in run_dir.rglob("*") if p.is_file()}
        (run_dir / "result.json").write_text(json.dumps(result, indent=2))
        (output / "latest-proxy-result.json").write_text(json.dumps(result, indent=2))
    print(json.dumps({k:v for k,v in result.items() if k != 'files'}, indent=2))
    return 0 if result["passed"] or (args.services_only and result.get("servicesReady") and "error" not in result) else 1
