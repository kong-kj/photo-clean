package com.kongkj.photoclean;

import android.content.ContentUris;
import android.net.Uri;
import android.provider.MediaStore;

/** 사진 한 장의 정보와 검사 결과 */
public class Photo {
    public long id;
    public long date;        // 찍은 시각 (ms)
    public long modified;    // DATE_MODIFIED (검사 결과 캐시 확인용)
    public long size;        // 바이트
    public int width, height;
    public String name = "", bucket = "", relPath = "";

    // 검사 결과
    public boolean analyzed;
    public long hash;        // dHash 64비트 (모양이 비슷하면 값도 비슷함)
    public float sharp;      // 선명도 (클수록 선명)
    public float lum;        // 평균 밝기 0~255
    public double lat = Double.NaN, lon = Double.NaN;

    public Uri uri() {
        return ContentUris.withAppendedId(
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), id);
    }

    public boolean hasLocation() { return !Double.isNaN(lat) && !Double.isNaN(lon) && lat > -900; }

    String pathLower() { return (relPath + "/" + bucket).toLowerCase(java.util.Locale.ROOT); }

    public boolean isScreenshot() {
        String p = pathLower();
        return p.contains("screenshot") || p.contains("스크린샷") || p.contains("screen_record");
    }

    static final String[] MESSENGER = {"kakaotalk", "telegram", "whatsapp", "/line/", "line/", "instagram",
            "band", "facebook", "messenger", "messages", "download", "snow", "weverse"};

    public boolean isMessenger() {
        String p = "/" + pathLower();
        for (String m : MESSENGER) if (p.contains(m)) return true;
        return false;
    }
}
