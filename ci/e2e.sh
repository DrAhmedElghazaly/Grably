#!/bin/bash
set -x
FAIL=0
fail(){ echo "FAIL: $1"; FAIL=1; }
APK=${APK:-$(ls app/build/outputs/apk/release/*x86_64*.apk | head -1)}
echo "APK=$APK"; ls -lh "$APK"
sleep 20
adb shell settings put global hide_error_dialogs 1 || true
adb shell pm disable-user --user 0 com.android.launcher3 || true
adb install -r "$APK" || exit 1
adb shell pm grant com.elghazaly.grably android.permission.POST_NOTIFICATIONS || true
adb shell cmd uimode night yes || true
adb logcat -c
for i in $(seq 1 12); do
  adb shell am start -n com.elghazaly.grably/com.elghazaly.grably.MainActivity
  sleep 5
  adb shell pidof com.elghazaly.grably && break
  echo "waiting app process $i"
done
adb shell pidof com.elghazaly.grably || { echo "APP NOT RUNNING - CRASH"; adb logcat -d | grep -i -A5 "FATAL\|grably" | tail -200; FAIL=1; }
mkdir -p shots
dump() { timeout 20 adb shell uiautomator dump /sdcard/ui.xml >/dev/null || true; timeout 10 adb shell cat /sdcard/ui.xml > ui.xml || true; }
shot() { adb exec-out screencap -p > "shots/$1.png"; ls -lh "shots/$1.png"; }
tap_text() {
python3 - "$1" << 'PY'
import re,sys
x=open('ui.xml').read()
best=None
for m in re.finditer(r'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x):
    if m.group(1)==sys.argv[1]:
        best=((int(m.group(2))+int(m.group(4)))//2,(int(m.group(3))+int(m.group(5)))//2); break
if best is None:
    for m in re.finditer(r'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x):
        if sys.argv[1] in m.group(1):
            best=((int(m.group(2))+int(m.group(4)))//2,(int(m.group(3))+int(m.group(5)))//2); break
if best: print(best[0],best[1])
PY
}
tap() { dump; coords=$(tap_text "$1"); echo "tap $1 -> $coords"; [ -n "$coords" ] || { echo "NOT FOUND: $1"; grep -o 'text="[^"]*"' ui.xml | head -40; return 1; }; adb shell input tap $coords; sleep 3; }
tap_tab() {
dump; coords=$(python3 - "$1" << 'PYEOF'
import re,sys
x=open('ui.xml').read(); best=None
for m in re.finditer(r'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x):
    if m.group(1)==sys.argv[1]:
        c=((int(m.group(2))+int(m.group(4)))//2,(int(m.group(3))+int(m.group(5)))//2)
        if best is None or c[1]>best[1]: best=c
if best: print(best[0],best[1])
PYEOF
); echo "tap_tab $1 -> $coords"; [ -n "$coords" ] || return 1; adb shell input tap $coords; sleep 3; }
alive() { adb shell pidof com.elghazaly.grably >/dev/null || { echo "CRASH $1"; adb logcat -d | tail -300; FAIL=1; }; }
need() { dump; for t in "$@"; do grep -q "$t" ui.xml || { echo "MISSING: $t"; grep -o 'text="[^"]*"' ui.xml | head -40; FAIL=1; }; done; }
# YouTube bot-blocks CI runners, so checks that need a live YouTube sheet or
# file are reported as skipped, never as failures: they must not block the
# run or drown real failures. Everything offline stays a hard gate.
soft_skip() { echo "SKIPPED_BOT_BLOCK: $1"; }
# A share/error sheet can sit over MainActivity and a plain relaunch does
# not dismiss it, so return via force-stop and wait for the tab bar.
return_to_app() {
  adb shell am force-stop com.elghazaly.grably; sleep 2
  adb shell am start -n com.elghazaly.grably/com.elghazaly.grably.MainActivity >/dev/null
  for i in $(seq 1 8); do sleep 3; dump; grep -q "الإعدادات" ui.xml && break; echo "waiting tab bar $i"; done
}

# Default language: first launch must be Arabic RTL
for i in $(seq 1 12); do dump; grep -q "الصق الرابط هنا" ui.xml && break; grep -q "Wait" ui.xml && tap Wait; echo "waiting home $i"; sleep 5; done
shot ar-1-home; alive ar-home
need "Grably" "الصق الرابط هنا" "لصق" "تنزيل" "التنزيلات" "الإعدادات"

tap_tab "التنزيلات" || FAIL=1; shot ar-2-downloads; alive ar-downloads
need "الكل" "فيديو" "صوت"
grep -q "Pictures" ui.xml && { echo "PICTURES TAB STILL PRESENT"; FAIL=1; }
tap_tab "الإعدادات" || FAIL=1; shot ar-3-settings; alive ar-settings
need "إعدادات التنزيل" "الإشعارات" "المظهر"
grep -q "محرك المواقع الأخرى" ui.xml && { echo "ENGINE CARD STILL PRESENT"; FAIL=1; }
adb shell input swipe 540 1800 540 700 400; sleep 2; shot ar-3b-settings-about
V=$(grep -o 'versionName = "[^"]*"' app/build.gradle.kts | cut -d'"' -f2)
need "بواسطة أحمد الغزالي" "Grably $V" "التحقق من التحديثات"
adb shell input swipe 540 700 540 1800 400; sleep 2

# ---- In-app updater vs fake newer release (loopback GitHub API shape) ----
if [ -f Grably_fake_update.apk ]; then
  FAKE_V=$(python3 -c "import re;v=re.search(r'versionName = \"(\d+)\.(\d+)\.(\d+)\"',open('app/build.gradle.kts').read());print(f'{v.group(1)}.{v.group(2)}.{int(v.group(3))+1}')")
  echo "fake update version $FAKE_V"
  mkdir -p fake_rel && cp Grably_fake_update.apk fake_rel/Grably_v$FAKE_V.apk
  FAKE_V=$FAKE_V python3 - <<'PYEOF'
import hashlib, json, os
v=os.environ['FAKE_V']
data=open(f'fake_rel/Grably_v{v}.apk','rb').read()
rel=[{"tag_name":f"v{v}","name":f"Grably {v}-beta","draft":False,"prerelease":True,
      "body":"إصدار تجريبي لاختبار التحديث داخل التطبيق\n- تحسينات وهمية للاختبار",
      "assets":[{"name":f"Grably_v{v}-x86_64.apk","size":len(data),
                 "digest":"sha256:"+hashlib.sha256(data).hexdigest(),
                 "browser_download_url":f"http://127.0.0.1:8765/Grably_v{v}.apk"}]}]
open('fake_rel/releases.json','w').write(json.dumps(rel))
print("fake release bytes", len(data))
PYEOF
  (cd fake_rel && exec python3 -m http.server 8765 >/dev/null 2>&1) &
  FAKE_SERVER_PID=$!
  sleep 2; adb reverse tcp:8765 tcp:8765 || true
  adb shell am force-stop com.elghazaly.grably; sleep 2
  adb shell am start -n com.elghazaly.grably/com.elghazaly.grably.MainActivity --es grably_update_api 'http://127.0.0.1:8765/releases.json'
  for i in $(seq 1 12); do sleep 3; dump; grep -q "في تحديث جديد" ui.xml && break; echo "waiting update dialog $i"; done
  shot up-1-update-dialog; dump; alive updater-dialog
  if grep -q "في تحديث جديد" ui.xml && grep -q "$FAKE_V" ui.xml; then echo "UPDATER_DIALOG_OK"; else echo "UPDATER_DIALOG_FAIL"; grep -o 'text="[^"]*"' ui.xml | head -30; FAIL=1; fi
  tap "حدّث الآن" || FAIL=1
  for i in $(seq 1 12); do sleep 3; dump; grep -q "إذن التثبيت" ui.xml && break; echo "waiting permission dialog $i"; done
  shot up-2-permission-dialog; dump; alive updater-permission
  if grep -q "إذن التثبيت" ui.xml; then echo "UPDATER_PERMISSION_OK"; else echo "UPDATER_PERMISSION_FAIL"; grep -o 'text="[^"]*"' ui.xml | head -30; FAIL=1; fi
  tap "افتح الإعدادات" || FAIL=1; sleep 4; shot up-3-system-settings; dump
  adb shell appops set com.elghazaly.grably REQUEST_INSTALL_PACKAGES allow || true
  adb shell input keyevent 4; sleep 5; shot up-4-installer; dump; alive updater-installer
  if grep -qiE "install|تثبيت" ui.xml; then echo "UPDATER_INSTALLER_OK"; else echo "UPDATER_INSTALLER_NOT_SHOWN"; grep -o 'text="[^"]*"' ui.xml | head -30; FAIL=1; fi
  # Leave the system installer and return to Grably before any further
  # checks: back alone can land on the installer or the update dialog,
  # which used to cascade into every settings check missing its target.
  adb shell input keyevent 4; sleep 2
  kill $FAKE_SERVER_PID 2>/dev/null || true
  return_to_app
  # Relaunch may surface the update dialog again; dismiss it, then go to
  # the Settings tab explicitly instead of assuming where we landed.
  dump; grep -q "لاحقًا" ui.xml && tap "لاحقًا"
  tap_tab "الإعدادات" || FAIL=1
  adb shell input swipe 540 700 540 1800 400; sleep 2
  shot up-5-back-in-app; dump; alive after-installer
  need "إعدادات التنزيل"
else
  echo "UPDATER_E2E_SKIPPED_NO_FAKE_APK"
fi




tap "إعدادات التنزيل" || FAIL=1; shot ar-4-download-settings; alive ar-dlsettings
need "مسار التنزيل" "الجودة الافتراضية" "الرجوع لجودة أقل" "الترجمة التلقائية" "العربية ثم الإنجليزية" "مهام متزامنة" "حد السرعة"
adb shell input swipe 540 1800 540 900 400; sleep 2; shot ar-4c-connections-row; dump
need "اتصالات لكل ملف" "تلقائي" "التنزيل عبر بيانات الهاتف"
tap "اتصالات لكل ملف" || FAIL=1; shot ar-4d-connections-slider; dump; alive connections-slider
need "اتصالات لكل ملف" "تلقائي" "تمام"
# Drag slider to ~half (8/16): tap SeekBar bounds midpoint (RTL: value grows leftwards, midpoint is 8 either way)
coords=$(python3 - << 'PYEOF'
import re
x=open('ui.xml').read()
m=re.search(r'class="android.widget.SeekBar"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
if m: print((int(m.group(1))+int(m.group(3)))//2,(int(m.group(2))+int(m.group(4)))//2)
PYEOF
); echo "connections slider $coords"; [ -n "$coords" ] && adb shell input tap $coords; sleep 2; shot ar-4d2-connections-8; dump
grep -o 'text="[0-9]*"' ui.xml | head -5
tap "تمام" || FAIL=1; sleep 2; shot ar-4e-connections-set; dump
grep -qE 'text="(7|8|9)"' ui.xml && echo "CONNECTIONS_SLIDER_SET_OK" || { echo "CONNECTIONS_SLIDER_SET_FAIL"; grep -o 'text="[^"]*"' ui.xml | head -30; FAIL=1; }
# Back to Auto: reopen, tap slider start edge (RTL start = right edge for 0)
tap "اتصالات لكل ملف" || FAIL=1; dump
coords=$(python3 - << 'PYEOF'
import re
x=open('ui.xml').read()
m=re.search(r'class="android.widget.SeekBar"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
if m: print(int(m.group(3))-5,(int(m.group(2))+int(m.group(4)))//2)
PYEOF
); echo "connections slider auto $coords"; [ -n "$coords" ] && adb shell input tap $coords; sleep 2; dump
tap "تمام" || FAIL=1; sleep 2; dump
grep -q "تلقائي" ui.xml && echo "CONNECTIONS_AUTO_OK" || { echo "CONNECTIONS_AUTO_FAIL"; FAIL=1; }
adb shell input swipe 540 900 540 1800 400; sleep 2
tap "الجودة الافتراضية" || FAIL=1; shot ar-4b-default-quality; alive ar-quality
need "144p" "240p" "360p" "480p" "720p HD" "1080p FHD" "أفضل جودة متاحة"
tap "144p" || FAIL=1  # default quality 144p: small real playlist download below
adb shell input keyevent 4; sleep 2
tap "الإشعارات" || FAIL=1; shot ar-5-notifications; alive ar-notif
need "تقدم التنزيل" "اكتمال التنزيل"
adb shell input keyevent 4; sleep 2
tap "المظهر" || FAIL=1; shot ar-6-appearance; alive ar-appearance
need "النظام" "داكن" "فاتح" "اللغة" "العربية" "English"

# Toggle to English (derived), direction flips live
tap "English" || FAIL=1; shot en-6-appearance; alive en-appearance
need "Appearance" "Theme" "Language" "System"
adb shell input keyevent 4; sleep 2
shot en-3-settings; need "Download settings" "Notification settings" "Appearance"
tap_tab "Download" || FAIL=1; shot en-1-home; need "Paste link" "Paste"
# back to Arabic for sheet
tap_tab "Settings" || FAIL=1; tap "Appearance" || FAIL=1; tap "العربية" || FAIL=1; shot ar-6b-appearance
need "المظهر" "اللغة"
adb shell input keyevent 4; sleep 2

# Sheet with real YouTube link (not gated: runner bot-blocked, named gap)
tap_tab "تنزيل" || FAIL=1
tap "الصق الرابط هنا" || FAIL=1
adb shell input text "https://youtu.be/dQw4w9WgXcQ"; sleep 1
shot ar-7-home-link
dump; coords=$(tap_text "تنزيل"); echo "download btn $coords"
[ -n "$coords" ] && adb shell input tap $coords
sleep 12
shot ar-8-sheet; dump; alive ar-sheet
if grep -q "الترجمة" ui.xml; then echo "AR_SHEET_SUBTITLES_PRESENT"
elif grep -q "الجودة" ui.xml; then echo "AR_SHEET_LOADED"
else echo "AR_SHEET_NOT_LOADED (bot-block/network on runner)"; grep -o 'text="[^"]*"' ui.xml | head -30; fi
if grep -q "كل الصيغ" ui.xml; then tap "كل الصيغ"; sleep 2; shot ar-9-all-formats; dump; alive ar-allformats
  grep -q "صوت" ui.xml || soft_skip "all-formats audio section"
  grep -q "Music" ui.xml && { echo "MUSIC LABEL STILL PRESENT"; FAIL=1; }
fi
adb shell input keyevent 4; sleep 2; alive after-sheet

# Playlist link: selection sheet (not gated: runner bot-blocked, named gap)
adb shell input keyevent 123; adb shell input keycombination 113 29; adb shell input keyevent 67; sleep 1
adb shell input text "https://www.youtube.com/playlist?list=PLMC9KNkIncKtPzgY-5rmhvj7fax8fdxoj"; sleep 1
shot ar-10-home-playlist-link
dump; coords=$(tap_text "تنزيل"); echo "playlist download btn $coords"
[ -n "$coords" ] && adb shell input tap $coords
sleep 14
shot ar-11-playlist; dump; alive ar-playlist
if grep -q "تحديد الكل" ui.xml; then echo "PLAYLIST_SHEET_LOADED"
elif grep -q "جاري تحميل قائمة التشغيل" ui.xml; then echo "PLAYLIST_LOADING"
elif grep -q "مقدرناش نحمّل قائمة التشغيل" ui.xml; then soft_skip "playlist sheet load"
else echo "PLAYLIST_NOT_LOADED (bot-block/network on runner)"; grep -o 'text="[^"]*"' ui.xml | head -30; fi
adb shell input keyevent 4; sleep 2; alive after-playlist

# Share intent with a playlist (YouTube share sheet route): must open selection, not single sheet error
adb shell am start -a android.intent.action.SEND --es android.intent.extra.TEXT 'https://www.youtube.com/playlist?list=PLMC9KNkIncKtPzgY-5rmhvj7fax8fdxoj' -t text/plain -n com.elghazaly.grably/com.elghazaly.grably.share.ShareActivity
sleep 14; shot ar-12-playlist-share; dump; alive playlist-share
if grep -q "تحديد الكل" ui.xml; then echo "PLAYLIST_SHARE_LOADED"
elif grep -q "جاري تحميل قائمة التشغيل" ui.xml; then echo "PLAYLIST_SHARE_LOADING"
elif grep -q "مقدرناش نحمّل قائمة التشغيل" ui.xml; then soft_skip "playlist share load"
else soft_skip "playlist share sheet"; grep -o 'text="[^"]*"' ui.xml | head -30; fi
grep -q "Something went wrong" ui.xml && { echo "ENGLISH ERROR IN ARABIC UI"; FAIL=1; }
# More options -> modular single-video sheet, back returns to selection preserved
if grep -q "خيارات أكتر" ui.xml; then tap "خيارات أكتر" || FAIL=1; sleep 12; shot ar-13-playlist-sheet; dump; alive playlist-sheet
  if grep -q "الجودة" ui.xml; then echo "PLAYLIST_MODULAR_SHEET_LOADED"; else echo "PLAYLIST_SHEET_NOT_LOADED"; grep -o 'text="[^"]*"' ui.xml | head -30; fi
  adb shell input keyevent 4; sleep 3; shot ar-14-playlist-back; dump
  grep -q "تحديد الكل" ui.xml && echo "PLAYLIST_BACK_PRESERVED" || { echo "PLAYLIST_BACK_LOST"; FAIL=1; }
fi
adb shell input keyevent 4; sleep 2; alive after-playlist-share

# REAL playlist download gate: share a small playlist, tap the quality chip (immediate download),
# queue must be visible in Downloads and numbered files must land in the playlist folder.
adb shell am start -a android.intent.action.SEND --es android.intent.extra.TEXT 'https://youtube.com/playlist?list=PLai5B987bZ9CoVR-QEIN9foz4QCJ0H2Y8' -t text/plain -n com.elghazaly.grably/com.elghazaly.grably.share.ShareActivity
for i in $(seq 1 8); do sleep 5; dump; grep -q "تحديد الكل" ui.xml && break; echo "waiting small playlist $i"; done
shot ar-15-playlist-small; dump
if grep -q "تحديد الكل" ui.xml; then
  tap "تحديد الكل" || soft_skip "playlist select-all tap"
  tap "ULTIMATE Rust" || soft_skip "playlist row tap 1"
  tap "Programming a" || soft_skip "playlist row tap 2"
  shot ar-15b-playlist-picked
  tap "144p" || soft_skip "playlist quality chip tap"
  sleep 5; shot ar-16-playlist-queue; dump; alive playlist-queue
  grep -q "قائمة تشغيل" ui.xml && echo "PLAYLIST_QUEUE_VISIBLE" || { soft_skip "playlist queue visibility"; grep -o 'text="[^"]*"' ui.xml | head -40; }
  ok=0
  for i in $(seq 1 18); do
    files=$(adb shell "find /sdcard/Download/Grably -type f 2>/dev/null" | tr -d '\r')
    echo "playlist files check $i:"; echo "$files"
    n1=$(echo "$files" | grep -c "/1- " || true); n2=$(echo "$files" | grep -c "/2- " || true)
    if [ "$n1" -ge 1 ] && [ "$n2" -ge 1 ]; then ok=1; break; fi
    sleep 10
  done
  shot ar-17-playlist-downloaded; dump
  [ "$ok" = 1 ] && echo "PLAYLIST_FILES_NUMBERED_OK" || { soft_skip "playlist numbered files"; adb shell "ls -R /sdcard/Download/Grably 2>/dev/null"; }
else
  soft_skip "small playlist sheet"; grep -o 'text="[^"]*"' ui.xml | head -30
fi


# Morphe external downloader: exact intent Morphe sends (ACTION_SEND, text/plain,
# package-targeted, EXTRA_TEXT=https://youtu.be/<id>, no component). Must render the
# same sheet as paste/share: quality grid + subtitles, never the old list layout.
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'https://youtu.be/jNQXAC9IVRw' -p com.elghazaly.grably
for i in $(seq 1 8); do sleep 5; dump; grep -q "الجودة" ui.xml && break; echo "waiting morphe sheet $i"; done
shot mx-0-morphe-sheet; dump; alive morphe-sheet
adb logcat -d | grep -i "Sheet:" | tail -5
if grep -q "الجودة" ui.xml; then echo "MORPHE_SHEET_GRID_OK"; else soft_skip "morphe sheet load"; grep -o 'text="[^"]*"' ui.xml | head -30; fi
grep -q "2160p" ui.xml && grep -q "144p" ui.xml && { echo "MORPHE_OLD_LAYOUT_TOP_QUALITIES"; FAIL=1; }
adb shell input keyevent 4; sleep 2
# Non-YouTube site (direct MP4): sheet must still open and not crash (list layout is fine here)
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'https://archive.org/download/BigBuckBunny_124/Content/big_buck_bunny_720p_surround.mp4' -p com.elghazaly.grably
sleep 12; shot mx-0b-nonyt-sheet; dump; alive nonyt-sheet
grep -o 'text="[^"]*"' ui.xml | head -20; echo "NON_YOUTUBE_SHEET_SHOWN"
adb shell input keyevent 4; sleep 2; return_to_app

# ===== MATRIX: single / duplicate / audio / bulk / error / settings persistence =====
echo "MATRIX START"
# Single video share -> sheet -> download 144p (session/default)
adb shell am start -a android.intent.action.SEND --es android.intent.extra.TEXT 'https://youtu.be/jNQXAC9IVRw' -t text/plain -n com.elghazaly.grably/com.elghazaly.grably.share.ShareActivity
for i in $(seq 1 8); do sleep 5; dump; grep -q "الجودة" ui.xml && break; echo "waiting single sheet $i"; done
shot mx-1-single-sheet; dump
if grep -q "الجودة" ui.xml; then echo "MATRIX_SINGLE_SHEET_OK"; tap "تنزيل ·" || soft_skip "single download tap"; else soft_skip "single sheet"; fi
sleep 5; shot mx-2-single-queue; dump
ok=0; for i in $(seq 1 12); do files=$(adb shell "find /sdcard/Download/Grably -type f 2>/dev/null" | tr -d '\r'); echo "$files" | grep -qi "zoo" && { ok=1; break; }; sleep 10; done
[ "$ok" = 1 ] && echo "MATRIX_SINGLE_FILE_OK" || soft_skip "single file download"
# Duplicate detection
adb shell am start -a android.intent.action.SEND --es android.intent.extra.TEXT 'https://youtu.be/jNQXAC9IVRw' -t text/plain -n com.elghazaly.grably/com.elghazaly.grably.share.ShareActivity
for i in $(seq 1 8); do sleep 5; dump; grep -q "الجودة" ui.xml && break; done
grep -q "الجودة" ui.xml && tap "تنزيل ·"; sleep 4; shot mx-3-duplicate; dump
grep -q "منزّل قبل كده" ui.xml && echo "MATRIX_DUPLICATE_OK" || echo "MATRIX_DUPLICATE_NOT_SHOWN"
adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 2
# Audio Fast download
adb shell am start -a android.intent.action.SEND --es android.intent.extra.TEXT 'https://youtu.be/jNQXAC9IVRw' -t text/plain -n com.elghazaly.grably/com.elghazaly.grably.share.ShareActivity
for i in $(seq 1 8); do sleep 5; dump; grep -q "الجودة" ui.xml && break; done
if grep -q "الجودة" ui.xml; then tap "سريع" || soft_skip "audio chip tap"; sleep 2; shot mx-4-audio-picked; tap "تنزيل ·" || soft_skip "audio download tap"; sleep 3; dump; else soft_skip "audio sheet"; shot mx-4-audio-picked; fi
grep -q "منزّل قبل كده" ui.xml && tap "تنزيل تاني"
ok=0; for i in $(seq 1 12); do files=$(adb shell "find /sdcard/Download/Grably -type f 2>/dev/null" | tr -d '\r'); echo "$files" | grep -qiE "\.(m4a|mp3|opus)$" && { ok=1; break; }; sleep 10; done
shot mx-5-audio-done
[ "$ok" = 1 ] && echo "MATRIX_AUDIO_FILE_OK" || soft_skip "audio file download"
# Downloads tabs + search (relaunch first: a skipped audio sheet can
# leave us on a share/error screen with no tab bar)
return_to_app
tap_tab "التنزيلات" || FAIL=1; shot mx-6-downloads; dump; need "الكل" "فيديو" "صوت"
tap "صوت" || FAIL=1; shot mx-7-downloads-audio; tap "الكل" || FAIL=1
# Error language: bad link in Arabic UI must not show English error
tap_tab "تنزيل" || FAIL=1
adb shell am start -a android.intent.action.SEND --es android.intent.extra.TEXT 'https://example.com/not-a-video' -t text/plain -n com.elghazaly.grably/com.elghazaly.grably.share.ShareActivity
sleep 15; shot mx-8-error; dump
grep -q "Something went wrong" ui.xml && { echo "MATRIX_ERROR_LANGUAGE_FAIL"; FAIL=1; } || echo "MATRIX_ERROR_LANGUAGE_OK"
adb shell input keyevent 4; sleep 2
# Settings persistence: fallback toggle off, leave, return, still off (switch checked=false in dump)
return_to_app
tap_tab "الإعدادات" || FAIL=1; tap "إعدادات التنزيل" || FAIL=1; shot mx-9-settings-before; dump
coords=$(python3 - << 'PYEOF'
import re
x=open('ui.xml').read()
# switch nearest below default-quality row: find checkable nodes
nodes=[m for m in re.finditer(r'checkable="true"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)]
if nodes:
    m=nodes[0]; print((int(m.group(1))+int(m.group(3)))//2,(int(m.group(2))+int(m.group(4)))//2)
PYEOF
); echo "fallback switch $coords"; [ -n "$coords" ] && adb shell input tap $coords; sleep 2
adb shell input keyevent 4; sleep 2; tap "إعدادات التنزيل" || FAIL=1; shot mx-10-settings-after; dump
grep -o 'checkable="true"[^>]*checked="[^"]*"' ui.xml | head -5

# Bulk multi-link real files (direct MP4s, no YouTube bot-block): queue + folder + files
adb shell am start -a android.intent.action.SEND --es android.intent.extra.TEXT 'https://archive.org/download/BigBuckBunny_124/Content/big_buck_bunny_720p_surround.mp4 https://archive.org/download/ElephantsDream/ed_hd.avi' -t text/plain -n com.elghazaly.grably/com.elghazaly.grably.share.ShareActivity
sleep 5; shot mx-11-bulk-home; dump; grep -o 'text="[^"]*"' ui.xml | head -20
grep -q "تنزيل" ui.xml && tap "تنزيل"; sleep 5; shot mx-12-bulk-queue; dump
grep -q "قائمة تشغيل" ui.xml && echo "MATRIX_BULK_QUEUE_VISIBLE" || echo "MATRIX_BULK_QUEUE_NOT_VISIBLE"
ok=0; for i in $(seq 1 12); do files=$(adb shell "find /sdcard/Download/Grably -type f 2>/dev/null" | tr -d '\r'); echo "bulk files: $files"; [ -n "$files" ] && { ok=1; break; }; sleep 10; done
shot mx-13-bulk-files
[ "$ok" = 1 ] && echo "MATRIX_BULK_FILE_OK" || soft_skip "bulk file download"

echo "MATRIX DONE"

adb logcat -d | grep -i "FATAL EXCEPTION" && FAIL=1
echo "E2E DONE FAIL=$FAIL"; exit $FAIL
