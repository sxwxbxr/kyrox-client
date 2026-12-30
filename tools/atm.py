"""Writes the java argument file that starts the instance copy like the launcher does, offline and with copied libraries.

usage: python tools/atm.py <launcher folder> <copied game folder> <self test parts> [NeoForge version] [Minecraft version] [LWJGL version]
"""
import json, shutil, sys
from pathlib import Path

launcher, game, parts = Path(sys.argv[1]), Path(sys.argv[2]).resolve(), sys.argv[3]
neoforge, mc, lwjgl = sys.argv[4:] + ['26.1.2.109', '26.1.2', '3.4.1'][len(sys.argv) - 4:]
libs = game.parent / 'run' / 'libraries'
metas = [json.loads((launcher / 'meta' / u / f'{v}.json').read_text('utf8'))
         for u, v in (('net.minecraft', mc), ('org.lwjgl3', lwjgl), ('net.neoforged', neoforge))]


def path(name):
    name, _, ext = name.partition('@')
    group, artifact, version, *classifier = name.split(':')
    return Path(*group.split('.'), artifact, version, '-'.join([artifact, version, *classifier]) + '.' + (ext or 'jar'))


def allowed(lib):
    ok = not lib.get('rules')
    for r in lib.get('rules', []):
        if 'os' not in r or r['os']['name'] in ('windows', 'windows-x86_64'):
            ok = r['action'] == 'allow'
    return ok


def copied(name):
    p = path(name)
    if not (libs / p).exists():
        (libs / p).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(launcher / 'libraries' / p, libs / p)
    return libs / p


chosen = {}
for meta in metas:
    for lib in filter(allowed, meta['libraries']):
        bits = lib['name'].split(':')
        chosen[(bits[0], bits[1], *bits[3:])] = lib['name']
classpath = [copied(n) for n in chosen.values()]
client = copied(metas[0]['mainJar']['name'])
files = [copied(l['name']) for l in metas[2]['mavenFiles']]
installer = next(f for f in files if f.name.endswith('installer.jar'))
# Patched client the launcher has made already.
for made in [*(launcher / 'libraries/net/neoforged').glob(f'**/*{mc}*'), *(launcher / 'libraries/net/minecraft/client').glob(f'{mc}-*/*'),
             *(launcher / 'libraries/net/neoforged/neoforge' / neoforge).glob('*')]:
    if made.is_file():
        to = libs / made.relative_to(launcher / 'libraries')
        if not to.exists():
            to.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(made, to)
values = {'auth_player_name': 'Testspieler', 'version_name': mc, 'game_directory': game, 'assets_root': launcher / 'assets',
          'assets_index_name': metas[0]['assetIndex']['id'], 'auth_uuid': '0' * 32, 'auth_access_token': '0', 'user_type': 'legacy', 'version_type': 'release'}
program = metas[2]['minecraftArguments']
args = ['-Xmx6G', '-XX:ActiveProcessorCount=8', *metas[0]['+jvmArgs'], f'-Dforgewrapper.librariesDir={libs}', f'-Dforgewrapper.installer={installer}',
        f'-Dforgewrapper.minecraft={client}', f'-Dkyrox.selftest={parts}', '-cp', ';'.join(map(str, [*classpath, client])), metas[2]['mainClass']]
for a in program.split():
    args.append(str(values[a[2:-1]]) if a.startswith('${') else a)
out = game / 'launch.args'
out.write_text('\n'.join('"' + a.replace('\\', '/') + '"' for a in args), 'utf8')
print(out, len(classpath), 'libraries')
