package com.kongkj.photoclean;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;

/** 동영상 목록 (정리용: 큰 동영상, 실수로 찍은 짧은 동영상, 똑같은 동영상) */
public class Videos {
    public static List<Photo> query(ContentResolver cr) {
        List<Photo> list = new ArrayList<>();
        Uri coll = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
        String[] proj = {MediaStore.Video.Media._ID, MediaStore.Video.Media.DATE_TAKEN, MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.RELATIVE_PATH,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT, MediaStore.Video.Media.DATE_MODIFIED};
        try (Cursor q = cr.query(coll, proj, null, null, MediaStore.Video.Media.DATE_ADDED + " DESC")) {
            if (q == null) return list;
            while (q.moveToNext()) {
                Photo p = new Photo();
                p.isVideo = true;
                p.id = q.getLong(0);
                long taken = q.isNull(1) ? 0 : q.getLong(1);
                p.date = taken > 0 ? taken : q.getLong(2) * 1000L;
                p.size = q.getLong(3);
                p.duration = q.isNull(4) ? 0 : q.getLong(4);
                p.relPath = Scanner.str(q, 5);
                p.bucket = Scanner.str(q, 6);
                p.name = Scanner.str(q, 7);
                p.width = q.getInt(8);
                p.height = q.getInt(9);
                p.modified = q.getLong(10);
                if (p.name.startsWith(GalleryAlbums.COPY_PREFIX)) continue;
                list.add(p);
            }
        } catch (Exception ignored) { }
        return list;
    }

    public static String time(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
