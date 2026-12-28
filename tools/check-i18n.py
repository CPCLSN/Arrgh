#!/usr/bin/env python3
"""Controlla che values/ (italiano) e values-en/ (inglese) abbiano le stesse chiavi e gli stessi segnaposto (%1$s, %2$d...)."""
import os, re, sys
R = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'res') + os.sep
def load(p):
    s = open(R + p, encoding='utf-8').read()
    return {m[1]: m[2] for m in re.finditer(r'<string name="([^"]+)"[^>]*>(.*?)</string>', s, re.S)}
it, en = load('values/strings.xml'), load('values-en/strings.xml')
ph = lambda t: sorted(re.findall(r'%\d\$[sd]', t))
bad = [f'solo in IT: {k}' for k in sorted(set(it) - set(en) - {'app_name'})] + [f'solo in EN: {k}' for k in sorted(set(en) - set(it))] \
    + [f'segnaposto diversi: {k}' for k in sorted(set(it) & set(en)) if ph(it[k]) != ph(en[k])]
print(len(it), 'chiavi IT,', len(en), 'EN'); print('\n'.join(bad) or 'ok')
sys.exit(1 if bad else 0)
