# Mushaf — content sourcing decision

**Status:** draft for sign-off · **Date:** 2026-10-31
**Scope:** where every piece of in-app content comes from and whether we may ship it.
**Narration:** Warsh ʿan Nāfiʿ (primary), with Hafs as an easy later addition.

> Why this matters: the content, not the code, carries the legal risk. The authoritative
> **Warsh** mushaf (text + fonts + page images) is owned by the **King Fahd Glorious Quran
> Printing Complex (KFGQPC)** and Morocco's Mohammed VI Foundation, and reproduction/modification
> needs **written permission**. Recitation recordings are each the reciter/producer's copyright.
> Everything below is sorted into what we can bundle now vs. what needs a permission step.

## Traffic-light summary

| Content | Recommended source | License | Ship now? |
|---|---|---|---|
| Quran text (Warsh) | **Tanzil** Warsh text | CC BY 3.0 (verbatim only, attribute + link) | 🟢 Yes |
| Arabic font (rendering) | **Amiri Quran** (or Amiri) | SIL OFL 1.1 (free commercial) | 🟢 Yes |
| Classical tafsir (Arabic) | altafsir.com / QUL Arabic texts | Public domain (original Arabic) | 🟢 Yes |
| Mutūn (Tuḥfat al-Aṭfāl, Jazariyyah) | PD text | Public domain | 🟢 Yes |
| 40 Nawawī hadith (Arabic) | PD text | Public domain | 🟢 Yes |
| Prayer-time calc | Adhan algorithm (no content) | open-source code | 🟢 Yes |
| Recitation audio (Warsh) | per-reciter (EveryAyah / Assabile / producer) | reciter/producer copyright | 🟡 Permission or stream-only |
| Tafsir / hadith **translations** | publisher | copyrighted | 🟡 License or write our own |
| Azkar (Ḥiṣn al-Muslim) | al-Qaḥṭānī (d. 2018) | copyrighted (free-dawah, get OK) | 🟡 Permission, or rebuild from PD hadith |
| Authentic KFGQPC Warsh **page images** | KFGQPC | KFGQPC property | 🔴 Written permission required |
| KFGQPC Warsh **font** | KFGQPC | KFGQPC property, no modify | 🔴 Written permission required |

## Decisions by content type

### 1. Quran text — 🟢 Tanzil Warsh, CC BY 3.0
- Tanzil publishes narration variants incl. Warsh; text is **CC BY 3.0**: verbatim copies only
  (no modification), must name the source and link to tanzil.net, and carry the copyright notice
  with every copy/derived file. *(Action: download the Warsh edition from tanzil.net/download and
  record the exact edition + version.)*
- Avoid KFGQPC and Morocco Mohammed VI Foundation text editions (restricted).
- Store as our own normalized DB (SQLDelight) keyed by surah/ayah; keep the attribution string in-app.

### 2. Rendering — 🟢 text + OFL font now, 🔴 authentic page images later
Two ways to show a page:
- **(a) Reflowed text with a font** — render the Tanzil Warsh text with **Amiri Quran** (SIL OFL,
  free for commercial use, modifiable). Ships now, fully clean. Downside: not the exact madani
  page layout people recognize.
- **(b) Authentic KFGQPC Warsh page images / QCF font** — the recognizable mushaf look, but the
  Warsh font and page images are KFGQPC property (reproduction/modification restricted; the Hafs
  font is only freeware non-commercial). **Requires written permission from KFGQPC.**
- **Decision:** MVP uses (a). Treat (b) as a licensing task — open a request with KFGQPC early if
  the authentic page look is a must-have, because it gates that feature.

### 3. Recitation audio — 🟡 do not bundle unlicensed
- Warsh recordings exist widely (Assabile ~59 reciters; Way2Quran; EveryAyah has a few ayah-by-ayah
  sets e.g. Abdul Basit, Ibrahim al-Dosary). Downloadable for personal use ≠ redistribution rights.
- Each recording is the **reciter's / producer's copyright**. For an app we must either:
  1. get written permission from the rights holder for a chosen reciter, **or**
  2. **stream/link** from a source that permits it rather than bundling, **or**
  3. use a set with an explicit redistribution license.
- **Decision:** MVP ships the reader + prayer times with **no bundled audio**; add audio once one
  reciter's Warsh set is cleared. Ayah-by-ayah files (EveryAyah-style) are preferred for
  word/ayah-sync once licensed.

### 4. Tafsir — 🟢 classical Arabic PD, 🟡 translations need a license
- Classical Arabic originals (Ibn Kathīr 14th c., Jalālayn 15th c., Ṭabarī 10th c.) are
  **public domain** in the original Arabic — ship those.
- Modern works (e.g. **Tafsīr al-Muyassar**, KFGQPC 2006) and **English/other translations** are
  copyrighted — license them or omit for MVP.

### 5. Ancillary content
- **Mutūn & 40 Nawawī hadith (Arabic):** classical → **public domain**. 🟢
- **Azkar:** *Ḥiṣn al-Muslim* (al-Qaḥṭānī) is modern/copyrighted though freely shared for dawah —
  get permission, or compile azkar directly from public-domain hadith collections. 🟡
- **Tajweed lessons:** author our own, or use PD/CC material — don't reuse another app's PDFs. 🟢 if original
- **Reverse geocoding:** OpenStreetMap **Nominatim** (ODbL) — fine with its usage policy
  (set a real User-Agent, respect rate limits); or MapKit/Android geocoder natively.

## What the MVP ships (all 🟢)
Tanzil Warsh text + Amiri Quran font (reflowed reader), ayah selection, bookmarks, prayer times
(Adhan + device location + local notifications), classical-Arabic tafsir, mutūn, 40 Nawawī hadith.
**No bundled audio, no KFGQPC page images** until cleared.

## Open permission tracks (start in parallel if wanted)
1. **KFGQPC** — written permission for authentic Warsh page images / QCF font.
   Request drafted (EN+AR) in [`kfgqpc-permission-request.md`](kfgqpc-permission-request.md);
   contacts info@/developer@qurancomplex.gov.sa. Not yet sent. v1 does not depend on it —
   the reader uses a pluggable renderer so KFGQPC pages slot in as a 2nd option if granted.
2. **Audio** — pick a Warsh reciter and secure redistribution/streaming rights.
3. **Azkar / translations** — license, or replace with PD-sourced equivalents.

## Attribution obligations to honor in-app
- Tanzil text: visible credit + link to tanzil.net, notice travels with the data.
- Amiri: OFL notice in a licenses/credits screen.
- Nominatim: attribution + usage-policy-compliant User-Agent.
- Any later licensed audio/images: per each grantor's terms.

## Sources
- Tanzil text license — https://tanzil.net/docs/text_license · download https://tanzil.net/download/
- QUL (Tarteel) FAQ — https://qul.tarteel.ai/faq (scripts/recitations are Hafs-based; content varies)
- Warsh audio — https://everyayah.com/recitations_ayat.html · https://www.assabile.com/quran/riwaya/warsh · https://way2quran.com/en/qiraat/warsh-an-nafi
- KFGQPC fonts/images — https://github.com/nuqayah/qpc-fonts · https://github.com/QuranHub/quran-pages-images · https://api-docs.quran.foundation/legal/mushaf-fonts-and-images/
- Amiri font (OFL) — https://github.com/alif-type/amiri
