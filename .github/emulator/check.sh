app_id=com.rzkeys.moonlight.debug
for app in apps/*.apk; do adb install -r -t "$app"; done
adb shell settings put global window_animation_scale 0
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell svc power stayon true
adb shell pm grant $app_id android.permission.WRITE_EXTERNAL_STORAGE
adb shell pm grant $app_id android.permission.READ_EXTERNAL_STORAGE
sleep 40
timeout 1800 adb shell am instrument -w -e class com.limelight.files.FilesScreensTest $app_id.test/androidx.test.runner.AndroidJUnitRunner | tee result.txt
adb logcat -d > logcat.txt
mkdir -p shots
adb exec-out run-as $app_id tar cf - files/shots > shots.tar && tar xf shots.tar -C shots
grep -q "^OK (" result.txt
