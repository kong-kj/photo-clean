package com.kongkj.photoclean;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.Size;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 인터넷 없이 그리는 한국 지도 위에 사진 위치를 묶어서 보여줌 (경계: 통계청 시도 경계) */
public class MapActivity extends Activity {
    Ui ui;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Store.ready()) { finish(); return; }
        ui = new Ui(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(10));
        ui.gradientTitle(root, "지도", 26);
        List<Photo> kr = new ArrayList<>(), abroad = new ArrayList<>();
        int none = 0;
        for (Photo p : Store.all) {
            if (!p.hasLocation()) { none++; continue; }
            if (p.lat > 32.5 && p.lat < 39 && p.lon > 124 && p.lon < 132) kr.add(p); else abroad.add(p);
        }
        TextView sub = ui.body(root, kr.size() + "장 · 두 손가락으로 확대, 동그라미를 누르면 그곳 사진" + (none > 0 ? "\n위치 정보가 없는 사진 " + none + "장은 안 보여요" : ""));
        sub.setPadding(ui.dp(4), 0, 0, ui.dp(6));
        MapView mv = new MapView(this, kr);
        root.addView(mv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        if (!abroad.isEmpty()) {
            TextView ab = ui.secondary(root, "✈️  해외 사진 " + abroad.size() + "장 보기");
            ab.setOnClickListener(v -> startActivity(new android.content.Intent(this, AlbumsActivity.class).putExtra("kind", "place")));
        }
        ui.setContent(root);
    }

    static class Region { String name; List<float[]> rings = new ArrayList<>(); float cx, cy; }
    static List<Region> regions;

    static synchronized List<Region> regions(Context c) {
        if (regions != null) return regions;
        List<Region> out = new ArrayList<>();
        try (InputStream in = c.getAssets().open("korea.json")) {
            JSONArray a = new JSONArray(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Region r = new Region();
                r.name = o.getString("n");
                JSONArray rings = o.getJSONArray("r");
                float best = 0;
                for (int k = 0; k < rings.length(); k++) {
                    JSONArray ring = rings.getJSONArray(k);
                    float[] pts = new float[ring.length() * 2];
                    float sx = 0, sy = 0;
                    for (int j = 0; j < ring.length(); j++) {
                        JSONArray pt = ring.getJSONArray(j);
                        pts[j * 2] = (float) pt.getDouble(0);
                        pts[j * 2 + 1] = (float) pt.getDouble(1);
                        sx += pts[j * 2]; sy += pts[j * 2 + 1];
                    }
                    r.rings.add(pts);
                    if (ring.length() > best) { best = ring.length(); r.cx = sx / ring.length(); r.cy = sy / ring.length(); }
                }
                out.add(r);
            }
        } catch (Exception ignored) { }
        regions = out;
        return out;
    }

    class MapView extends View {
        final List<Photo> photos;
        final List<Region> regs;
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
                label = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG),
                num = new Paint(Paint.ANTI_ALIAS_FLAG), img = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float d;
        float scale = 1, ox, oy;      // 사용자 확대·이동
        static final float LON0 = 124.5f, LAT0 = 38.7f, COS = 0.81f; // 위도 36도 근처 보정
        final ScaleGestureDetector sg;
        final GestureDetector gd;
        final List<Object[]> clusters = new ArrayList<>(); // {x, y, r, List<Photo>}
        final Map<Long, Boolean> loading = new HashMap<>();

        MapView(Context c, List<Photo> photos) {
            super(c);
            this.photos = photos;
            regs = regions(c);
            d = c.getResources().getDisplayMetrics().density;
            fill.setColor(0xFF1E212A);
            line.setColor(0xFF3A3F4B);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(1.2f * d);
            label.setColor(0xFF6B717D);
            label.setTextSize(11 * d);
            label.setTextAlign(Paint.Align.CENTER);
            dot.setColor(Ui.ACC_L);
            num.setColor(Ui.ON_ACCENT);
            num.setTextSize(12 * d);
            num.setTypeface(Typeface.DEFAULT_BOLD);
            num.setTextAlign(Paint.Align.CENTER);
            sg = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector g) {
                    float f = g.getScaleFactor();
                    float ns = Math.max(1, Math.min(60, scale * f));
                    f = ns / scale;
                    ox = g.getFocusX() - (g.getFocusX() - ox) * f;
                    oy = g.getFocusY() - (g.getFocusY() - oy) * f;
                    scale = ns;
                    invalidate();
                    return true;
                }
            });
            gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onScroll(MotionEvent a, MotionEvent e, float dx, float dy) {
                    ox -= dx; oy -= dy; invalidate(); return true;
                }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    float ns = Math.min(60, scale * 2), f = ns / scale;
                    ox = e.getX() - (e.getX() - ox) * f;
                    oy = e.getY() - (e.getY() - oy) * f;
                    scale = ns; invalidate(); return true;
                }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                    for (Object[] cl : clusters) {
                        float x = (float) cl[0], y = (float) cl[1], r = (float) cl[2];
                        if (Math.hypot(e.getX() - x, e.getY() - y) <= r + 6 * d) {
                            @SuppressWarnings("unchecked") List<Photo> l = (List<Photo>) cl[3];
                            AlbumsActivity.open(MapActivity.this, "지도에서 고른 곳 · " + l.size() + "장", l);
                            return true;
                        }
                    }
                    return false;
                }
            });
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            sg.onTouchEvent(e);
            if (!sg.isInProgress()) gd.onTouchEvent(e);
            return true;
        }

        float base() { // 한국 전체가 화면에 들어오는 배율
            float w = getWidth(), h = getHeight();
            return Math.min(w / ((131.2f - LON0) * COS), h / (LAT0 - 33.0f));
        }

        float sx(float lon) { return ((lon - LON0) * COS * base()) * scale + ox; }
        float sy(float lat) { return ((LAT0 - lat) * base()) * scale + oy; }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(0xFF0E1015);
            for (Region r : regs) {
                for (float[] pts : r.rings) {
                    Path p = new Path();
                    for (int i = 0; i < pts.length; i += 2) {
                        float x = sx(pts[i]), y = sy(pts[i + 1]);
                        if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                    }
                    p.close();
                    c.drawPath(p, fill);
                    c.drawPath(p, line);
                }
            }
            if (scale >= 1.8f) for (Region r : regs) c.drawText(r.name, sx(r.cx), sy(r.cy), label);

            // 화면에서 가까운 사진끼리 묶기
            clusters.clear();
            float cell = 64 * d;
            Map<Long, List<Photo>> grid = new HashMap<>();
            Map<Long, float[]> pos = new HashMap<>();
            for (Photo p : photos) {
                float x = sx((float) p.lon), y = sy((float) p.lat);
                if (x < -cell || y < -cell || x > getWidth() + cell || y > getHeight() + cell) continue;
                long key = ((long) Math.floor(x / cell) << 32) ^ ((long) Math.floor(y / cell) & 0xffffffffL);
                List<Photo> l = grid.get(key);
                if (l == null) { l = new ArrayList<>(); grid.put(key, l); pos.put(key, new float[]{0, 0}); }
                l.add(p);
                float[] s = pos.get(key);
                s[0] += x; s[1] += y;
            }
            for (Map.Entry<Long, List<Photo>> e : grid.entrySet()) {
                List<Photo> l = e.getValue();
                float[] s = pos.get(e.getKey());
                float x = s[0] / l.size(), y = s[1] / l.size();
                float r = (float) (16 + Math.min(14, Math.log(l.size()) * 3.5)) * d;
                clusters.add(new Object[]{x, y, r, l});
                Photo cover = l.get(0);
                Bitmap bm = ThumbView.CACHE.get(cover.id);
                c.drawCircle(x, y, r + 2.5f * d, dot);
                if (bm != null) {
                    BitmapShader sh = new BitmapShader(bm, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    Matrix m = new Matrix();
                    float side = Math.min(bm.getWidth(), bm.getHeight()), k = 2 * r / side;
                    m.setScale(k, k);
                    m.postTranslate(x - bm.getWidth() * k / 2, y - bm.getHeight() * k / 2);
                    sh.setLocalMatrix(m);
                    img.setShader(sh);
                    c.drawCircle(x, y, r, img);
                } else {
                    load(cover);
                }
                if (l.size() > 1) { // 장수 배지
                    String t = l.size() > 999 ? "999+" : String.valueOf(l.size());
                    float bw = Math.max(20 * d, num.measureText(t) + 10 * d);
                    float bx = x + r * 0.7f, by = y - r * 0.7f;
                    c.drawRoundRect(bx - bw / 2, by - 10 * d, bx + bw / 2, by + 10 * d, 10 * d, 10 * d, dot);
                    c.drawText(t, bx, by + 4.3f * d, num);
                }
            }
        }

        void load(Photo p) {
            if (loading.containsKey(p.id)) return;
            loading.put(p.id, true);
            ThumbView.EX.execute(() -> {
                try {
                    Bitmap t = getContext().getContentResolver().loadThumbnail(p.uri(), new Size(320, 320), null);
                    ThumbView.CACHE.put(p.id, t);
                    post(this::invalidate);
                } catch (Throwable ignored) { }
            });
        }
    }
}
