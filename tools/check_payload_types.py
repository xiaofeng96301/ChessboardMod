"""Offline javac type check against the patched game jar; not a network runtime test."""
from pathlib import Path
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
version = next(line.split('=', 1)[1].strip() for line in (root/'gradle.properties').read_text().splitlines()
               if line.startswith('neo_version='))
game = root / f'build/moddev/artifacts/minecraft-patched-{version}.jar'
cache = Path(os.environ.get('GRADLE_USER_HOME', Path.home()/'.gradle')) / 'caches/modules-2/files-2.1'
if not game.is_file():
    raise SystemExit(f'Missing patched game artifact: {game}')

def artifacts(group, name):
    folder = cache/group/name
    return {p.parent.parent.name:p for p in sorted(folder.glob('*/*/*.jar'))
            if p.name == f'{name}-{p.parent.parent.name}.jar'}

buffers = artifacts('io.netty','netty-buffer')
common = artifacts('io.netty','netty-common')
dfu = artifacts('com.mojang','datafixerupper')
versions = buffers.keys() & common.keys()
if not versions or not dfu:
    raise SystemExit('Missing matching Netty buffer/common pair or DataFixerUpper in ' + str(cache))

def key(version):
    return tuple(int(n) for n in version.split('.') if n.isdigit())

netty = max(sorted(versions), key=key)
libs = [game, buffers[netty], common[netty], dfu[max(dfu, key=key)]]
sources = sorted((root/'src/main/java/com/chessboard/network').glob('*Payload.java'))
with tempfile.TemporaryDirectory(dir=root/'build') as out:
    subprocess.run(['javac', '-encoding', 'UTF-8', '-proc:none', '-classpath', os.pathsep.join(map(str, libs)),
                    '-d', out, *sources], check=True)
    print(f'PASS {len(sources)} payload types:', ', '.join(p.name for p in libs))
