# AudioNovel — Phase 1 Build Brief (Claude Code)

## Goal
Personal Android app. Import text, pick a Gemini TTS voice, generate the whole book as audio files stored on the device, play them offline with full audiobook controls.

Phase 1 scope only: **paste text or import .txt/.epub → chunk → generate with Gemini TTS → encode → play offline**. No PDF, no URL import, no on-device TTS engine, no cloud sync, no auth. Those are later phases.

## Stack (do not substitute)
- Kotlin, min SDK 26, target latest stable
- Jetpack Compose + Navigation Compose, Material 3
- **Media3 / ExoPlayer** with a `MediaSessionService` for background playback and notification controls
- **Room** for library metadata, chunks, and resume positions
- **Retrofit + OkHttp + kotlinx-serialization** for the Gemini API
- **WorkManager** for the generation job — must survive the app being closed or backgrounded
- **EncryptedSharedPreferences** for the API key (entered once in Settings, never hardcoded, never committed)
- **MediaCodec + MediaMuxer** for audio encoding — no third-party audio libraries, no ffmpeg
- Coroutines + Flow; MVVM with a repository layer
- Hilt for DI

## Audio format — important
Gemini returns **raw PCM: 24 kHz, 16-bit, signed, little-endian, mono**. Android has no built-in MP3 encoder, and raw PCM/WAV is ~170 MB per audio hour. So:

- Buffer each chunk's PCM to a temp file as it arrives.
- When a chapter's chunks are all present, feed the concatenated PCM through `MediaCodec` (`audio/mp4a-latm`, AAC-LC, 64 kbps, mono, 24 kHz) into a `MediaMuxer` writing one **`.m4a` per chapter** (~28 MB/hour).
- Delete the temp PCM only after the muxer closes successfully.
- Insert **150 ms of silence between chunks** inside a chapter so joins don't click.
- ExoPlayer plays m4a natively — no decoding work needed on the player side.

## Gemini TTS integration
- Model name lives in config; default `gemini-3.1-flash-tts-preview`. **Before writing the client, fetch https://ai.google.dev/gemini-api/docs/speech-generation and confirm the current model name, request schema, voice list, and audio output format** — the TTS line is in preview and changes.
- API surface: the **Interactions API** (`POST /v1beta/interactions`), not the legacy `generateContent`. Send `x-goog-api-key` + `Api-Revision: 2026-05-20` headers. Body: `{ model, input, response_format:{type:"audio"}, generation_config:{ speech_config:[{ voice }] }, store:false }`. `speech_config` is an array even for one speaker; do not send `background` (keeps the call synchronous). Rationale and the deliberate skip of `generateContent` are recorded in `docs/architecture.md` §2.
- Response is an `Interaction`: the audio is a `type:"audio"` block inside `steps[]` — base64 raw PCM in its `data` field (24 kHz / 16-bit / signed / LE / mono, no WAV header). Token counts are `usage.total_input_tokens` / `usage.total_output_tokens`.
- A style prompt is prepended to every chunk, e.g. `Read the following as a calm audiobook narrator, natural pacing, no commentary:`. The **voice and style prompt must be identical for every chunk of a book** or narration drifts. Store both on the book row.
- Language: do not set it explicitly, Gemini detects it. Send Arabic text as-is — no transliteration, keep diacritics.
- Limits: ~32k token context, ~16k output tokens (~10 min audio) per call. Target **3–4 minutes of audio per chunk** (~450–600 English words, ~350–450 Arabic words).
- Retry with exponential backoff on 429 and 5xx, max 5 attempts, jitter. Default concurrency **2** (configurable in Settings) — preview rate limits are tight.
- Each chunk's PCM is written to disk the moment it arrives. A failed chunk must never block the others.
- **Generation is resumable**: on app restart or worker restart, only chunks whose status is not `DONE` are regenerated. Nothing is ever re-billed unnecessarily.
- Record `inputTokens` and `outputTokens` per chunk (from `usage.total_input_tokens` / `usage.total_output_tokens`). Cost = input × $1/M + output × $20/M. Show the estimate before generation and the actual after.

## Text pipeline
1. **Import**: paste into a text field, or pick `.txt` / `.epub` via the Storage Access Framework (`ACTION_OPEN_DOCUMENT`).
   - EPUB = a zip: read `META-INF/container.xml` → OPF → spine order → strip XHTML to plain text, keeping chapter boundaries from the spine/nav.
2. **Clean**: normalise whitespace, join hyphen-broken line ends, drop lines that are only page numbers, drop repeated header/footer lines.
3. **Chapterise**: EPUB chapters if present; otherwise split on headings (`Chapter N`, roman numerals, all-caps lines, `الفصل`, `الباب`), with a fallback of fixed ~20-minute segments.
4. **Chunk**: split each chapter on sentence boundaries — `.` `?` `!` `؟` `۔` `。` and paragraph breaks — to reach the target size. **Never split mid-sentence. Never split a line of dialogue.**
5. Persist chapters and chunks in Room before any network call.

## Data model (Room)
- `books(id, title, author, language, voice, stylePrompt, model, sourceType, createdAt, status, totalDurationMs, estimatedCostUsd, actualCostUsd)`
- `chapters(id, bookId, index, title, filePath, durationMs, status)`
- `chunks(id, chapterId, index, text, pcmPath, durationMs, inputTokens, outputTokens, status, error)`
- `progress(bookId, chapterId, positionMs, updatedAt)`
- Status enum: `PENDING | GENERATING | DONE | FAILED`
- Files under `filesDir/books/<bookId>/` — internal storage, no permissions needed.

## Screens (Compose)
1. **Library** — books with progress bar and status badge ("Generating 12/40"). Tap to open player.
2. **Import** — paste box or file picker; shows detected chapter count and word count; voice picker with a **sample button** that generates one sentence in that voice so you can hear it before committing; style prompt field; cost estimate; Generate.
3. **Generation** — per-chapter progress, retry failed chunks, cancel, resume. Backed by WorkManager with a foreground notification.
4. **Player** — chapter list, play/pause, ±15s, scrub, speed 0.75–2.0×, sleep timer, auto-resume last position. Position saved every 5 seconds and on pause/stop.
5. **Settings** — API key, model name, default voice, default style prompt, concurrency, storage used, delete book.

## Acceptance tests (must pass on a real phone, not the emulator)
1. Paste 3,000 English words → 1 chapter, ~4 chunks → one `.m4a` → plays with **no audible seam** between chunks.
2. Paste 2,000 Arabic words → correct pronunciation, RTL displayed correctly in the chunk preview, no mid-sentence splits.
3. Kill the app mid-generation → reopen → only the missing chunks are regenerated, nothing already paid for is repeated.
4. Airplane mode → every finished book plays fully; close app, reopen, resume position is exact.
5. Force a 429 on one chunk → it retries and the book still completes with no permanent failure.
6. Lock screen shows title, chapter, and working play/pause/skip controls.

## Deliverables
- Android Studio project building a debug APK from `./gradlew assembleDebug`, pushed to GitHub.
- `README.md`: setup, where to put the API key, how to build the APK.
- `docs/architecture.md`: pipeline, threading model, file layout.
- API key must never appear in git.
