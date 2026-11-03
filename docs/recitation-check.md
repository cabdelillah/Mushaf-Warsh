# Recitation check: listen to the reader and mark mistakes

A design sketch. The reader recites, and the muṣḥaf follows along, marking missed, wrong and extra
words. The shape is taken from a study of how Tarteel does it (Android 5.82.3, read statically;
nothing of theirs is reused). This is *how the feature is built*, not their code, model or service.

## What Tarteel does (the parts worth copying)
- **The app does no recognition itself.** It records the microphone and streams it over a WebSocket. The
  server runs the speech model, lines the words up with the Qur'an text, and sends back
  the state of each word. The app only draws those states.
- **Audio:** 16 kHz, mono, 16-bit PCM, sent raw in chunks of ~4096 samples. The platform's echo cancelling,
  gain control and noise suppression are switched **off**, because they smear the sounds of
  recitation. The mic source is Android's `VOICE_RECOGNITION`, with Bluetooth SCO for headsets, and a
  foreground service while listening.
- **Session:** the first message is `START_STREAM`, carrying the mode, the start/end position (sūrah, āyah,
  word), whether the range is strict, and whether to check the vowel marks. Then audio frames, then
  `END_STREAM`.
  - Modes: `SEARCH` (which āyah is this?), `FOLLOW_ALONG`, `DETECTION`, `CORRECTION`, `TEST`.
- **What the server sends back:** `STATES_UPDATE` (per-word states), `PARTIAL_TRANSCRIPT`,
  `SEARCH_LOADING`, `SEARCH_RESULT`, `GOT_LOST`, `TIMEOUT`, `NEW_ROUND`, `ERROR`.
  The client can send `ADD_MISTAKE` / `REMOVE_MISTAKE` (the reader marks or dismisses one),
  `UPDATE_CONFIG` and `NEW_ROUND`.
- **Mistake kinds:** missed, incorrect, extra, and "peeked" (the reader looked at the text).
  Mistakes are shown after a short delay (`mistakeReportingTimeLag`), so a word the reader
  is still saying isn't flagged.
- **Smoothness:** incoming messages are queued and drained a batch at a time, so a burst of
  updates is one redraw.

## The Warsh problem (why this is not just "plug in a model")
Open Qur'an speech models are trained almost entirely on **Ḥafṣ** recitation. Warsh is
pronounced differently in many places: the madd lengths, *naql* (e.g. «قَدَ اَفْلَحَ»), easing of the
hamza (*tashīl*), *imāla*, the *taghlīẓ* of lām, the rāʾāt, and spelling differences such as «مَلِكِ».
A Ḥafṣ model will hear a correct Warsh recitation as "wrong" in exactly those places. So:
1. **Match against the Warsh text** (our `ayah` table), never a Ḥafṣ transcript.
2. **Compare at the level of `ArabicText.skeleton`**, not the vowelled text. Most Warsh/Ḥafṣ
   differences disappear in the skeleton, and the ones that remain are known, so they can be listed
   as accepted alternatives (see `tools/make-warsh-hafs.py`, which already lines the two texts up
   word by word).
3. Leave vowel-mark (tashkīl) checking for later. Doing it properly needs a model fine-tuned on
   Warsh audio, and the reciter recordings from §1 of the roadmap are the obvious source if their
   licences allow it.

## Design (fits the existing shared core)
```
Recorder (expect/actual)  →  Transcriber (interface)  →  RecitationChecker (pure, commonMain)  →  UI
 Android AudioRecord          RemoteTranscriber:           aligns words to the Warsh text,
 Apple AVAudioEngine            Ktor WebSocket              keeps the cursor, emits word states
 16 kHz mono PCM16              to our own server
                              LocalTranscriber (later):
                                whisper.cpp / sherpa-onnx
```

### Shared (Kotlin), all in `commonMain` and unit-testable like `RecitationPlanner`
- **Words.** Split each Warsh āyah into words once, giving `(surah, ayah, word, text, skeleton)` rows. This is
  a new `word` table, seeded in the same step as `ayah`. Tarteel's equivalent is a `words` table keyed by
  a global word number. Every state the checker emits points at one of these rows.
- **`RecitationChecker`**: the heart of the feature, with no audio and no network.
  - Input: the expected range (start/end position, as in `START_STREAM`) and a stream of
    recognised words (partial + final).
  - Keeps a **cursor** into the expected words. For each new recognised segment, it aligns the
    segment against a window ahead of the cursor using a word-level edit distance
    (Needleman–Wunsch). Two words "match" when their skeletons are within a small
    character-edit ratio, or are a listed Warsh/Ḥafṣ alternative.
  - The alignment steps become states: match → `CORRECT`, substitute → `INCORRECT`,
    skip → `MISSED`, insert → `EXTRA`. The cursor only moves past matched words.
  - **Lost:** after N recognised words in a row match nothing near the cursor, emit `Lost` and
    re-locate by running the recent words through the existing skeleton search
    (`searchSkeleton`). This is Tarteel's `GOT_LOST` → `SEARCH_RESULT`.
  - **Delay:** a mistake is only confirmed once the cursor has moved ≥ 2 words past it, or
    after ~1.5 s. Partial transcripts can change their mind.
  - **Reader overrides:** `dismiss(word)` and `mark(word)`, which do what `REMOVE_MISTAKE` and `ADD_MISTAKE` do.
  - Output: a `StateFlow<RecitationState>` holding the word states, the cursor and the mistakes list.
- **`Transcriber`** interface: `start(config)`, `send(pcm: ByteArray)`, `stop()`, and a `Flow` of
  `Partial(words)` / `Final(words)` / `Error`. The checker doesn't care which implementation it gets.

### Recognition: two paths
1. **Server first** (fastest way to find out whether it works well enough for Warsh). Run a small Python
   service with FastAPI WebSockets and faster-whisper. Start from an open Qur'an-tuned Whisper
   checkpoint (Tarteel publish `tarteel-ai/whisper-base-ar-quran` on Hugging Face; **check its
   licence before relying on it**). Use VAD to cut the audio into 2–4 s chunks with overlap, and send the
   words back. Our own protocol can mirror the message shapes above. Ktor is already pinned in
   `libs.versions.toml`.
2. **On-device later** (offline, private, no server bill). whisper.cpp (base ≈ 75 MB, or a
   quantised tiny) or a streaming CTC model through sherpa-onnx, behind the same `Transcriber`.
   CTC models give per-character timing and stream better than Whisper. Whisper is more accurate
   but works chunk by chunk.

### In the reader
- **"🎙 Recite from here"** in the āyah panel, next to "▶ listen from here". It starts
  `FOLLOW_ALONG` from that āyah to the end of the page or sūrah. A "test me" variant hides the text
  ahead of the cursor (memorisation).
- **Reflow renderer:** colour each word by its state (word level is easy, since we draw the text).
- **HD pages:** the `glyph` boxes are per āyah-line-segment, not per word. So v1 tints the
  *āyah* (green while reciting, red border if it has a confirmed mistake) and lists the
  mistaken words in the panel. Word-level boxes on HD pages would need a word-box layer,
  which is a separate task.
- The book turns the page when the cursor leaves the page, reusing the auto-turn from recitation
  playback.
- A level meter while listening, computed as `20·log10(RMS)` of each PCM chunk, as Tarteel does.
- After a session: a summary of mistakes by kind, each one tappable to jump to the word.

### Platform pieces
- **Android:** `AudioRecord(VOICE_RECOGNITION, 16000, MONO, PCM_16BIT)` with the audio
  effects disabled; `RECORD_AUDIO` permission; a foreground service of type `microphone` while listening.
- **Apple:** `AVAudioEngine` input tap, converted to 16 kHz mono Int16 with
  `AVAudioConverter`; `AVAudioSession` category `.playAndRecord`, mode `.measurement` (which turns off
  the voice processing); `NSMicrophoneUsageDescription`.

## Milestones
1. `word` table + `RecitationChecker` + tests: feed it recognised word lists by hand (including
   Ḥafṣ-style spellings of Warsh words) and check the states. No audio yet.
2. Recorders on both platforms, plus a debug screen that saves a WAV, to check the audio format.
3. Prototype server + `RemoteTranscriber`; try it with real Warsh recitation, measure how often a
   correct recitation is flagged, and tune the match threshold and alternatives list.
4. Reader UI: recite from here, āyah tint on HD pages, words coloured in reflow, the mistakes
   panel.
5. Memorisation mode (hide what's ahead), then an on-device `LocalTranscriber`.

## Open questions
- Is an open Qur'an model accurate enough on Warsh, or do we need to fine-tune one? (Milestone 3 answers this.)
- Server hosting and privacy: recordings are voice data. Don't keep audio by default (Tarteel
  has explicit `shouldCollectAudio` / `shouldLabelAudio` flags), and say so in the app.
