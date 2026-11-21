#!/usr/bin/env bash
# Heat run: logs the phone's thermal status every 30 s while PhyCam coaches on screen.
# Passes if the status never goes above 2 (moderate). Keep PhyCam open in Full coaching with a
# person in frame and the screen awake; the app is force-stopped at the end to let the phone cool.
# Usage: scripts/heat-run.sh [minutes, default 30] [csv file]
set -euo pipefail
ADB=${ADB:-adb}
MINUTES=${1:-30}
OUT=${2:-heat-$(date +%Y%m%d-%H%M).csv}

"$ADB" shell am start -n dev.phycam/dev.phycam.app.MainActivity >/dev/null
echo "seconds,thermal,phycam_on_screen" >"$OUT"
max=0
for ((s = 0; ; s += 30)); do
    thermal=$("$ADB" shell dumpsys thermalservice | sed -n 's/^Thermal Status: //p' | head -n 1)
    shown=$("$ADB" shell dumpsys activity activities | grep -c 'ResumedActivity.*dev\.phycam' || true)
    echo "$s,$thermal,$shown" | tee -a "$OUT"
    ((thermal > max)) && max=$thermal
    ((s >= MINUTES * 60)) && break
    sleep 30
done
"$ADB" shell am force-stop dev.phycam
echo "Highest thermal status: $max (pass is 2 or lower). Log: $OUT"
((max <= 2))
