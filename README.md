# Siz

### Tired of slow Gemini on Android? Want an experience like Siri / Bixby?

**Try Siz.**

A local-first AI agent for Android. Voice is the interface, execution is the product: she
executes local commands in under 300 ms, lives in a floating pill, reads the screen, drives other apps,
and verifies what actually happened. Say **"Sis"** — or hold the assistant button — and talk.

<p>
  <a href="https://github.com/AetherLapse/Siz-Agent/releases/latest">
    <img src="https://img.shields.io/badge/Download-APK-8B5CF6?style=for-the-badge&logo=android&logoColor=white" alt="Download APK">
  </a>
  <img src="https://img.shields.io/badge/status-beta-orange?style=for-the-badge" alt="Beta">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+">
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/license-MIT-6B7280?style=for-the-badge" alt="License: MIT">
  </a>
  <a href="https://aetherlapse.github.io/Siz-Agent/">
    <img src="https://img.shields.io/badge/Website-Landing_Page-E10600?style=for-the-badge" alt="Siz landing page">
  </a>
</p>

<p align="center">
  <a href="https://aetherlapse.github.io/Siz-Agent/"><b>🌐 Landing page</b></a> ·
  <i>Wake word runs on-device. Commands run locally. The cloud is only called when a question actually needs it.</i>
</p>

---

## Why Siz exists

Modern phone assistants are slow because they think out loud: open an app, take a screenshot,
send it to a model, wait, tap, take another screenshot, wait again. A simple "play Raabta" can
take twenty seconds and a dozen round trips.

Siz does the opposite.

- **The wake word is local.** A quantised sherpa-onnx model listens for "Sis" on the phone. No
  audio leaves the device while idle.
- **Commands are routed locally first.** Torch, volume, brightness, calls, timers, alarms, media
  transport, battery — these are direct actions that never touch a network.
- **The pill is an overlay, not an app.** It stays where you are. She doesn't launch herself.
- **Answers come back in the card.** Weather, maths, web answers, song now-playing with cover
  art, screen summaries — all rendered in Siz rather than pushed into another app's UI.
- **The cloud is for ambiguity, not for everything.** A planner model is used for multi-step or
  screen-driving work. The fast path is local.

## What she can do today

| | |
|---|---|
| **Calls** | by contact name, pick a SIM (`via sim 2`), place with one confirmation-free tap |
| **Messaging** | SMS, WhatsApp, Telegram, email — compose and send with confirmation |
| **Media** | play, pause, next, previous, volume steps and ringer modes, default player selection |
| **Device** | torch, brightness, rotation, battery, timers, alarms, calculator |
| **Screen** | read what's on screen (accessibility), summarise or translate it with confirmation |
| **Apps** | open anything installed, deep-link into search in 30+ apps |
| **Questions** | keyless web search for factual answers, on-device arithmetic, Open-Meteo weather card, read-only calendar, song suggestions with play buttons |
| **Memory** | same-session command/outcome context, pending-question resume, and explicit persistent memory across sessions |
| **Interface** | floating pill, glass answer cards, lockscreen mirror, assistant-role integration, **Liquid Glass UI** in the app |

## Screenshots

<p align="center">
  <img src="docs/screenshots/alarm.jpg" width="180" alt="Setting an alarm by voice">
  <img src="docs/screenshots/music.jpg" width="180" alt="Now playing card">
  <img src="docs/screenshots/navigation.jpg" width="180" alt="Starting navigation">
  <img src="docs/screenshots/youtube-search.jpg" width="180" alt="Searching YouTube by voice">
  <img src="docs/screenshots/open-app.jpg" width="180" alt="Opening an app">
</p>

## Example commands

Say **"Sis"** or hold the assistant button, then talk. A few things she understands today:

**Device**
- "torch on" · "set brightness to 40%" · "volume to 60%" · "silent mode"
- "lock screen" · "take a screenshot" · "check battery" · "open wifi settings"

**Screen**
- "summarize this screen" · "translate this page into Hindi"
- "scroll down" · "tap Search" · "read my notifications"

**Media**
- "play Raabta" · "play Raabta on Spotify" · "next song" · "what's playing?"

**Calls and messages**
- "call Priya office via sim 2"
- "whatsapp 98765 43210 saying sent the file"
- "message telegram @username saying hi"
- "reply to Mom saying I'll be home soon"

**Time, maps, apps**
- "set alarm for 7:30 am called Gym" · "set timer for 10 minutes called Tea"
- "navigate to nearest sweets shop"
- "open Discord" · "search YouTube for kaju katli recipes"
- "search play store for AnyDesk" · "take a photo"

**Questions**
- "what's 18% of 2500" (on-device)
- "weather today" · "weather tomorrow in Delhi" · "what's on my calendar today?" · "suggest me some songs"
- "who is ..." (keyless web search, grounded answer)
- Longer multi-step requests go to the planner model you configure with your own API key.

**Planner (screen-driving) examples**

Local commands are the fast path. Anything beyond them goes to the planner, which drives apps through the accessibility layer, step by step, verifying as it goes:

- "cancel all alarms" → opens Clock, goes to the Alarms tab, deletes every alarm
- "open YouTube, search for crazy after effects animations, copy the video link and send it to my last WhatsApp chat"

If she can see it on screen, she can usually operate it. That is the part a fixed command list cannot describe.

Under the hood she runs a harness loop — plan → act → observe → verify → replan — with a tool
registry, structured receipts (VERIFIED/FAILED, never "attempted = done"), session + persistent
memory, and a budgeted, redacted observation of the screen/device each turn. She also has a
workspace: composed docs/notes are written as background jobs with progress (`create_artifact`)
instead of forcing an editor app open.

## Install

> **Upgrading from the GitHub v0.9.54-beta APK to v0.9.55-beta** requires a clean install
> because the signing certificate changed. Uninstalling deletes chats, preferences and saved keys.
> Save anything you need before removing the older app.

1. Grab the latest **APK** from the [releases page](https://github.com/AetherLapse/Siz-Agent/releases/latest).
   It is **arm64-v8a only** — a 64-bit phone (any device from roughly 2018 onward). It will not
   install on 32-bit-only hardware.
2. Open it and allow installation from unknown sources for your browser or files app.
3. Open **Siz** and follow the setup screens. Allow microphone and overlay access for voice
   commands and the floating pill. Choose hands-free “Sis” or select Siz as Android’s digital
   assistant. Enable optional permissions only for features you want to use.
4. Tap **Start Siz** and finish setup. If you skip setup, you can review permissions and
   start or stop the service from **Settings → Siz Settings → Assistant**.
5. **Commands** opens by default. Browse examples there or open **Chat** for questions.
   In **Settings → API/LLM Settings**, configure the DeepSeek key, endpoint and model for
   planning and answers. The YouTube key is in the same section.

> Siz is a **beta**. Expect rough edges; the [issues page](https://github.com/AetherLapse/Siz-Agent/issues)
> is the right place to report one. **More builds are on the way** — this repo is under active
> development.

## Personalize Siz

- **Settings → App Settings → Glass UI** switches between refracted glass and solid panels.
- **Settings → Siz Settings** groups activation, permissions, music and diagnostics. Permission
  switches reflect Android’s current grants. Tap a switch to request access or manage it in Android.
- **Settings → Chat Settings** lets you enlarge messages and hide timestamps.

## Listening suggestions and media

After half a second of silence, the answer sheet offers up to four commands. Speech or
typing dismisses them. Tapping a suggestion uses the voice command handler. Suggestions
are generated locally. Siz keeps up to 64 recognized command categories with the hour
and app package, and excludes personal habits from lock-screen suggestions.

Choose a player in **Settings → Siz Settings → Music → Default player**. Naming a player overrides the
default. **Ask every time** keeps automatic provider selection. Try “play Raabta on Spotify”
or “what’s playing?”. Android notification access lets Siz read active media sessions.
Players decide whether to support background search, artwork, track timing and transport
controls. If a search only opens an app, tap the result there.

## New features in the preview

- **Custom wake phrase** — Under **Siz Settings → Activation**, save one to three English words.
  Try “Hey Nova”. The offline English keyword model listens for the new phrase in hands-free mode.
  Save “Sis” to reset. Android still handles speech recognition after activation.
- **Local OCR** — Say “read my screen” or “extract text from this image” and confirm.
  Android 11+ and screen controls are required. The bundled Latin-script recognizer processes
  the screenshot on the phone. Raw OCR output is shown in the overlay and excluded from chat history.
  Apps that block screenshots cannot be read this way.
- **Install by voice** — “Install Telegram” or “Install Slides” opens the exact Google Play
  listing for known apps (publisher shown on the card to verify), avoiding sponsored
  lookalikes in search. Unrecognized names open search results with a sponsored-result
  warning. Check the publisher and tap Install yourself.
- **Memory** — Recent commands and outcomes stay in context within a session, and a short
  answer to Siz's own question resumes the original task (“translate this page” → “Hindi”).
  Say “remember that…” to keep a fact across sessions; “what do you remember” lists them,
  “forget…” removes them. Toggle/clear in Siz Settings.
- **Selectable voices** — Siz Settings → Speaking voice lists every voice your phone's
  speech engine offers (tap to preview), plus voice speed and pitch.
- **YouTube** — “YouTube kittens” opens search. “Play kittens on YouTube” uses your
  Data API key to rank up to five results in one request. Direct YouTube video links skip lookup.
- **Local model** — In **API/LLM Settings**, enter an OpenAI-compatible server address and
  the exact loaded model name. For example, use `http://127.0.0.1:11434` for Ollama on the
  phone, or `http://192.168.1.20:8080` for a llama.cpp server on your LAN. Siz adds
  `/v1/chat/completions`. Tap **Use local model**. The server must already be running and
  reachable without authentication. Siz does not bundle LLM weights. Use a trusted network
  because HTTP is unencrypted. The cloud API key stays separate. Switch back explicitly to
  use cloud inference. Automatic web search is disabled while local mode is active.
  Summaries and translation in local mode send extracted text to that server after confirmation.

## Working on (WIP)

- Device verification and tuning of direct-action chains / planner receipts (integration build)
- Local speech recognition for commands (roadmap; Android speech recognition today)
- Liquid Glass refinements and device testing
- **Connectors in Settings (planned)** — opt-in connections to famous apps and their
  servers/feeds, so Siz can work with real context instead of only driving the screen:
  news feeds, GitHub, Reddit, Quora, Pinterest, Instagram, and more. This would also
  include MCP servers: the user could add their own MCP server in Settings, Siz would
  discover its tools, and those tools would become available to the planner alongside
  the built-in direct actions. Each connector or MCP server would be connected and
  disconnected by the user in Settings with its own permissions; nothing connects by
  default, and write/post actions would still stop for confirmation.

- **Routines (planned)** — user-defined trigger → conditions → action chains: e.g. a time,
  location, or device-state trigger runs a saved sequence of built-in direct actions (and,
  later, connector/MCP tools), with a receipt of what actually happened. Routines would be
  created, paused, and deleted by the user; anything that sends, posts, or commits would
  still stop for confirmation instead of running silently.
- **Skills marketplace (planned)** — installable skill packs that teach Siz new command
  patterns, app workflows, and domain know-how without an app update. Each skill would be
  reviewed before install, declare the permissions and tools it needs, and be removable in
  Settings; skills compose the same verified direct actions rather than bypassing them.
- **Screen memory (planned)** — an opt-in, on-device memory of what Siz has seen on
  screen, so follow-ups like "that video I watched a few days ago" or "the price on that
  page" can be answered from local context. Stored on the phone only, searchable and
  clearable by the user, with sensitive screens (passwords, OTPs, banking) excluded by
  default and nothing uploaded.
- **Widgets (planned)** — home-screen widgets for one-tap Siz actions and glanceable
  status: wake/type entry, favourite commands and routines, and cards such as weather,
  calendar, or the last command's result, styled to match the pill and theme. Widgets
  would be added and managed from **Settings**, not from the main screen's bottom pill.

- **Rich cards for any output (planned)** — Siz's output should not be plain text only.
  Any result she produces — from a direct action, the planner, a connector/MCP tool, or
  a routine/macro — would render as a structured rich card in the output box / chat:
  weather, calendar, media / now playing, contacts and calls, alarms and timers, files
  and documents, search results, app install/info, planner receipts, and errors alike.
  One generic card system (icon/image, title, subtitle, key facts, progress, action
  chips/buttons, expandable detail) in the same Liquid Glass style, instead of one-off
  layouts per command — so new commands and connector tools get rich output for free by
  returning card data. Confirmations stay inside the card/output box, card actions are
  tappable, and plain text remains the fallback when a result has no card form. (Weather
  and calendar read cards already exist in preview; this generalises them to any output.)
  This is not only for short command results: a normal question gets a rich reply too —
  e.g. "why is the sky blue?" should answer with the explanation text **and** relevant
  images inside the reply card, not text alone. Replies do not have to be short: when a
  reply is long, the card **expands upward** to fit it instead of clipping/truncating the
  text, so the full answer (text, images, and actions) stays readable in place.
- **Input/output UI rework (planned)** — remove the transparency from the input/output
  (pill + output box) UI and replace it with a better feature surface: a solid, readable
  surface carrying the rich cards above (text + images, upward-expanding for long
  replies, tappable actions, confirmations inside the card), instead of see-through
  text over whatever app is behind it.
- **Structured email drafting (planned)** — when the user gives an intent rather than a
  finished email (e.g. "email let's meet tomorrow to <address>"), Siz should not dump
  that raw phrase into a compose screen. The planner should turn it into a structured
  function call, Gemma Mobile Actions style — `sendEmail(to, subject, body)` — extracting
  the recipient and drafting the subject and body herself from the intent (and using the
  user's exact subject/body when they dictate them). The drafted `to` / `subject` /
  `body` would be shown in the output box / rich card for the user to check or edit, and
  **confirmation before send is mandatory**: nothing is pushed/sent until the user
  confirms that exact draft. From device testing on 2026-12-24 (v0.9.63-beta), where
  "email let's meet tomorrow to <address>" completed as a direct action without Siz
  writing the subject and body herself.
- **Structured contact creation (planned)** — "create contact <name> with email
  <address> and phone number <number>" should become a structured planner function
  call, Gemma Mobile Actions style —
  `createContact(firstName, lastName, phoneNumber, email)` — extracting and
  normalising each field instead of driving the Contacts UI by taps or dumping the
  raw phrase into a form. The parsed fields would be shown in the output box / rich
  card for the user to check or edit, missing or ambiguous fields would be asked for
  rather than guessed, and **confirmation before save is mandatory**: no contact is
  created until the user confirms that exact card. From device testing on
  2026-12-24, where Siz could not create a contact while the Gemma Mobile Actions
  model produced the structured `createContact` call for the same kind of request.
- **Clipboard read-back verification (known issue, to fix)** — from device diagnostics
  on 2026-12-23 (v0.9.63-beta): for "search for latest research regarding quantum energy
  and copy link of any publication or blog", the Google search ran and the clipboard
  **did** end up containing the search URL, but Siz reported "results verified but
  clipboard read-back failed; nothing bound, never paste unverified" and treated the
  copy as failed. The planner then spent its remaining turns tapping targets that were
  not in the visible labels ("Recent research and blogs at the intersection of quantum
  computing and energy", "News"), repeating them after "no visible effect" receipts,
  and stopped after repeated failures. Likely cause to verify on device: Android
  restricts clipboard reads for apps that are not in the foreground / do not have input
  focus, so the write can succeed while the immediate read-back returns nothing. Fix
  direction: do not treat a failed read-back as proof the copy failed (re-check when
  Siz is foregrounded/focused, or bind the value Siz itself just wrote instead of
  re-reading it), and the planner must only tap controls that are actually in the
  visible labels and must not repeat a tap that already returned "no visible effect".

- **Main app screen redesign (planned)** — a redesign of Siz's main app screen around the
  mascot, opening on chats as today. Design direction (layout sketch below, not yet in the
  app):

  <p align="center">
    <img src="docs/main-ui-redesign-layout.svg" alt="Siz main UI redesign layout sketch: Commands and Settings at the top corners, mascot below them, recent chat cards, Show More, and a bottom pill with a New Chat button" width="320">
  </p>

  - **Mascot background** — the animated orb/mascot runs in a transparent WebView behind
    the native UI (exact orb look, moods for listening / thinking / success / error), over
    a blue gradient at the top of the screen that fades down to white. The background can
    also be removed/swapped, with the native UI unchanged on top.
  - **Native Liquid Glass UI** — recent-chat cards, buttons, and the bottom pill are native
    views in the same Liquid Glass style as the current settings buttons (translucent,
    rim-lit, premium glass), with modern icons and font throughout. Liquid Glass library
    backing is the target where it fits, rather than flat custom-drawn glass.
  - **Top corners** — **Commands** (top-left) and **Settings** (top-right) as round glass
    buttons, with the mascot centred below them.
  - **Recent chats** — the main surface stays chats: recent-chat cards (four shown, with a
    **Show More** pill to expand) under the mascot.
  - **Bottom pill = advanced features, not Ask** — since the round **+** button beside it
    already starts a **New Chat**, the bottom pill is for advanced surfaces:
    **Routines** (trigger-based automations), **Macros** (saved one-tap command
    sequences), and **Connectors** (opt-in app/MCP connections, see above). Widgets live
    in Settings instead (see Widgets above).
  - First-run setup would still surface permissions, wake word, model/BYOK, and connector
    status at a glance instead of burying them in nested settings.

Already in preview: local/LAN model endpoint, local OCR, install-by-voice (exact listing for known apps), persistent + session memory, selectable TTS voices, YouTube quick-search/play, weather + calendar read cards.

## How it works

```
 wake word (sherpa-onnx, on-device)
        │
        ▼
 SpeechRecognizer ──► CommandRouter ──┬─► DirectActions      (torch, volume, call, timers…)
                                      ├─► ExtensionCommands  (notifications, screen, battery…)
                                      ├─► PlannerClient      (DeepSeek, multi-step / screen driving)
                                      └─► WebSearchClient    (DuckDuckGo — keyless)
                 │
                 ▼
            SizOverlayView — flat glass panels, answer card, suggestion chips
```

- Kotlin, single module, `minSdk 26` / `targetSdk 35`.
- `AppGlass` sizes each in-app `LiquidGlassView` to its content. The overlay uses flat panels
  so it never has to sample the screen.
- The wake-word model runs on-device. The planner and chat use your selected endpoint.
  External apps, YouTube search and Android speech recognition may use their own networks.
- Architecture, interface states and testing notes: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Privacy

Siz is local-first, and the split is simple:

- **Stays on your phone:** the "Sis" wake word (sherpa-onnx, on-device, no audio
  leaves the device while idle), local device commands (torch, volume, alarms,
  calls, media, timers...), on-device maths, and your settings and saved keys.
- **Leaves only when you ask for something that needs it:**
  - Multi-step / screen-driving requests go to the planner endpoint **you**
    configure in **API/LLM Settings**. Siz has no server in
    between and no subscription; the request goes from your phone to your provider.
  - In cloud mode, factual questions can use keyless web search (DuckDuckGo).
  - Weather uses Open-Meteo (keyless). Only when you ask for weather, Siz sends
    either the city you named/saved or — if you granted it — your approximate
    (coarse) area, rounded to about 1 km. No precise location is requested, and
    saving a weather city in Settings avoids the location permission entirely.
  - Song suggestions are generated by the model endpoint you configured; the
    request text goes to that provider, as with other model answers.
  - Screen summarise/translate runs only with your confirmation.
- **No Siz account is required.** OCR uses Google ML Kit’s bundled text recognition library.
- **Permissions are opt-in per feature.** Microphone and overlay for voice and
  the pill; accessibility only if you want screen reading/planner actions;
  notification access only for media/now-playing; coarse location only for
  weather (a saved city works instead); calendar access is read-only and only
  read when you ask what's on your calendar — events stay on the phone and are
  never sent to a model. Skip what you don't want.

Landing page: https://aetherlapse.github.io/Siz-Agent/

## Build

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-21
./gradlew assembleDebug testDebugUnitTest
```

The debug APK lands in `app/build/outputs/apk/debug/app-debug.apk`. 209 unit tests cover answer
formatting, command parsing, glass maths, playback verification and preference gates.

## Contributing

**Community contributions are welcome** — bug reports, feature ideas, translations, PRs, and
notes from whatever phone you tried Siz on.

- Found a bug? Open an [issue](https://github.com/AetherLapse/Siz-Agent/issues) with your phone
  model, Android version, and the command that misbehaved.
- Want to build something? Fork, run `./gradlew assembleDebug testDebugUnitTest`, and send a PR.
  Keep direct commands local and keep the truthfulness rule: never report an action as done
  until it is verified.
- Not a coder? Device test reports and better command phrasings are just as useful.

## Credits

The voice orb is a native Android Canvas port (`VoiceOrbView.kt`) of
[thinking-orbs](https://github.com/Jakubantalik/thinking-orbs) by
**Jakub Antalik** ([Libraries.dev](https://libraries.dev/orbs.html), MIT).
Wake-word inference by [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx).
Full attribution in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
