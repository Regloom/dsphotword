#!/system/bin/sh
PKG=io.github.regloom.dsphotword
echo "=== DSP Hotword Trigger ==="
echo "APK:        $(pm path $PKG 2>/dev/null)"
echo "Process:    $(pidof $PKG || echo 'not running')"
echo "Assistant:  $(cmd role get-role-holders android.app.role.ASSISTANT 2>/dev/null)"
echo "VIS:        $(settings get secure voice_interaction_service)"
echo ""
echo "[1] Permissions:"
dumpsys package $PKG | grep -E "(CAPTURE_AUDIO_HOTWORD|MANAGE_SOUND_TRIGGER|KEYPHRASE_ENROLLMENT_APPLICATION|RECORD_AUDIO|START_ACTIVITIES_FROM_BACKGROUND): granted" | sed 's/^ */    /'
echo ""
echo "[2] Enrolled keyphrase models:"
dumpsys voiceinteraction | grep -E "keyphrase_id|locale|hint_text" | head -n 9 | sed 's/^ */    /'
echo ""
echo "[3] SoundTrigger sessions:"
dumpsys soundtrigger_middleware 2>/dev/null | grep -i -E "packageName|state|modelHandle|activeModels" | head -n 20 | sed 's/^ */    /'
echo ""
echo "[4] Log:"
logcat -d -s DspHotword:V | tail -n 25
echo ""
echo "[5] Last triggers (files/triggers.log):"
FILES=/data/data/$PKG/files
if [ -f "$FILES/triggers.log" ]; then
    tail -n 15 "$FILES/triggers.log" | sed 's/^/    /'
else
    echo "    none yet"
fi
echo "    saved recordings: $(ls "$FILES/captures" 2>/dev/null | wc -l)"
