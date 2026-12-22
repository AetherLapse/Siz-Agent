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
| **Questions** | keyless web search for factual answers, on-device arithmetic |
| **Memory** | per-session chat threads with context; persistent memory is on the roadmap |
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
- "weather today" · "who is ..." (keyless web search, grounded answer)
- Longer multi-step requests go to the planner model you configure with your own API key.

**Planner (screen-driving) examples**

Local commands are the fast path. Anything beyond them goes to the planner, which drives apps through the accessibility layer, step by step, verifying as it goes:

- "cancel all alarms" → opens Clock, goes to the Alarms tab, deletes every alarm
- "open YouTube, search for crazy after effects animations, copy the video link and send it to my last WhatsApp chat"

If she can see it on screen, she can usually operate it. That is the part a fixed command list cannot describe.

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
   start or stop the service from **Settings → Assistant**.
5. **Commands** opens by default. Browse examples there or open **Chat** for questions.
   In **Settings → Connected services**, configure the DeepSeek key, endpoint and model for
   planning and answers. The YouTube key is in the same section.

> Siz is a **beta**. Expect rough edges; the [issues page](https://github.com/AetherLapse/Siz-Agent/issues)
> is the right place to report one. **More builds are on the way** — this repo is under active
> development.

## Listening suggestions and media

After half a second of silence, the answer sheet offers up to four commands. Speech or
typing dismisses them. Tapping a suggestion uses the voice command handler. Suggestions
are generated locally. Siz keeps up to 64 recognized command categories with the hour
and app package, and excludes personal habits from lock-screen suggestions.

Choose a player in **Settings → Music → Default player**. Naming a player overrides the
default. **Ask every time** keeps automatic provider selection. Try “play Raabta on Spotify”
or “what’s playing?”. Android notification access lets Siz read active media sessions.
Players decide whether to support background search, artwork, track timing and transport
controls. If a search only opens an app, tap the result there.

## Working on (WIP)

These are the things being built right now — not promises, not shipped:

- **Multi-step chains** — "open Messages, message hi to … then open Proton VPN and connect"
- **Persistent memory** across sessions
- **Local OCR** for screen reading instead of uploading an image
- **Local speech recognition** for the command vocabulary (sherpa-onnx)
- **Faster planner loop** — one plan, executed locally, verified event-driven
- **Install by voice** and **YouTube quick-search** through the Data API
- **Local LLM connection** — point Siz at a model running on your LAN (Ollama / llama.cpp) or
  on-device instead of a cloud endpoint; today the endpoint must be HTTPS, so a local server is
  not supported yet
- **Voice output** — spoken replies with **multiple voices to choose from**. Coming soon 🎙️
- **Liquid Glass UI** — **already in the app** (nav bar, chat cards, settings). Refinements and
  more glass surfaces are WIP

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
- The wake-word model and all direct actions run on-device. The planner and web answers are
  cloud calls, and are the only traffic that leaves the phone.
- Architecture, interface states and testing notes: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Privacy

Siz is local-first, and the split is simple:

- **Stays on your phone:** the "Sis" wake word (sherpa-onnx, on-device, no audio
  leaves the device while idle), all 137 local commands (torch, volume, alarms,
  calls, media, timers...), on-device maths, and your settings and saved keys.
- **Leaves only when you ask for something that needs it:**
  - Multi-step / screen-driving requests go to the planner endpoint **you**
    configure with **your own API key** (DeepSeek today). Siz has no server in
    between and no subscription; the request goes from your phone to your provider.
  - Factual questions use keyless web search (DuckDuckGo).
  - Screen summarise/translate runs only with your confirmation.
- **No analytics, no trackers, no Siz account.** There is nothing to sign up for.
- **Permissions are opt-in per feature.** Microphone and overlay for voice and
  the pill; accessibility only if you want screen reading/planner actions;
  notification access only for media/now-playing. Skip what you don't want.

Landing page: https://aetherlapse.github.io/Siz-Agent/

## Build

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-21
./gradlew assembleDebug testDebugUnitTest
```

The debug APK lands in `app/build/outputs/apk/debug/app-debug.apk`. 195 unit tests cover answer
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
