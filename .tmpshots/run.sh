set -x
P=it.matcive.haframe
OUT=store/screenshots; mkdir -p $OUT/raw /tmp/ph
sudo apt-get install -y -qq imagemagick >/dev/null 2>&1; command -v convert || exit 1
i=0; for id in 1018 1015 1036 28 29 1043; do i=$((i+1)); curl -fsSL -o /tmp/ph/p$i.jpg https://picsum.photos/id/$id/1920/1080; done
adb root; sleep 5; adb wait-for-device
adb shell getprop ro.build.version.release
adb shell wm size 1920x1080; adb shell wm density 240
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell settings put global auto_time 0
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put system time_12_24 24
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural
adb install -g -r app/build/outputs/apk/play/debug/app-play-debug.apk
adb forward tcp:8080 tcp:8080
shot(){ adb exec-out screencap -p > /tmp/s.png; convert /tmp/s.png -quality 92 $OUT/$L/$1.jpg; }
clock(){ adb shell date $1 >/dev/null; adb shell settings put global sysui_demo_allowed 1; adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null
 adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1024 >/dev/null; adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null
 adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 80 -e plugged false >/dev/null; }
prefs(){ # $1 = setup_done  $2 = qr
cat > /tmp/p.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
<boolean name="setup_done" value="$1" />
<string name="ha_url">https://demo.home-assistant.io</string>
<string name="upload_pin">2580</string>
<string name="web_pin">7391</string>
<boolean name="ken_burns" value="false" /><boolean name="fill_screen" value="true" /><boolean name="shuffle" value="false" />
<boolean name="qr_corner" value="$2" />
<boolean name="slideshow_schedule" value="true" /><string name="photo_windows">1=07:00-09:00,17:00-23:30;2=07:00-09:00,17:00-23:30;3=07:00-23:30;4=07:00-09:00,17:00-23:30;5=07:00-09:00,17:00-23:30;6=08:00-23:30;7=08:00-23:30</string>
<string name="slide_interval">3600</string>
<int name="last_seen_changelog" value="99" />
</map>
X
adb shell am force-stop $P; adb push /tmp/p.xml /data/local/tmp/p.xml
adb shell "run-as $P mkdir -p shared_prefs; cat /data/local/tmp/p.xml | run-as $P sh -c 'cat > shared_prefs/${P}_preferences.xml'"; }
npm i --prefix /tmp playwright-core >/dev/null 2>&1
for L in en it; do
 mkdir -p $OUT/$L
 adb shell cmd locale set-app-locales $P --locales $L
 clock 122310242026
 prefs false false; adb shell am start -n $P/.MainActivity; sleep 12
 shot 5-setup; adb shell uiautomator dump /sdcard/u.xml; adb shell cat /sdcard/u.xml > /tmp/u.xml
 xy=$(python3 -c "
import re;s=open('/tmp/u.xml').read()
m=re.search(r'resource-id=\"[^\"]*next_button\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s);print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2)")
 adb shell input tap $xy; sleep 6; shot 6-qr
 prefs true false; adb shell am start -n $P/.MainActivity; sleep 10
 if [ $L = en ]; then for f in 1 2 3 4 5 6; do curl -s -H "X-Pin: 2580" -F "photo=@/tmp/ph/p$f.jpg" http://127.0.0.1:8080/api/upload; done; fi
 sleep 8
 for n in 1 2 3 4 5 6; do shot raw-$n; adb shell input swipe 1500 500 400 500 200; sleep 5; done
 adb shell input tap 960 400; sleep 45; shot 3-dashboard
 prefs true true; adb shell am start -n $P/.MainActivity; sleep 12; for n in 1 2 3 4; do shot 2-qr-$n; adb shell input swipe 1500 500 400 500 200; sleep 5; done
 adb shell am start -n $P/.ScheduleActivity --es kind photo; sleep 5; shot 7-schedule
 adb shell am start -n $P/.SettingsActivity; sleep 5; shot 8-settings
 NODE_PATH=/tmp/node_modules L=$L OUT=$OUT/$L node .tmpshots/phone.js
done
adb logcat -d -s AndroidRuntime:E HAFrame:V | tail -80
ls -laR store
exit 0
