package com.kongkj.photoclean;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/** 두 손가락으로 확대·축소, 확대한 채로 끌어서 이동, 두 번 누르면 확대/원래대로. 원래 크기일 때만 옆으로 넘김 */
public class ZoomImageView extends ImageView {
    public interface Listener {
        void onSwipe(int dir);   // 1 = 다음, -1 = 이전
        void onTap(float x);
        void onClose();          // 아래로 쓸어내림
    }

    Listener listener;
    final Matrix m = new Matrix();
    float zoom = 1;               // 화면에 꽉 맞춘 크기 대비 배율
    final ScaleGestureDetector sg;
    final GestureDetector gd;
    final float d;
    boolean scaling;

    public ZoomImageView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setScaleType(ScaleType.MATRIX);
        sg = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector g) { scaling = true; return true; }
            @Override public boolean onScale(ScaleGestureDetector g) {
                float nz = Math.max(1f, Math.min(8f, zoom * g.getScaleFactor()));
                float f = nz / zoom;
                zoom = nz;
                m.postScale(f, f, g.getFocusX(), g.getFocusY());
                clamp();
                return true;
            }
            @Override public void onScaleEnd(ScaleGestureDetector g) { if (zoom < 1.02f) fit(); }
        });
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent e, float dx, float dy) {
                if (zoom > 1.02f) { m.postTranslate(-dx, -dy); clamp(); return true; }
                return false;
            }
            @Override public boolean onFling(MotionEvent a, MotionEvent e, float vx, float vy) {
                if (a == null || zoom > 1.02f || scaling) return false;
                float dx = e.getX() - a.getX(), dy = e.getY() - a.getY();
                if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 60 * d) {
                    if (listener != null) listener.onSwipe(dx < 0 ? 1 : -1);
                    return true;
                }
                if (dy > 120 * d && Math.abs(dy) > Math.abs(dx)) { if (listener != null) listener.onClose(); return true; }
                return false;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (zoom > 1.02f) fit();
                else {
                    zoom = 2.5f;
                    m.postScale(2.5f, 2.5f, e.getX(), e.getY());
                    clamp();
                }
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (zoom <= 1.02f && listener != null) listener.onTap(e.getX());
                return true;
            }
        });
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) scaling = false;
        sg.onTouchEvent(e);
        gd.onTouchEvent(e);
        if (zoom > 1.02f) getParent().requestDisallowInterceptTouchEvent(true);
        return true;
    }

    @Override public void setImageBitmap(Bitmap bm) {
        boolean keep = zoom > 1.02f && getDrawable() != null && bm != null
                && getDrawable().getIntrinsicWidth() > 0
                && Math.abs(bm.getWidth() / (float) bm.getHeight()
                - getDrawable().getIntrinsicWidth() / (float) getDrawable().getIntrinsicHeight()) < 0.01f;
        float oldW = getDrawable() != null ? getDrawable().getIntrinsicWidth() : 0;
        super.setImageBitmap(bm);
        if (keep && oldW > 0) { // 썸네일 → 큰 그림으로 바뀌어도 확대 상태 유지
            float k = oldW / bm.getWidth();
            m.preScale(k, k);
            setImageMatrix(m);
        } else fit();
    }

    /** 처음 다른 사진을 보여줄 때는 확대를 풀고 */
    public void reset() { zoom = 1; fit(); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        fit();
    }

    void fit() {
        zoom = 1;
        m.reset();
        if (getDrawable() == null || getWidth() == 0) { setImageMatrix(m); return; }
        float iw = getDrawable().getIntrinsicWidth(), ih = getDrawable().getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) { setImageMatrix(m); return; }
        float s = Math.min(getWidth() / iw, getHeight() / ih);
        m.postScale(s, s);
        m.postTranslate((getWidth() - iw * s) / 2, (getHeight() - ih * s) / 2);
        setImageMatrix(m);
    }

    /** 그림이 화면 밖으로 빠져나가지 않게 */
    void clamp() {
        if (getDrawable() == null) return;
        RectF r = new RectF(0, 0, getDrawable().getIntrinsicWidth(), getDrawable().getIntrinsicHeight());
        m.mapRect(r);
        float dx = 0, dy = 0, w = getWidth(), h = getHeight();
        if (r.width() <= w) dx = (w - r.width()) / 2 - r.left;
        else if (r.left > 0) dx = -r.left;
        else if (r.right < w) dx = w - r.right;
        if (r.height() <= h) dy = (h - r.height()) / 2 - r.top;
        else if (r.top > 0) dy = -r.top;
        else if (r.bottom < h) dy = h - r.bottom;
        m.postTranslate(dx, dy);
        setImageMatrix(m);
    }
}
