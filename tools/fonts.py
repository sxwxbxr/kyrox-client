"""Makes the static font cuts and font definitions from the variable fonts of the design kit.

usage: python tools/fonts.py <folder with the variable TTFs> <LICENSES.md of the kit>   (needs fonttools)
"""
import json, sys
from pathlib import Path
from fontTools.subset import Options, Subsetter
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

ASSETS = Path(__file__).parent.parent / 'neoforge-26.1.2/src/main/resources/assets/hausclient'
CHARS = [*range(0x20, 0x7F), *range(0xA0, 0x100), 0x2013, 0x2014, 0x2018, 0x2019, 0x201A, 0x201C, 0x201D, 0x201E, 0x2022, 0x2026]
# cut: file, axes, letter spacing in em (Minecraft has none, so it goes into the advance widths)
CUTS = {
    'inter': ('Inter-Regular.ttf', {'wght': 400, 'opsz': 14}, 0),
    'inter_semibold': ('Inter-Regular.ttf', {'wght': 600, 'opsz': 14}, 0),
    'archivo': ('Archivo-SemiBold.ttf', {'wght': 620, 'wdth': 118}, 0),
    'geist_mono': ('GeistMono-Regular.ttf', {'wght': 500}, 1.8 / 11),
    'geist_mono_bold': ('GeistMono-Regular.ttf', {'wght': 700}, 1.8 / 11),
}
STYLES = {'body': ('inter', 13.5), 'small': ('inter', 12.5), 'title': ('inter_semibold', 17), 'name': ('archivo', 23),
          'big': ('archivo', 40), 'label': ('geist_mono', 11), 'button': ('geist_mono_bold', 11)}
SCALES = [1, 1.5, 2, 3]

source, licenses = Path(sys.argv[1]), Path(sys.argv[2])
(ASSETS / 'font').mkdir(parents=True, exist_ok=True)
for name, (file, axes, spacing) in CUTS.items():
    font = instantiateVariableFont(TTFont(source / file), axes)
    options = Options()
    options.layout_features = []
    options.hinting = False
    subsetter = Subsetter(options)
    subsetter.populate(unicodes=CHARS)
    subsetter.subset(font)
    extra = round(spacing * font['head'].unitsPerEm)
    for glyph, (advance, left) in font['hmtx'].metrics.items():
        font['hmtx'].metrics[glyph] = (advance + extra, left)
    missing = set(map(ord, 'ÄÖÜäöüß')) - set(font.getBestCmap())
    assert not missing, (name, missing)
    font.save(ASSETS / 'font' / f'{name}.ttf')
for style, (cut, size) in STYLES.items():
    for scale in SCALES:
        provider = {'type': 'ttf', 'file': f'hausclient:{cut}.ttf', 'size': size * scale, 'oversample': 1}
        (ASSETS / 'font' / f'{style}_{int(scale * 10)}.json').write_text(json.dumps({'providers': [provider]}), 'utf8')
text = licenses.read_text('utf8')
fonts = text[text.index('## Fonts'):text.index('## Icons')]
(ASSETS / 'font' / 'OFL.txt').write_text(fonts.strip() + '\n\nThe files here are static, subsetted cuts of these fonts.\n\n' + text[text.index('SIL OPEN FONT LICENSE Version'):], 'utf8')
