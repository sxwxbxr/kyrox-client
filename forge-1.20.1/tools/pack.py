"""Makes a test copy of a Prism pack (Forge 1.20.1) and the java argument file that starts it, offline.

The instance and the launcher are only read. The copy gets the self test build of the mod and the hidden window helper.
usage: python forge-1.20.1/tools/pack.py <PrismLauncher folder> <instance name> <target folder> <self test parts> [heap in GB]
"""
import json, shutil, sys
from pathlib import Path

launcher, instance, target, parts = Path(sys.argv[1]), sys.argv[2], Path(sys.argv[3]).resolve(), sys.argv[4]
heap = sys.argv[5] if len(sys.argv) > 5 else '8'
module = Path(__file__).resolve().parent.parent
game, libs = target / 'game', target / 'libraries'
source = launcher / 'instances' / instance / 'minecraft'
if not source.is_dir():
    source = source.with_name('.minecraft')
if not source.is_dir():
    sys.exit(f'no game folder in {launcher / "instances" / instance}')
if target.is_relative_to(launcher.resolve()):
    sys.exit('the target must not be inside the launcher folder')

# An existing copy is kept, so that a second run does not copy a gigabyte again.
if not game.exists():
    shutil.copytree(source, game, ignore=shutil.ignore_patterns('saves', 'logs', 'crash-reports', 'screenshots', 'backups', '.mixin.out'))
mods = game / 'mods'
for old in [*mods.glob('hausclient*.jar'), *mods.glob('hiddenwindow*.jar')]:
    old.unlink()
for pattern in ('hausclient-*-selftest.jar', 'hiddenwindow-*.jar'):
    built = list((module / 'build' / 'libs').glob(pattern))
    if len(built) != 1:
        sys.exit(f'expected one {pattern} in build/libs, found {len(built)}; run the build first')
    shutil.copy2(built[0], mods)
if not list(mods.glob('*baritone*.jar')):
    shutil.copy2(module.parent / 'libs' / 'baritone-api-forge-1.10.1.jar', mods)
    print('pack has no Baritone, added the one from libs/')

metas = [json.loads((launcher / 'meta' / u / f'{v}.json').read_text('utf8'))
         for u, v in (('net.minecraft', '1.20.1'), ('org.lwjgl3', '3.3.1'), ('net.minecraftforge', '47.4.20'))]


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


def copy(relative):
    to = libs / relative
    if not to.exists():
        to.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(launcher / 'libraries' / relative, to)
    return to


chosen = {}
for meta in metas:
    for lib in filter(allowed, meta['libraries']):
        bits = lib['name'].split(':')
        chosen[(bits[0], bits[1], *bits[3:])] = lib['name']
classpath = [copy(path(n)) for n in chosen.values()]
client = copy(path(metas[0]['mainJar']['name']))
files = [copy(path(l['name'])) for l in metas[2]['mavenFiles']]
installer = next(f for f in files if f.name.endswith('installer.jar'))
# What the launcher's first start of this Forge version has made already.
for pattern in ('net/minecraft/client/1.20.1*/*', 'de/oceanlabs/mcp/mcp_config/1.20.1*/*', 'net/minecraftforge/forge/1.20.1-47.4.20/*'):
    for made in (launcher / 'libraries').glob(pattern):
        copy(made.relative_to(launcher / 'libraries'))

values = {'auth_player_name': 'Testspieler', 'version_name': '1.20.1', 'game_directory': game, 'assets_root': launcher / 'assets',
          'assets_index_name': metas[0]['assetIndex']['id'], 'auth_uuid': '0' * 32, 'auth_access_token': '0', 'user_type': 'legacy', 'version_type': 'release'}
args = [f'-Xmx{heap}G', '-XX:ActiveProcessorCount=8', *metas[0].get('+jvmArgs', []), f'-Dforgewrapper.librariesDir={libs}',
        f'-Dforgewrapper.installer={installer}', f'-Dforgewrapper.minecraft={client}', f'-Dhausclient.selftest={parts}',
        '-cp', ';'.join(map(str, [*classpath, client])), metas[2]['mainClass']]
for a in metas[2]['minecraftArguments'].split():
    args.append(str(values[a[2:-1]]) if a.startswith('${') else a)
(game / 'launch.args').write_text('\n'.join('"' + a.replace('\\', '/') + '"' for a in args), 'utf8')
print(game / 'launch.args', len(classpath), 'libraries')
