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
    public float textArea = -1;   // 글자가 차지하는 면적 비율 (-1 = 아직 모름)
    // 베스트컷: 얼굴 중 가장 눈을 덜 뜬 정도(0~1), 웃음 평균(0~1). -1 = 아직 모름, -2 = 얼굴 없음
    public float eyesOpen = -1, smile = -1;
    /** 사진에 보이는 것 (ML Kit 분류, 영어 이름 쉼표로). null = 아직 안 함 */
    public String labels;
    // 동영상
    public boolean isVideo;
    public long duration; // ms
    public String text = "";

    /** 문서: 글자가 사진을 꽉 채우고 사람이 (거의) 안 나온 사진. 간판·메뉴판이 찍힌 풍경 사진은 빼려고 글자 면적을 봄 */
    public boolean isDoc() {
        if (!ml) return false;
        float area = textArea < 0 ? 0.25f : textArea; // 아직 면적을 안 쟀으면 예전 방식
        if (faceCount > 0) {
            float big = 0;
            for (float[] b : boxes) big = Math.max(big, b[2] - b[0]);
            return faceCount == 1 && big < 0.15f && textChars >= 150 && area >= 0.12f; // 신분증·명함 등
        }
        return (textChars >= 40 && textLines >= 3 && area >= 0.11f) || (textChars >= 150 && area >= 0.07f);
    }

    public Uri uri() {
        return ContentUris.withAppendedId(isVideo
                ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), id);
    }

    public boolean eyesClosed() { return eyesOpen >= 0 && eyesOpen < 0.3f; }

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
