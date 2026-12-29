"""Makes a silent test copy of a Prism pack (Forge 1.12.2) and the java argument file that starts it, offline.

The instance and the launcher are only read.
usage: python forge-1.12.2/pack.py <PrismLauncher folder> <instance name> <target folder> <self test parts> [baritone jar or -]
"""
import json, re, shutil, sys, zipfile
from pathlib import Path

launcher, instance, target, parts = Path(sys.argv[1]), sys.argv[2], Path(sys.argv[3]).resolve(), sys.argv[4]
module = Path(__file__).resolve().parent
baritone = sys.argv[5] if len(sys.argv) > 5 else str(module / 'libs' / 'baritone-api-forge-1.2.19.jar')
if target.is_relative_to(launcher.resolve()):
    sys.exit('the target must not be inside the launcher folder')
game, libs, natives = target / 'game', target / 'libraries', target / 'natives'
# An existing copy is kept, so that a second run does not copy the pack again.
if not game.exists():
    shutil.copytree(launcher / 'instances' / instance / 'minecraft', game, ignore=shutil.ignore_patterns('saves', 'logs', 'crash-reports', 'screenshots'))
mods = game / 'mods'
for old in [*mods.glob('hausclient*.jar'), *mods.glob('baritone*.jar')]:
    old.unlink()
# Mod Director opens a window that offers OptiFine for download, itlt may open one with warnings.
for name in ('*mod-director*.jar', 'itlt*.jar'):
    for jar in mods.glob(name):
        (target / 'entfernt').mkdir(exist_ok=True)
        jar.rename(target / 'entfernt' / jar.name)
built = module / 'build' / 'libs' / 'hausclient-forge-1.12.2-0.1.0'
for jar in (f'{built}.jar', f'{built}-selftest.jar', *([] if baritone == '-' else [baritone])):
    shutil.copy2(jar, mods)

metas = [json.loads((launcher / 'meta' / u / f'{v}.json').read_text('utf8'))
         for u, v in (('net.minecraft', '1.12.2'), ('org.lwjgl', '2.9.4-nightly-20150209'), ('net.minecraftforge', '14.23.5.2860'))]


def copied(name, classifier=None):
    group, artifact, version, *rest = name.split(':')
    rest += [classifier] if classifier else []
    p = Path(*group.split('.'), artifact, version, '-'.join([artifact, version, *rest]) + '.jar')
    if not (libs / p).exists():
        (libs / p).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(launcher / 'libraries' / p, libs / p)
    return libs / p


def allowed(lib):
    ok = not lib.get('rules')
    for r in lib.get('rules', []):
        if 'os' not in r or r['os']['name'].startswith('windows') and 'arm' not in r['os']['name']:
            ok = r['action'] == 'allow'
    return ok


chosen = {}
natives.mkdir(parents=True, exist_ok=True)
for lib in (l for m in metas for l in m['libraries'] if allowed(l)):
    if 'natives' in lib:
        if 'windows' in lib['natives']:
            with zipfile.ZipFile(copied(lib['name'], lib['natives']['windows'].replace('${arch}', '64'))) as z:
                z.extractall(natives, [n for n in z.namelist() if n.endswith('.dll')])
    else:
        chosen[tuple(lib['name'].split(':')[:2])] = lib['name']
classpath = [*map(copied, chosen.values()), copied(metas[0]['mainJar']['name'])]


def put(file, sep, **values):
    file.parent.mkdir(exist_ok=True)
    lines = file.read_text('utf8', 'replace').splitlines() if file.exists() else []
    lines = [l for l in lines if l.split(sep)[0] not in values]
    file.write_text('\n'.join(lines + [f'{k}{sep}{v}' for k, v in values.items()]) + '\n', 'utf8')


put(game / 'options.txt', ':', soundCategory_master='0.0', fullscreen='false', maxFps='30', renderDistance='5', pauseOnLostFocus='false', enableVsync='false', tutorialStep='none')
put(game / 'config' / 'splash.properties', '=', enabled='false')

values = {'auth_player_name': 'Testspieler', 'version_name': '1.12.2', 'game_directory': game, 'assets_root': launcher / 'assets',
          'assets_index_name': '1.12', 'auth_uuid': '0' * 32, 'auth_access_token': '0', 'user_type': 'legacy', 'version_type': 'release'}
args = ['-Xmx6400M', '-XX:ActiveProcessorCount=8', f'-Djava.library.path={natives}', f'-javaagent:{built}-hiddenwindow.jar', f'-Dhausclient.selftest={parts}',
        '-cp', ';'.join(map(str, classpath)), metas[2]['mainClass'], *re.sub(r'\$\{(\w+)}', lambda m: str(values[m[1]]).replace(' ', '\0'), metas[0]['minecraftArguments']).split(),
        '--tweakClass', metas[2]['+tweakers'][0]]
(target / 'launch.txt').write_text(' '.join('"' + a.replace('\0', ' ') + '"' for a in args), 'utf8')
print(target / 'launch.txt', len(classpath), 'libraries')
