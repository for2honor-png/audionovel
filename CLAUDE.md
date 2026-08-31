# AudioNovel — Working Agreement

Personal Android app: import text → pick a Gemini TTS voice → generate the whole book
as audio on-device → play offline with full audiobook controls. Phase 1 scope is fixed
by [BRIEF.md](BRIEF.md); read it before touching anything. This file is the standing
contract for how the code is built.

---

## The rule that matters most

**Never mark a task done without building it.** After any change that could affect
compilation, run:

```
./gradlew assembleDebug
```

and report the result — pass or fail, with the actual error output. A task is not
"done" until `assembleDebug` is green. The same applies to `docs/tasks.md`: do not
tick a box until the build proves it.

Acceptance tests 1–6 in the brief run on a **real phone, not the emulator**. Do not
claim an acceptance test passes from a build alone.

---

## Stack (decided — do not substitute)

| Concern | Choice |
| --- | --- |
| Language | Kotlin, **Kotlin official code style** (`kotlin.code.style=official`) |
| Min / target SDK | minSdk 26, targetSdk = latest stable (currently 37), compileSdk 37 |
| Build | AGP 9.3.2, Gradle 9.5.0, JDK 17, **AGP built-in Kotlin** (no `kotlin-android` plugin) |
| UI | Jetpack Compose + Navigation Compose, Material 3 — **Compose only, no XML layouts** (the manifest is the only XML we hand-write; generated resource XML is fine) |
| Playback | **Media3 / ExoPlayer** with a `MediaSessionService` for background playback + notification/lock-screen controls |
| Persistence | **Room** — library metadata, chapters, chunks, resume positions (with KSP) |
| Networking | **Retrofit + OkHttp + kotlinx-serialization** for the Gemini API; OkHttp logging interceptor (API key redacted) |
| Background work | **WorkManager** — the generation job must survive the app being closed or backgrounded |
| Secrets | **EncryptedSharedPreferences** for the API key — entered once in Settings, never hardcoded, never committed |
| Audio encoding | **MediaCodec + MediaMuxer** only — `audio/mp4a-latm` AAC-LC, 64 kbps, mono, 24 kHz → one `.m4a` per chapter. **No third-party audio libraries, no ffmpeg.** MediaCodec/MediaMuxer are platform APIs, not dependencies. |
| Async | Coroutines + Flow everywhere; no `LiveData`, no `RxJava` |
| Architecture | **MVVM** with a **repository layer**: `UI (Compose) → ViewModel → Repository → (Room DAO \| Retrofit service \| MediaCodec \| ExoPlayer)` |
| DI | **Hilt** — `@HiltAndroidApp`, `@AndroidEntryPoint`, `@HiltViewModel`, `@HiltWorker` + `HiltWorkerFactory` |

### Audio format facts (from the brief — keep them in sync everywhere)

- Gemini returns **raw PCM: 24 kHz, 16-bit signed, little-endian, mono**.
- Each chunk's PCM is written to a temp file the moment it arrives.
- When every chunk of a chapter is present, concatenate PCM **in chunk order**, insert
  **150 ms of silence between chunks**, encode once → one `.m4a` per chapter.
- Delete temp PCM **only after `MediaMuxer` closes successfully**.
- Files live under `filesDir/books/<bookId>/` — internal storage, no runtime permissions.

---

## Configuration — model & voice are never hardcoded at call sites

There is a single config object (`TtsConfig`, provided via Hilt, defaults overridable in
Settings and persisted). Call sites read from it; they never inline a string literal.

| Setting | Default |
| --- | --- |
| `model` | `gemini-3.1-flash-tts-preview` |
| `voice` | `Algenib` |
| `stylePrompt` | `Read the following as a calm audiobook narrator, natural pacing, no commentary:` |
| `concurrency` | `2` |

The **voice and style prompt are frozen per book** — stored on the `books` row at
creation and reused for every chunk, so narration never drifts. Changing the Settings
default does not retroactively change an existing book.

Model name is in preview and changes: **before writing the Gemini client**, fetch
<https://ai.google.dev/gemini-api/docs/speech-generation> and confirm the current model
name, request schema, voice list, and audio output format. Record what you find in
`docs/architecture.md`.

---

## Package structure

Base package: `com.audionovel.app`

```
com.audionovel.app
├─ AudioNovelApplication.kt        @HiltAndroidApp, WorkManager Configuration.Provider
├─ MainActivity.kt                 single activity, @AndroidEntryPoint, hosts the NavHost
│
├─ data/
│  ├─ local/                       Room: entities, DAOs, database, type converters
│  ├─ remote/                      Gemini API: Retrofit service, request/response DTOs, TTS client
│  └─ repository/                  LibraryRepository, GenerationRepository, PlaybackRepository, SettingsRepository
│
├─ domain/
│  ├─ model/                       plain domain types (Book, Chapter, Chunk, Voice, GenerationStatus, TtsConfig)
│  └─ text/                        import → clean → chapterise → chunk (pure, unit-tested, no Android deps where possible)
│
├─ audio/                          PcmAacEncoder (MediaCodec+MediaMuxer), silence generation, PlayerService (MediaSessionService)
│
├─ work/                          GenerationWorker (@HiltWorker) + notification helper
│
├─ ui/
│  ├─ library/                     LibraryScreen + LibraryViewModel
│  ├─ importing/                   ImportScreen + ImportViewModel  (paste / SAF pick, voice sample, cost estimate)
│  │                               — named `importing`, not `import`, because `import` is a Kotlin keyword
│  │                                 and cannot be a package segment
│  ├─ generation/                  GenerationScreen + GenerationViewModel  (per-chapter progress, retry, cancel, resume)
│  ├─ player/                      PlayerScreen + PlayerViewModel
│  ├─ settings/                    SettingsScreen + SettingsViewModel
│  ├─ navigation/                  NavHost, routes
│  └─ theme/                       Material 3 theme (already scaffolded)
│
└─ di/                             Hilt modules: DatabaseModule, NetworkModule, RepositoryModule, ConfigModule
```

### Conventions

- **Layering is one-directional.** `ui` never imports `data`; it goes through a
  repository interface. `domain` has no Android framework imports except where a
  platform API is unavoidable (`domain/text` stays pure so it unit-tests on the JVM).
- **One public type per file**, file named after it. Kotlin official style, 4-space
  indent, trailing commas on multi-line.
- **Flows out of repositories**, `suspend` functions for one-shot work. ViewModels
  expose `StateFlow<UiState>`; screens collect with `collectAsStateWithLifecycle`.
- **No blocking I/O on the main thread.** Encoding, file I/O, and network run on
  `Dispatchers.IO` / `Dispatchers.Default`; inject dispatchers so they're swappable in tests.
- **Room `Status` enum**: `PENDING | GENERATING | DONE | FAILED`. Persist chapters and
  chunks *before* any network call.
- **Resumability is a hard requirement.** On worker/app restart, only chunks whose
  status is not `DONE` are regenerated. Nothing already generated is re-billed.
- **Never log the API key.** The OkHttp logging interceptor must redact the key header;
  never `Log.d` a full request URL that carries it.
- Strings that a user sees go in `res/values/strings.xml` (+ `values-ar` where it helps);
  RTL must render correctly — test with Arabic content.
- Tests: pure logic (`domain/text`, chunking, retry, cost math) → JVM unit tests;
  Room, encoder, player, worker → instrumented tests.

---

## Build / verify commands

This machine has no JDK on `PATH`. Builds run against the Android Studio JBR:

```
export JAVA_HOME="J:/android studio/jbr"   # JetBrains Runtime, JDK 25
```

(Kotlin 2.2.10 caps its JVM target at 24 and prints a harmless "falls back to
JVM_24" line under JDK 25 — the actual `jvmTarget` is 17, from `compileOptions`.)

```
./gradlew assembleDebug          # the gate — must be green before "done"
./gradlew testDebugUnitTest      # JVM unit tests (text pipeline, retry, cost)
./gradlew connectedDebugAndroidTest   # instrumented tests (Room, encoder, player) — needs a device
./gradlew lintDebug              # keep clean
```

## Deliverables (tracked in `docs/tasks.md`)

- Debug APK from `./gradlew assembleDebug`, pushed to GitHub.
- `README.md`: setup, where the API key goes, how to build the APK.
- `docs/architecture.md`: pipeline, threading model, file layout, Gemini API findings.
- **The API key must never appear in git.**
