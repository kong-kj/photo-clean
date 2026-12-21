set -x
APK=app/build/outputs/apk/debug/app-x86_64-debug.apk
PKG=com.kongkj.sajinssak
adb install -r $APK
python3 - <<'PY'
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from skimage import data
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
im.filter(ImageFilter.GaussianBlur(12)).save('imgs/blur.jpg')
Image.eval(im, lambda v: v//12).save('imgs/dark.jpg')
im.save('imgs/shot.png')
# 얼굴 사진 (NASA 공개 사진) 여러 장
ast = Image.fromarray(data.astronaut())
ast.resize((1024, 1024)).save('imgs/face1.jpg', quality=92)
ast.crop((0, 0, 400, 400)).resize((900, 900)).save('imgs/face2.jpg', quality=90)
bg = Image.new('RGB', (1600, 1100), (230, 220, 200)); bg.paste(ast.resize((600, 600)), (80, 300)); bg.paste(ast.resize((500, 500)).transpose(Image.FLIP_LEFT_RIGHT), (900, 200))
bg.save('imgs/face3.jpg', quality=90)
ast.transpose(Image.FLIP_LEFT_RIGHT).resize((800, 800)).save('imgs/face4.jpg', quality=88)
# 다른 사람 (cameraman 공개 사진)
cam = Image.fromarray(data.camera()).convert('RGB')
cam.crop((150, 20, 400, 270)).resize((900, 900)).save('imgs/cam1.jpg', quality=92)
cam.crop((120, 0, 420, 300)).resize((1000, 1000)).save('imgs/cam2.jpg', quality=88)
cam.crop((170, 40, 380, 250)).resize((800, 800)).save('imgs/cam3.jpg', quality=90)
# 문서
doc = Image.new('RGB', (1000, 1400), (250, 250, 245)); dd = ImageDraw.Draw(doc)
try:
    f = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 34)
except Exception:
    f = ImageFont.load_default()
lines = ["RECEIPT  Store #1024", "Coffee latte      4,500", "Sandwich          6,800", "Water             1,200", "TOTAL            12,500", "Card payment approved", "Thank you for visiting", "2026-12-19 14:22"]
for i, l in enumerate(lines): dd.text((80, 120 + i * 90), l, fill=(20, 20, 20), font=f)
doc.save('imgs/doc.jpg', quality=92)
sens = Image.new('RGB', (1000, 700), (245, 245, 240)); sd = ImageDraw.Draw(sens)
for i, l in enumerate(["ID CARD", "NAME HONG GILDONG", "900101-1234567", "SEOUL", "ISSUED 2020.01.01"]):
    sd.text((60, 80 + i * 100), l, fill=(10, 10, 10), font=f)
sens.save('imgs/sens.jpg', quality=92)
sch = Image.new('RGB', (1000, 1300), (255, 250, 245)); cd = ImageDraw.Draw(sch)
for i, l in enumerate(["Wedding Invitation", "2027.05.15", "PM 1:30", "Seoul Hall 3F", "Please come", "Thank you"]):
    cd.text((80, 120 + i * 110), l, fill=(30, 30, 30), font=f)
sch.save('imgs/sched.jpg', quality=92)
# 판매용 물건 사진 (커피잔 공개 사진, 여러 각도처럼)
cof = Image.fromarray(data.coffee())
cof.save('imgs/item1.jpg', quality=92)
cof.rotate(8, expand=True).save('imgs/item2.jpg', quality=92)
cof.crop((50, 0, 550, 400)).resize((800, 640)).save('imgs/item3.jpg', quality=92)
price = Image.new('RGB', (900, 600), (255, 255, 230)); pd = ImageDraw.Draw(price)
for i, l in enumerate(["SALE 30%", "가격 12,900원", "1+1 행사"]):
    pd.text((60, 80 + i * 140), l, fill=(200, 0, 0), font=f)
price.save('imgs/price.jpg', quality=92)
# 날짜·위치 넣기 (성장 기록·지도 시험용)
import piexif, datetime
def tag(fn, days_ago, lat, lon):
    t = (datetime.datetime.now() - datetime.timedelta(days=days_ago)).strftime('%Y:%m:%d %H:%M:%S').encode()
    def dms(v):
        v = abs(v); d = int(v); m = int((v - d) * 60); s = round(((v - d) * 60 - m) * 60 * 100)
        return ((d, 1), (m, 1), (s, 100))
    ex = {'Exif': {piexif.ExifIFD.DateTimeOriginal: t},
          'GPS': {piexif.GPSIFD.GPSLatitudeRef: b'N', piexif.GPSIFD.GPSLatitude: dms(lat),
                  piexif.GPSIFD.GPSLongitudeRef: b'E', piexif.GPSIFD.GPSLongitude: dms(lon)}}
    piexif.insert(piexif.dump(ex), 'imgs/' + fn)
tag('face1.jpg', 365, 37.5665, 126.9780)     # 작년 오늘, 서울
tag('face2.jpg', 730, 33.4996, 126.5312)     # 재작년, 제주
tag('face4.jpg', 1095, 35.1796, 129.0756)    # 3년 전, 부산
tag('face3.jpg', 0, 37.5700, 126.9800)       # 오늘, 서울
PY
adb shell mkdir -p /sdcard/DCIM/Camera /sdcard/Pictures/Screenshots /sdcard/Pictures/KakaoTalk
for f in a blur dark face1 face2 face3 face4 cam1 cam2 cam3 doc sens sched item1 item2 item3 price; do adb push imgs/$f.jpg /sdcard/DCIM/Camera/$f.jpg; done
adb push imgs/a_copy.jpg /sdcard/Pictures/KakaoTalk/a_copy.jpg
adb push imgs/shot.png /sdcard/Pictures/Screenshots/shot.png
for f in DCIM/Camera/a.jpg DCIM/Camera/blur.jpg DCIM/Camera/dark.jpg DCIM/Camera/face1.jpg DCIM/Camera/face2.jpg DCIM/Camera/face3.jpg DCIM/Camera/face4.jpg DCIM/Camera/cam1.jpg DCIM/Camera/cam2.jpg DCIM/Camera/cam3.jpg DCIM/Camera/doc.jpg DCIM/Camera/sens.jpg DCIM/Camera/sched.jpg DCIM/Camera/item1.jpg DCIM/Camera/item2.jpg DCIM/Camera/item3.jpg DCIM/Camera/price.jpg Pictures/KakaoTalk/a_copy.jpg Pictures/Screenshots/shot.png; do
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/$f >/dev/null
done
adb shell content call --uri content://media --method scan_volume --arg external_primary || true
sleep 8
adb shell pm grant $PKG android.permission.READ_MEDIA_IMAGES || adb shell pm grant $PKG android.permission.READ_EXTERNAL_STORAGE
adb shell pm grant $PKG android.permission.ACCESS_MEDIA_LOCATION || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell pm grant $PKG android.permission.READ_MEDIA_VIDEO || true
adb logcat -c
adb shell am start -n $PKG/com.kongkj.photoclean.MainActivity --ez autoscan true
sleep 120

tap() { # 화면에서 글자를 찾아 누르기
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  adb shell cat /sdcard/ui.xml > ui.xml
  python3 - "$1" <<'PY' > xy.txt
import re,sys,html
s=open('ui.xml',encoding='utf-8').read()
for m in re.finditer(r'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', s):
    if html.unescape(m.group(1)).strip()==sys.argv[1].strip() or html.unescape(m.group(1)).strip().upper()==sys.argv[1].strip().upper():
        x1,y1,x2,y2=map(int,m.groups()[1:]); print((x1+x2)//2,(y1+y2)//2); break
PY
  [ -s xy.txt ] && adb shell input tap $(cat xy.txt) || echo "못 찾음: $1"
  sleep 4
}
show() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  echo "=== $1"; adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"' | grep -v 'text=""'
}
show "첫 화면"
adb shell input tap 267 625; sleep 4
adb shell input swipe 160 560 160 150 600; sleep 2
tap "임시 사진"; sleep 4; adb exec-out screencap -p > out/1-temp.png; show "임시 사진"
adb logcat -d | grep -iE "photoclean.*(labels|faces=)" | head -20
adb logcat -d | grep -E "FATAL EXCEPTION" -A 30 && exit 1
exit 0
