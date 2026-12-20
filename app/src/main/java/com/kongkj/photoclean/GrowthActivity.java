package com.kongkj.photoclean;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 가족 성장 기록: 연도별 타임라인, 작년 오늘, 연도별 대표 사진 콜라주 */
public class GrowthActivity extends Activity {
    Ui ui;
    People.Person person;
    final TreeMap<Integer, List<Photo>> byYear = new TreeMap<>();
    ImageView collageView;
    Bitmap collage;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        person = People.get(getIntent().getIntExtra("id", -1));
        if (person == null || !Store.ready()) { finish(); return; }
        ui = new Ui(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(16), ui.dp(20), ui.dp(16), ui.dp(24));
        sv.addView(root);
        ui.gradientTitle(root, person.label() + "의 성장 기록", 25);

        List<Photo> photos = People.photosOf(Store.all, person);
        for (Photo p : photos) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(p.date);
            byYear.computeIfAbsent(c.get(Calendar.YEAR), k -> new ArrayList<>()).add(p);
        }
        ui.body(root, photos.size() + "장 · " + byYear.size() + "년에 걸쳐 있어요");

        // 작년 오늘 (앞뒤 3일)
        List<Photo> ago = onThisDay(photos);
        LinearLayout t = ui.card(root, "📅 지난 해 오늘");
        if (ago.isEmpty()) ui.body(t, "지난 해 이맘때 사진이 없어요.");
        else strip(t, ago, true);

        // 콜라주
        LinearLayout cc = ui.card(root, "🖼 연도별 성장 콜라주");
        if (byYear.size() < 2) {
            ui.body(cc, "2년 이상 사진이 모이면 해마다 한 장씩 골라 한 장으로 만들어 드려요.");
        } else {
            ui.body(cc, "해마다 얼굴이 가장 잘 나온 사진을 한 장씩 골라 붙여요.");
            collageView = new ImageView(this);
            collageView.setAdjustViewBounds(true);
            cc.addView(collageView);
            TextView make = ui.primary(cc, "콜라주 만들기");
            make.setOnClickListener(v -> makeCollage(make));
        }

        // 연도별
        LinearLayout yc = ui.card(root, "📈 연도별");
        for (Integer y : byYear.descendingKeySet()) {
            List<Photo> l = byYear.get(y);
            TextView h = ui.text(yc, y + "년 · " + l.size() + "장", 15.5f, Ui.TEXT);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setPadding(0, ui.dp(10), 0, ui.dp(6));
            h.setOnClickListener(v -> AlbumsActivity.open(this, person.label() + " · " + y + "년", l));
            strip(yc, l, false);
        }
        ui.setContent(sv);
    }

    List<Photo> onThisDay(List<Photo> photos) {
        Calendar now = Calendar.getInstance();
        int doy = now.get(Calendar.DAY_OF_YEAR), year = now.get(Calendar.YEAR);
        List<Photo> out = new ArrayList<>();
        for (Photo p : photos) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(p.date);
            if (c.get(Calendar.YEAR) >= year) continue;
            int d = Math.abs(c.get(Calendar.DAY_OF_YEAR) - doy);
            if (d <= 3 || d >= 362) out.add(p);
        }
        return out;
    }

    void strip(LinearLayout parent, List<Photo> l, boolean withYear) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout line = new LinearLayout(this);
        int n = Math.min(l.size(), 20);
        for (int i = 0; i < n; i++) {
            Photo p = l.get(i);
            LinearLayout cell = ui.column();
            ThumbView tv = new ThumbView(this);
            tv.showCheck = false;
            tv.show(p);
            final int at = i;
            tv.setOnClickListener(v -> ViewerActivity.open(this, l, at));
            cell.addView(tv, new LinearLayout.LayoutParams(ui.dp(104), ui.dp(104)));
            if (withYear) {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(p.date);
                ui.text(cell, c.get(Calendar.YEAR) + "년", 12.5f, Ui.ACC_L);
            }
            cell.setPadding(0, 0, ui.dp(6), 0);
            line.addView(cell);
        }
        hs.addView(line);
        parent.addView(hs);
    }

    /** 이 사람 얼굴이 가장 크게 나온 사진 */
    Photo best(List<Photo> l) {
        Photo best = l.get(0);
        float ba = -1;
        for (People.Face f : person.faces) {
            if (!l.contains(f.photo)) continue;
            float[] bx = f.box();
            float a = (bx[2] - bx[0]) * (bx[3] - bx[1]) * (1 + Math.min(f.photo.sharp, 300) / 300f);
            if (a > ba) { ba = a; best = f.photo; }
        }
        return best;
    }

    float[] faceBox(Photo p) {
        for (People.Face f : person.faces) if (f.photo == p) return f.box();
        return null;
    }

    void makeCollage(TextView btn) {
        btn.setText("만드는 중…");
        ui.styleButton(btn, true, false);
        List<Integer> years = new ArrayList<>(byYear.keySet()); // 오래된 해부터
        if (years.size() > 12) years = years.subList(years.size() - 12, years.size());
        final List<Integer> ys = years;
        new Thread(() -> {
            int cols = ys.size() <= 4 ? 2 : 3;
            int rowsN = (ys.size() + cols - 1) / cols;
            int cell = 360, pad = 16, label = 56, top = 110;
            int W = cols * cell + (cols + 1) * pad;
            int H = top + rowsN * (cell + label) + (rowsN + 1) * pad;
            Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawColor(0xFF111318);
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(0xFFF3D592);
            tp.setTextSize(52);
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText(person.label() + "의 성장 기록", pad + 8, 74, tp);
            Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
            lp.setColor(0xFFFFFFFF);
            lp.setTextSize(36);
            lp.setTypeface(Typeface.DEFAULT_BOLD);
            Paint fp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            for (int i = 0; i < ys.size(); i++) {
                int y = ys.get(i);
                Photo p = best(byYear.get(y));
                int cx = pad + (i % cols) * (cell + pad), cy = top + pad + (i / cols) * (cell + label + pad);
                try {
                    Bitmap src = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), p.uri()),
                            (dec, inf, s) -> {
                                int w = inf.getSize().getWidth(), h = inf.getSize().getHeight();
                                float sc = Math.min(1f, 1400f / Math.max(w, h));
                                dec.setTargetSize(Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)));
                                dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            });
                    int w = src.getWidth(), h = src.getHeight();
                    float[] bx = faceBox(p);
                    Rect r;
                    if (bx != null) { // 얼굴 중심, 얼굴의 2.4배 정사각형
                        float side = Math.max((bx[2] - bx[0]) * w, (bx[3] - bx[1]) * h) * 2.4f;
                        side = Math.min(side, Math.min(w, h));
                        float fx = (bx[0] + bx[2]) / 2 * w, fy = (bx[1] + bx[3]) / 2 * h;
                        int l = (int) Math.max(0, Math.min(w - side, fx - side / 2));
                        int t = (int) Math.max(0, Math.min(h - side, fy - side / 2.2f));
                        r = new Rect(l, t, (int) (l + side), (int) (t + side));
                    } else {
                        int s = Math.min(w, h);
                        r = new Rect((w - s) / 2, (h - s) / 2, (w + s) / 2, (h + s) / 2);
                    }
                    c.drawBitmap(src, r, new RectF(cx, cy, cx + cell, cy + cell), fp);
                    src.recycle();
                } catch (Exception ignored) { }
                c.drawText(y + "년", cx + 6, cy + cell + 44, lp);
            }
            Paint wm = new Paint(Paint.ANTI_ALIAS_FLAG);
            wm.setColor(0x66FFFFFF);
            wm.setTextSize(24);
            c.drawText("사진싹", W - pad - 80, H - 18, wm);
            runOnUiThread(() -> {
                collage = out;
                collageView.setImageBitmap(out);
                btn.setText("💾 저장하고 보내기");
                ui.styleButton(btn, true, true);
                btn.setOnClickListener(v -> saveAndShare());
            });
        }).start();
    }

    void saveAndShare() {
        if (collage == null) return;
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, GalleryAlbums.COPY_PREFIX + "성장기록_" + System.currentTimeMillis() + ".jpg");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH, GalleryAlbums.BASE + "콜라주/");
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            Uri u = getContentResolver().insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv);
            if (u == null) throw new Exception("저장 실패");
            try (OutputStream o = getContentResolver().openOutputStream(u)) {
                collage.compress(Bitmap.CompressFormat.JPEG, 92, o);
            }
            Toast.makeText(this, "갤러리의 '콜라주' 앨범에 저장했어요", Toast.LENGTH_SHORT).show();
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("image/jpeg");
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "성장 기록 보내기"));
        } catch (Exception e) {
            Toast.makeText(this, "저장하지 못했어요: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
