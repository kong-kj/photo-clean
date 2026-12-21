package com.kongkj.photoclean;

import android.app.Activity;
import android.app.PendingIntent;
import android.net.Uri;
import android.provider.MediaStore;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** 고른 사진을 휴지통으로 (500장씩 나눠 요청). 각 화면의 onActivityResult에서 onResult를 불러 줌 */
public class Trash {
    public static final int REQ = 71;
    static final int BATCH = 500;
    static final List<List<Photo>> queue = new ArrayList<>();
    static final List<Long> done = new ArrayList<>();
    static long bytes;
    static Runnable after;

    public static void request(Activity a, List<Photo> photos, Runnable afterDone) {
        if (photos.isEmpty()) return;
        queue.clear();
        done.clear();
        bytes = 0;
        after = afterDone;
        for (int i = 0; i < photos.size(); i += BATCH)
            queue.add(new ArrayList<>(photos.subList(i, Math.min(photos.size(), i + BATCH))));
        next(a);
    }

    static void next(Activity a) {
        if (queue.isEmpty()) { finish(a); return; }
        List<Uri> uris = new ArrayList<>();
        for (Photo p : queue.get(0)) uris.add(p.uri());
        try {
            PendingIntent pi = MediaStore.createTrashRequest(a.getContentResolver(), uris, true);
            a.startIntentSenderForResult(pi.getIntentSender(), REQ, null, 0, 0, 0);
        } catch (Exception e) {
            queue.clear();
            Toast.makeText(a, "휴지통으로 보내지 못했어요: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finish(a);
        }
    }

    public static boolean onResult(Activity a, int req, int res) {
        if (req != REQ) return false;
        if (queue.isEmpty()) return true;
        List<Photo> batch = queue.remove(0);
        if (res == Activity.RESULT_OK) {
            List<Long> ids = new ArrayList<>();
            for (Photo p : batch) { ids.add(p.id); bytes += p.size; }
            done.addAll(ids);
            Store.remove(ids);
            if (Store.all != null) People.build(a, Store.all);
            next(a);
        } else {
            queue.clear();
            finish(a);
        }
        return true;
    }

    static void finish(Activity a) {
        if (!done.isEmpty())
            Toast.makeText(a, done.size() + "장을 휴지통으로 보냈어요 (" + Store.size(bytes) + "). 30일 안에 되살릴 수 있어요",
                    Toast.LENGTH_LONG).show();
        if (after != null) after.run();
    }

    public static boolean wasDeleted(long id) { return done.contains(id); }
}
