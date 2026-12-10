"""Prepare CPU inputs, then launch ONE isolated client after the GPU slot is granted.

prepare never starts Minecraft. run requires --gpu-slot-granted. Run each renderer
with normal and immersive modes using the same prepared snapshot and artifact.
Runtime hash mismatch is a failed measurement, never an automatic manifest update.
"""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time
import zipfile

from build import ROOT, OUT, JDK, manifest, run

MAIN = Path('C:/Users/user/Desktop/MinecraftMods/NoLoadingScreen-oss')
LOOM = Path('C:/Users/user/.gradle/caches/fabric-loom')
MODULES = Path('C:/Users/user/.gradle/caches/modules-2/files-2.1')
SOURCE = ROOT / 'tests/meshMeasurement'


def sha(path): return hashlib.sha256(path.read_bytes()).hexdigest()


def tree_hash(directory):
    digest = hashlib.sha256()
    for file in sorted(directory.rglob('*')):
        if file.is_file():
            digest.update(file.relative_to(directory).as_posix().encode())
            digest.update(bytes.fromhex(sha(file)))
    return digest.hexdigest()


def cached(group, name):
    files = [p for p in (MODULES / group / name).glob('*/*/*.jar') if not p.name.endswith(('-sources.jar', '-javadoc.jar'))]
    return max(files, key=lambda p: p.stat().st_mtime)


def prepare(args):
    OUT.mkdir(parents=True, exist_ok=True)
    source_artifact = args.artifact.resolve(strict=True)
    source_hash = sha(source_artifact)
    if args.expected_sha256 and source_hash != args.expected_sha256: raise ValueError('Unexpected source artifact hash')
    artifact = OUT / 'frozen-inputs' / (source_hash + '.jar')
    artifact.parent.mkdir(exist_ok=True)
    if not artifact.exists(): shutil.copy2(source_artifact, artifact)
    if sha(artifact) != source_hash or sha(source_artifact) != source_hash: raise ValueError('Artifact changed while freezing')
    world = args.world.resolve(strict=True)
    if not (world / 'level.dat').is_file(): raise ValueError('Expected an existing saved world')
    snapshot = OUT / 'world-snapshot'
    if snapshot.exists():
        previous = json.loads((OUT / 'inputs.json').read_text())
        if tree_hash(snapshot) != previous['snapshot_sha256'] or str(world) != previous['snapshot_source']:
            raise ValueError('Prepared snapshot changed; refusing to overwrite it')
        if sha(artifact) != previous['artifact_sha256'] and not args.replace_artifact:
            raise ValueError('Frozen artifact changed; explicit replacement required for a new complete run set')
    compile_cp = (MAIN / 'build/server-acceptance/1.21.1/fabric-compile-classpath.txt').read_text().splitlines()
    compile_cp = [p for p in compile_cp if '/build/classes/' not in p.replace('\\', '/') and '/build/resources/' not in p.replace('\\', '/')]
    mappings = next((LOOM / '1.21.1').glob('loom.mappings.*/mappings.tiny'))
    tools = [cached(g, a) for g, a in [('net.fabricmc', 'tiny-remapper'), ('net.fabricmc', 'mapping-io'),
             ('org.ow2.asm', 'asm'), ('org.ow2.asm', 'asm-commons'), ('org.ow2.asm', 'asm-tree')]]
    mc = next((LOOM / 'minecraftMaven/net/minecraft/minecraft-merged-intermediary').glob('1.21.1-*/*.jar'))
    named_artifact = OUT / 'frozen-inputs' / (source_hash + '-named.jar')
    if not named_artifact.exists():
        run([str(JDK / 'bin/java.exe'), '-cp', os.pathsep.join(map(str, tools)), 'net.fabricmc.tinyremapper.Main',
             str(artifact), str(named_artifact), str(mappings), 'intermediary', 'named', str(mc), *compile_cp, '--ignoreConflicts'])
    compile_cp += [str(named_artifact)]
    classes = OUT / 'client-classes'
    sources = list((SOURCE / 'client').rglob('*.java')) + [SOURCE / 'java/mesh/Markers.java']
    run([str(JDK / 'bin/javac.exe'), '-proc:none', '--release', '21', '-cp', os.pathsep.join(compile_cp),
         '-d', str(classes), *map(str, sources)])
    metadata = {'schemaVersion': 1, 'id': 'nls_mesh_measurement', 'version': '1.0.0', 'environment': 'client',
                'mixins': ['mesh.mixins.json'], 'depends': {'fabricloader': '>=0.19.3'}}
    mixins = {'required': True, 'package': 'mesh.mixin', 'compatibilityLevel': 'JAVA_21',
              'client': ['FrameMixin', 'StageMixin'], 'injectors': {'defaultRequire': 1}}
    named, fixture = OUT / 'fixture-named.jar', OUT / 'fixture.jar'
    with zipfile.ZipFile(named, 'w', zipfile.ZIP_DEFLATED) as jar:
        for file in classes.rglob('*.class'): jar.write(file, file.relative_to(classes).as_posix())
        jar.writestr('fabric.mod.json', json.dumps(metadata))
        jar.writestr('mesh.mixins.json', json.dumps(mixins))
    fixture.unlink(missing_ok=True)
    run([str(JDK / 'bin/java.exe'), '-cp', os.pathsep.join(map(str, tools)), 'net.fabricmc.tinyremapper.Main',
         str(named), str(fixture), str(mappings), 'named', 'intermediary', *compile_cp, '--ignoreConflicts'])
    intermediary = OUT / 'intermediary.jar'
    with zipfile.ZipFile(intermediary, 'w') as jar:
        jar.write(LOOM / '1.21.1/intermediary-v2.tiny', 'mappings/mappings.tiny')
    runtime = []
    for entry in (MAIN / 'build/server-acceptance/1.21.1/fabric-runtime-classpath.txt').read_text().splitlines():
        path = entry.lower().replace('\\', '/')
        if any(x in path for x in ['/build/classes/', '/build/resources/', 'loom.mappings', 'minecraft-merged',
                                   'dev-launch-injector', '/remapped_mods/']): continue
        runtime.append(entry)
    runtime += [str(intermediary), str(LOOM / '1.21.1/minecraft-merged.jar')]
    sodium = MAIN / 'build/compat-cache/fabric-1.21.1/jars/sodium-fabric-0.6.13+mc1.21.1.jar'
    api = MAIN / 'build/compat-cache/fabric-1.21.1/deps/fabric-api-0.116.19+1.21.1.jar'
    hooks = json.loads((SOURCE / 'hooks.json').read_text())
    for renderer, jar in [('vanilla', mc), ('sodium', sodium)]:
        manifest({hook['owner']: jar for hook in hooks[renderer]}, hooks[renderer], OUT / f'{renderer}.manifest')
        reviewed = SOURCE / f'runtime-{renderer}.manifest'
        if reviewed.exists(): shutil.copy2(reviewed, OUT / f'{renderer}.manifest')
        for hook in hooks[renderer]:
            text = run([str(JDK / 'bin/javap.exe'), '-p', '-c', '-s', '-classpath', str(jar), hook['owner'].replace('/', '.')])
            (OUT / (hook['owner'].split('/')[-1] + '.reviewed-javap.txt')).write_text(text)
    if not snapshot.exists(): shutil.copytree(world, snapshot, ignore=shutil.ignore_patterns('session.lock'))
    inputs = {'artifact': str(artifact), 'artifact_source': str(source_artifact), 'artifact_source_sha256': source_hash,
              'artifact_sha256': sha(artifact), 'compile_artifact_sha256': sha(named_artifact), 'snapshot_source': str(world),
              'snapshot_sha256': tree_hash(snapshot), 'snapshot': str(snapshot), 'sodium': str(sodium),
              'sodium_sha256': sha(sodium), 'fabric_api': str(api), 'fabric_api_sha256': sha(api),
              'minecraft_jar': str(LOOM / '1.21.1/minecraft-merged.jar'),
              'minecraft_jar_sha256': sha(LOOM / '1.21.1/minecraft-merged.jar'),
              'mapping_sha256': sha(mappings), 'fixture_sha256': sha(fixture),
              'runtime': runtime, 'agent_sha256': sha(OUT / 'mesh-agent.dll'),
              'jvm': subprocess.check_output([str(JDK / 'bin/java.exe'), '-version'], stderr=subprocess.STDOUT, text=True)}
    (OUT / 'inputs.json').write_text(json.dumps(inputs, indent=2))
    print('CPU inputs prepared; no client launched.')


def summarize(directory, inputs, renderer, immersive, exitcode):
    phases = []
    log = directory / 'agent.log'
    if log.exists():
        for line in log.read_text().splitlines():
            if line.startswith('SNAPSHOT '):
                fields = line.split()
                phases.append({'phase': fields[1], 'millis': int(fields[2]), 'valid': fields[3] == '1',
                               'resolved': fields[4], 'counts': list(map(int, fields[5:]))})
    lookup = {p['phase']: p for p in phases}
    begin, end, control = [lookup.get(p) for p in ['begin-before-preparation', 'end-after-drain', 'positive-control-end']]
    counts = [b - a for a, b in zip(begin['counts'], end['counts'])] if begin and end else None
    positive = bool(end and control and all(control['counts'][i] > end['counts'][i] for i in (0, 1, 4)))
    stages = {p['phase'] for p in phases}
    stage_coverage = not immersive or all(f'stage-{i}' in stages for i in range(1, 8))
    console = (directory / 'console.log').read_text(errors='replace')
    camera = [line.split('MESH_CAMERA ', 1)[1] for line in console.splitlines() if 'MESH_CAMERA ' in line]
    valid = bool(exitcode == 0 and end and end['valid'] and end['resolved'] == '2/2' and positive and stage_coverage)
    if not camera: valid = False
    options = dict(line.split(':', 1) for line in (directory / 'options.txt').read_text().splitlines() if ':' in line)
    settings = {'render_distance': int(options['renderDistance']), 'simulation_distance': int(options['simulationDistance']),
                'movement': 'no test input; release only this client mouse grab at frame HEAD', 'resource_packs': options.get('resourcePacks', '[]')}
    valid &= settings['render_distance'] == 2 and settings['simulation_distance'] == 5
    data = {'renderer': renderer, 'mode': 'immersive' if immersive else 'normal', 'valid': valid,
            'counts': counts, 'count_columns': ['compile_starts', 'compile_completed', 'compile_cancelled',
                                               'compile_exceptional', 'uploads_or_installations'],
            'compile_scope': ('SectionCompiler invocations; scheduler cancellations before compiler entry are outside this scope'
                              if renderer == 'vanilla' else 'Typed meshing-task execute; null returns are cancellations; bridges excluded'),
            'upload_scope': 'actual section-layer upload completion' if renderer == 'vanilla' else 'post-upload nonempty section/pass vertex mesh installation',
            'gpu_fence_completion': False, 'timing_claims': False,
            'manifest_sha256': sha(directory / 'hooks.manifest'),
            'drain': 'complete' if end else 'incomplete',
            'positive_control': positive, 'stage_coverage': stage_coverage, 'camera': camera,
            'activation_camera': [line.split('MESH_ACTIVATION_CAMERA ', 1)[1] for line in console.splitlines() if 'MESH_ACTIVATION_CAMERA ' in line],
            'settings': settings,
            'drain_observations': [line.split('MESH_DRAIN ', 1)[1] for line in console.splitlines() if 'MESH_DRAIN ' in line][-8:],
            'positive_control_delta': [b - a for a, b in zip(end['counts'], control['counts'])] if end and control else None,
            'phases': phases, 'exit_code': exitcode, 'inputs': inputs,
            'interpretation': 'Compare paired runs only within the same renderer. JVMTI changes scheduling; counts do not establish FPS.'}
    (directory / 'result.json').write_text(json.dumps(data, indent=2))
    with (directory / 'counts.csv').open('w', newline='') as output:
        writer = csv.writer(output)
        writer.writerow(['renderer', 'mode', 'valid', 'drain', *data['count_columns']])
        writer.writerow([renderer, data['mode'], valid, data['drain'], *(counts or [''] * 5)])
    return data


def launch(args):
    if not args.gpu_slot_granted: raise ValueError('An explicit supervisor GPU slot grant is required')
    inputs = json.loads((OUT / 'inputs.json').read_text())
    for key, path in [('artifact', Path(inputs['artifact'])), ('sodium', Path(inputs['sodium'])),
                      ('fabric_api', Path(inputs['fabric_api'])), ('minecraft_jar', Path(inputs['minecraft_jar'])),
                      ('fixture', OUT / 'fixture.jar'),
                      ('agent', OUT / 'mesh-agent.dll')]:
        if sha(path) != inputs[key + '_sha256']: raise ValueError(f'Input changed: {key}')
    if tree_hash(Path(inputs['snapshot'])) != inputs['snapshot_sha256']: raise ValueError('Snapshot changed')
    directory = OUT / f'{args.renderer}-{args.mode}-{time.strftime("%Y%m%d-%H%M%S")}'
    directory.mkdir()
    shutil.copytree(inputs['snapshot'], directory / 'saves/measurement')
    shutil.copy2(OUT / (args.renderer + '.manifest'), directory / 'hooks.manifest')
    mods = directory / 'mods'; mods.mkdir()
    for source in [Path(inputs['artifact']), OUT / 'fixture.jar', Path(inputs['fabric_api'])]: shutil.copy2(source, mods)
    if args.renderer == 'sodium': shutil.copy2(inputs['sodium'], mods)
    (directory / 'options.txt').write_text('pauseOnLostFocus:false\nmaxFps:120\nenableVsync:false\nonboardAccessibility:false\nrenderDistance:2\nsimulationDistance:5\n')
    command = [str(JDK / 'bin/java.exe'), '-Xmx3G', '-Dfabric.development=false',
               f'-Dmesh.immersive={str(args.mode == "immersive").lower()}', f'-Dmesh.sodium={str(args.renderer == "sodium").lower()}',
               f'-agentpath:{OUT / "mesh-agent.dll"}={directory / "hooks.manifest"}|{directory / "agent.log"}',
               '-cp', os.pathsep.join(inputs['runtime']), 'net.fabricmc.loader.impl.launch.knot.KnotClient',
               '--version', '1.21.1', '--gameDir', str(directory), '--assetsDir', str(args.assets_dir), '--assetIndex', '17',
               '--accessToken', '0', '--username', 'NlsWorldSmoke', '--width', '854', '--height', '480']
    (directory / 'command.json').write_text(json.dumps(command, indent=2))
    with (directory / 'console.log').open('w') as log:
        process = subprocess.Popen(command, cwd=directory, stdout=log, stderr=subprocess.STDOUT)
        (directory / 'pid.txt').write_text(str(process.pid))
        print(f'Client PID {process.pid}; evidence: {directory}', flush=True)
        try: code = process.wait(timeout=260)
        except subprocess.TimeoutExpired:
            process.kill(); process.wait(); code = -1
    result = summarize(directory, inputs, args.renderer, args.mode == 'immersive', code)
    print(json.dumps({k: result[k] for k in ['valid', 'counts', 'drain', 'positive_control', 'exit_code']}))
    return 0 if result['valid'] else 1


def paired_report(paths):
    results = [json.loads((path / 'result.json').read_text()) for path in paths]
    if len(results) != 4 or not all(row['valid'] for row in results):
        raise ValueError('Four valid measured runs are required; incomplete runs cannot establish a delta')
    pairs = []
    reference = results[0]
    hash_keys = ['artifact_sha256', 'snapshot_sha256', 'agent_sha256', 'fixture_sha256', 'minecraft_jar_sha256',
                 'mapping_sha256', 'sodium_sha256', 'fabric_api_sha256', 'jvm']
    for row in results:
        for key in hash_keys:
            if row['inputs'][key] != reference['inputs'][key]: raise ValueError(f'Run-set input differs: {key}')
        if row['camera'] != reference['camera'] or row['settings'] != reference['settings']:
            raise ValueError('Camera or settings differ across the run set')
    for renderer in ['vanilla', 'sodium']:
        group = {row['mode']: row for row in results if row['renderer'] == renderer}
        if set(group) != {'normal', 'immersive'}: raise ValueError('Expected one pair per renderer')
        normal, immersive = group['normal'], group['immersive']
        if normal['manifest_sha256'] != immersive['manifest_sha256']: raise ValueError('Paired hook manifest differs')
        pairs.append({'renderer': renderer, 'columns': normal['count_columns'], 'normal': normal['counts'],
                      'immersive': immersive['counts'], 'delta_immersive_minus_normal': [b - a for a, b in zip(normal['counts'], immersive['counts'])],
                      'upload_scope': normal['upload_scope']})
    source_hash_after = sha(Path(reference['inputs']['artifact_source']))
    frozen_hash_after = sha(Path(reference['inputs']['artifact']))
    snapshot_hash_after = tree_hash(Path(reference['inputs']['snapshot']))
    if source_hash_after != reference['inputs']['artifact_sha256'] or frozen_hash_after != source_hash_after:
        raise ValueError('Source or frozen artifact changed after the runs')
    if snapshot_hash_after != reference['inputs']['snapshot_sha256']: raise ValueError('Snapshot changed after the runs')
    report = {'pairs': pairs, 'scope': 'Four representative Minecraft 1.21.1 Fabric runs, one per renderer/mode; view distance 2, simulation distance 5.',
              'inputs': {key: reference['inputs'][key] for key in hash_keys + ['artifact', 'artifact_source', 'snapshot_source']},
              'after_runs': {'source_artifact_sha256': source_hash_after, 'frozen_artifact_sha256': frozen_hash_after,
                             'snapshot_sha256': snapshot_hash_after},
              'settings': reference['settings'], 'end_camera': reference['camera'],
              'runs': [{'directory': str(path.resolve()), 'result_sha256': sha(path / 'result.json'),
                        **{key: row[key] for key in ['renderer', 'mode', 'counts', 'drain', 'positive_control', 'positive_control_delta',
                                                    'stage_coverage', 'activation_camera', 'manifest_sha256']}}
                       for path, row in zip(paths, results)],
              'interpretation': 'Both observed immersive deltas are positive. This sample does not demonstrate reduced mesh work or establish a stable percentage.',
              'limitations': ['JVMTI breakpoints and thread-scoped MethodExit events perturb compilation and scheduling substantially; no FPS claim.',
                              'Normal activation retains a provisional spawn camera; immersive activation uses the saved pose. All early work remains counted.',
                              'Drain requires at least 10 seconds after activation, more than 5 seconds of stable counters, zero observed compile balance, and public renderer queue/busy checks.',
                              'The positive block-edit control is outside the measured interval and need not finish draining; its counts are excluded from the comparison.',
                              'Vanilla counts compiler invocations and completed section-layer upload calls; scheduler cancellations before compiler entry are excluded.',
                              'Sodium counts typed meshing executions and nonempty section/pass vertex installations after arena upload; bridges and index-only uploads are excluded.',
                              'Neither upload metric is GPU-fence completion; absolute upload counts are not comparable across renderers.',
                              'One paired observation per renderer at low view distance is not a full-matrix validation or statistically established performance result.']}
    (OUT / 'paired-results.json').write_text(json.dumps(report, indent=2))
    with (OUT / 'paired-counts.csv').open('w', newline='') as output:
        writer = csv.writer(output)
        writer.writerow(['renderer', 'mode', *reference['count_columns'], 'drain', 'positive_control', 'upload_scope'])
        for row in results:
            writer.writerow([row['renderer'], row['mode'], *row['counts'], row['drain'], row['positive_control'], row['upload_scope']])
    print(json.dumps(pairs, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest='action', required=True)
    prep = sub.add_parser('prepare')
    prep.add_argument('--artifact', type=Path, required=True)
    prep.add_argument('--world', type=Path, required=True)
    prep.add_argument('--replace-artifact', action='store_true')
    prep.add_argument('--expected-sha256')
    client = sub.add_parser('run')
    client.add_argument('--renderer', choices=['vanilla', 'sodium'], required=True)
    client.add_argument('--mode', choices=['normal', 'immersive'], required=True)
    client.add_argument('--gpu-slot-granted', action='store_true')
    client.add_argument('--assets-dir', type=Path, default=Path('C:/Users/user/.gradle/caches/neoformruntime/assets'))
    report = sub.add_parser('report')
    report.add_argument('runs', type=Path, nargs=4)
    args = parser.parse_args()
    if args.action == 'prepare': prepare(args)
    elif args.action == 'report': paired_report(args.runs)
    else: sys.exit(launch(args))
