#!/usr/bin/env python3
"""Merges translations of the engine's messages into apple/Shared/Sources/Localization/Messages.xcstrings.

usage: apply_messages.py <work folder> <langs comma separated>

The folder holds unique.json (the English templates, `%@` for the variable parts) and out_<lang>_NN.json (template to translation).
The keys are the English templates themselves; AppErrorText finds a message by them at run time.
"""
import glob, json, os, re, sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
PATH = os.path.join(ROOT, 'apple/Shared/Sources/Localization/Messages.xcstrings')
folder, langs = sys.argv[1], sys.argv[2].split(',')
spec = re.compile(r'%(?:\d+\$)?@|%%')
def specs(t): return sorted(re.sub(r'\d+\$', '', s) for s in spec.findall(t))

templates = [i['en'] for i in json.load(open(os.path.join(folder, 'unique.json')))]
data = json.load(open(PATH)) if os.path.exists(PATH) else {'sourceLanguage': 'en', 'strings': {}, 'version': '1.0'}
skipped = 0
for lang in langs:
    mapping = {}
    for f in sorted(glob.glob(f'{folder}/out_{lang}_*.json')): mapping.update(json.load(open(f)))
    # A translation that needs fewer parts than the English (a language with no plural suffix) is given here, past the check.
    override = json.load(open(os.path.join(folder, 'overrides.json'))).get(lang, {}) if os.path.exists(os.path.join(folder, 'overrides.json')) else {}
    for t in templates:
        v = override.get(t) or mapping.get(t)
        if t in override:
            pass
        elif v is None or specs(t) != specs(v):
            skipped += 1
            continue
        entry = data['strings'].setdefault(t, {})
        entry.setdefault('localizations', {})[lang] = {'stringUnit': {'state': 'translated', 'value': v}}
os.makedirs(os.path.dirname(PATH), exist_ok=True)
with open(PATH, 'w') as out:
    json.dump(data, out, ensure_ascii=False, indent=2, separators=(',', ' : '), sort_keys=True)
    out.write('\n')
print('strings:', len(data['strings']), 'skipped:', skipped)
