#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

python3 - <<'PY'
import glob
import json
import re
import xml.etree.ElementTree as ET

for path in glob.glob("app/src/main/res/**/*.xml", recursive=True) + ["app/src/main/AndroidManifest.xml"]:
    ET.parse(path)
    text = open(path, encoding="utf-8").read()
    for value in re.findall(r"#[0-9A-Fa-f]+", text):
        if len(value) - 1 not in (3, 4, 6, 8):
            raise SystemExit(f"Invalid Android colour literal in {path}")

with open("app/src/main/assets/siz_config.json", encoding="utf-8") as stream:
    config = json.load(stream)
if not config.get("youtube_api_key", "").strip():
    raise SystemExit("Missing bundled YouTube API configuration")
PY

if rg -n '\?:\s*if\s*\(' app/src/main/java; then
  echo "Potential Kotlin Elvis/if expression hazard detected."
  exit 1
fi

if rg -n -P 'Regex\("(?!"").*(?<!\\)\\[sSdDwWpP]' app/src/main/java app/src/test; then
  echo "Invalid Kotlin regex escape detected; use a raw string or a doubled backslash."
  exit 1
fi

if rg -n '<Button\b' app/src/main/res/layout; then
  echo "Framework Button found; use BeamButton so OEM accent tint cannot override the white surface."
  exit 1
fi

if rg -n '\bSettings\.ACTION_NOTIFICATION_SETTINGS\b' app/src/main/java; then
  echo "Invalid Android Settings notification action detected."
  exit 1
fi

if ! rg -q 'testImplementation\("org.json:json:' app/build.gradle.kts; then
  echo "Missing JVM org.json test dependency."
  exit 1
fi

for required in \
  'android.service.voice.VoiceInteractionService' \
  'android.voice_interaction' \
  'android.speech.RecognitionService'; do
  if ! rg -q "$required" app/src/main/AndroidManifest.xml; then
    echo "Missing system-assistant manifest registration: $required"
    exit 1
  fi
done

if ! rg -Uq 'android:name="\.SizRecognitionService"[\s\S]{0,240}android:permission="android.permission.BIND_SPEECH_RECOGNITION_SERVICE"' app/src/main/AndroidManifest.xml; then
  echo "Recognition service is missing its protected bind permission."
  exit 1
fi

if ! rg -q 'android:sessionService=' app/src/main/res/xml/interaction_service.xml || \
   ! rg -q 'android:recognitionService=' app/src/main/res/xml/interaction_service.xml; then
  echo "Incomplete VoiceInteractionService metadata."
  exit 1
fi

if [[ "${1:-}" == "--source-only" ]]; then
  echo "Siz source preflight passed."
  exit 0
fi

./gradlew assembleDebug testDebugUnitTest
echo "Siz preflight passed."
