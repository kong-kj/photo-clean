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

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 얼굴 찾기(ML Kit) + 얼굴 특징값(SFace, Apache 2.0) + 글자 읽기(ML Kit 한국어). 모두 폰 안에서만 */
public class Ml {
    static final int IN = 112, DIM = 128;
    /** 저장하는 글자 수 (영수증 합계가 아래쪽에 있어서 넉넉히) */
    static final int TEXT_MAX = 2000, OLD_TEXT_MAX = 400;
    static FaceDetector det;
    static TextRecognizer ocr;
    static com.google.mlkit.vision.label.ImageLabeler labeler;
    static OrtEnvironment env;
    static OrtSession sess;
    static String inputName;
    /** SFace(ArcFace 방식) 112×112 기준 위치: 왼눈, 오른눈, 코, 입 왼쪽, 입 오른쪽 */
    static final float[][] REF = {{38.2946f, 51.6963f}, {73.5318f, 51.5014f}, {56.0252f, 71.7366f},
            {41.5493f, 92.3655f}, {70.7299f, 92.2041f}};

    public static synchronized void init(Context c) throws Exception {
        if (det != null) return;
        det = FaceDetection.getClient(new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setMinFaceSize(0.06f)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL) // 눈 뜸·웃음
                .build());
        ocr = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
        labeler = com.google.mlkit.vision.label.ImageLabeling.getClient(
                new com.google.mlkit.vision.label.defaults.ImageLabelerOptions.Builder().setConfidenceThreshold(0.6f).build());
        // 모델을 앱 저장소에 한 번 복사해 두고 파일에서 읽음 (메모리 절약)
        File mf = new File(c.getFilesDir(), "sface.onnx");
        long want;
        try (AssetFileDescriptor fd = c.getAssets().openFd("sface.onnx")) { want = fd.getLength(); }
        if (!mf.exists() || mf.length() != want) {
            File tmp = new File(c.getFilesDir(), "sface.tmp");
            try (java.io.InputStream in = c.getAssets().open("sface.onnx");
                 FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(mf);
        }
        env = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions o = new OrtSession.SessionOptions();
        o.setIntraOpNumThreads(2);
        sess = env.createSession(mf.getAbsolutePath(), o);
        inputName = sess.getInputNames().iterator().next();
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
            attrs(p, faces);
            p.labels = p.faceCount == 0 ? label(img) : "";
            List<float[]> embs = new ArrayList<>(), boxes = new ArrayList<>();
            for (Face f : faces) {
                Rect r = f.getBoundingBox();
                int side = Math.max(r.width(), r.height());
                String why = null;
                if (side < 64) why = "small " + side + " of " + w + "x" + h;            // 작은 얼굴은 잘못 묶이기 쉬움
                else if (Math.abs(f.getHeadEulerAngleY()) > 30) why = "side " + f.getHeadEulerAngleY();
                if (why != null) { android.util.Log.i("photoclean", "skip face: " + why); continue; }
                Bitmap in = alignedCrop(b, f, side);
                if (in == null) continue;
                float q = faceSharp(in);
                if (q < 12) { android.util.Log.i("photoclean", "skip face: blur " + q); in.recycle(); continue; } // 흐린 얼굴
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
                p.textLines = lines(t);
                p.textArea = area(t, w, h);
                p.textChars = s.replaceAll("\\s", "").length();
                p.text = s.length() > TEXT_MAX ? s.substring(0, TEXT_MAX) : s;
            } else p.textArea = 0;
            p.ml = true;
            android.util.Log.i("photoclean", p.name + " faces=" + p.faceCount + " kept=" + p.embs.length + " text=" + p.textChars + " labels=" + p.labels);
        } catch (Throwable e) {
            android.util.Log.e("photoclean", "analyze " + p.name, e);
        } finally {
            if (b != null) b.recycle();
        }
    }

    /** 눈·코·입 5점을 기준 위치에 맞춰 112×112 얼굴로 펴기 (닮음 변환) */
    static Bitmap alignedCrop(Bitmap b, Face f, int side) {
        com.google.mlkit.vision.face.FaceLandmark[] lm = {
                f.getLandmark(com.google.mlkit.vision.face.FaceLandmark.LEFT_EYE),
                f.getLandmark(com.google.mlkit.vision.face.FaceLandmark.RIGHT_EYE),
                f.getLandmark(com.google.mlkit.vision.face.FaceLandmark.NOSE_BASE),
                f.getLandmark(com.google.mlkit.vision.face.FaceLandmark.MOUTH_LEFT),
                f.getLandmark(com.google.mlkit.vision.face.FaceLandmark.MOUTH_RIGHT)};
        for (com.google.mlkit.vision.face.FaceLandmark l : lm) if (l == null) return null;
        float[][] src = new float[5][];
        for (int i = 0; i < 5; i++) src[i] = new float[]{lm[i].getPosition().x, lm[i].getPosition().y};
        // 화면에서 왼쪽에 있는 눈·입꼬리가 기준표의 '왼쪽'
        if (src[0][0] > src[1][0]) { float[] t = src[0]; src[0] = src[1]; src[1] = t; }
        if (src[3][0] > src[4][0]) { float[] t = src[3]; src[3] = src[4]; src[4] = t; }
        double pmx = 0, pmy = 0, qmx = 0, qmy = 0;
        for (int i = 0; i < 5; i++) { pmx += src[i][0]; pmy += src[i][1]; qmx += REF[i][0]; qmy += REF[i][1]; }
        pmx /= 5; pmy /= 5; qmx /= 5; qmy /= 5;
        double num_a = 0, num_b = 0, den = 0;
        for (int i = 0; i < 5; i++) {
            double px = src[i][0] - pmx, py = src[i][1] - pmy, qx = REF[i][0] - qmx, qy = REF[i][1] - qmy;
            num_a += px * qx + py * qy;
            num_b += px * qy - py * qx;
            den += px * px + py * py;
        }
        if (den < 1e-6) return null;
        float a = (float) (num_a / den), bb = (float) (num_b / den);
        float tx = (float) (qmx - (a * pmx - bb * pmy)), ty = (float) (qmy - (bb * pmx + a * pmy));
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setValues(new float[]{a, -bb, tx, bb, a, ty, 0, 0, 1});
        Bitmap out = Bitmap.createBitmap(IN, IN, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(out);
        cv.drawBitmap(b, m, new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    /** SFace: RGB 0~255, [1,3,112,112] → 128개 특징값 */
    /** 눈 뜸·웃음: 얼굴 중 가장 눈을 덜 뜬 값, 웃음 평균 */
    static void attrs(Photo p, List<Face> faces) {
        float minEye = 2, smileSum = 0;
        int n = 0;
        for (Face f : faces) {
            if (Math.max(f.getBoundingBox().width(), f.getBoundingBox().height()) < 40) continue;
            Float l = f.getLeftEyeOpenProbability(), r = f.getRightEyeOpenProbability(), sm = f.getSmilingProbability();
            if (l != null && r != null) minEye = Math.min(minEye, (l + r) / 2);
            if (sm != null) { smileSum += sm; n++; }
        }
        p.eyesOpen = minEye > 1 ? -2 : minEye;
        p.smile = n == 0 ? -2 : smileSum / n;
    }

    /** 사람이 없는 사진에 무엇이 보이는지 (최대 5개) */
    static String label(InputImage img) {
        try {
            List<com.google.mlkit.vision.label.ImageLabel> ls = Tasks.await(labeler.process(img));
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (com.google.mlkit.vision.label.ImageLabel l : ls) {
                if (n++ >= 5) break;
                if (sb.length() > 0) sb.append(',');
                sb.append(l.getText());
            }
            return sb.toString();
        } catch (Throwable e) {
            return "";
        }
    }

    public static boolean needsLabel(Photo p) { return p.ml && p.faceCount == 0 && p.labels == null; }

    public static void relabel(ContentResolver cr, Photo p) {
        Bitmap b = null;
        try {
            b = cr.loadThumbnail(p.uri(), new android.util.Size(512, 512), null);
            if (b.getConfig() != Bitmap.Config.ARGB_8888) { Bitmap c = b.copy(Bitmap.Config.ARGB_8888, false); b.recycle(); b = c; }
            p.labels = label(InputImage.fromBitmap(b, 0));
        } catch (Throwable e) {
            p.labels = "";
        } finally {
            if (b != null) b.recycle();
        }
    }

    public static boolean needsFaceAttr(Photo p) { return p.ml && p.faceCount > 0 && p.eyesOpen == -1; }

    /** 예전에 분석한 얼굴 사진에 눈 뜸·웃음만 더함 */
    public static void faceAttr(ContentResolver cr, Photo p) {
        Bitmap b = null;
        try {
            b = android.graphics.ImageDecoder.decodeBitmap(
                    android.graphics.ImageDecoder.createSource(cr, p.uri()), (dec, info, src) -> {
                        int iw = info.getSize().getWidth(), ih = info.getSize().getHeight();
                        float sc = Math.min(1f, 1280f / Math.max(iw, ih));
                        dec.setTargetSize(Math.max(1, Math.round(iw * sc)), Math.max(1, Math.round(ih * sc)));
                        dec.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
            attrs(p, Tasks.await(det.process(InputImage.fromBitmap(b, 0))));
        } catch (Throwable e) {
            p.eyesOpen = -2; p.smile = -2;
        } finally {
            if (b != null) b.recycle();
        }
    }

    /** 예전 버전에서 400자에서 잘린 문서만 글자를 다시 읽음 (얼굴 분석은 그대로) */
    public static boolean needsReocr(Photo p) {
        return p.ml && p.text != null && (p.text.length() == OLD_TEXT_MAX || (p.textArea < 0 && p.textChars >= 30));
    }

    static int lines(Text t) {
        int n = 0;
        for (Text.TextBlock bl : t.getTextBlocks()) n += bl.getLines().size();
        return n;
    }

    /** 글자 줄들이 사진에서 차지하는 면적 비율 (문서는 크고, 간판·메뉴판이 찍힌 사진은 작음) */
    static float area(Text t, int w, int h) {
        double a = 0;
        for (Text.TextBlock bl : t.getTextBlocks()) {
            for (Text.Line ln : bl.getLines()) {
                Rect r = ln.getBoundingBox();
                if (r != null) a += (double) r.width() * r.height();
            }
        }
        return (float) Math.min(1, a / Math.max(1.0, (double) w * h));
    }

    /** 얼굴 사진의 선명도 (라플라시안 분산) */
    static float faceSharp(Bitmap face) {
        int n = face.getWidth();
        int[] px = new int[n * n];
        face.getPixels(px, 0, n, 0, 0, n, n);
        int[] g = new int[px.length];
        for (int i = 0; i < px.length; i++) g[i] = Scanner.gray(px[i]);
        double s = 0, s2 = 0;
        int c = 0;
        for (int y = 1; y < n - 1; y++) for (int x = 1; x < n - 1; x++) {
            int i = y * n + x;
            int l = 4 * g[i] - g[i - 1] - g[i + 1] - g[i - n] - g[i + n];
            s += l; s2 += (double) l * l; c++;
        }
        double m = s / c;
        return (float) (s2 / c - m * m);
    }

    public static void reocr(ContentResolver cr, Photo p) {
        Bitmap b = null;
        try {
            b = android.graphics.ImageDecoder.decodeBitmap(
                    android.graphics.ImageDecoder.createSource(cr, p.uri()), (dec, info, src) -> {
                        int iw = info.getSize().getWidth(), ih = info.getSize().getHeight();
                        float sc = Math.min(1f, 1600f / Math.max(iw, ih));
                        dec.setTargetSize(Math.max(1, Math.round(iw * sc)), Math.max(1, Math.round(ih * sc)));
                        dec.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
            Text t = Tasks.await(ocr.process(InputImage.fromBitmap(b, 0)));
            String s = t.getText();
            p.text = s.length() > TEXT_MAX ? s.substring(0, TEXT_MAX) : s;
            p.textLines = lines(t);
            p.textArea = area(t, b.getWidth(), b.getHeight());
            p.textChars = s.replaceAll("\\s", "").length();
            if (p.text.length() == OLD_TEXT_MAX) p.text = p.text + " ";
        } catch (Throwable e) {
            android.util.Log.e("photoclean", "reocr", e);
        } finally {
            if (b != null) b.recycle();
        }
    }

    static float[] embed(Bitmap face) throws Exception {
        int[] px = new int[IN * IN];
        face.getPixels(px, 0, IN, 0, 0, IN, IN);
        FloatBuffer fb = FloatBuffer.allocate(3 * IN * IN);
        int plane = IN * IN;
        float[] f = new float[3 * plane];
        for (int i = 0; i < plane; i++) {
            int c = px[i];
            f[i] = (c >> 16) & 255;
            f[plane + i] = (c >> 8) & 255;
            f[2 * plane + i] = c & 255;
        }
        fb.put(f);
        fb.rewind();
        float[] e;
        try (OnnxTensor t = OnnxTensor.createTensor(env, fb, new long[]{1, 3, IN, IN});
             OrtSession.Result r = sess.run(java.util.Collections.singletonMap(inputName, t))) {
            e = ((float[][]) r.get(0).getValue())[0].clone();
        }
        double n = 0;
        for (float v : e) n += v * v;
        float inv = (float) (1 / Math.max(1e-9, Math.sqrt(n)));
        for (int i = 0; i < e.length; i++) e[i] *= inv;
        return e;
    }

    // ---- 결과 저장 (다음 검사 때 다시 안 함) ----
    static final int VER = 5; // 2: SFace 모델, 3: 글자 면적, 4: 눈 뜸·웃음, 5: 사진 분류

    static File file(Context c) { return new File(c.getFilesDir(), "ml.bin"); }

    /** 저장된 결과를 사진에 채움. 사진이 바뀌었으면(modified 다름) 안 채움 */
    public static void load(Context c, List<Photo> all) {
        Map<Long, Photo> m = new HashMap<>();
        for (Photo p : all) m.put(p.id, p);
        File f = file(c);
        if (!f.exists()) return;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16))) {
            int ver = in.readInt();
            if (ver < 2 || ver > VER) return;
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
                float ta = ver >= 3 ? in.readFloat() : -1;
                float eo = ver >= 4 ? in.readFloat() : -1, sm = ver >= 4 ? in.readFloat() : -1;
                String lb = ver >= 5 ? in.readUTF() : null;
                if (lb != null && lb.equals("\u0000")) lb = null;
                String text = in.readUTF();
                Photo p = m.get(id);
                if (p == null || p.modified != mod) continue;
                p.ml = true; p.faceCount = fc; p.embs = embs; p.boxes = boxes;
                p.textChars = tc; p.textLines = tl; p.text = text; p.textArea = ta;
                p.eyesOpen = eo; p.smile = sm; p.labels = lb;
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
                out.writeFloat(p.textArea);
                out.writeFloat(p.eyesOpen); out.writeFloat(p.smile);
                out.writeUTF(p.labels == null ? "\u0000" : p.labels);
                out.writeUTF(p.text == null ? "" : p.text);
            }
        } catch (Exception e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(file(c));
    }
}
