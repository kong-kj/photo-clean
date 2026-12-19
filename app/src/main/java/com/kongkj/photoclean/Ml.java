package com.kongkj.photoclean;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.Size;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;

import org.tensorflow.lite.Interpreter;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 얼굴 찾기(ML Kit) + 얼굴 특징값(FaceNet) + 글자 읽기(ML Kit 한국어). 모두 폰 안에서만 */
public class Ml {
    static final int IN = 160, DIM = 128;
    static FaceDetector det;
    static TextRecognizer ocr;
    static MappedByteBuffer model;
    static final ThreadLocal<Interpreter> INTERP = new ThreadLocal<>();

    public static synchronized void init(Context c) throws Exception {
        if (det != null) return;
        det = FaceDetection.getClient(new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setMinFaceSize(0.06f)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .build());
        ocr = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
        try (AssetFileDescriptor fd = c.getAssets().openFd("facenet.tflite");
             FileInputStream in = new FileInputStream(fd.getFileDescriptor())) {
            model = in.getChannel().map(FileChannel.MapMode.READ_ONLY, fd.getStartOffset(), fd.getDeclaredLength());
        }
    }

    static Interpreter interp() {
        Interpreter i = INTERP.get();
        if (i == null) {
            Interpreter.Options o = new Interpreter.Options();
            o.setNumThreads(2);
            i = new Interpreter(model, o);
            INTERP.set(i);
        }
        return i;
    }

    public static void analyze(ContentResolver cr, Photo p) {
        Bitmap b = null;
        try {
            // 썸네일은 작게 나올 때가 많아서 원본을 긴 쪽 1280px로 줄여 읽음
            b = android.graphics.ImageDecoder.decodeBitmap(
                    android.graphics.ImageDecoder.createSource(cr, p.uri()), (dec, info, src) -> {
                        int iw = info.getSize().getWidth(), ih = info.getSize().getHeight();
                        float sc = Math.min(1f, 1280f / Math.max(iw, ih));
                        dec.setTargetSize(Math.max(1, Math.round(iw * sc)), Math.max(1, Math.round(ih * sc)));
                        dec.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
            if (b.getConfig() != Bitmap.Config.ARGB_8888) {
                Bitmap s = b.copy(Bitmap.Config.ARGB_8888, false);
                b.recycle();
                b = s;
            }
            InputImage img = InputImage.fromBitmap(b, 0);
            int w = b.getWidth(), h = b.getHeight();

            // 1) 얼굴
            List<Face> faces = Tasks.await(det.process(img));
            p.faceCount = faces.size();
            List<float[]> embs = new ArrayList<>(), boxes = new ArrayList<>();
            for (Face f : faces) {
                Rect r = f.getBoundingBox();
                int side = Math.max(r.width(), r.height());
                String why = null;
                if (side < 40) why = "small " + side + " of " + w + "x" + h;
                else if (Math.abs(f.getHeadEulerAngleY()) > 45) why = "side " + f.getHeadEulerAngleY();
                if (why != null) { android.util.Log.i("photoclean", "skip face: " + why); continue; }
                Bitmap in = alignedCrop(b, f, side);
                if (in == null) continue;
                embs.add(embed(in));
                in.recycle();
                int cx = r.centerX(), cy = r.centerY(), half = side / 2;
                boxes.add(new float[]{Math.max(0, cx - half) / (float) w, Math.max(0, cy - half) / (float) h,
                        Math.min(w, cx + half) / (float) w, Math.min(h, cy + half) / (float) h});
            }
            p.embs = embs.toArray(new float[0][]);
            p.boxes = boxes.toArray(new float[0][]);

            // 2) 글자 (얼굴이 크게 나온 인물 사진은 건너뜀)
            boolean portrait = false;
            for (float[] bx : p.boxes) if ((bx[2] - bx[0]) > 0.25f) portrait = true;
            p.textChars = 0; p.textLines = 0; p.text = "";
            if (!portrait) {
                Text t = Tasks.await(ocr.process(img));
                String s = t.getText();
                int lines = 0;
                for (Text.TextBlock bl : t.getTextBlocks()) lines += bl.getLines().size();
                p.textLines = lines;
                p.textChars = s.replaceAll("\\s", "").length();
                p.text = s.length() > 400 ? s.substring(0, 400) : s;
            }
            p.ml = true;
            android.util.Log.i("photoclean", p.name + " faces=" + p.faceCount + " kept=" + p.embs.length + " text=" + p.textChars);
        } catch (Throwable e) {
            android.util.Log.e("photoclean", "analyze " + p.name, e);
        } finally {
            if (b != null) b.recycle();
        }
    }

    /** 두 눈이 수평이 되게 돌려서 얼굴만 정사각형으로 잘라 160×160으로 */
    static Bitmap alignedCrop(Bitmap b, Face f, int side) {
        int w = b.getWidth(), h = b.getHeight();
        Rect r = f.getBoundingBox();
        float cx = r.exactCenterX(), cy = r.exactCenterY();
        float angle = 0;
        com.google.mlkit.vision.face.FaceLandmark le = f.getLandmark(com.google.mlkit.vision.face.FaceLandmark.LEFT_EYE);
        com.google.mlkit.vision.face.FaceLandmark re = f.getLandmark(com.google.mlkit.vision.face.FaceLandmark.RIGHT_EYE);
        if (le != null && re != null) {
            float dx = re.getPosition().x - le.getPosition().x, dy = re.getPosition().y - le.getPosition().y;
            angle = (float) Math.toDegrees(Math.atan2(dy, dx));
            if (angle > 90) angle -= 180;
            if (angle < -90) angle += 180;
        }
        // 돌릴 여유를 두고 크게 자름
        float big = side * 1.5f;
        int l = (int) Math.max(0, cx - big / 2), t = (int) Math.max(0, cy - big / 2);
        int rr = (int) Math.min(w, cx + big / 2), bb = (int) Math.min(h, cy + big / 2);
        if (rr - l < 40 || bb - t < 40) return null;
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.postRotate(-angle);
        Bitmap rot = Bitmap.createBitmap(b, l, t, rr - l, bb - t, m, true);
        // 돌린 그림에서 얼굴 중심 위치
        float[] pt = {cx - l, cy - t};
        android.graphics.Matrix m2 = new android.graphics.Matrix();
        m2.postRotate(-angle);
        android.graphics.RectF bounds = new android.graphics.RectF(0, 0, rr - l, bb - t);
        m2.mapRect(bounds);
        m2.postTranslate(-bounds.left, -bounds.top);
        m2.mapPoints(pt);
        int s2 = Math.min(side, Math.min(rot.getWidth(), rot.getHeight()));
        int x = (int) Math.max(0, Math.min(rot.getWidth() - s2, pt[0] - s2 / 2f));
        int y = (int) Math.max(0, Math.min(rot.getHeight() - s2, pt[1] - s2 / 2f));
        Bitmap crop = Bitmap.createBitmap(rot, x, y, s2, s2);
        Bitmap out = Bitmap.createScaledBitmap(crop, IN, IN, true);
        if (crop != rot) crop.recycle();
        if (rot != b) rot.recycle();
        return out;
    }

    static float[] embed(Bitmap face) {
        int[] px = new int[IN * IN];
        face.getPixels(px, 0, IN, 0, 0, IN, IN);
        float[] f = new float[IN * IN * 3];
        double sum = 0;
        for (int i = 0, k = 0; i < px.length; i++) {
            int c = px[i];
            f[k++] = (c >> 16) & 255; f[k++] = (c >> 8) & 255; f[k++] = c & 255;
        }
        for (float v : f) sum += v;
        float mean = (float) (sum / f.length);
        double var = 0;
        for (float v : f) var += (v - mean) * (v - mean);
        float std = (float) Math.max(Math.sqrt(var / f.length), 1 / Math.sqrt(f.length));
        ByteBuffer in = ByteBuffer.allocateDirect(f.length * 4).order(ByteOrder.nativeOrder());
        for (float v : f) in.putFloat((v - mean) / std);
        in.rewind();
        float[][] out = new float[1][DIM];
        interp().run(in, out);
        float[] e = out[0];
        double n = 0;
        for (float v : e) n += v * v;
        float inv = (float) (1 / Math.max(1e-9, Math.sqrt(n)));
        for (int i = 0; i < e.length; i++) e[i] *= inv;
        return e;
    }

    // ---- 결과 저장 (다음 검사 때 다시 안 함) ----
    static final int VER = 1;

    static File file(Context c) { return new File(c.getFilesDir(), "ml.bin"); }

    /** 저장된 결과를 사진에 채움. 사진이 바뀌었으면(modified 다름) 안 채움 */
    public static void load(Context c, List<Photo> all) {
        Map<Long, Photo> m = new HashMap<>();
        for (Photo p : all) m.put(p.id, p);
        File f = file(c);
        if (!f.exists()) return;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16))) {
            if (in.readInt() != VER) return;
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                long id = in.readLong(), mod = in.readLong();
                int fc = in.readInt(), ne = in.readInt();
                float[][] embs = new float[ne][], boxes = new float[ne][];
                for (int k = 0; k < ne; k++) {
                    boxes[k] = new float[4];
                    for (int j = 0; j < 4; j++) boxes[k][j] = in.readFloat();
                    embs[k] = new float[DIM];
                    for (int j = 0; j < DIM; j++) embs[k][j] = in.readFloat();
                }
                int tc = in.readInt(), tl = in.readInt();
                String text = in.readUTF();
                Photo p = m.get(id);
                if (p == null || p.modified != mod) continue;
                p.ml = true; p.faceCount = fc; p.embs = embs; p.boxes = boxes;
                p.textChars = tc; p.textLines = tl; p.text = text;
            }
        } catch (Exception ignored) { }
    }

    public static synchronized void save(Context c, List<Photo> all) {
        File tmp = new File(c.getFilesDir(), "ml.tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp), 1 << 16))) {
            List<Photo> done = new ArrayList<>();
            for (Photo p : all) if (p.ml) done.add(p);
            out.writeInt(VER);
            out.writeInt(done.size());
            for (Photo p : done) {
                out.writeLong(p.id); out.writeLong(p.modified);
                out.writeInt(p.faceCount); out.writeInt(p.embs.length);
                for (int k = 0; k < p.embs.length; k++) {
                    for (float v : p.boxes[k]) out.writeFloat(v);
                    for (float v : p.embs[k]) out.writeFloat(v);
                }
                out.writeInt(p.textChars); out.writeInt(p.textLines);
                out.writeUTF(p.text == null ? "" : p.text);
            }
        } catch (Exception e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(file(c));
    }
}
