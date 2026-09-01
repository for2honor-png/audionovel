# AudioNovel — Architecture

Living document. Each milestone fills in its section. Right now: M1 (text pipeline,
done) and M2 (Gemini TTS client, done for the client itself — no worker/UI yet).

- Pipeline overview — below
- Threading model — below (M2 portion filled; encoder/player portions land in M3/M4)
- File layout on device — stub, filled in M3
- **Gemini API findings — filled in M2, below**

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

## 3. Threading model (M2 portion)

- `GeminiTtsClient.synthesize` / `sampleVoice` run on `@IoDispatcher` (injected,
  swappable in tests).
- One client-scoped `Semaphore(TtsConfig.concurrency)` caps in-flight calls across all
  callers.
- Retry/backoff uses `delay()` (suspending, non-blocking). The delay function and RNG are
  injected, so unit tests run on virtual time with **zero** real waiting.
- Base64 decode is CPU-trivial and stays on the IO dispatcher.
- Nothing blocks `Dispatchers.Main`.

---

## 4. File layout on device

_Filled in M3 (Room + `filesDir/books/<bookId>/`)._

---

## 5. Audio encoding

_Filled in M3 (PcmAacEncoder: MediaCodec + MediaMuxer)._

---

## 6. Playback

_Filled in M4 (Media3 MediaSessionService)._
