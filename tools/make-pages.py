#!/usr/bin/env python3
"""
The muṣḥaf's pages to ship inside the apps, so the book reads with no connection from the first
launch.

Fetches any of the 604 page images not yet in rendering-assets/kfgqpc/pages/ (from the address in
PageImages.kt), then writes each at the size the apps draw it — half the original, which is what
Android decoded anyway and within what the Apple app keeps — as WebP to
rendering-assets/kfgqpc/app/pages/N.webp. Both apps bundle that folder when it's there (KFGQPC
content: local only, never committed); without it they fetch pages as before.

    /usr/bin/python3 tools/make-pages.py
"""
import concurrent.futures
import io
import os
import re
import sys
import urllib.request

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ORIGINALS = os.path.join(ROOT, "rendering-assets/kfgqpc/pages")
OUT = os.path.join(ROOT, "rendering-assets/kfgqpc/app/pages")
PAGES = 604
QUALITY = 50     # the originals are heavily compressed JPEGs: more keeps only their noise


def base_url():
    source = open(os.path.join(ROOT, "androidApp/src/main/kotlin/com/mushaf/android/data/PageImages.kt")).read()
    return re.search(r'BASE = "([^"]+)"', source).group(1)


def fetch(base, n):
    path = os.path.join(ORIGINALS, f"{n}.jpg")
    if os.path.exists(path):
        return
    request = urllib.request.Request(f"{base}/{n}.jpg", headers={"User-Agent": "Mushaf/0.1 (tools)"})
    data = urllib.request.urlopen(request, timeout=60).read()
    with open(path + ".part", "wb") as f:
        f.write(data)
    os.replace(path + ".part", path)


def convert(n):
    out = os.path.join(OUT, f"{n}.webp")
    src = os.path.join(ORIGINALS, f"{n}.jpg")
    if os.path.exists(out) and os.path.getmtime(out) >= os.path.getmtime(src):
        return os.path.getsize(out)
    image = Image.open(src).convert("RGB")
    w, h = image.size
    image = image.resize((w // 2, h // 2), Image.LANCZOS)
    buffer = io.BytesIO()
    image.save(buffer, "WEBP", quality=QUALITY, method=6)
    with open(out + ".part", "wb") as f:
        f.write(buffer.getvalue())
    os.replace(out + ".part", out)
    return buffer.tell()


def main():
    os.makedirs(ORIGINALS, exist_ok=True)
    os.makedirs(OUT, exist_ok=True)
    base = base_url()
    with concurrent.futures.ThreadPoolExecutor(8) as pool:
        for n, error in zip(range(1, PAGES + 1), pool.map(lambda n: _try(fetch, base, n), range(1, PAGES + 1))):
            if error:
                sys.exit(f"page {n}: {error}")
    print(f"{PAGES} originals in {ORIGINALS}")
    with concurrent.futures.ProcessPoolExecutor() as pool:
        total = sum(pool.map(convert, range(1, PAGES + 1)))
    print(f"{PAGES} pages in {OUT}: {total / 1e6:.0f} MB")


def _try(f, *args):
    try:
        f(*args)
    except Exception as e:  # reported with its page
        return e


if __name__ == "__main__":
    main()
