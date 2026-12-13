# AGENTS.md — Siz (com.seekit.siz)

Android voice assistant: a floating overlay that listens for a wake word, routes phrases locally where it can
(aliases + fuzzy matching), and falls back to a DeepSeek planner for compound or screen-driven tasks.

## Build

```bash
export ANDROID_HOME=/root/android-sdk ANDROID_SDK_ROOT=/root/android-sdk
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export GRADLE_OPTS="-Xmx1280m"
./gradlew assembleDebug testDebugUnitTest --no-daemon --max-workers=2 --console=plain
```

APK lands at `app/build/outputs/apk/debug/app-debug.apk`. Copy it to `/root/siz-builds/` before handing it over.

## Hard constraints on this host

- **4 vCPU / 3.9 GB RAM.** One Gradle run at a time. `--max-workers=2` and `-Xmx1280m` are not optional; more
  heap gets the JVM OOM-killed mid-build. Never run two builds concurrently.
- A build takes **1–3 minutes**; a clean rebuild ~3–4. Do not kill a build unless it is genuinely stuck — killing
  it corrupts the incremental Kotlin caches and the next run fails with
  `Storage for [...] is already registered`. Recovery: `./gradlew --stop`, delete `app/build/kotlin` and
  `.gradle/8.10/executionHistory`, rebuild.
- There is **no device and no emulator**. Nothing here can verify UI behaviour on a phone. Do not claim a visual
  fix works — say what changed and what to check.
- The Liquid Glass AAR (`com.github.QWEA0:liquidglass:v2.0.11`) ships **arm64-v8a only**, which matches the only
  ABI Siz builds for.

## Architecture

| File | Role |
|---|---|
| `SizVoiceService.kt` | Foreground service: wake word, recognizer, session state, routing, watchdog |
| `SizOverlayView.kt` | The overlay: glass pill (status, pause, close), text row, answer sheet, glow |
| `CommandRouter.kt` / `CommandText.kt` | Local-first routing: aliases, fuzzy match, "is this complex?" |
| `DirectActions.kt` | Intent-based actions (play, search, dial, settings, media control) |
| `PlannerClient.kt` | DeepSeek planner: `next()` for screen steps, `answer()` for factual answers |
| `WebSearchClient.kt` | Keyless DuckDuckGo lookup for factual questions |
| `MathQuestion.kt` | Local arithmetic — never send sums to search |
| `AnswerText.kt` | Markdown → styled rows (bold spans, hanging bullets) |
| `ConversationMemory.kt` + `ConversationStore.kt` | Short-term subject memory, persisted across service restarts |
| `ChatActivity.kt` + `ChatStore.kt` | In-app chat screen (answers only, no phone commands) |

## Rules learned the hard way

1. **Answer text: never measure offsets before stripping markers.** `AnswerText.rows` builds spans in one pass;
   doing replacements first shifted the ranges past the end of the string and the answer card failed to render.
2. **Every async path must end the session.** A command that never reaches `finishCommandSession()` leaves Siz
   "busy" forever and silently drops every later utterance. `armSessionWatchdog()` guards new paths.
3. **Media intents must target a concrete, known package.** A provider-less `MEDIA_PLAY_FROM_SEARCH` raises the
   Android "Open with" chooser (every player claims it), which hides the provider and makes verification fail.
4. **Verify playback from audio**, not from the provider's UI: `AudioManager.isMusicActive` covers players Siz
   does not know.
4a. **BitChord (`com.music.bitchord`) exposes a `MediaBrowserService`, verified on the user's phone.** A bare
   "play <song>" goes through `BrowserPlayback` → `MediaController.transportControls.playFromSearch`, which
   starts playback with the app in the background. Spotify and YouTube Music open their own search screens, so
   BitChord stays the preferred target. The service path falls back to the intent only when the session
   refuses.
4b. **Glass means `LiquidGlassView`, everywhere.** `GlassPanelLayout` is the pre-library panel and paints an
   opaque `#F02B2D33 → #F0121318` surface — on screen that reads as a black slab, not glass. New and restyled
   surfaces in the app shell, cards and nav use `com.example.liquidglass.LiquidGlassView`; the only exception is
   where an opaque card is genuinely wanted.
5. **The glass surface must be sized to its content.** A `LiquidGlassView` that grows with a child leaves the
   lower part unglassed — that seam was a shipped bug. Give panels explicit heights.
6. **Local first.** Anything the phone can do without the network (aliases, arithmetic, media control) must not
   touch the planner.

## Testing

Unit tests are JVM-only and must not touch `android.*` classes. Put pure policy in a plain `object`/`class` and
test that — e.g. `MathQuestion`, `AnswerIntent`, `MediaProviderSelection`, `ConversationMemory`. Current suite:
~131 tests, all passing; keep it green before shipping.

## Shipping

Version bump lives in `app/build.gradle.kts` (`versionCode` + `versionName`). APKs go to `/root/siz-builds/` and
to a GitHub release on `AetherLapse/Siz-Agent`. The release note must state the versionCode, the test count and
the honest limits of what was verified.
