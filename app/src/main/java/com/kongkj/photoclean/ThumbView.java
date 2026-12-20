package com.kongkj.photoclean;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 정사각형 사진 칸: 선택 표시 + '남김 추천' 표시 */
public class ThumbView extends ImageView {
    public boolean selected, keep, showCheck = true;
    /** 오른쪽 아래 작은 글씨 (예: 눈 감음, 동영상 길이) */
    public String note;
    public volatile long photoId = -1;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path check = new Path();
    final float d;

    public ThumbView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setScaleType(ScaleType.CENTER_CROP);
        setBackgroundColor(0xFF22252D);
    }

    float lastX, lastY;

    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
        if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) { lastX = e.getX(); lastY = e.getY(); }
        return super.onTouchEvent(e);
    }

    /** 방금 누른 곳이 오른쪽 위 동그라미 근처인지 */
    public boolean hitCheck() { return lastX > getWidth() * 0.55f && lastY < getHeight() * 0.45f; }

    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, w);
        setMeasuredDimension(getMeasuredWidth(), getMeasuredWidth());
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), r = 11 * d, cx = w - 8 * d - r, cy = 8 * d + r;
        if (selected) {
            c.drawColor(0x77000000);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * d);
            p.setColor(Ui.ACC_L);
            c.drawRect(1.5f * d, 1.5f * d, w - 1.5f * d, getHeight() - 1.5f * d, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.4f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Ui.ON_ACCENT);
            check.reset();
            check.moveTo(cx - 5 * d, cy);
            check.lineTo(cx - 1.5f * d, cy + 3.5f * d);
            check.lineTo(cx + 5 * d, cy - 4 * d);
            c.drawPath(check, p);
        } else if (showCheck) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x55000000);
            c.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * d);
            p.setColor(0xDDFFFFFF);
            c.drawCircle(cx, cy, r, p);
        }
        if (note != null) {
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(11 * d);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            float tw = p.measureText(note);
            RectF nb = new RectF(getWidth() - tw - 20 * d, getHeight() - 26 * d, getWidth() - 6 * d, getHeight() - 6 * d);
            p.setColor(0xCC000000);
            c.drawRoundRect(nb, 9 * d, 9 * d, p);
            p.setColor(note.startsWith("▶") ? 0xFFFFFFFF : Ui.DANGER);
            c.drawText(note, nb.left + 7 * d, nb.bottom - 6 * d, p);
        }
        if (keep) {
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(11.5f * d);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            String s = "남김 추천";
            float tw = p.measureText(s);
            RectF b = new RectF(6 * d, getHeight() - 26 * d, 6 * d + tw + 14 * d, getHeight() - 6 * d);
            p.setColor(0xEE15120C);
            c.drawRoundRect(b, 10 * d, 10 * d, p);
            p.setColor(Ui.ACC_L);
            c.drawText(s, b.left + 7 * d, b.bottom - 6 * d, p);
        }
    }

    // ---- 썸네일 불러오기 ----
    static final LruCache<Long, Bitmap> CACHE = new LruCache<Long, Bitmap>(
            (int) (Runtime.getRuntime().maxMemory() / 8)) {
        @Override protected int sizeOf(Long k, Bitmap v) { return v.getByteCount(); }
    };
    static final ExecutorService EX = Executors.newFixedThreadPool(3);
    static final Handler MAIN = new Handler(Looper.getMainLooper());

    public void show(Photo ph) {
        photoId = ph.id;
        Bitmap b = CACHE.get(ph.id);
        if (b != null) { setImageBitmap(b); return; }
        setImageDrawable(null);
        final long id = ph.id;
        final ContentResolver cr = getContext().getContentResolver();
        EX.execute(() -> {
            if (photoId != id) return;
            try {
                Bitmap t = cr.loadThumbnail(ph.uri(), new Size(320, 320), null);
                CACHE.put(id, t);
                MAIN.post(() -> { if (photoId == id) setImageBitmap(t); });
            } catch (Throwable ignored) { }
        });
    }
}
