# Siz

### Tired of slow Gemini on Android? Want an experience like Siri / Bixby?

**Try Siz.**

A voice assistant that answers in under a second, lives in a floating pill, and never opens an
app just to prove it heard you. Say **"Sis"** — or hold the assistant button — and talk.

<p>
  <a href="https://github.com/AetherLapse/Siz-Agent/releases/latest">
    <img src="https://img.shields.io/badge/Download-APK-8B5CF6?style=for-the-badge&logo=android&logoColor=white" alt="Download APK">
  </a>
  <img src="https://img.shields.io/badge/status-beta-orange?style=for-the-badge" alt="Beta">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/license-proprietary-6B7280?style=for-the-badge" alt="License">
</p>

<p align="center">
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

## Install

1. Grab the latest **APK** from the [releases page](https://github.com/AetherLapse/Siz-Agent/releases/latest).
   It is **arm64-v8a only** — a 64-bit phone (any device from roughly 2018 onward). It will not
   install on 32-bit-only hardware.
2. Open it and allow installation from unknown sources for your browser or files app.
3. Launch **Siz** and grant:
   - **Microphone** — the wake word and speech recognition
   - **Overlay** — the floating pill
   - **Accessibility** — reading and driving the screen
   - **Notification access** — reading and replying to notifications
   - **Contacts / Phone** — calling by name
4. **Bring your own model.** Siz ships with no API key. In **Settings → API keys**, paste your
   own **DeepSeek API key** — that is what powers the planner, web answers and screen
   summaries. Everything else (wake word, direct commands, timers, media, volume, torch, calls)
   runs on-device and works without a key. You can also point the planner at any
   OpenAI-compatible HTTPS endpoint under **Settings → AI endpoint / model**.
   For YouTube quick-search, add your own **YouTube Data API key** in the same place — no key is
   bundled in the app.
5. Optional: **Settings → Digital assistant → Siz** to make her the system assistant, so the
   power button and lockscreen shortcut open Siz.

> Siz is a **beta**. Expect rough edges; the [issues page](https://github.com/AetherLapse/Siz-Agent/issues)
> is the right place to report one. **More builds are on the way** — this repo is under active
> development.

## Working on (WIP)

These are the things being built right now — not promises, not shipped:

- **Multi-step chains** — "open Messages, message hi to … then open Proton VPN and connect"
- **Contextual suggestion chips** in the answer card, picked from time, app, battery and memory
- **Persistent memory** across sessions
- **Now-playing card** with cover art, artist, duration and transport controls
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
- `GlassSurface` renders the in-app glass (blur, saturation, SDF refraction via `RuntimeShader`
  on API 33+); the overlay uses flat panels so it never has to sample the screen.
- The wake-word model and all direct actions run on-device. The planner and web answers are
  cloud calls, and are the only traffic that leaves the phone.
- Architecture, interface states and testing notes: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Build

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-21
./gradlew assembleDebug testDebugUnitTest
```

The debug APK lands in `app/build/outputs/apk/debug/app-debug.apk`. 178 unit tests cover answer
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

Thinking Orbs equations by Libraries.dev (MIT), wake-word inference by
[sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx). Full attribution in
[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
