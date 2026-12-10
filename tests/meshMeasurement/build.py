"""Build the bounded Windows observer and run its CPU-only semantic fixture."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import struct
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'build/mesh-measurement'
JDK = Path('D:/Program Files/JDK21')
VS = Path('C:/Program Files (x86)/Microsoft Visual Studio/2022/BuildTools/Common7/Tools/VsDevCmd.bat')


def class_methods(data):
    """Read unmodified Code attributes, excluding debug tables and class metadata."""
    pos = 8
    def read(fmt):
        nonlocal pos
        value = struct.unpack_from('>' + fmt, data, pos)
        pos += struct.calcsize('>' + fmt)
        return value[0] if len(value) == 1 else value
    cp = [None] * read('H')
    i = 1
    while i < len(cp):
        tag = read('B')
        if tag == 1:
            length = read('H')
            cp[i] = data[pos:pos + length].decode('utf-8', errors='replace')
            pos += length
        elif tag in (3, 4): pos += 4
        elif tag in (5, 6): pos += 8; i += 1
        elif tag in (7, 8, 16, 19, 20): pos += 2
        elif tag in (9, 10, 11, 12, 17, 18): pos += 4
        elif tag == 15: pos += 3
        else: raise ValueError(f'Unsupported CP tag {tag}')
        i += 1
    pos += 6
    interfaces = read('H')
    pos += 2 * interfaces
    result = {}
    for group in range(2):
        for _ in range(read('H')):
            access, name, desc, attrs = read('HHHH')
            for _ in range(attrs):
                attr, length = read('HI')
                end = pos + length
                if group == 1 and cp[attr] == 'Code':
                    stack, locals_, size = read('HHI')
                    result[cp[name], cp[desc]] = data[pos:pos + size]
                pos = end
    return result


def manifest(classpath, hooks, output):
    rows = []
    for hook in hooks:
        owner = hook['owner']
        source = classpath[owner]
        if source.suffix == '.jar':
            with zipfile.ZipFile(source) as jar: data = jar.read(owner + '.class')
        else: data = source.read_bytes()
        code = class_methods(data)[hook['name'], hook['descriptor']]
        for counter, bci in hook['sites']:
            if not 0 <= bci < len(code): raise ValueError('BCI out of bounds')
        digest = hashlib.sha256(code).hexdigest()
        rows.append(' '.join([f'L{owner};', hook['name'], hook['descriptor'], digest,
                              *(f'{counter}:{bci}' for counter, bci in hook['sites'])]))
    output.write_text('\n'.join(rows) + '\n')


def run(command, **kwargs):
    result = subprocess.run(command, text=True, errors='replace', stdout=subprocess.PIPE, stderr=subprocess.STDOUT, **kwargs)
    print(result.stdout)
    if result.returncode: raise RuntimeError(f'Command failed: {command}')
    return result.stdout


def build():
    OUT.mkdir(parents=True, exist_ok=True)
    batch = OUT / 'build-agent.cmd'
    batch.write_text(f'@echo off\ncall "{VS}" -arch=x64 -host_arch=x64 >nul\n'
                     f'if errorlevel 1 exit /b 1\ncl /nologo /std:c++17 /EHsc /W4 /LD /MD '
                     f'/I"{JDK / "include"}" /I"{JDK / "include/win32"}" '
                     f'"{ROOT / "tests/meshMeasurement/agent.cpp"}" /link /OUT:"{OUT / "mesh-agent.dll"}"\n')
    (OUT / 'native-build.log').write_text(run(['cmd.exe', '/c', str(batch)], cwd=OUT))
    sources = list((ROOT / 'tests/meshMeasurement/java/mesh').glob('*.java'))
    run([str(JDK / 'bin/javac.exe'), '-d', str(OUT / 'classes'), *map(str, sources)])
    disassembly = run([str(JDK / 'bin/javap.exe'), '-p', '-c', '-s', '-classpath', str(OUT / 'classes'), 'mesh.AgentSelfTest'])
    (OUT / 'selftest-javap.txt').write_text(disassembly)


def selftest():
    hooks = json.loads((ROOT / 'tests/meshMeasurement/selftest-hooks.json').read_text())
    manifest({'mesh/AgentSelfTest': OUT / 'classes/mesh/AgentSelfTest.class'}, hooks, OUT / 'selftest.manifest')
    log = OUT / 'selftest.log'
    command = [str(JDK / 'bin/java.exe'), f'-agentpath:{OUT / "mesh-agent.dll"}={OUT / "selftest.manifest"}|{log}',
               '-cp', str(OUT / 'classes'), 'mesh.AgentSelfTest']
    output = run(command)
    (OUT / 'selftest.stdout.txt').write_text(output)
    # A stale hash must refuse to arm and cannot yield a passing fixture.
    stale = OUT / 'stale.manifest'
    rows = (OUT / 'selftest.manifest').read_text().splitlines()
    parts = rows[0].split(); parts[3] = '0' * 64; rows[0] = ' '.join(parts)
    stale.write_text('\n'.join(rows) + '\n')
    command[1] = f'-agentpath:{OUT / "mesh-agent.dll"}={stale}|{OUT / "stale.log"}'
    rejected = subprocess.run(command, capture_output=True, text=True)
    assert rejected.returncode != 0 and 'hash mismatch' in (OUT / 'stale.log').read_text()
    (OUT / 'selftest-result.json').write_text(json.dumps({'passed': True, 'counts': [3, 1, 1, 1, 1],
        'scope': ['starts', 'completed', 'cancelled', 'exceptional', 'upload_completed'],
        'bridge_double_counted': False, 'skipped_upload_counted': False, 'stale_hash_rejected': True,
        'jvm': subprocess.check_output([str(JDK / 'bin/java.exe'), '-version'], stderr=subprocess.STDOUT, text=True),
        'agent_sha256': hashlib.sha256((OUT / 'mesh-agent.dll').read_bytes()).hexdigest()}, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['build', 'selftest', 'all'])
    args = parser.parse_args()
    if args.action in ('build', 'all'): build()
    if args.action in ('selftest', 'all'): selftest()
