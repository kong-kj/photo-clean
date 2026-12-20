package com.kongkj.photoclean;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 문서 사진의 글자를 읽어 영수증·명함·서류로 나누고 필요한 값을 뽑음 (폰 안에서만) */
public class Docs {
    public static final String RECEIPT = "receipt", CARD = "card", DOC = "doc";

    public static class Info {
        public String type = DOC;
        public String shop = "";
        public long amount;          // 원
        public long date;            // 영수증 날짜 (ms). 못 찾으면 사진 찍은 날
        public String phone = "", email = "", company = "";
        public long expiry;          // 서류 만료일 (ms), 없으면 0
        public boolean edited, excluded;
    }

    static final Map<Long, Info> CACHE = new HashMap<>();

    static final String[] RECEIPT_WORDS = {"영수증", "합계", "결제", "승인", "카드", "부가세", "과세", "가맹점",
            "사업자", "금액", "수량", "단가", "받을", "vat", "total", "현금", "거래", "매출"};
    static final String[] TOTAL_WORDS = {"합계", "합 계", "총액", "총 액", "총금액", "받을", "결제금액", "결제 금액",
            "승인금액", "승인 금액", "청구", "total", "판매금액", "결제액", "카드결제", "신용카드"};
    static final Pattern NUM = Pattern.compile("(\\d{1,3}(?:[,.]\\d{3})+|\\d{3,8})(?!\\d)");
    static final Pattern WON = Pattern.compile("(\\d{1,3}(?:,\\d{3})+|\\d{3,8})\\s*원");
    static final Pattern DATE4 = Pattern.compile("(20\\d{2})\\s*[.\\-/년]\\s*(\\d{1,2})\\s*[.\\-/월]\\s*(\\d{1,2})");
    static final Pattern DATE2 = Pattern.compile("(?<!\\d)(\\d{2})[.\\-/](\\d{1,2})[.\\-/](\\d{1,2})(?!\\d)");
    static final Pattern PHONE = Pattern.compile("(01[016789]|0\\d{1,2})[-. )]?(\\d{3,4})[-. ]?(\\d{4})");
    static final Pattern MOBILE = Pattern.compile("01[016789][-. ]?\\d{3,4}[-. ]?\\d{4}");
    static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}");
    static final Pattern HANGUL = Pattern.compile("[가-힣]");

    public static synchronized Info info(Context c, Photo p) {
        Info i = CACHE.get(p.id);
        if (i != null) return i;
        i = parse(p);
        applyEdits(c, p.id, i);
        CACHE.put(p.id, i);
        return i;
    }

    public static synchronized void clearCache() { CACHE.clear(); }

    static Info parse(Photo p) {
        Info i = new Info();
        String t = p.text == null ? "" : p.text;
        String low = t.toLowerCase(Locale.ROOT);
        String[] lines = t.split("\\n");
        i.date = p.date;

        int hits = 0;
        for (String w : RECEIPT_WORDS) if (low.contains(w)) hits++;
        boolean receipt = hits >= 2;

        if (receipt) {
            i.type = RECEIPT;
            i.amount = amount(lines);
            long d = firstDate(t);
            if (d > 0) i.date = d;
            i.shop = shop(lines);
            return i;
        }

        Matcher em = EMAIL.matcher(t);
        Matcher mm = MOBILE.matcher(t);
        boolean hasEmail = em.find(), hasMobile = mm.find();
        if ((hasEmail || hasMobile) && p.textChars < 300 && p.textChars >= 15 && p.faceCount == 0) {
            i.type = CARD;
            if (hasMobile) i.phone = mm.group().replaceAll("[ .]", "-");
            else {
                Matcher ph = PHONE.matcher(t);
                if (ph.find()) i.phone = ph.group(1) + "-" + ph.group(2) + "-" + ph.group(3);
            }
            if (hasEmail) i.email = em.group();
            for (String l : lines) {
                String s = l.trim();
                if (s.contains("(주)") || s.contains("주식회사") || s.toLowerCase(Locale.ROOT).contains("corp")
                        || s.toLowerCase(Locale.ROOT).contains("inc")) { i.company = s; break; }
            }
            return i;
        }

        // 서류: '만료·유효기간·까지' 근처의 날짜
        for (String l : lines) {
            String s = l.toLowerCase(Locale.ROOT);
            if (s.contains("만료") || s.contains("유효") || s.contains("까지") || s.contains("만기")
                    || s.contains("expir") || s.contains("valid")) {
                long d = lastDate(l);
                if (d > i.expiry) i.expiry = d;
            }
        }
        return i;
    }

    static long amount(String[] lines) {
        long best = 0;
        for (int k = 0; k < lines.length; k++) {
            String s = lines[k].toLowerCase(Locale.ROOT);
            boolean key = false;
            for (String w : TOTAL_WORDS) if (s.contains(w)) { key = true; break; }
            if (!key) continue;
            long v = maxNum(lines[k]);
            if (v == 0 && k + 1 < lines.length) v = maxNum(lines[k + 1]); // 금액이 다음 줄에 있는 영수증
            if (v > best) best = v;
        }
        if (best == 0) { // 'OOO원' 중 가장 큰 값
            for (String l : lines) {
                Matcher m = WON.matcher(l);
                while (m.find()) best = Math.max(best, num(m.group(1)));
            }
        }
        return best;
    }

    static long maxNum(String l) {
        long best = 0;
        if (DATE4.matcher(l).find() || PHONE.matcher(l).find()) l = DATE4.matcher(l).replaceAll(" ");
        Matcher m = NUM.matcher(l);
        while (m.find()) {
            long v = num(m.group(1));
            if (v >= 100 && v <= 50_000_000) best = Math.max(best, v);
        }
        return best;
    }

    static long num(String s) {
        try { return Long.parseLong(s.replaceAll("[,.]", "")); } catch (Exception e) { return 0; }
    }

    static String shop(String[] lines) {
        for (String l : lines) { // '상호: OOO', '가맹점명 OOO'
            String s = l.trim();
            for (String key : new String[]{"상호", "가맹점명", "가맹점"}) {
                int at = s.indexOf(key);
                if (at >= 0) {
                    String v = s.substring(at + key.length()).replaceAll("^[\\s:：명]+", "").trim();
                    if (v.length() >= 2 && HANGUL.matcher(v).find()) return cut(v);
                }
            }
        }
        for (String l : lines) {
            String s = l.trim();
            if (s.length() < 2 || !HANGUL.matcher(s).find()) continue;
            if (s.contains("영수증") || s.contains("주소") || s.contains("전화") || s.contains("사업자")
                    || s.contains("대표") || s.contains("tel") || s.contains("TEL")) continue;
            int digits = s.replaceAll("[^0-9]", "").length();
            if (digits > s.length() / 2) continue;
            return cut(s);
        }
        return "";
    }

    static String cut(String s) { return s.length() > 24 ? s.substring(0, 24) : s; }

    static long firstDate(String t) {
        List<Long> d = dates(t);
        return d.isEmpty() ? 0 : d.get(0);
    }

    static long lastDate(String t) {
        long best = 0;
        for (long d : dates(t)) best = Math.max(best, d);
        return best;
    }

    static List<Long> dates(String t) {
        List<Long> out = new ArrayList<>();
        Matcher m = DATE4.matcher(t);
        while (m.find()) add(out, Integer.parseInt(m.group(1)), m.group(2), m.group(3));
        if (out.isEmpty()) {
            m = DATE2.matcher(t);
            while (m.find()) add(out, 2000 + Integer.parseInt(m.group(1)), m.group(2), m.group(3));
        }
        return out;
    }

    static void add(List<Long> out, int y, String mo, String d) {
        try {
            int M = Integer.parseInt(mo), D = Integer.parseInt(d);
            if (y < 2000 || y > 2100 || M < 1 || M > 12 || D < 1 || D > 31) return;
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(y, M - 1, D, 12, 0);
            out.add(c.getTimeInMillis());
        } catch (Exception ignored) { }
    }

    // ---- 사용자가 고친 값 ----
    static SharedPreferences edits(Context c) { return c.getSharedPreferences("receipts", Context.MODE_PRIVATE); }

    static void applyEdits(Context c, long id, Info i) {
        String v = edits(c).getString(String.valueOf(id), null);
        if (v == null) return;
        String[] f = v.split("\t", -1);
        if (f.length < 4) return;
        i.edited = true;
        if (!f[0].isEmpty()) i.type = f[0];
        i.shop = f[1];
        try { i.amount = Long.parseLong(f[2]); } catch (Exception ignored) { }
        try { i.date = Long.parseLong(f[3]); } catch (Exception ignored) { }
        i.excluded = f.length > 4 && "1".equals(f[4]);
    }

    public static synchronized void save(Context c, long id, Info i) {
        edits(c).edit().putString(String.valueOf(id),
                i.type + "\t" + i.shop.replace("\t", " ") + "\t" + i.amount + "\t" + i.date + "\t" + (i.excluded ? "1" : "0")).apply();
        i.edited = true;
    }

    /** 지출로 셀 영수증 (빼기 한 것 제외), 최신순 */
    public static List<Photo> receipts(Context c) {
        List<Photo> out = new ArrayList<>();
        if (Store.docs == null) return out;
        for (Photo p : Store.docs) {
            Info i = info(c, p);
            if (RECEIPT.equals(i.type) && !i.excluded) out.add(p);
        }
        out.sort((a, b) -> Long.compare(info(c, b).date, info(c, a).date));
        return out;
    }

    public static String won(long v) {
        return String.format(Locale.KOREA, "%,d원", v);
    }
}
