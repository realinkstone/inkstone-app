#!/usr/bin/env python3
"""Merges translations into the Apple string catalogs.

usage: apply_translations.py <work folder> <langs comma separated>

The work folder holds source.json (table, id, en for every string), out_<lang>_NN.json (English text to translation, one file per chunk),
plural-source.json and plural_<lang>.json, and extra.json (strings added after the source was made: {"en": {"es": "..", ...}}).
A string of the Localizable table goes to apple/Shared/Sources/Localization/Localizable.xcstrings, made on first use.
"""
import glob, json, os, re, sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
CATALOGS = os.path.join(ROOT, 'apple')
folder, langs = sys.argv[1], sys.argv[2].split(',')

spec = re.compile(r'%(?:\d+\$)?[-+ 0#]*\d*(?:\.\d+)?(?:lld|ld|lu|@|d|f|s|u|x)|%%')
def specs(t): return sorted(spec.findall(t))

source = json.load(open(os.path.join(folder, 'source.json')))
plural_source = json.load(open(os.path.join(folder, 'plural-source.json')))
extra = json.load(open(os.path.join(folder, 'extra.json'))) if os.path.exists(os.path.join(folder, 'extra.json')) else {}

paths = {os.path.basename(f)[:-len('.xcstrings')]: f for f in glob.glob(CATALOGS + '/**/*.xcstrings', recursive=True)}
localizable = os.path.join(CATALOGS, 'Shared/Sources/Localization/Localizable.xcstrings')
paths.setdefault('Localizable', localizable)

def load(table):
    p = paths[table]
    if os.path.exists(p): return json.load(open(p))
    return {'sourceLanguage': 'en', 'strings': {}, 'version': '1.0'}

catalogs = {}
def catalog(table):
    if table not in catalogs: catalogs[table] = load(table)
    return catalogs[table]

def unit(value): return {'stringUnit': {'state': 'translated', 'value': value}}

skipped = 0
for lang in langs:
    mapping = {}
    for f in sorted(glob.glob(f'{folder}/out_{lang}_*.json')): mapping.update(json.load(open(f)))
    for en, forms in extra.items():
        if lang in forms: mapping[en] = forms[lang]
    items = list(source) + [{'table': 'Localizable', 'id': en, 'en': en} for en in extra]
    for i in items:
        t = mapping.get(i['en'])
        if t is None or specs(i['en']) != specs(t):
            skipped += 1
            continue
        entry = catalog(i['table'])['strings'].setdefault(i['id'], {})
        entry.setdefault('localizations', {})[lang] = unit(t)
    pf = os.path.join(folder, f'plural_{lang}.json')
    if os.path.exists(pf):
        plural = json.load(open(pf))
        for p in plural_source:
            forms = plural.get(p['table'] + '|' + p['id'])
            if not forms or any(specs(v) not in ([], specs(p['forms'].get('other', ''))) for v in forms.values()): skipped += 1; continue  # a singular may leave the number out
            entry = catalog(p['table'])['strings'].setdefault(p['id'], {})
            entry.setdefault('localizations', {})[lang] = {'variations': {'plural': {c: unit(v) for c, v in forms.items()}}}

for table, data in catalogs.items():
    os.makedirs(os.path.dirname(paths[table]), exist_ok=True)
    with open(paths[table], 'w') as out:
        json.dump(data, out, ensure_ascii=False, indent=2, separators=(',', ' : '), sort_keys=True)
        out.write('\n')
print('catalogs written:', len(catalogs), 'strings skipped:', skipped)
