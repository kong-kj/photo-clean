set -e
mkdir -p app/src/main/assets
OUT=app/src/main/assets/sface.onnx
[ -s $OUT ] && exit 0
curl -fsSL -o $OUT https://huggingface.co/opencv/face_recognition_sface/resolve/main/face_recognition_sface_2021dec.onnx \
  || curl -fsSL -o $OUT https://media.githubusercontent.com/media/opencv/opencv_zoo/main/models/face_recognition_sface/face_recognition_sface_2021dec.onnx
ls -l $OUT
SIZE=$(stat -c %s $OUT)
[ "$SIZE" -gt 30000000 ] || { echo "::error::모델 파일이 이상해요 ($SIZE bytes)"; exit 1; }
echo "0ba9fbfa01b5270c96627c4ef784da859931e02f04419c829e83484087c34e79  $OUT" | sha256sum -c -
