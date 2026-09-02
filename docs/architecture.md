# AudioNovel — Architecture

Living document. Each milestone fills in its section. Right now: M1 (text pipeline),
M2 (Gemini TTS client), M3 (Room persistence + MediaCodec/MediaMuxer encoding), and
M4 (Media3 offline player — `MediaSessionService`, resume, sleep timer; a temporary
debug screen, no real M5 screens, no WorkManager).

- Pipeline overview — below
- Threading model — below (M2 + M3 + M4)
- **File layout on device — filled in M3, §4**
- **Audio encoding — filled in M3, §5**
- **Gemini API findings — filled in M2, §2**
- **Playback — filled in M4, §6**
- **Room schema + resume logic — filled in M3, §7**

---

## 1. Pipeline overview

```
import text  ──►  clean  ──►  chapterise  ──►  chunk        (M1 — domain/text, pure JVM)
     │                                            │
   .txt/.epub bytes                        Chapter/Chunk rows
                                                  │
                                                  ▼
                              persist chapters + chunks in Room     (M3)
                                                  │
                                                  ▼
        GenerationWorker ──► GeminiTtsClient.synthesize(chunk)       (M2 client, M5 worker)
                                                  │  raw PCM per chunk → temp file
                                                  ▼
              when every chunk DONE: concat PCM + 150 ms silence     (M3)
                          ──► PcmAacEncoder (MediaCodec+MediaMuxer)
                                                  │  one .m4a per chapter
                                                  ▼
                     ExoPlayer / MediaSessionService, offline        (M4)
```

M2 is only the `GeminiTtsClient` box: `TtsRequest` in → raw PCM `ByteArray` + token
counts + USD cost out, with retry/backoff and a concurrency cap. No Room, no encoding,
no UI. The client returns audio **in memory**; writing PCM to temp files and the
resumable worker are M3/M5.

---

## 2. Gemini API findings (confirmed 2026-09-01)

Sources (fetched, not recalled): the speech-generation guide and the Interactions API
overview / reference under <https://ai.google.dev/gemini-api/docs/interactions/>.
Re-confirm before shipping while the model is still `-preview`.

### 2.1 Two API surfaces — we use the Interactions API

As of 2026 the speech-generation guide is split in two. Both drive the *same* model with
the *same* voices, PCM format, style-prompt mechanism and auto-language-detection — only
the JSON envelope differs.

| Surface | Endpoint | Notes |
| --- | --- | --- |
| **Interactions API** ← **we use this** | `POST /v1beta/interactions` | Beta. Google's forward-looking surface; pinned with `Api-Revision: 2026-05-20`. |
| Generate Content API (legacy) | `POST /v1beta/models/{model}:generateContent` | Still works; the docs recommend it "for stable production deployments". We **deliberately skip it** — see below. |

**Why the Interactions API and not `generateContent`:**

- `BRIEF.md` and `docs/tasks.md` were written before the split and described the
  `generateContent` shape (`responseModalities:["AUDIO"]`,
  `speechConfig.voiceConfig.prebuiltVoiceConfig.voiceName`, base64 in `inlineData`,
  `usageMetadata`). That was a snapshot, not a constraint — the brief's standing
  instruction is "fetch the docs and confirm", precisely to catch drift like this.
- The project owner chose the Interactions API for M2 so the codebase starts on the
  surface Google is investing in, rather than adopting a path already labelled "legacy".
- Tradeoff accepted: the Interactions API is **Beta** and "schemas may change / breaking
  changes may occur". Mitigations: (a) the `Api-Revision: 2026-05-20` header pins the
  wire format; (b) the response audio block is located by a tolerant tree-walk, not a
  rigid schema (see 2.4); (c) if it ever regresses, the migration back to
  `generateContent` — or forward to a new revision — is contained entirely to
  `data/remote/dto/` + `AudioBlockExtractor` + `DefaultGeminiTtsClient`'s parsing.
  Retry, concurrency, token/cost math and DI wiring are surface-agnostic. Nothing above
  `data/remote/` (repository, worker, UI) is affected.

### 2.2 Model

| Field | Value |
| --- | --- |
| Model id (config default) | `gemini-3.1-flash-tts-preview` — current, "Latest update: April 2026" |
| Alternatives | `gemini-2.5-flash-preview-tts`, `gemini-2.5-pro-preview-tts` |
| Input modality | Text only |
| Output modality | Audio only |
| Context window | **32k tokens** per TTS session (Limitations section) |
| Output token limit | 16,384 (model card) — audio bills at **~32 tokens / second** |
| Streaming | `stream:true` supported (SSE `step.delta` events). **Not used** — we take the whole PCM blob per chunk. |

`TtsConfig.model` stays `gemini-3.1-flash-tts-preview`; it is read from config, never
inlined at a call site, and frozen onto the `books` row at creation. Our chunks
(~350–600 words ≈ well under 2k input tokens) are far inside the 32k window.

### 2.3 Request (what `DefaultGeminiTtsClient` sends)

```
POST https://generativelanguage.googleapis.com/v1beta/interactions
x-goog-api-key: <API key from EncryptedSharedPreferences>
Content-Type: application/json
Api-Revision: 2026-05-20
```

```json
{
  "model": "gemini-3.1-flash-tts-preview",
  "input": "<stylePrompt>\n\n<chunk text>",
  "response_format": { "type": "audio" },
  "generation_config": {
    "speech_config": [ { "voice": "Algenib" } ]
  },
  "store": false
}
```

Rules (from the brief, confirmed against the docs):

- **Auth is the `x-goog-api-key` header, never `?key=`.** No request URL ever carries the
  secret, so even body-level HTTP logging cannot leak it. The logging interceptor also
  redacts the header.
- **The style prompt is prepended to the chunk text** inside `input`, separated by a
  blank line. There is no dedicated style field for TTS — the docs put all direction in
  the prompt text. Voice + style prompt are identical for every chunk of a book (frozen
  on `books`) or narration drifts.
- **`speech_config` is an array** even for a single speaker: `[{ "voice": "..." }]`.
  `speaker` and `language` are omitted.
- **No language field.** Gemini auto-detects (90+ languages; Arabic = `ar`, English =
  `en`). Arabic text is sent verbatim, diacritics intact.
- **`store: false`** — this is a personal app; we never use `previous_interaction_id` or
  `background`, so there is no reason to let Google retain the interaction (default is
  55-day retention on paid / 1-day on free).
- **`background` is unset**, so `interactions.create` is **synchronous** — it returns the
  completed interaction with the audio in it. Only `background:true` returns
  `status:"in_progress"` and requires polling `interactions.get` / webhooks.
- Single-speaker only. Multi-speaker (`speaker` per `speech_config` entry, ≤2) is out of
  scope for Phase 1.

### 2.4 Response (what the client parses)

An `Interaction` resource. Relevant parts:

```jsonc
{
  "status": "completed",
  "steps": [
    /* … model thoughts / tool steps … then the model_output step, which contains: */
    { "type": "audio",
      "data": "<base64 raw PCM>",
      "mime_type": "audio/l16;rate=24000",
      "sample_rate": 24000,
      "channels": 1 }
  ],
  "usage": {
    "total_input_tokens": 42,
    "total_output_tokens": 6720,
    "total_tokens": 6762
  }
}
```

- **Audio bytes:** the first block in the `steps` tree with `type == "audio"` and non-null
  `data`. Base64, decoded to a raw PCM `ByteArray` — **no WAV/RIFF header** (every SDK
  sample writes `base64.b64decode(...)` straight into a `wave` file at
  `rate=24000, sample_width=2, channels=1`). This is exactly the brief's format:
  **24 kHz, 16-bit signed, little-endian, mono**. The encoder (M3) consumes these bytes
  directly.
- The exact nesting of a `Step` around that audio block is not verbatim-documented (Beta;
  the reference is JS-rendered). `AudioBlockExtractor` therefore does a depth-first scan
  of the `steps` `JsonElement` for `type=="audio"` + `data`, tolerant of an extra
  wrapper level. `status` and `usage` are parsed with proper `@Serializable` types.
- `mime_type` is `audio/l16…` (may carry `;rate=` / `;codec=` params). The client
  accepts any value starting `audio/l16` (case-insensitive); anything else → treated as a
  malformed response and retried.
- **Tokens:** `usage.total_input_tokens` → `chunks.inputTokens`,
  `usage.total_output_tokens` → `chunks.outputTokens`. `total_tokens` is informational.
- Responses carry many extra fields (`id`, `model`, `total_thought_tokens`,
  `*_by_modality`, …) — `Json` is configured `ignoreUnknownKeys = true`.

### 2.5 Voices (30 prebuilt, confirmed 2026-09-01)

Sent as the `voice` field of a `speech_config` entry. Descriptor in parentheses.

```
Zephyr (Bright)      Puck (Upbeat)        Charon (Informative)
Kore (Firm)          Fenrir (Excitable)   Leda (Youthful)
Orus (Firm)          Aoede (Breezy)       Callirrhoe (Easy-going)
Autonoe (Bright)     Enceladus (Breathy)  Iapetus (Clear)
Umbriel (Easy-going) Algieba (Smooth)     Despina (Smooth)
Erinome (Clear)      Algenib (Gravelly)   Rasalgethi (Informative)
Laomedeia (Upbeat)   Achernar (Soft)      Alnilam (Firm)
Schedar (Even)       Gacrux (Mature)      Pulcherrima (Forward)
Achird (Friendly)    Zubenelgenubi (Casual)  Vindemiatrix (Gentle)
Sadachbia (Lively)   Sadaltager (Knowledgeable)  Sulafat (Warm)
```

`Algenib` (project default) is present. `domain/model/Voice.PREBUILT` carries the full
list with descriptors.

### 2.6 Style / tone control

Natural-language direction prepended to `input`. Default:
`Read the following as a calm audiobook narrator, natural pacing, no commentary:`.
Gemini 3.1 also supports inline tags (`[whispers]`, `[excited]`, …) — not used in
Phase 1 (would require markup in the source text).

### 2.7 Retry / rate limits — grounded in the docs

The Limitations section states outright: preview rate limits are tight, **and** "the
model occasionally returns text tokens instead of audio tokens, causing the server to
fail the request with a `500` error … you should implement automated retry logic."

- Retry on **429 and 5xx**, plus transient transport (`IOException`), **max 5 attempts**
  (brief). A 200 body with no audio block is treated as the same 500 quirk leaking
  through → retried.
- Backoff: base 1 s, factor 2, cap 32 s, **full jitter** (`random() × computed`), so the
  pre-attempt delays for attempts 2–5 fall in roughly `[0,1] [0,2] [0,4] [0,8] s`.
- `Retry-After` header (seconds) is honoured when present and larger than the computed
  backoff.
- A chunk that still fails after 5 attempts raises a typed `TtsException`; it never
  blocks sibling chunks (the M5 worker catches per-chunk and marks it `FAILED` for the
  next run).

**OkHttp timeouts** (from `TtsConfig`, not literals — like `model` / `voice` /
`concurrency`): connect 30 s, **read 300 s**, write 60 s, call 360 s. A synchronous
`interactions.create` holds the socket open while Gemini synthesises the whole
chapter's audio, so OkHttp's 10 s read-timeout default is far too short — on device
that failed a real chunk with `TtsException.Transport("Network error talking to
Gemini: timeout")` (`GeminiTtsClientTimeoutTest` reproduces it; `NetworkModuleTest`
asserts the config→client wiring). A timeout is an `IOException`, so it burns the
whole retry budget before surfacing.

**Per-chunk logging.** `DefaultGenerationRepository` logs (tag `GenerationRepository`)
a line at the start of each chunk (index + char count, never the text), and at the
end with the elapsed ms and outcome (`DONE` + byte/token counts, or `FAILED` + the
`TtsException` message). This is why the timeout above was diagnosable from a device
logcat; the API key never appears (it lives only in a redacted request header).

### 2.8 Concurrency

Preview limits are tight → default **concurrency 2** (from `TtsConfig`, Settings-override
in M5). A single `kotlinx.coroutines.sync.Semaphore(concurrency)` inside the client caps
in-flight calls across *all* callers; the M5 worker fans out one coroutine per pending
chunk and the semaphore is the throttle.

### 2.9 Cost

`cost = inputTokens × $1/1e6 + outputTokens × $20/1e6` (brief).

- **Actual** (after a call): from `usage.total_input_tokens` / `total_output_tokens`
  (`CostCalculator.cost`).
- **Estimate** (before generation, `CostEstimator.estimate`): from word count —
  `inputTokens ≈ words × 1.3`, and `outputTokens ≈ audioSeconds × 32` where
  `audioSeconds ≈ words / (wordsPerMinute / 60)` with `wordsPerMinute` ≈ 150 EN / 130 AR.
  Deliberately rough; surfaced in the UI as "~$X". Constants are documented in
  `CostEstimator`.

---

## 3. Threading model (M2 + M3 + M4)

- `GeminiTtsClient.synthesize` / `sampleVoice` run on `@IoDispatcher` (injected,
  swappable in tests).
- One client-scoped `Semaphore(TtsConfig.concurrency)` caps in-flight calls across all
  callers.
- Retry/backoff uses `delay()` (suspending, non-blocking). The delay function and RNG are
  injected, so unit tests run on virtual time with **zero** real waiting.
- Base64 decode is CPU-trivial and stays on the IO dispatcher.
- **M3:** every repository method wraps its DAO + file work in
  `withContext(@IoDispatcher)`. `PcmAacEncoder.encode` runs the whole
  MediaCodec/MediaMuxer loop on `@IoDispatcher`; PCM is streamed
  (`SequenceInputStream`), never fully buffered. `DefaultGenerationRepository`
  processes chunks **sequentially** in M3 — deterministic, and the client's
  semaphore is the real throttle; the M5 worker adds fan-out.
- **M4:** `PlayerService` runs a `CoroutineScope(SupervisorJob() +
  Dispatchers.Main.immediate)`. `ExoPlayer` is created and touched **only** on
  that main thread (Media3's requirement). Book loading (`getBook` / `getChapters`
  / `getProgress`) and every `progress` write hop to `@IoDispatcher` inside the
  repository, then return to main. The 5 s save loop, the sleep timer and the
  `PLAY_BOOK` handler are all `scope.launch` on main. `onDestroy` /
  `onTaskRemoved` do a single guarded `runBlocking { withTimeoutOrNull(1s) {
  saveProgress(...) } }` — the only blocking call in the milestone, and only in
  teardown. The debug `MediaController` is built and driven on the app main thread.
- Nothing blocks `Dispatchers.Main` outside that teardown flush.

---

## 4. File layout on device

Root: `context.filesDir/books/` — app-internal storage, **no runtime permissions**.
One directory per book, keyed by the Room `books.id`. All paths come from
`data/local/AudioFileLayout` (pure `java.io.File`, so repositories unit-test on the
JVM against a temp dir):

```
filesDir/books/
└── <bookId>/
    ├── ch00_chunk00.pcm     raw PCM per chunk — written the moment Gemini returns it,
    ├── ch00_chunk01.pcm     deleted only after the chapter's .m4a muxes successfully
    ├── ch00_chunk02.pcm
    ├── chapter_00.m4a       AAC-LC in MPEG-4 — one per chapter, kept
    └── chapter_01.m4a
```

- `chunkPcm(bookId, chapterIndex, chunkIndex)` → `ch%02d_chunk%02d.pcm`
- `chapterM4a(bookId, chapterIndex)` → `chapter_%02d.m4a`
- `deleteBook(bookId)` removes the whole `<bookId>/` tree; `LibraryRepository.deleteBook`
  calls it alongside `bookDao.deleteById` (rows cascade — see §7).
- `totalBytes()` / `bookBytes(bookId)` walk the tree for the Settings "storage used"
  figure.

---

## 5. Audio encoding (`audio/`)

Gemini PCM (`audio/l16`, 24 kHz / 16-bit signed LE / mono, no header — §2.4) →
one `.m4a` per chapter. Platform APIs only: **no ffmpeg, no third-party audio libs.**

| File | Role |
| --- | --- |
| `PcmFormat` | the format constants in one place — `SAMPLE_RATE_HZ 24000`, `BYTES_PER_SECOND 48000`, `SILENCE_GAP_MS 150`, `AAC_BIT_RATE 64000`; `durationMs(bytes) = bytes*1000/48000` (exact for any whole ms) |
| `SilenceGenerator` | `byteCount(ms)` / `silence(ms)` — 150 ms is **exactly 7 200 zero bytes** (48000·150/1000), no rounding |
| `PcmJoiner` | `joinedStream(parts, gapMs)` — a lazy `SequenceInputStream` of `[part0, silence, part1, silence, … , partN]`; silence **between** parts only, never leading/trailing. This is where the pad is made exact and is JVM-tested (`PcmJoinerTest`) |
| `ChapterEncoder` (interface) | `encode(pcmParts, output, gapMs = 150): EncodeResult`. Contract: throws on any codec/muxer failure, deletes its own partial `output`, **never touches `pcmParts`** |
| `PcmAacEncoder` | the real impl. `MediaCodec` (`audio/mp4a-latm`, `AACObjectLC`, 64 kbps, 24 kHz, mono) → `MediaMuxer` (`MUXER_OUTPUT_MPEG_4`), one track; drains encoder output to the muxer, signals EOS, `stop()`. On any throw: `codec.release()` + `muxer.release()` + `output.delete()`, then rethrow. Needs a device |

`EncodeResult.durationMs` is **PCM-derived** — `PcmFormat.durationMs(Σ parts + (n−1)·gap)` —
not read back from the muxed file, so chapter/book duration roll-ups are exact and
deterministic. The muxed container's `KEY_DURATION` additionally carries AAC encoder
priming + final-frame padding and, with no gapless edit list in the MP4, runs a few
AAC frames (~120 ms on the test device) *longer* than the PCM length — inaudible,
standard, and never used for roll-ups. `PcmAacEncoderTest` checks the container sits
in `[expected − 1 frame, expected + 4 frames]` and proves the exact 150 ms pad via the
*difference* between a padded and an unpadded encode (≈300 ms for two gaps — the
identical priming cancels).

**Delete-after-close.** `DefaultGenerationRepository.encodeChapterIfReady` deletes the
chunk `.pcm` files **only after** `encoder.encode` returns normally. If the muxer
throws, every `.pcm` stays on disk and the chapter stays not-`DONE`, so the next
`generateBook` pass re-encodes without re-billing a single chunk. Verified two ways:
`GenerationRepositoryResumeTest` (JVM, fake encoder throws) and
`PcmAacEncoderFailureTest` (instrumented, real muxer open failure).

---

## 6. Playback (`audio/`, M4)

Offline audiobook player: one `ExoPlayer` behind a `MediaSession`, hosted by a
`MediaSessionService` so playback + its notification / lock-screen controls survive
the Activity being destroyed. Media3 / ExoPlayer only — nothing streams.

### 6.1 Pieces

| File | Role |
| --- | --- |
| `PlayerFactory` | builds the one configured `ExoPlayer` — ±15 s seek increments, speech `AudioAttributes` + audio-focus, pause-on-noisy, `WAKE_MODE_LOCAL`. Shared by the service and `PlayerResumeSeekTest` |
| `PlaybackCommands` | the custom `SessionCommand` action strings + arg keys (`PLAY_BOOK`, `SAVE_NOW`, `SET_SLEEP_TIMER`) |
| `ResumeResolver` | pure `resolve(chapterIds, savedChapterId?, savedPositionMs) → ResumeTarget(index, positionMs)`; falls back to `(0, 0)` when there is no saved progress or the saved chapter is gone. JVM-tested |
| `PlaybackSpeeds` | the brief's 0.75×–2.0× range, presets, `clamp` |
| `PlayerService` | `@AndroidEntryPoint MediaSessionService` — the box below |

### 6.2 The service owns loading + saving

The UI is a thin `MediaController`. It never builds the playlist; it sends
**`PLAY_BOOK { bookId }`** and the service does the rest (it holds the injected
`LibraryRepository` / `PlaybackRepository`):

1. flush the previously-loaded book, then `getBook` + `getChapters` filtered to
   `DONE && filePath != null` (same source/order as `PlaybackRepository.chapterFiles`);
2. one `MediaItem` per chapter — `Uri.fromFile(...)` (a `file://` path under
   `filesDir`, offline), `MediaMetadata(title = chapter, artist = book title)`;
3. `getProgress(bookId)` → `ResumeResolver` → `setMediaItems(items, index, positionMs)`,
   `playWhenReady = true`, `prepare()`;
4. start the 5 s save loop.

**Position saving (AT4).** `progress` is written: every 5 s while loaded, on pause
(`onIsPlayingChanged(false)`), on chapter change (`onMediaItemTransition`), at end
of book (`STATE_ENDED`), and — synchronously, timeout-guarded — from `onTaskRemoved`
and `onDestroy`. Worst-case loss on a hard process kill is one 5 s interval, which
is the brief's contract. Durability across a real process restart is a plain Room
read of the same file (`PlaybackPersistenceTest`). Every save is **best-effort**: a
write that fails (e.g. the book was deleted while it was the loaded one — its
`progress` row has an FK to `books`) is logged and dropped, never allowed to crash
playback.

**Custom commands.** `onConnect` augments `super.onConnect(...)`'s session commands
with `PlaybackCommands.ALL` so a connected controller may send them. `SAVE_NOW`
flushes immediately (used by tests and could back a "save on background"). Sleep
timer: `SET_SLEEP_TIMER { minutes }` → `delay(minutes·60 s)` then `player.pause()` +
save; `0` cancels.

**Notification / lock screen (AT6).** Media3's `DefaultMediaNotificationProvider`
renders it from the session — play/pause + seek-prev/next + rewind/forward come
from the player's available commands and the ±15 s increments. Channel name:
`R.string.playback_channel_name`. `POST_NOTIFICATIONS` is requested once from
`MainActivity` on Android 13+. The service is declared `exported="true"`
(required by `MediaSessionService`) with `foregroundServiceType="mediaPlayback"`.

### 6.3 The M4 debug screen (temporary — deleted in M5)

There is no import/generation UI until M5, so `MainActivity` hosts a single
`ui/debug/DebugPlayerScreen` (no NavHost). It lists books, plays one, and drives
the full transport (play/pause, ±15 s, scrub, speed presets, sleep presets). Two
independent "add content" paths:

- **`[Add tone sample]`** → `debug/SampleBookFactory`: a 3-chapter book of distinct
  sine tones encoded to real `.m4a` via the M3 `PcmAacEncoder`, rows marked `DONE`.
  **100 % offline** — this is the only path the resume / AT4 / instrumented tests use.
- **`[Generate]`** (paste text + API-key field) → M1 `TextImporter` → `createBook`
  → M3 `GenerationRepository.generateBook`. The **only** network call in M4; kept in
  its own labelled section.

`PlayerServiceResumeTest` reuses `SampleBookFactory` (reaching the real app's Hilt
`SingletonComponent` — the one `PlayerService` injects from — via
`debug/PlayerTestEntryPoint` and `EntryPointAccessors.fromApplication`, so no
`HiltTestApplication` or custom runner), so the end-to-end player test is likewise
offline.

---

## 7. Room schema + resume logic (M3)

`data/local/AudioNovelDatabase` — schema **v1**, exported to
`app/schemas/com.audionovel.app.data.local.AudioNovelDatabase/1.json` (under version
control). `@TypeConverters(Converters)` stores `GenerationStatus` as its enum name.
Room enforces foreign keys, so deleting a `books` row cascades to its chapters,
chunks and progress row in one statement.

| Table | Entity | Notes |
| --- | --- | --- |
| `books` | `BookEntity` | `voice` / `style_prompt` / `model` frozen here at creation |
| `chapters` | `ChapterEntity` | FK → `books.id` `CASCADE`, `@Index("book_id")` |
| `chunks` | `ChunkEntity` | FK → `chapters.id` `CASCADE`, `@Index("chapter_id")` |
| `progress` | `ProgressEntity` | PK = `book_id` (one resume point per book), FK → `books.id` `CASCADE` |

**Column naming.** The brief's `index` column is a reserved word in SQLite, so it is
stored as `chapter_index` / `chunk_index`; the domain models
(`Chapter.index` / `Chunk.index`) map to it in `data/repository/Mappers.kt`. Other
multi-word columns use `snake_case` (`style_prompt`, `total_duration_ms`, …).

**Resume / no re-bill.** `ChunkDao.getPending(chapterId)` =
`SELECT * FROM chunks WHERE chapter_id = :id AND status != 'DONE' ORDER BY chunk_index`.
`DefaultGenerationRepository.generateBook` is built entirely on it:

1. per chapter, only `getPending` chunks are sent to `GeminiTtsClient.synthesize` —
   a `DONE` chunk is never re-requested, so its tokens are never billed twice;
2. each chunk: `GENERATING` → synthesize → write PCM temp file →
   `setResult(status = DONE, …tokens)`. A `TtsException` → `setResult(status = FAILED,
   error = …)` and the loop continues (a failed chunk never blocks its siblings);
3. when every chunk of the chapter is `DONE`: `encoder.encode` → on success record the
   `.m4a` + duration and delete the temp PCM; on failure leave it all for next time
   (§5). A chapter with **zero chunks** (a chapterisation anomaly — a stray heading
   line; `Chapteriser` now drops bodiless headings, but old data exists) has no audio
   to make, so it is marked `DONE` fileless rather than left to strand the book at
   `FAILED` forever. The player skips fileless-`DONE` chapters;
4. roll up: `books.total_duration_ms` = Σ chapter durations; `books.actual_cost_usd`
   = Σ `CostCalculator.cost(inputTokens, outputTokens)` over all chunks; book status
   `DONE` only when every chunk is `DONE` and every chapter is `DONE`.

`generateBook` is safe to call again after a crash, a process kill, or a partial
failure — it always resumes from database + disk state. No WorkManager in M3; the M5
worker just calls it.
