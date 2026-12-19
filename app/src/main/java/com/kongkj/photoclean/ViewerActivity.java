package com.kongkj.photoclean;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 사진 크게 보기: 옆으로 넘기면 같은 앨범의 다음 사진, 공유 */
public class ViewerActivity extends Activity {
    static List<Photo> list = new ArrayList<>();
    static int start;

    Ui ui;
    List<Photo> photos;
    int pos;
    ImageView img;
    TextView counter, info;
    volatile int loading = -1;

    /** 앨범의 사진들 중 i번째부터 보기 */
    public static void open(Activity a, List<Photo> photos, int i) {
        list = new ArrayList<>(photos);
        start = i;
        a.startActivity(new Intent(a, ViewerActivity.class));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        long id = getIntent().getLongExtra("id", -1);
        if (id >= 0) { // 한 장만 열 때
            Photo p = Store.byId(id);
            if (p == null) { finish(); return; }
            photos = new ArrayList<>();
            photos.add(p);
            pos = 0;
        } else {
            photos = list;
            pos = Math.max(0, Math.min(start, photos.size() - 1));
        }
        if (photos.isEmpty()) { finish(); return; }

        LinearLayout root = ui.column();
        root.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(10));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(ui.dp(8), 0, 0, ui.dp(6));
        counter = ui.text(null, "", 15, Ui.SUB);
        top.addView(counter, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView share = ui.pill("공유", false);
        share.setTextSize(14);
        share.setPadding(ui.dp(18), ui.dp(8), ui.dp(18), ui.dp(8));
        share.setOnClickListener(v -> share());
        top.addView(share);
        root.addView(top);

        img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(img, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        info = ui.body(root, "");
        info.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), 0);

        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onFling(MotionEvent a, MotionEvent e, float vx, float vy) {
                if (a == null) return false;
                float dx = e.getX() - a.getX(), dy = e.getY() - a.getY();
                if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > ui.dp(60)) {
                    go(dx < 0 ? 1 : -1);
                    return true;
                }
                if (dy > ui.dp(120) && Math.abs(dy) > Math.abs(dx)) { finish(); return true; } // 아래로 쓸면 닫기
                return false;
            }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                go(e.getX() > img.getWidth() / 2f ? 1 : -1); // 오른쪽 누르면 다음, 왼쪽은 이전
                return true;
            }
        });
        img.setOnTouchListener((v, e) -> gd.onTouchEvent(e));
        ui.setContent(root);
        show();
    }

    void go(int d) {
        int n = pos + d;
        if (n < 0 || n >= photos.size()) return;
        pos = n;
        show();
    }

    void show() {
        Photo ph = photos.get(pos);
        counter.setText(photos.size() > 1 ? (pos + 1) + " / " + photos.size() : "");
        String s = DateFormat.format("yyyy년 M월 d일 a h:mm", ph.date) + " · " + Store.size(ph.size)
                + "\n" + (ph.bucket.isEmpty() ? ph.relPath : ph.bucket);
        if (ph.isDoc() && ph.text != null && !ph.text.isEmpty()) {
            String tx = ph.text.replace('\n', ' ');
            s += "\n📄 " + (tx.length() > 160 ? tx.substring(0, 160) + "…" : tx);
        }
        info.setText(s);
        // 먼저 썸네일, 그다음 큰 그림
        Bitmap th = ThumbView.CACHE.get(ph.id);
        img.setImageBitmap(th);
        final int mine = pos;
        loading = mine;
        int maxSide = Math.max(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels);
        ThumbView.EX.execute(() -> {
            if (loading != mine) return;
            try {
                Bitmap bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), ph.uri()),
                        (dec, inf, src) -> {
                            int w = inf.getSize().getWidth(), h = inf.getSize().getHeight();
                            float sc = Math.min(1f, maxSide / (float) Math.max(w, h));
                            dec.setTargetSize(Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)));
                        });
                runOnUiThread(() -> { if (loading == mine) img.setImageBitmap(bm); });
            } catch (Exception ignored) { }
        });
    }

    void share() {
        Photo ph = photos.get(pos);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_STREAM, ph.uri());
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "사진 공유"));
    }
}
