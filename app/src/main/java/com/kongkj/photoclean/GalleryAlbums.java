package com.kongkj.photoclean;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** 갤러리 앱에서도 보이게 실제 폴더(앨범)로 옮기거나 복사 */
public class GalleryAlbums {
    public static final String BASE = "Pictures/사진싹/";
    /** 복사본 이름 앞에 붙임: 검사에서 복사본은 빼고 봄 (중복으로 잡지 않게) */
    public static final String COPY_PREFIX = "사진싹_";
    public static final int REQ_MOVE = 51;

    static List<Photo> pending = new ArrayList<>();
    static String pendingFolder;
    static Runnable pendingDone;

    public static String clean(String s) {
        return s.replaceAll("[\\\\/:*?\"<>|]", " ").trim();
    }

    /** 옮기기/복사 고르는 창. allowCopy가 false면 옮기기만 */
    public static void ask(Activity a, List<Photo> photos, String folder, boolean allowCopy, Runnable done) {
        String f = clean(folder);
        List<Photo> todo = new ArrayList<>();
        for (Photo p : photos) if (!(BASE + f + "/").equals(p.relPath)) todo.add(p);
        if (todo.isEmpty()) {
            Toast.makeText(a, "이미 갤러리의 '" + f + "' 앨범에 들어 있어요", Toast.LENGTH_SHORT).show();
            return;
        }
        String msg = todo.size() + "장을 갤러리의 '" + f + "' 앨범(" + BASE + f + ")에 넣을게요.\n\n"
                + "• 옮기기: 용량은 그대로. 갤러리의 원래 앨범(카메라 등)에서는 빠져요.\n"
                + (allowCopy ? "• 복사하기: 원래 앨범에도 그대로 남아요. 대신 용량이 그만큼 더 들어요.\n" : "")
                + "\n※ 구글 포토 백업을 쓰시면, 구글 포토 설정에서 새 폴더도 백업하게 켜 주세요.";
        AlertDialog.Builder b = new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("갤러리 앨범 만들기")
                .setMessage(msg)
                .setPositiveButton("옮기기", (d, w) -> move(a, todo, f, done))
                .setNegativeButton("취소", null);
        if (allowCopy) b.setNeutralButton("복사하기", (d, w) -> copy(a, todo, f, done));
        b.show();
    }

    static void move(Activity a, List<Photo> photos, String folder, Runnable done) {
        List<Uri> uris = new ArrayList<>();
        for (Photo p : photos) uris.add(p.uri());
        pending = photos;
        pendingFolder = folder;
        pendingDone = done;
        try {
            PendingIntent pi = MediaStore.createWriteRequest(a.getContentResolver(), uris);
            a.startIntentSenderForResult(pi.getIntentSender(), REQ_MOVE, null, 0, 0, 0);
        } catch (Exception e) {
            Toast.makeText(a, "옮기지 못했어요: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** 각 화면의 onActivityResult에서 불러 줌 */
    public static boolean onResult(Activity a, int req, int res) {
        if (req != REQ_MOVE) return false;
        if (res != Activity.RESULT_OK) return true;
        final List<Photo> list = pending;
        final String folder = pendingFolder;
        final Runnable done = pendingDone;
        Toast.makeText(a, "옮기는 중…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            ContentResolver cr = a.getContentResolver();
            int ok = 0;
            String path = BASE + folder + "/";
            for (Photo p : list) {
                try {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Images.Media.RELATIVE_PATH, path);
                    if (cr.update(p.uri(), cv, null, null) > 0) {
                        p.relPath = path;
                        p.bucket = folder;
                        ok++;
                    }
                } catch (Exception ignored) { }
            }
            final int n = ok, fail = list.size() - ok;
            a.runOnUiThread(() -> {
                Toast.makeText(a, "갤러리의 '" + folder + "' 앨범으로 " + n + "장 옮겼어요"
                        + (fail > 0 ? " (" + fail + "장 실패)" : ""), Toast.LENGTH_LONG).show();
                if (done != null) done.run();
            });
        }).start();
        return true;
    }

    static void copy(Activity a, List<Photo> photos, String folder, Runnable done) {
        Toast.makeText(a, "복사하는 중…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            ContentResolver cr = a.getContentResolver();
            Uri coll = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            int ok = 0;
            for (Photo p : photos) {
                Uri dst = null;
                try {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Images.Media.DISPLAY_NAME, COPY_PREFIX + p.name);
                    cv.put(MediaStore.Images.Media.RELATIVE_PATH, BASE + folder + "/");
                    cv.put(MediaStore.Images.Media.DATE_TAKEN, p.date);
                    String type = cr.getType(p.uri());
                    if (type != null) cv.put(MediaStore.Images.Media.MIME_TYPE, type);
                    cv.put(MediaStore.Images.Media.IS_PENDING, 1);
                    dst = cr.insert(coll, cv);
                    if (dst == null) continue;
                    try (InputStream in = cr.openInputStream(p.uri()); OutputStream out = cr.openOutputStream(dst)) {
                        byte[] buf = new byte[1 << 16];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    ContentValues fin = new ContentValues();
                    fin.put(MediaStore.Images.Media.IS_PENDING, 0);
                    cr.update(dst, fin, null, null);
                    ok++;
                } catch (Exception e) {
                    if (dst != null) try { cr.delete(dst, null, null); } catch (Exception ignored) { }
                }
            }
            final int n = ok;
            a.runOnUiThread(() -> {
                Toast.makeText(a, "갤러리의 '" + folder + "' 앨범에 " + n + "장 복사했어요", Toast.LENGTH_LONG).show();
                if (done != null) done.run();
            });
        }).start();
    }
}
