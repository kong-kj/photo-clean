package com.kongkj.photoclean;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** 여러 장 한 번에 보내기 (카톡 등) */
public class Share {
    /** 카톡은 한 번에 30장까지라서 나눠 보냄 */
    static final int CHUNK = 30;

    /** 보내기: '그냥 보내기' 또는 '안전하게 보내기(위치 정보 지움·번호 가림)' */
    public static void send(Activity a, List<Photo> photos, String who) {
        if (photos.isEmpty()) {
            Toast.makeText(a, "보낼 사진이 없어요", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean anyImage = false;
        for (Photo p : photos) if (!p.isVideo) anyImage = true;
        if (!anyImage) { split(a, photos, who, false); return; }
        new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(photos.size() + "장 보내기")
                .setItems(new String[]{"🔒 안전하게 보내기 — 위치 정보 지우고 주민번호·카드번호 등은 가려서", "그냥 보내기"},
                        (d, w) -> split(a, photos, who, w == 0))
                .setNegativeButton("취소", null)
                .show();
    }

    static void split(Activity a, List<Photo> photos, String who, boolean safe) {
        if (photos.size() <= CHUNK) { start(a, photos, who, safe); return; }
        int parts = (photos.size() + CHUNK - 1) / CHUNK;
        String[] items = new String[parts];
        for (int i = 0; i < parts; i++) {
            int from = i * CHUNK + 1, to = Math.min(photos.size(), (i + 1) * CHUNK);
            items[i] = (i + 1) + "번째 묶음 (" + from + "~" + to + "번 사진)";
        }
        new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(photos.size() + "장 · 30장씩 나눠 보내요")
                .setItems(items, (d, w) -> start(a, new ArrayList<>(photos.subList(w * CHUNK, Math.min(photos.size(), (w + 1) * CHUNK))), who, safe))
                .setNegativeButton("취소", null)
                .show();
    }

    static void start(Activity a, List<Photo> photos, String who, boolean safe) {
        if (!safe) {
            ArrayList<Uri> uris = new ArrayList<>();
            for (Photo p : photos) uris.add(p.uri());
            go(a, uris, who);
            return;
        }
        Toast.makeText(a, "안전한 사본을 만드는 중… (" + photos.size() + "장)", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            ArrayList<Uri> uris = new ArrayList<>();
            int masked = 0;
            try { Ml.init(a); } catch (Exception ignored) { }
            java.io.File dir = new java.io.File(a.getCacheDir(), "safe");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            java.io.File[] old = dir.listFiles();
            if (old != null) for (java.io.File f : old) if (System.currentTimeMillis() - f.lastModified() > 3600_000L) //noinspection ResultOfMethodCallIgnored
                f.delete();
            int n = 0;
            for (Photo p : photos) {
                if (p.isVideo) { uris.add(p.uri()); continue; }
                try {
                    int[] m = new int[1];
                    android.graphics.Bitmap b = safeCopy(a, p, m);
                    masked += m[0];
                    String name = "safe_" + System.currentTimeMillis() + "_" + (n++) + ".jpg";
                    try (java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(dir, name))) {
                        b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, o); // 새로 저장하면 위치 등 촬영 정보가 빠짐
                    }
                    b.recycle();
                    uris.add(SafeProvider.uri(name));
                } catch (Throwable e) {
                    android.util.Log.e("photoclean", "safe copy", e);
                }
            }
            final int mk = masked;
            a.runOnUiThread(() -> {
                Toast.makeText(a, "위치 정보를 지웠어요" + (mk > 0 ? " · 번호 " + mk + "곳을 가렸어요" : ""), Toast.LENGTH_SHORT).show();
                go(a, uris, who);
            });
        }).start();
    }

    /** 원본을 읽어 번호가 보이는 줄을 모자이크한 사본 */
    static android.graphics.Bitmap safeCopy(Activity a, Photo p, int[] maskedOut) throws Exception {
        android.graphics.Bitmap src = android.graphics.ImageDecoder.decodeBitmap(
                android.graphics.ImageDecoder.createSource(a.getContentResolver(), p.uri()), (dec, info, s) -> {
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    float sc = Math.min(1f, 2560f / Math.max(w, h));
                    dec.setTargetSize(Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)));
                    dec.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    dec.setMutableRequired(true);
                });
        if (Ml.ocr != null && p.textChars > 0) {
            com.google.mlkit.vision.text.Text t = com.google.android.gms.tasks.Tasks.await(
                    Ml.ocr.process(com.google.mlkit.vision.common.InputImage.fromBitmap(src, 0)));
            android.graphics.Canvas c = new android.graphics.Canvas(src);
            for (com.google.mlkit.vision.text.Text.TextBlock bl : t.getTextBlocks()) {
                for (com.google.mlkit.vision.text.Text.Line ln : bl.getLines()) {
                    if (!Docs.maskLine(ln.getText()) || ln.getBoundingBox() == null) continue;
                    pixelate(src, c, ln.getBoundingBox());
                    maskedOut[0]++;
                }
            }
        }
        return src;
    }

    static void pixelate(android.graphics.Bitmap b, android.graphics.Canvas c, android.graphics.Rect r0) {
        android.graphics.Rect r = new android.graphics.Rect(r0);
        r.inset(-6, -6);
        if (!r.intersect(0, 0, b.getWidth(), b.getHeight()) || r.width() < 2 || r.height() < 2) return;
        android.graphics.Bitmap part = android.graphics.Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height());
        int bw = Math.max(1, r.width() / 14), bh = Math.max(1, r.height() / 6);
        android.graphics.Bitmap tiny = android.graphics.Bitmap.createScaledBitmap(part, bw, bh, true);
        android.graphics.Bitmap big = android.graphics.Bitmap.createScaledBitmap(tiny, r.width(), r.height(), false);
        c.drawBitmap(big, r.left, r.top, null);
        part.recycle(); tiny.recycle(); big.recycle();
    }

    static void go(Activity a, ArrayList<Uri> uris, String who) {
        if (uris.isEmpty()) return;
        Intent i;
        if (uris.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        boolean onlyImages = true;
        for (Uri u : uris) if (u.toString().contains("/video/")) onlyImages = false;
        i.setType(onlyImages ? "image/*" : "*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivity(Intent.createChooser(i, (who == null || who.isEmpty() ? "" : who + " 사진 ") + uris.size() + "장 보내기"));
    }
}
