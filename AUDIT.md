# Deep audit — correctness and performance

Branch: `arena/76b5130e-androidharness-remastered` · 2026-12-04

Two questions: why the shipped APK arrives broken, and why this build stutters
where the original felt smoother. Findings are ranked by user-visible impact,
with file:line so each one can be verified.

The important conclusion up front: **most of the lag is not a bug in this code — it
is that you are running a debug build with no baseline profile.** The fixes below
remove real waste, but they are worth roughly a few percent, not the difference you
are feeling. Section 2.1 is the one that matters.

---

## Part 1 — the broken APK download

### What is actually wrong

`upload-artifact@v7` does not store the APK. It **re-compresses** the file into the
artifact's own zip. The `.apk` you extract is therefore a *different byte stream*
from the one `apksigner` produced, and nothing in CI ever opened or validated it.
Two silent failure modes followed:

1. A truncated or interrupted artifact download still extracts to something that
   looks like an APK and fails on install — no checksum, no error, no signal.
2. Nothing in either workflow ran `unzip -t`, `apksigner verify` or `aapt badging`,
   so a genuinely corrupt archive could ship green.

I could not inspect your download myself: the sandbox cannot reach GitHub's
artifact blob store (`productionresultssa19.blob.core.windows.net` returns `EOF`).
The APK contents look structurally sound — no case-colliding asset names (the
classic "extracts on Linux, collides on Windows/FAT" bug) and no path near the
260-character limit — so the archive is very likely fine and the damage was in
transfer.

### Prepared, waiting on you (`5a30dd5`, held locally)

Both workflows get: `unzip -t` on the built APK, an asserted
`apksigner verify --print-certs`, `aapt2 badging` output, a published
`SHA256SUMS.txt`, `if-no-files-found: error`, and `compression-level: 0` so the
artifact stores the byte-identical APK that was verified instead of a re-compressed
copy. You asked to handle the workflow side later, so this commit is parked.

> **Why it is parked:** the GitHub token in this session has no `workflows` scope
> (`x-oauth-scopes` is empty), so `git push` rejects any commit touching
> `.github/workflows/`. I did not rewrite history to sneak it through.

### Workaround now

Download with something that retries cleanly and discard a stalled transfer rather
than resuming into it — a partial resume is the usual cause of this exact symptom.
Use the **"Debug build"** workflow, which names the file `.apk` directly inside
`dist/` instead of wrapping it in the PR artifact.

---

## Part 2 — why it lags

### 2.1 The build you are running is a debug build — this is the main cause

`app/build.gradle.kts`:

- CI only ever runs `assembleDebug`.
- `release` has `isMinifyEnabled = true` and `isShrinkResources = true`; `debug`
  has neither, and does not set `isDebuggable = false`.
- No dex optimization, no R8 inlining, no dead-code removal, all `BuildConfig.DEBUG`
  fast-paths and logs live, interpreted-mode ART warmed by JIT on every install.
- The ~24-minute CI build is itself a symptom: unminified dex over a huge
  dependency graph.
- `release` is already signed with the debug keystore
  (`signingConfig = signingConfigs.getByName("debug")`), so a release APK installs
  with **zero extra setup**. The only difference is that it is fast.

On Compose this is routinely a 20–40% frame-time difference — the direct answer to
"animations don't run well". Recommended: build `assembleRelease` for device
testing and keep the debug APK for crash reports. All four ABIs stay, per your
choice.

### 2.2 No baseline profile — the best value-per-hour change after 2.1

There is no baseline profile anywhere in the repo and no `androidx.profileinstaller`
dependency. ART therefore ships no AOT-compiled hot code and warms Compose and
startup by JIT on the user's device, on every install. This hurts cold start and
first-interaction jank most. Add `androidx.profileinstaller` plus the
`androidx.baselineprofile` plugin and a generated rule set.

### 2.3 Fixed in this branch

Each of these was a real, measurable waste:

| Commit | Fix |
|---|---|
| `9417bb0` | **60-second whole-screen ticker.** `ChatScreen.kt` ran a `produceState` clock reassigning `System.currentTimeMillis()` every 60 s for the screen's whole lifetime, invalidating the entire composition — message list included — whether or not anything was scheduled. Now keyed on `automations`, and it returns immediately when nothing is due, queued or active. |
| `9417bb0` | **Per-frame wordmark allocations.** The `Canvas` rebuilt a `Brush.verticalGradient`, a list and a `SolidColor` **on every frame at 60 fps** on the start screen. Now remembered; the monogram is painted through one local function and the sweep clip stays in canvas coordinates. |
| `d89ff93` | **Hot-path `Regex` construction.** `MarkdownText.isTableStart` compiled a fresh `Regex(":?-+:?")` per delimiter cell, and the block parser calls it **once per line on every streamed re-parse, on the main thread**. Hoisted to a val — `SpeechText` already did this correctly. |
| `d89ff93` | **Per-row animatables in the sidebar.** Project, workspace and chat rows each animated their corner radius with `animateDpAsState` *and* their fill with `animateColorAsState`. Every settling frame allocated a new `RoundedCornerShape` and re-drew the row, across the densest list in the app. Selection is now an instant swap on the shared `HarnessRoundedShape`; only the chevron rotation stays animated. This also brings those rows to `HarnessCorner = 20.dp` instead of 12/14/16/22/28 dp, fixing the pill-radius drift you flagged. |
| `d89ff93` | **`fsync` on every token tick.** `TaskControlStore.update` encoded the whole record, wrote a temp file and `fd.sync()`ed it every 2.5 s for the token/cost counter. Now short-circuits when the transform changed nothing. |
| `d6fbb60` | **Message-list folds out of the composition.** Eight per-turn maps used `remember(state.messages)`. That is worse than it looks: `remember`'s key comparison runs a **structural `equals` over every message on each recomposition**, and the streaming tick republishes state ~60×/s while `messages` is unchanged. Each tick therefore paid a full-list equality scan. Now `derivedStateOf`, so the fold runs when a row reads it and snapshot tracking decides if anything changed. |
| `d6fbb60` | **Wordmark engraving regression in my own earlier fix** — hoisting the gradient out of the draw lambda dropped the glyph box's vertical offset, shifting the engraving under the sweep. Origin restored. |
| `aafd0cb` | **Release: R8 can now strip the crashing prefetch branch.** The app sets `ComposeFoundationFlags.isPausableCompositionInPrefetchEnabled = false` because that path crashes in `LayoutNode.onChildRemoved`. As a mutable static field, R8 had to keep both branches. `-assumevalues` pins the value release builds may assume, which is what Compose documents the field for. |

### 2.4 `ChatUiState` — the largest remaining structural cost

`ChatViewModel.kt:86` — `data class ChatUiState(` … `) {` at line 230: **113 fields**,
no `@Immutable`/`@Stable`, consumed at `ChatScreen.kt:245` as
`viewModel.state.collectAsStateWithLifecycle().value` and threaded into 11 child
composables that declare `state: ChatUiState`.

1. **Compose treats it as unstable**, so any field change invalidates every reader;
   parameter equality cannot short-circuit, and rows that did not change re-run.
2. **`streamingText` changes every 16 ms** (`RunManager.STREAM_FLUSH_MS`), i.e. ~60
   new 113-field instances per second. The delta *batching* in `RunManager`
   (`flushDeltas`) is genuinely good — the consumption side is the problem.
   `mirrorLive` also runs `withCurrentAction()`, a second 113-field `copy()` per
   tick. (I started memoising that and reverted it: the cheap version read a stale
   state, and 113 reference writes is not worth a wrong label.)

Recommended, in payoff order: add `@Immutable` once members are confirmed stable;
split the streaming fields (`streamingText`, `streamingThinking`,
`streamingMessageId`, `runningCalls`, `codeDrafts`) into their own small holder so
text streaming stops invalidating screen-level readers — the list already keys live
items by `streamingMessageId`, so it is a wiring change; then move the ~30 static
config mirrors (`planningModels*`, `*Model`, `resumePrompt`, `maxOutputTokens`,
`fallbackDefaults`, …) out to `AppSettings` reads.

### 2.5 Smaller findings, with impact notes

| Where | Finding | Impact |
|---|---|---|
| `MainActivity.kt:256` | `runBlocking { container.settings.settings.first() }` in `onResume`, on the main thread, every resume | Medium — a DataStore read on every return to foreground. |
| `ChatScreen.kt` | ~22 `collectAsStateWithLifecycle` collectors in one composable | Medium — each is a subscription and invalidation scope; splitting per region would localize invalidations. |
| `HarnessGlass.kt:260` | 16 `harnessGlass` call sites; non-liquid mode runs a real `blur(20.dp)` per element | Medium on low-end GPUs. Memoisation is already careful; consider a "reduce effects" setting that drops the blur. |
| `HarnessApp.kt:45` | `ComposeFoundationFlags` set at startup to disable prefetch composition | **Correct** — it fixes a real crash. Only its release-build dead code was an issue (fixed in `aafd0cb`). |
| 49 `rememberInfiniteTransition` across 21 files | Each is an always-running animation clock while composed | Low individually, but they compose; gate decorative ones behind the same reduce-effects setting. |
| `MessageComposer.kt:244` | `LaunchedEffect` keyed on `levels`, so it relaunches per audio sample while Groq locks the recording | Low — only while recording; cheap body. |

### 2.6 Checked and clean

- **No main-thread disk or network I/O in `ui/`** — image work goes through
  `withContext(Dispatchers.IO)`; `ActivityReader` pretty-prints JSON on
  `Dispatchers.Default`.
- **`SecretRedactor`** — all 37 patterns are hoisted `val`s; only the loop is per
  call. Correct.
- **Message list** — stable keys, explicit `contentType` on every `indexedItem`,
  precomputed lookup maps, `derivedStateOf` for scroll-dependent values.
- **Streaming publication** — batched at 16 ms; side questions drain-then-flush at
  32 ms (`ChatViewModel.kt:1419`).
- **Infinite transitions on activity glyphs** — correctly gated on `live && motion`.
- **`Room.databaseBuilder`** — `.build()` only constructs the wrapper; no eager
  disk work in `AppContainer`.
- **No `AsyncImage` without a bounded size**; no `runBlocking` on the compose path
  besides the `onResume` read above.
- **No case-colliding asset names or over-long paths inside the APK.**

---

## Recommended order of work

1. **Ship a release-flavoured APK** — largest single smoothness win, zero code risk
   (§2.1). Needs the workflow patch you asked me to hold.
2. **Add a baseline profile** — best value per hour (§2.2).
3. **`@Immutable` on `ChatUiState`**, then split streaming state out (§2.4).
4. Reduce-effects setting for glass blur + decorative animations (§2.5).
5. Move the `onResume` settings read off the main thread (§2.5).
