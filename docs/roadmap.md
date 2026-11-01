# Roadmap

What's built, on Android, Mac, iPhone and iPad (one shared Kotlin core, SwiftUI on Apple):
the Warsh muṣḥaf as a book (page curl, spreads on wide screens, pages laid out to fill tall
screens without stretching), dark mode with night pages, recitation (six reciters, repeats,
lock-screen controls), bookmarks, mutūn, reopening on the last page, offline downloads (pages,
recitations, tafāsīr), tafsīr in the āyah panel (8 tafāsīr, Warsh → Ḥafṣ mapped), and search.
Still to come: prayer times and reminders (§4), polish, and release readiness (§6).

## 1. Audio — recitation with the āyah highlighted as it plays

### Sources (found in the original app; all verified)
| Reciter (Warsh ʿan Nāfiʿ) | Files | Size |
|---|---|---|
| Maḥmūd Khalīl al-Ḥuṣarī | `raw.githubusercontent.com/brmhmh/alhosary-warsh/master/SSSAAA.mp3` | ~1.2 GB |
| ʿAbd al-Bāsiṭ ʿAbd al-Ṣamad | `raw.githubusercontent.com/brmhmh/abd-albasset-warsh/master/SSSAAA.mp3` | ~1.9 GB |
| al-ʿUyūn al-Kūshī | `raw.githubusercontent.com/Iden09000/Laayoun_lkouchi/master/SSSAAA.mp3` | ~0.8 GB |
| Ibrāhīm al-Dawsarī | `everyayah.com/data/warsh/warsh_ibrahim_aldosary_128kbps/SSSAAA.mp3` | — |
| ʿUmar al-Qazābrī | `cdn.mp3quran.net/audio/omar-kazabri/r1/SSS.mp3` + MP3Quran timings (read 80) | per sūrah |
| Yāsīn al-Jazāʾirī | `cdn.mp3quran.net/audio/yassen-jazairi/r1/SSS.mp3` + MP3Quran timings (read 14) | per sūrah |

The last two are **one file per sūrah**; MP3Quran's `ayat_timing` API gives each āyah's start/end
(ms) in Warsh numbering matching our text, so the player follows āyāt by playback time.
Not used: MP3Quran read 134 (Muḥammad Sāyid) is labelled Warsh but its timings are Ḥafṣ-numbered.

- **One MP3 per āyah**, `SSSAAA` = sūrah + āyah, zero-padded (`002006.mp3` = al-Baqarah 6).
- **Numbering is Warsh and matches our text exactly** (al-Fātiḥah 7, al-Baqarah 285, al-Nās 6;
  no extra files). Audio file *n* is āyah *n*, so highlighting needs no mapping.
- `001001` (10.8 s) includes the istiʿādha/Basmala before āyah 1. To check per reciter: whether
  each sūrah's first file carries its Basmala (al-Tawbah has none).
- **Licensing:** none of these repositories has a licence. Same stance as the HD pages: stream for
  local testing only; before release, license a reciter or self-host permitted audio
  (track alongside the KFGQPC request). `raw.githubusercontent.com` is not a CDN either — expect
  rate limits; a release build needs its own hosting.

### Design
- **Shared (Kotlin):** a reciter catalog (id, name, URL pattern) and a pure recitation *queue*:
  from a starting āyah, produce the ordered āyāt to play for a mode — continuous, this sūrah,
  this page, or a range with repeat (āyah ×N, range ×N for memorization) — plus each āyah's page
  so the reader can follow. No playback code here; fully unit-testable.
- **Apple playback (Swift):** `AVQueuePlayer` fed from the queue, preloading the next āyah so
  there's no gap between files; audio session for playback (iOS background audio); Now Playing
  info and media keys / lock screen / Control Center.
- **In the reader:** "▶ listen from here" in the āyah panel; a compact player in the book
  toolbar (play/pause, previous/next āyah, reciter, repeat); the playing āyah highlighted in its
  own colour; the book **turns the page by itself** (with the curl) when recitation moves on.
  Chosen reciter and repeat mode remembered (user database).
- **Caching:** stream first; keep played files on disk; later, "download this sūrah" for offline.

### Milestones
1. ✅ Reciter catalog + queue logic + native tests.
2. ✅ Swift player: play from a tapped āyah or the page, playing āyah highlighted in green, the
   book turns the page itself; per-āyah and per-sūrah-with-timings reciters.
3. ✅ Repeat menu (how far: Qur'an / sūrah / page; each āyah ×1–10; whole passage ×1–5 or
   nonstop), Now Playing + media keys; iOS background audio declared (iOS not yet run).
4. ✅ Downloads: a reciter's whole recitation kept on the device (and audio cached on Android).
5. Android: Media3/ExoPlayer with a media session.

## 2. ✅ Tafsīr in the āyah panel
- Seven tafsīr files found on the original app's second public bucket
  (`pub-44e3…r2.dev/<name>.json`): al-Saʿdī, al-Jalālayn, Ibn Kathīr, al-Ṭabarī, al-Qurṭubī,
  al-Baghawī, al-Wasīṭ (Ṭanṭāwī). JSON arrays of `{surah, aya, tafsir}`.
- They use **Ḥafṣ numbering** (6,236 entries; some 6,335 with Basmala entries), so they need a
  **Warsh → Ḥafṣ āyah mapping** first. Build it from the original app's own tables (`quran` is
  Ḥafṣ-numbered, `arabic_text` is Warsh) or from a published qirāʾāt concordance; unit-test the
  known split/merge points.
- ✅ Built: `tools/make-warsh-hafs.py` lines up the two texts word by word (6,214 Warsh āyāt; 73 span
  two Ḥafṣ ones, e.g. «الٓمٓ» joined to the next words), al-Muyassar is bundled, the other seven are
  downloaded on request into the user database; the panel picks the tafsīr and shows a passage per
  Ḥafṣ āyah. Dev-only like the rest.

## 3. ✅ Reading position and search
- ✅ The app reopens on the last page; the index has "continue reading" — or, while reciting, the
  recitation with a way back to its page.
- ✅ Arabic search with marks ignored and letter forms folded (shared `ArabicText`); results open
  the book at the āyah, selected.

## 4. Prayer times and reminders
- Adhan calculation in shared Kotlin, device location and local notifications per platform.

## 5. Platform parity and polish
- ✅ iOS/iPadOS: runs (iOS 17 minimum); full-screen reading with floating bars.
- ✅ Android: book reader (single page / spread, AGSL page curl, tap-to-select sheet), bookmarks,
  mutūn, and recitation through a Media3 playback service (notification + lock-screen controls).
- ✅ Night reading (dark mode, heavier-stroke night pages). Still: a choice of night tones (soft,
  high contrast, sepia), Arabic-Indic digits as a setting, page-turn tuning, accessibility.

## 6. Release readiness
- Replace every dev-only source with licensed or self-hosted content: page images, Warsh font,
  Warsh text, audio, tafsīr. Pursue the KFGQPC request and reciter permissions in parallel.
- Remove the original app's storage URLs from the code (`ReaderView.swift`) before any public push.
