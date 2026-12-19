package com.kongkj.photoclean;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Size;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 폰 사진을 읽고 한 장씩 검사. 결과는 저장해 두고 다음 검사 때 다시 씀 */
public class Scanner {

    public interface Progress { void on(int done, int total); }

    public static volatile boolean cancel;

    public static List<Photo> scan(Context c, Progress p) {
        cancel = false;
        ContentResolver cr = c.getContentResolver();
        List<Photo> all = query(cr);
        Map<Long, Photo> cache = loadCache(c);
        boolean loc = c.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)
                == PackageManager.PERMISSION_GRANTED;

        List<Photo> todo = new ArrayList<>();
        for (Photo ph : all) {
            Photo old = cache.get(ph.id);
            if (old != null && old.modified == ph.modified && (!loc || !Double.isNaN(old.lat))) {
                ph.analyzed = true;
                ph.hash = old.hash; ph.sharp = old.sharp; ph.lum = old.lum;
                ph.lat = old.lat; ph.lon = old.lon;
            } else {
                todo.add(ph);
            }
        }
        final int total = all.size();
        final AtomicInteger done = new AtomicInteger(total - todo.size());
        p.on(done.get(), total);

        ExecutorService ex = Executors.newFixedThreadPool(4);
        for (Photo ph : todo) {
            ex.execute(() -> {
                if (cancel) return;
                analyze(cr, ph, loc);
                int d = done.incrementAndGet();
                if (d % 15 == 0 || d == total) p.on(d, total);
            });
        }
        ex.shutdown();
        try {
            ex.awaitTermination(6, TimeUnit.HOURS);
        } catch (InterruptedException ignored) { }
        saveCache(c, all);
        return all;
    }

    static List<Photo> query(ContentResolver cr) {
        List<Photo> list = new ArrayList<>();
        Uri coll = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
        String[] proj = {
                MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.DATE_MODIFIED,
                MediaStore.Images.Media.SIZE, MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Images.Media.RELATIVE_PATH, MediaStore.Images.Media.WIDTH,
                MediaStore.Images.Media.HEIGHT, MediaStore.Images.Media.DISPLAY_NAME};
        try (Cursor q = cr.query(coll, proj, null, null, MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            if (q == null) return list;
            while (q.moveToNext()) {
                Photo ph = new Photo();
                ph.id = q.getLong(0);
                long taken = q.isNull(1) ? 0 : q.getLong(1);
                ph.date = taken > 0 ? taken : q.getLong(2) * 1000L;
                ph.modified = q.getLong(3);
                ph.size = q.getLong(4);
                ph.bucket = str(q, 5);
                ph.relPath = str(q, 6);
                ph.width = q.getInt(7);
                ph.height = q.getInt(8);
                ph.name = str(q, 9);
                if (ph.name.startsWith(GalleryAlbums.COPY_PREFIX)) continue; // 사진싹이 만든 복사본은 빼고 봄
                list.add(ph);
            }
        } catch (Exception ignored) { }
        return list;
    }

    static String str(Cursor q, int i) {
        String s = q.isNull(i) ? null : q.getString(i);
        return s == null ? "" : s;
    }

    /** 썸네일로 선명도·밝기·모양(해시)을 계산 */
    static void analyze(ContentResolver cr, Photo ph, boolean loc) {
        Uri uri = ph.uri();
        Bitmap b = null;
        try {
            b = cr.loadThumbnail(uri, new Size(512, 512), null);
            if (b.getConfig() != Bitmap.Config.ARGB_8888) {
                Bitmap s = b.copy(Bitmap.Config.ARGB_8888, false);
                b.recycle();
                b = s;
            }
            measure(b, ph);
            ph.hash = dHash(b);
            ph.analyzed = true;
        } catch (Throwable ignored) {
        } finally {
            if (b != null) b.recycle();
        }
        if (loc) {
            ph.lat = -999; ph.lon = -999; // 위치 없음 표시 (다시 읽지 않게)
            try (InputStream in = cr.openInputStream(MediaStore.setRequireOriginal(uri))) {
                if (in != null) {
                    ExifInterface e = new ExifInterface(in);
                    float[] ll = new float[2];
                    if (e.getLatLong(ll) && !(ll[0] == 0 && ll[1] == 0)) {
                        ph.lat = ll[0];
                        ph.lon = ll[1];
                    }
                }
            } catch (Throwable ignored) { }
        }
    }

    static void measure(Bitmap b, Photo ph) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        int[] g = new int[w * h];
        long sum = 0;
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            int v = (((c >> 16) & 255) * 299 + ((c >> 8) & 255) * 587 + (c & 255) * 114) / 1000;
            g[i] = v;
            sum += v;
        }
        ph.lum = sum / (float) Math.max(1, px.length);
        // 라플라시안 분산: 경계가 또렷할수록 큼
        double s = 0, s2 = 0;
        int n = 0;
        for (int y = 1; y < h - 1; y++) {
            int row = y * w;
            for (int x = 1; x < w - 1; x++) {
                int i = row + x;
                int l = 4 * g[i] - g[i - 1] - g[i + 1] - g[i - w] - g[i + w];
                s += l;
                s2 += (double) l * l;
                n++;
            }
        }
        if (n == 0) { ph.sharp = 0; return; }
        double mean = s / n;
        ph.sharp = (float) (s2 / n - mean * mean);
    }

    static long dHash(Bitmap b) {
        Bitmap d = Bitmap.createScaledBitmap(b, 9, 8, true);
        int[] px = new int[72];
        d.getPixels(px, 0, 9, 0, 0, 9, 8);
        d.recycle();
        long h = 0;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int a = gray(px[y * 9 + x]), c = gray(px[y * 9 + x + 1]);
                h = (h << 1) | (a > c ? 1 : 0);
            }
        }
        return h;
    }

    static int gray(int c) {
        return (((c >> 16) & 255) * 299 + ((c >> 8) & 255) * 587 + (c & 255) * 114) / 1000;
    }

    // ---- 캐시 ----
    static final int VER = 1;

    static File cacheFile(Context c) { return new File(c.getFilesDir(), "scan.bin"); }

    static Map<Long, Photo> loadCache(Context c) {
        Map<Long, Photo> m = new HashMap<>();
        File f = cacheFile(c);
        if (!f.exists()) return m;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (in.readInt() != VER) return m;
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                Photo p = new Photo();
                p.id = in.readLong(); p.modified = in.readLong(); p.hash = in.readLong();
                p.sharp = in.readFloat(); p.lum = in.readFloat();
                p.lat = in.readDouble(); p.lon = in.readDouble();
                m.put(p.id, p);
            }
        } catch (Exception ignored) { }
        return m;
    }

    static void saveCache(Context c, List<Photo> all) {
        File tmp = new File(c.getFilesDir(), "scan.tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            int n = 0;
            for (Photo p : all) if (p.analyzed) n++;
            out.writeInt(VER);
            out.writeInt(n);
            for (Photo p : all) {
                if (!p.analyzed) continue;
                out.writeLong(p.id); out.writeLong(p.modified); out.writeLong(p.hash);
                out.writeFloat(p.sharp); out.writeFloat(p.lum);
                out.writeDouble(p.lat); out.writeDouble(p.lon);
            }
        } catch (Exception e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(cacheFile(c));
    }
}
