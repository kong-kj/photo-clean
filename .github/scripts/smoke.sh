set -x
APK=app/build/outputs/apk/debug/app-debug.apk
PKG=com.kongkj.sajinssak
adb install -r $APK
# 시험용 사진: 똑같은 사진 2장, 흐린 사진, 어두운 사진, 스크린샷
python3 - <<'PY'
from PIL import Image, ImageDraw, ImageFilter
import random, os
os.makedirs('imgs', exist_ok=True)
random.seed(1)
im = Image.new('RGB', (1200, 900), (90, 140, 200))
d = ImageDraw.Draw(im)
for i in range(80):
    x, y = random.randint(0, 1200), random.randint(0, 900)
    d.rectangle([x, y, x+random.randint(20,150), y+random.randint(20,150)], fill=tuple(random.randint(0,255) for _ in range(3)))
im.save('imgs/a.jpg', quality=95)
im.save('imgs/a_copy.jpg', quality=70)
im.rotate(2).save('imgs/a_burst.jpg', quality=90)
im.filter(ImageFilter.GaussianBlur(12)).save('imgs/blur.jpg')
Image.eval(im, lambda v: v//12).save('imgs/dark.jpg')
im.save('imgs/shot.png')
PY
adb shell mkdir -p /sdcard/DCIM/Camera /sdcard/Pictures/Screenshots /sdcard/Pictures/KakaoTalk
for f in a a_burst blur dark; do adb push imgs/$f.jpg /sdcard/DCIM/Camera/$f.jpg; done
adb push imgs/a_copy.jpg /sdcard/Pictures/KakaoTalk/a_copy.jpg
adb push imgs/shot.png /sdcard/Pictures/Screenshots/shot.png
adb shell content call --uri content://media --method scan_volume --arg external_primary || true
for f in DCIM/Camera/a.jpg DCIM/Camera/a_burst.jpg DCIM/Camera/blur.jpg DCIM/Camera/dark.jpg Pictures/KakaoTalk/a_copy.jpg Pictures/Screenshots/shot.png; do
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/$f >/dev/null
done
sleep 5
adb shell pm grant $PKG android.permission.READ_MEDIA_IMAGES || adb shell pm grant $PKG android.permission.READ_EXTERNAL_STORAGE
adb shell pm grant $PKG android.permission.ACCESS_MEDIA_LOCATION || true
adb logcat -c
adb shell am start -n $PKG/com.kongkj.photoclean.MainActivity --ez autoscan true
sleep 20
adb exec-out screencap -p > out/main.png
adb logcat -d | grep -E "AndroidRuntime|FATAL|photoclean" > out/log.txt || true
cat out/log.txt
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"' | grep -v 'text=""' | tee out/ui.txt
if grep -q "FATAL EXCEPTION" out/log.txt; then exit 1; fi

tap() { # 화면에서 글자를 찾아 누르기
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  adb shell cat /sdcard/ui.xml > ui.xml
  python3 - "$1" <<'PY' > xy.txt
import re,sys
s=open('ui.xml',encoding='utf-8').read()
for m in re.finditer(r'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', s):
    if m.group(1)==sys.argv[1]:
        x1,y1,x2,y2=map(int,m.groups()[1:]); print((x1+x2)//2,(y1+y2)//2); break
PY
  adb shell input tap $(cat xy.txt)
  sleep 4
}
show() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  echo "=== $1"; adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"' | grep -v 'text=""'
}
tap "똑같은 사진"; show "똑같은 사진 화면"
tap "모두 선택"; show "똑같은-모두선택 후"
tap "선택 해제"; show "똑같은-해제 후"
adb shell input keyevent KEYCODE_BACK; sleep 2
tap "흐린 사진"; show "흐린 사진 화면"
tap "모두 선택"; show "흐린-모두선택 후"
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input swipe 500 1800 500 300; sleep 2
tap "날짜·장소별 폴더로 나누기"; show "앨범 정리 화면"
tap "장소별"; sleep 3; show "장소별"
adb logcat -d | grep -E "FATAL EXCEPTION" -A 25 && exit 1
exit 0
