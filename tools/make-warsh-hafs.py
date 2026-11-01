#!/usr/bin/env python3
"""
Build the Warsh → Ḥafṣ āyah mapping (warsh-hafs.tsv) and the bundled tafsīr (tafsir-muyassar.tsv)
from the original app's quran.db.

Tafsīrs are numbered by Ḥafṣ (6,236 āyāt); our text is Warsh (6,214). Āyah boundaries differ in
places (al-Fātiḥah's Basmala, splits and merges), so each Warsh āyah is mapped to the Ḥafṣ āyāt
its words overlap: the two texts are lined up word by word per sūrah, vowel marks ignored.

    python3 tools/make-warsh-hafs.py <quran.db> <out-dir>

Writes <out-dir>/warsh-hafs.tsv (sūrah, Warsh āyah, first Ḥafṣ āyah, last Ḥafṣ āyah) and
<out-dir>/tafsir-muyassar.tsv (sūrah, Ḥafṣ āyah, text). Both derive from the original app's data:
dev-only, like the rest of the seed files.
"""
import difflib
import re
import sqlite3
import sys

# The dagger alif (U+0670) is kept as an alif: the plain Warsh text spells «السابقون» in full.
MARKS = re.compile('[\u0610-\u061A\u064B-\u065F\u06D6-\u06ED\u0640\u08D3-\u08FF]')
LETTERS = {'ٱ': 'ا', 'أ': 'ا', 'إ': 'ا', 'آ': 'ا', '\u0670': 'ا', 'ى': 'ي', 'ۦ': 'ي', 'ے': 'ي', 'ئ': 'ي',
           'ؤ': 'و', 'ۥ': 'و', 'ة': 'ه', 'ء': ''}
NOT_ARABIC = re.compile('[^ء-ي\\s]')


def words(text):
    """Bare letters, word by word: marks gone, letter variants folded, numbers dropped."""
    text = MARKS.sub('', text)
    text = ''.join(LETTERS.get(c, c) for c in text)
    return NOT_ARABIC.sub('', text).split()


def main(db_path, out_dir):
    db = sqlite3.connect(db_path)
    warsh = {}
    for s, a, plain in db.execute('select sura, ayah, arabic_text from arabic_text order by sura, ayah'):
        warsh.setdefault(s, []).append((a, words(plain)))
    hafs = {}
    muyassar = []
    for s, a, text, tafsir in db.execute('select sura_num, aya_num, aya, tafsir_moysar from quran order by sura_num, aya_num'):
        hafs.setdefault(s, []).append((a, words(text)))
        muyassar.append((s, a, (tafsir or '').replace('\t', ' ').replace('\r', '').replace('\n', '\\n')))

    rows = []
    for s in sorted(warsh):
        w_ayahs, h_ayahs = warsh[s], hafs[s]
        if s == 1:
            h_ayahs = h_ayahs[1:]  # Ḥafṣ counts the Basmala as al-Fātiḥah 1; Warsh doesn't
        w_seq = [(a, x) for a, ws in w_ayahs for x in ws]
        h_seq = [(a, x) for a, ws in h_ayahs for x in ws]
        # Each Warsh word → the Ḥafṣ āyah of the word it lines up with.
        target = [None] * len(w_seq)
        matcher = difflib.SequenceMatcher(None, [x for _, x in w_seq], [x for _, x in h_seq], autojunk=False)
        for block in matcher.get_matching_blocks():
            for k in range(block.size):
                target[block.a + k] = h_seq[block.b + k][0]
        h_size = {a: len(ws) for a, ws in h_ayahs}
        at = 0
        for a, ws in w_ayahs:
            mine = target[at:at + len(ws)]
            at += len(ws)
            # Words with no match (qirāʾāt differences) take a matched neighbour's āyah — from
            # within this Warsh āyah, so a differing first word doesn't pull in the previous one.
            known = [t for t in mine if t is not None]
            if not known:
                known = [next((t for t in target[at:] if t is not None), h_seq[-1][0])]
            counts = {}
            for t in known:
                counts[t] = counts.get(t, 0) + 1
            # A Ḥafṣ āyah counts if it shares real text with this one: two words or more, or all
            # of a short Ḥafṣ āyah — not a single word lined up across a boundary.
            best = max(counts, key=counts.get)
            kept = [h for h, n in counts.items() if h == best or n >= 2 or n >= h_size.get(h, 99)]
            rows.append((s, a, min(kept), max(kept)))

    # Every Ḥafṣ āyah (but the Fātiḥah's Basmala) should be reached by some Warsh āyah. A short
    # one that wasn't (a word or two, merged differently) joins the Warsh āyah next to it.
    def unreached():
        covered = {(s, h) for s, _, lo, hi in rows for h in range(lo, hi + 1)}
        return [(s, a) for s in hafs for a, _ in hafs[s] if (s, a) not in covered and (s, a) != (1, 1)]
    print(f'before joining: {len(unreached())} unreached, {sum(r[2] != r[3] for r in rows)} spanning two')
    for s, h in unreached():
        i = next((i for i, r in enumerate(rows) if r[0] == s and r[3] == h - 1), None)
        if i is not None:
            rows[i] = (s, rows[i][1], rows[i][2], h)
        else:
            i = next(i for i, r in enumerate(rows) if r[0] == s and r[2] == h + 1)
            rows[i] = (s, rows[i][1], h, rows[i][3])
    print(f'{len(rows)} Warsh āyāt mapped; Ḥafṣ āyāt not reached: {unreached()}')

    with open(f'{out_dir}/warsh-hafs.tsv', 'w', encoding='utf-8') as f:
        for r in rows:
            f.write('\t'.join(map(str, r)) + '\n')
    with open(f'{out_dir}/tafsir-muyassar.tsv', 'w', encoding='utf-8') as f:
        for s, a, t in muyassar:
            f.write(f'{s}\t{a}\t{t}\n')


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
