package com.kongkj.photoclean;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 사진 크게 보기 */
public class ViewerActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui ui = new Ui(this);
        long id = getIntent().getLongExtra("id", -1);
        Photo ph = null;
        if (Store.all != null) for (Photo p : Store.all) if (p.id == id) { ph = p; break; }
        if (ph == null) { finish(); return; }

        LinearLayout root = ui.column();
        root.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setOnClickListener(v -> finish());
        root.addView(img, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        String info = DateFormat.format("yyyy년 M월 d일 a h:mm", ph.date) + "\n"
                + ph.width + "×" + ph.height + " · " + Store.size(ph.size) + " · " + ph.relPath
                + "\n선명도 " + Math.round(ph.sharp) + " · 밝기 " + Math.round(ph.lum);
        if (ph.isDoc() && !ph.text.isEmpty()) {
            String tx = ph.text.replace('\n', ' ');
            info += "\n\n📄 " + (tx.length() > 160 ? tx.substring(0, 160) + "…" : tx);
        }
        TextView t = ui.body(root, info);
        t.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), 0);
        ui.setContent(root);

        final Photo p = ph;
        int maxSide = Math.max(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels);
        new Thread(() -> {
            try {
                Bitmap bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), p.uri()),
                        (dec, inf, src) -> {
                            int w = inf.getSize().getWidth(), h = inf.getSize().getHeight();
                            float s = Math.min(1f, maxSide / (float) Math.max(w, h));
                            dec.setTargetSize(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)));
                        });
                runOnUiThread(() -> img.setImageBitmap(bm));
            } catch (Exception ignored) { }
        }).start();
    }
}
