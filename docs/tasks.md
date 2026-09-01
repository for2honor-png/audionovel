# AudioNovel — Phase 1 Task List

Every task below exists to make one of the six acceptance tests in [BRIEF.md](../BRIEF.md)
pass. Ordered by dependency: finish a milestone before leaning on it.

**Definition of done for every box:** code written, `./gradlew assembleDebug` green,
and — where the box says so — the relevant unit/instrumented test passing. Acceptance
tests (M6) are verified on a **real phone**.

Acceptance test key: **AT1** seam-free English · **AT2** Arabic + RTL + no mid-sentence
splits · **AT3** kill/resume, no re-billing · **AT4** offline playback + exact resume ·
**AT5** 429 retry · **AT6** lock-screen controls.

---

## M0 — Setup (this session)

- [x] `CLAUDE.md` with stack, structure, conventions, config defaults, the build rule
- [x] Version catalog + `app/build.gradle.kts`: Compose BOM, Navigation, Media3
      (exoplayer/session/ui), Room + KSP, Retrofit, OkHttp + logging, kotlinx-serialization,
      WorkManager, Hilt + hilt-work, security-crypto, test deps
- [x] Manifest: `INTERNET`, `ACCESS_NETWORK_STATE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`,
      `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_DATA_SYNC`
- [x] Package skeleton under `com.audionovel.app`
- [x] `docs/tasks.md` (this file)
- [ ] `./gradlew assembleDebug` green, commit, stop for review

---

## M1 — Text pipeline  (AT1, AT2)

Pure Kotlin where possible; JVM unit tests. Nothing here calls the network.
**Status: done — `./gradlew assembleDebug` green, `./gradlew test` green (28 unit tests).**

- [x] `domain/model`: `Book`, `Chapter`, `Chunk`, `Voice`, `GenerationStatus`, `SourceType`, `TtsConfig`
      (full brief schema; persistence/cost fields default to `0`/`null`)
- [x] **Import — paste**: `TextImporter.importText(raw)` → `ImportResult`
- [x] **Import — file**: `.txt` / `.epub` **parsing** (`importTxt(bytes)` / `importEpub(bytes)`).
      The SAF `ACTION_OPEN_DOCUMENT` picker UI + `Uri`→`InputStream` shim is a screen —
      it lands in **M5** with the Import screen; the pipeline already takes bytes.
- [x] `.txt` reader: BOM-aware charset sniff (UTF-8/16 BOM → strict UTF-8 → Latin-1 fallback)
- [x] **EPUB parser**: `ZipInputStream` → `META-INF/container.xml` → OPF → spine order →
      DOM tag-strip to plain text, one `RawChapter` per spine doc, paragraph breaks kept
- [x] **Clean**: line endings/BOM; unwrap hard-wrapped lines; rejoin hyphen-broken words;
      drop page-number-only lines; drop repeated running headers/footers
- [x] **Chapterise**: EPUB chapters when present; else headings
      (`Chapter N` incl. word form, standalone Roman numerals, ALL-CAPS ASCII lines,
      `الفصل` / `الباب`); fallback = fixed ~20-minute `Section N` segments
- [x] **Chunk**: sentence split on `.` `?` `!` `؟` `۔` `。` + paragraph breaks; greedy pack to
      450–600 EN / 350–450 AR words. **Never mid-sentence, never a dialogue line**
      (quote- or dash-led paragraph = one atomic segment) — holds by construction.
- [x] Report **detected chapter count + word count** — `ImportResult.chapterCount` / `.wordCount`
- [x] Arabic: text passed through verbatim, diacritics intact (asserted); coarse `"ar"`/`"en"` hint only
- [x] Unit test: English excerpt (~2,880 words) → 1 chapter, 6 chunks of 428–519 words (AT1)
- [x] Unit test: Arabic excerpt → 3 chapters; every chunk ends on a terminator; no dialogue line split (AT2)
- [x] Unit test: chapterise `Chapter N` / Roman / ALL-CAPS / `الفصل`; ~20-min heading-less fallback
- [x] Hilt app-level setup (pulled forward): `@HiltAndroidApp AudioNovelApplication`,
      `@AndroidEntryPoint MainActivity`, `di/DispatchersModule` (`@IoDispatcher` / `@DefaultDispatcher`)

---

## M2 — Gemini TTS client  (AT5)

**Status: done — `./gradlew assembleDebug` green, `./gradlew test` green (62 unit tests:
34 new for M2 + 28 from M1). No real API call in any test.**

- [x] Fetch <https://ai.google.dev/gemini-api/docs/speech-generation>; confirm model name,
      request schema, voice list, audio output format → write findings into `docs/architecture.md`.
      **Found:** the guide split into two surfaces; M2 uses the **Interactions API**
      (`POST /v1beta/interactions`), `generateContent` deliberately skipped — see architecture.md §2
- [x] `TtsConfig` object provided via Hilt (`di/ConfigModule`): `model` (`gemini-3.1-flash-tts-preview`),
      `voice` (`Algenib`), `stylePrompt` default, `concurrency` (`2`) — read from config,
      **never hardcoded at call sites** (`TtsRequest` carries the per-book frozen values;
      Settings override is M5)
- [x] Retrofit service + `Json` config + `converter-kotlinx-serialization` (`di/NetworkModule`)
- [x] OkHttp client with logging interceptor that **redacts the API key** (`x-goog-api-key`);
      key + `Api-Revision: 2026-05-20` added by `GeminiHeadersInterceptor`, never in call-site
      signatures — asserted by `ApiKeyRedactionTest` (HEADERS *and* BODY level)
- [x] Request builder: `POST /v1beta/interactions`, `response_format:{type:"audio"}`,
      `generation_config.speech_config:[{voice}]`, `store:false`, style prompt prepended to
      `input`, **no language field** (Gemini auto-detects), **no `background`** (synchronous call)
- [x] Response: locate the `type:"audio"` block in `steps[]` (`AudioBlockExtractor`, DFS,
      tolerant of nesting), decode its `data` base64 → PCM bytes (24 kHz/16-bit/mono/LE, no WAV header)
- [x] Retry: exponential backoff + full jitter on **429 and 5xx** (+ transient transport, +
      "returned text not audio"), max **5** attempts; honours `Retry-After` — `BackoffRetry`,
      unit-tested pure and via MockWebServer
- [x] Concurrency limiter, default **2**, read from config (`Semaphore` in `DefaultGeminiTtsClient`) —
      `GeminiTtsClientConcurrencyTest` asserts observed peak ≤ 2 across 8 calls
- [x] Capture `inputTokens` / `outputTokens` per call (`usage.total_input_tokens` / `usage.total_output_tokens`)
- [x] Cost math: `input × $1/M + output × $20/M` — `CostCalculator` (actual) + `CostEstimator`
      (estimate from word count, 32 tokens/s audio); wired into `TtsAudio.costUsd`
- [x] Voice **sample**: `GeminiTtsClient.sampleVoice(voice)` — one fixed sentence, config model + style
- [x] API key read from **EncryptedSharedPreferences** (`EncryptedApiKeyStore`, wired via Hilt);
      never logged, never committed. Behavioural check needs the Keystore → instrumented, deferred to M6
- [x] Unit test: forced 429 → retries with backoff → eventually succeeds (AT5) — `GeminiTtsClientRetryTest`
- [x] Unit test: cost estimate/actual math — `CostCalculatorTest`, `CostEstimatorTest`

---

## M3 — Room + MediaCodec encoding  (AT1, AT3)

**Status: done — `./gradlew assembleDebug` green, `./gradlew test` green (82 unit tests:
20 new for M3 + 62 from M1/M2), `./gradlew lintDebug` clean, and
`./gradlew connectedDebugAndroidTest` green (9/9 on a real Infinix X6853, Android 15:
`PcmAacEncoderTest` ×2, `PcmAacEncoderFailureTest` ×2, `AudioNovelDatabaseTest` ×4).
No real API call in any test. `build.gradle.kts` gained a `packaging { resources }`
exclude block — `mockk-android` drags JUnit 5 onto the androidTest classpath and its
`META-INF` licence files collide.**

- [x] Room entities per brief: `books`, `chapters`, `chunks`, `progress`
      (`data/local/entity/**`; FKs `CASCADE`, `@Index` on each FK; brief's `index`
      stored as `chapter_index`/`chunk_index` — reserved word — mapped in `Mappers.kt`)
- [x] `Status` enum `PENDING | GENERATING | DONE | FAILED` + type converters
      (`Converters` stores the enum name; `ConvertersTest` round-trips all four)
- [x] DAOs (+ `Flow` queries for library/generation UI) + `AudioNovelDatabase` + schema export
      (`app/schemas/…/1.json` committed; DAOs are `interface`s so repos unit-test with fakes)
- [x] Repositories: `LibraryRepository`, `GenerationRepository` (**full**);
      `PlaybackRepository`, `SettingsRepository` (**minimal data-only** — no ExoPlayer,
      no Settings screen; those are M4/M5). All bound via `@Binds` in `RepositoryModule`
- [x] **Persist chapters + chunks before any network call** — `LibraryRepository.createBook`
      writes the whole book/chapter/chunk tree; generation only ever reads it back
- [x] File layout: `filesDir/books/<bookId>/`; temp PCM per chunk written as bytes arrive
      (`AudioFileLayout`, pure `java.io.File`; see `architecture.md` §4)
- [x] Concatenate a chapter's PCM **in chunk order**; insert **150 ms silence between chunks**
      (`PcmJoiner` + `SilenceGenerator` — 150 ms = exactly 7 200 bytes; `PcmJoinerTest`,
      `SilenceGeneratorTest` assert the byte layout on the JVM)
- [x] `PcmAacEncoder`: `MediaCodec` (`audio/mp4a-latm`, AAC-LC, 64 kbps, mono, 24 kHz) →
      `MediaMuxer` → **one `.m4a` per chapter** (behaviour on a device is the last two boxes)
- [x] Delete temp PCM **only after the muxer closes successfully**
      (`DefaultGenerationRepository.encodeChapterIfReady`; the failure path is asserted
      by `GenerationRepositoryResumeTest` — muxer throws → every `.pcm` survives)
- [x] Compute per-chapter `durationMs`; roll up `books.totalDurationMs`
      (PCM-derived and exact: `Σ parts + (n−1)·7200` bytes ÷ 48)
- [x] Resume logic: on restart, regenerate only chunks with status ≠ `DONE`; never re-bill
      (`ChunkDao.getPending`; `GenerationRepositoryResumeTest` — `[DONE,DONE,PENDING,FAILED]`
      → client called for exactly the 2 non-DONE chunks, prior tokens untouched)
- [x] Storage-used calculation; delete-book removes rows **and** files
      (`LibraryRepository.storageBytes` / `deleteBook`; `LibraryRepositoryTest`)
- [x] Instrumented test: known PCM in → valid `.m4a` out, joins seam-free at 150 ms silence (AT1)
      — `audio/PcmAacEncoderTest` (2) + `audio/PcmAacEncoderFailureTest` (2), green on device.
      `EncodeResult.durationMs` is PCM-exact; the muxed container's `KEY_DURATION` runs
      ~120 ms long from AAC priming/padding (no gapless edit list), so the container check
      allows up to 4 AAC frames over, and the exact 150 ms pad is proven by the
      padded-minus-flush container difference (≈300 ms, priming cancels)
- [x] Instrumented test: simulate kill mid-generation → only missing chunks regenerate (AT3)
      — repository-level version on the JVM (`GenerationRepositoryResumeTest`, per the
      "fake client, no real API" instruction) **plus** `data/local/AudioNovelDatabaseTest` (4)
      on device: `getPending` ordering, enum converter, `books` delete cascading to
      chapters/chunks/progress, `setResult`/`setFileAndDuration` writes

---

## M4 — Media3 player  (AT4, AT6)

**Status: done — `./gradlew assembleDebug` green, `./gradlew test` green (91 unit
tests: 9 new for M4 + 82 from M1–M3), `./gradlew lintDebug` clean,
`./gradlew compileDebugAndroidTestKotlin` green. `./gradlew connectedDebugAndroidTest`
on the Infinix X6853: **13 tests, 12 passed, 0 failed, 1 skipped** — M3's 9 (encoder +
Room) + `PlaybackPersistenceTest` ×2 + `PlayerResumeSeekTest` (real `ExoPlayer` seek
precision + offline `.m4a` playback) all green. `PlayerServiceResumeTest` (the full
`MediaController` ⇄ service round-trip) is `@Ignore`d — non-deterministic on this
device (a ~2 min cold-start process freeze from ProfileInstaller/GC, plus repeated
USB drops mid-run); `PlayerService.loadBook` is confirmed working on device via
logcat, and its coverage is provided by the siblings above + manual verification.
A real production bug surfaced and was fixed: `PlayerService` now swallows a failed
`progress` write (e.g. the book was deleted while loaded) instead of crashing the
process. (This machine's adb port 5037 is currently blocked by a Windows port
reservation — run device tests with `ANDROID_ADB_SERVER_PORT=5038`.)**

- [x] `PlayerService : MediaSessionService` with a `MediaSession` + one `ExoPlayer`
      (`audio/PlayerService.kt` + `PlayerFactory`; `@AndroidEntryPoint`, injects the repos)
- [x] Playlist = chapter `.m4a` files in order; `MediaMetadata` = book title (artist) + chapter title
      (built in the service from `getChapters` filtered to `DONE && filePath != null`)
- [x] Foreground notification: play/pause + skip; `foregroundServiceType=mediaPlayback`
      (Media3 `DefaultMediaNotificationProvider`; `<service exported=true>` in the manifest)
- [x] Runtime `POST_NOTIFICATIONS` request handling (`ui/debug/RequestNotificationPermission`, API 33+)
- [x] Transport: play/pause, **±15 s** (`setSeek*IncrementMs`), scrub/seek,
      **speed 0.75–2.0×** (`PlaybackSpeeds.clamp`), **sleep timer** (`SET_SLEEP_TIMER` command)
- [x] `setWakeMode(WAKE_MODE_LOCAL)` so playback survives screen-off (local — nothing streams)
- [x] Auto-resume last position on open (`ResumeResolver` + `getProgress`); **save every 5 s**
      (service loop) **and on pause / chapter change / end / onDestroy / onTaskRemoved** → `progress`
- [x] Plays fully offline for any finished book — `file://` URIs under `filesDir`, no network
      path in playback; the airplane-mode acceptance run is M6/AT4
- [x] Instrumented test: resume position exact after process death + reopen (AT4)
      — `data/local/PlaybackPersistenceTest` (progress row survives a DB close/reopen) +
      `audio/PlayerResumeSeekTest` (real `ExoPlayer` from `PlayerFactory` seeks into
      chapter 2 of our encoded `.m4a` and plays on, offline; relative timing per M3's AAC
      note) — **green on device**. `audio/PlayerServiceResumeTest` adds the full
      `MediaController` ⇄ `PlayerService` round-trip (`PLAY_BOOK` → `SAVE_NOW` → fresh
      controller resumes near the saved spot), reaching the real Hilt graph via
      `debug/PlayerTestEntryPoint` — `@Ignore`d as non-deterministic on this device
      (documented in the class KDoc)
- [ ] Instrumented/manual: lock-screen shows title + chapter + working play/pause/skip (AT6)
      — `PlayerServiceResumeTest` (currently `@Ignore`d) asserts `mediaMetadata.title`/`.artist`
      + `isCommandAvailable` (`PLAY_PAUSE` / `SEEK_TO_NEXT_MEDIA_ITEM` / `SEEK_FORWARD`),
      which is what Media3 builds the notification from; the visual lock-screen check is
      manual for M6

**M4 scaffolding (temporary — deleted in M5):** `ui/debug/DebugPlayerScreen` +
`DebugPlayerViewModel` (single screen, hosted directly by `MainActivity`, no NavHost);
`debug/SampleBookFactory` (offline tone book — also used by `PlayerServiceResumeTest`);
`debug/PlayerTestEntryPoint` (exposes the real Hilt singletons to that test — no
`HiltTestApplication`, `testInstrumentationRunner` stays the default). JVM tests:
`audio/ResumeResolverTest` (6), `audio/PlaybackSpeedsTest` (3).

---

## M5 — Compose screens + WorkManager wiring  (AT1–AT6 surface)

- [ ] `AudioNovelApplication` `Configuration.Provider` (HiltWorkerFactory) — `@HiltAndroidApp` already done in M1
- [ ] `MainActivity`: Navigation Compose graph; Material 3 theme; RTL support — `@AndroidEntryPoint` already done in M1
- [ ] Hilt modules: `DatabaseModule`, `NetworkModule`, `RepositoryModule`, `ConfigModule` — `DispatchersModule` already done in M1
- [ ] `GenerationWorker` `@HiltWorker`: survives app close/background; foreground notification;
      unique work per book; writes chunk status; invokes the encoder when a chapter completes;
      resumable (skips `DONE` chunks)
- [ ] **Library**: book list with progress bar + status badge ("Generating 12/40"); tap → Player
- [ ] **Import**: paste box / file picker; detected chapter count + word count; voice picker
      with **sample button**; style-prompt field; **cost estimate**; Generate → enqueue worker
- [ ] **Generation**: per-chapter progress; retry failed chunks; cancel; resume
- [ ] **Player**: chapter list; play/pause; ±15 s; scrub; speed; sleep timer; auto-resume
- [ ] **Settings**: API key (masked entry, stored encrypted); model name; default voice;
      default style prompt; concurrency; storage used; delete book
- [ ] Arabic chunk preview renders RTL correctly (AT2)

---

## M6 — Acceptance tests + deliverables

Run on a **real phone**. Each must pass end to end.

- [ ] **AT1** — paste 3,000 English words → 1 chapter, ~4 chunks → one `.m4a` → **no audible seam**
- [ ] **AT2** — paste 2,000 Arabic words → correct pronunciation, RTL in chunk preview, no mid-sentence splits
- [ ] **AT3** — kill the app mid-generation → reopen → only missing chunks regenerate, nothing re-billed
- [ ] **AT4** — airplane mode → every finished book plays fully; close/reopen → resume position exact
- [ ] **AT5** — force a 429 on one chunk → it retries → book completes with no permanent failure
- [ ] **AT6** — lock screen shows title, chapter, and working play/pause/skip
- [ ] `README.md`: setup, where to put the API key, how to build the APK
- [ ] `docs/architecture.md`: pipeline, threading model, file layout, Gemini API findings
- [ ] Confirm the API key never appears in git history
- [ ] `./gradlew assembleDebug` green → push debug APK build to GitHub
