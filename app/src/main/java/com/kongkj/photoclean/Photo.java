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

    // 얼굴·문서 분석 결과 (ml == false면 아직 안 함)
    public boolean ml;
    public int faceCount;          // 찾은 얼굴 수 (작은 얼굴 포함)
    public float[][] embs = new float[0][];   // 비교에 쓸 얼굴의 특징값
    public float[][] boxes = new float[0][];  // 그 얼굴 위치 (0~1 비율: left, top, right, bottom)
    public int textChars, textLines;
    public String text = "";

    public boolean isDoc() {
        return ml && (textChars >= 80 || (textChars >= 30 && textLines >= 3));
    }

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
