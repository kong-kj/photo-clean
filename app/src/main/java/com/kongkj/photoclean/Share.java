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

    public static void send(Activity a, List<Photo> photos, String who) {
        if (photos.isEmpty()) {
            Toast.makeText(a, "보낼 사진이 없어요", Toast.LENGTH_SHORT).show();
            return;
        }
        if (photos.size() <= CHUNK) { go(a, photos, who); return; }
        int parts = (photos.size() + CHUNK - 1) / CHUNK;
        String[] items = new String[parts];
        for (int i = 0; i < parts; i++) {
            int from = i * CHUNK + 1, to = Math.min(photos.size(), (i + 1) * CHUNK);
            items[i] = (i + 1) + "번째 묶음 (" + from + "~" + to + "번 사진)";
        }
        new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(photos.size() + "장 · 30장씩 나눠 보내요")
                .setItems(items, (d, w) -> go(a, photos.subList(w * CHUNK, Math.min(photos.size(), (w + 1) * CHUNK)), who))
                .setNegativeButton("취소", null)
                .show();
    }

    static void go(Activity a, List<Photo> photos, String who) {
        ArrayList<Uri> uris = new ArrayList<>();
        for (Photo p : photos) uris.add(p.uri());
        Intent i;
        if (uris.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        i.setType("image/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivity(Intent.createChooser(i, (who == null || who.isEmpty() ? "" : who + " 사진 ") + uris.size() + "장 보내기"));
    }
}
