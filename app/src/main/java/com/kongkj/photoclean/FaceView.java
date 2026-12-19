package com.kongkj.photoclean;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.LruCache;
import android.util.Size;
import android.view.View;

/** 동그란 얼굴 사진 (+ 골랐을 때 금색 테두리와 체크) */
public class FaceView extends View {
    static final LruCache<Long, Bitmap> CACHE = new LruCache<Long, Bitmap>(
            (int) (Runtime.getRuntime().maxMemory() / 16)) {
        @Override protected int sizeOf(Long k, Bitmap v) { return v.getByteCount(); }
    };

    public boolean selected;
    volatile long key = -1;
    Bitmap bmp;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float d;

    public FaceView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
    }

    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, w);
        setMeasuredDimension(getMeasuredWidth(), getMeasuredWidth());
    }

    public void show(People.Face f) {
        final long k = f.photo.id * 16 + f.idx;
        key = k;
        Bitmap c = CACHE.get(k);
        if (c != null) { bmp = c; invalidate(); return; }
        bmp = null;
        invalidate();
        final Photo ph = f.photo;
        final float[] box = f.box().clone();
        ThumbView.EX.execute(() -> {
            if (key != k) return;
            try {
                Bitmap t = getContext().getContentResolver().loadThumbnail(ph.uri(), new Size(1024, 1024), null);
                int w = t.getWidth(), h = t.getHeight();
                float bw = (box[2] - box[0]) * w, bh = (box[3] - box[1]) * h;
                float side = Math.max(bw, bh) * 1.35f; // 얼굴 둘레 여유
                float cx = (box[0] + box[2]) / 2 * w, cy = (box[1] + box[3]) / 2 * h;
                int l = (int) Math.max(0, cx - side / 2), tp = (int) Math.max(0, cy - side / 2);
                int s = (int) Math.min(side, Math.min(w - l, h - tp));
                if (s < 8) return;
                Bitmap crop = Bitmap.createScaledBitmap(Bitmap.createBitmap(t, l, tp, s, s), 256, 256, true);
                CACHE.put(k, crop);
                ThumbView.MAIN.post(() -> { if (key == k) { bmp = crop; invalidate(); } });
            } catch (Throwable ignored) { }
        });
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), r = w / 2 - 4 * d;
        if (bmp != null) {
            BitmapShader sh = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            float sc = (2 * r) / bmp.getWidth();
            m.setScale(sc, sc);
            m.postTranslate(w / 2 - r, w / 2 - r);
            sh.setLocalMatrix(m);
            p.setShader(sh);
        } else {
            p.setShader(null);
            p.setColor(0xFF22252D);
        }
        c.drawCircle(w / 2, w / 2, r, p);
        ring.setStrokeWidth((selected ? 3.5f : 1.2f) * d);
        ring.setColor(selected ? Ui.ACC_L : Ui.CARD_STROKE);
        c.drawCircle(w / 2, w / 2, r, ring);
        if (selected) {
            float cr = 12 * d, cx = w - cr - 2 * d, cy = cr + 2 * d;
            Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
            f.setColor(Ui.ACC_L);
            c.drawCircle(cx, cy, cr, f);
            f.setStyle(Paint.Style.STROKE);
            f.setStrokeWidth(2.4f * d);
            f.setStrokeCap(Paint.Cap.ROUND);
            f.setColor(Ui.ON_ACCENT);
            Path pa = new Path();
            pa.moveTo(cx - 5 * d, cy);
            pa.lineTo(cx - 1.5f * d, cy + 3.5f * d);
            pa.lineTo(cx + 5 * d, cy - 4 * d);
            c.drawPath(pa, f);
        }
    }
}
