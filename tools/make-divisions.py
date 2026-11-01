#!/usr/bin/env python3
"""
Build divisions.tsv: where each of the muṣḥaf's 480 eighths (أثمان) begins — 60 aḥzāb of 8 eighths,
two aḥzāb to a juzʾ, the Maghribi division of this Warsh muṣḥaf.

The source is the original app's own table of eighths (quran_athman in its quran.db, Warsh
numbering). It's checked against two independent witnesses before it's written:
  - the Warsh text's ۞ marks (the muṣḥaf marks the start of an eighth with ۞, except where the
    eighth opens a sūrah — and our text has lost a mark or two, e.g. at al-Ḥijr 22);
  - with --pages DIR (page images as <n>.jpg), a sheet of the «حزب N» page headers either side
    of every ḥizb start, to look over (hizb-headers.png in the output folder).

A dozen eighths begin inside an āyah, at a pause where the muṣḥaf prints ۞; the original table
rounds those to the next āyah, but they're kept here where the muṣḥaf puts them — the āyah with
the mark, and the character offset into its text where the eighth begins.

    python3 tools/make-divisions.py <quran.db> <quran-warsh.txt> <out-dir> [--pages DIR]

Writes <out-dir>/divisions.tsv: index (0–479), sūrah, āyah, offset into the āyah's text (0 = at
its start), page. Ḥizb = index / 8 + 1, eighth = index % 8 + 1, juzʾ = index / 16 + 1. Derived
from the original app's data: dev-only, like the rest of the seed files.
"""
import os
import sqlite3
import sys

EIGHTHS = 480
MARK = '۞'


def main(db_path, text_path, out_dir, pages_dir=None):
    ayahs = {}
    order = []
    for line in open(text_path, encoding='utf-8'):
        p = line.rstrip('\n').split('|', 3)
        if len(p) == 4:
            key = (int(p[0]), int(p[1]))
            ayahs[key] = (int(p[2]), p[3])
            order.append(key)
    rank = {k: i for i, k in enumerate(order)}

    db = sqlite3.connect(db_path)
    rows = db.execute('select start_sura, start_ayah, start_text from quran_athman order by rowid').fetchall()
    assert len(rows) == EIGHTHS, f'{len(rows)} eighths, expected {EIGHTHS}'

    starts = []
    for s, a, start_text in rows:
        key = (int(s), int(a))
        assert key in ayahs, f'{key} is not an āyah of the Warsh text'
        page, text = ayahs[key]
        offset = 0
        prev = (key[0], key[1] - 1)
        if MARK not in text and prev in ayahs:
            prev_text = ayahs[prev][1]
            if MARK in prev_text and not prev_text.lstrip().startswith(MARK):
                # The table's next-āyah rounding of a ۞ inside the āyah before: start at the mark.
                key, page, offset = prev, ayahs[prev][0], prev_text.index(MARK)
        starts.append((key, offset, page))
    keys = [k for k, _, _ in starts]
    assert keys == sorted(keys, key=rank.get), 'eighths out of order'
    assert starts[0][0] == (1, 1)

    # Witness 1: the ۞ marks — every mark should open an eighth.
    begun = {k for k, _, _ in starts}
    marked = {k for k in order if MARK in ayahs[k][1]}
    unmarked = sorted(begun - marked, key=rank.get)
    print(f'{EIGHTHS} eighths; {len(marked & begun)} of {len(marked)} ۞ marks open one')
    stray = sorted(marked - begun, key=rank.get)
    if stray:
        print(f'  ۞ marks opening no eighth: {stray}')
    inside = [k for k in unmarked if k[1] != 1]
    print(f'  eighths without a mark: {len(unmarked)} — at sūrah openings: {len(unmarked) - len(inside)}, '
          f'elsewhere (mark lost from the text): {inside}')
    print(f'  beginning inside an āyah: {[k for k, off, _ in starts if off]}')

    with open(f'{out_dir}/divisions.tsv', 'w', encoding='utf-8') as f:
        for i, ((s, a), off, page) in enumerate(starts):
            f.write(f'{i}\t{s}\t{a}\t{off}\t{page}\n')

    for h in range(0, EIGHTHS, 8):
        (s, a), off, page = starts[h]
        print(f'  ḥizb {h // 8 + 1:2}: {s}:{a}{"+" if off else ""} p{page}')

    # Witness 2: the page headers either side of each ḥizb start, for the eye.
    if pages_dir:
        from PIL import Image, ImageDraw
        w, h = 200, 36
        sheet = Image.new('RGB', (2 * (130 + 2 * w + 20), 30 * (h + 4) + 4), 'white')
        draw = ImageDraw.Draw(sheet)
        for n in range(60):
            (s, a), off, page = starts[n * 8]
            x = (n // 30) * (130 + 2 * w + 20)
            y = 4 + (n % 30) * (h + 4)
            draw.text((x + 4, y + 10), f'{n + 1:2} p{page} {s}:{a}', fill='black')
            for j, q in enumerate((page - 1, page + 1)):
                f = os.path.join(pages_dir, f'{q}.jpg')
                if os.path.exists(f):
                    head = Image.open(f).convert('RGB').crop((1600, 0, 2200, 100)).resize((w, h))
                    sheet.paste(head, (x + 120 + j * (w + 10), y))
        sheet.save(f'{out_dir}/hizb-headers.png')
        print(f'  page headers before/after each ḥizb start: {out_dir}/hizb-headers.png')


if __name__ == '__main__':
    args = sys.argv[1:]
    pages = None
    if '--pages' in args:
        i = args.index('--pages')
        pages = args[i + 1]
        del args[i:i + 2]
    main(args[0], args[1], args[2], pages)
