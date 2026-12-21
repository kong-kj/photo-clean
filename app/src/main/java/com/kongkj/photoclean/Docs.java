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

    // ---- 개인정보 ----
    static final Pattern RRN = Pattern.compile("(?<!\\d)\\d{6}\\s?[-–]\\s?[1-4]\\d{6}(?!\\d)");
    static final Pattern CARDNO = Pattern.compile("(?<!\\d)\\d{4}[- ]\\d{4}[- ]\\d{4}[- ]\\d{4}(?!\\d)");
    static final Pattern ACCT = Pattern.compile("(?<!\\d)\\d{2,6}-\\d{2,6}-\\d{2,8}(?:-\\d{1,3})?(?!\\d)");
    static final Pattern PASSNO = Pattern.compile("(?<![A-Z0-9])[MSRODG][0-9]{8}(?![0-9])");
    static final Pattern LICENSE = Pattern.compile("(?<!\\d)\\d{2}-\\d{2}-\\d{6}-\\d{2}(?!\\d)");

    /** 사진 글자에 개인정보가 보이면 그 종류, 없으면 null */
    public static String sensitive(Photo p) {
        if (!p.ml || p.text == null || p.text.isEmpty()) return null;
        String t = p.text, low = t.toLowerCase(Locale.ROOT);
        if (RRN.matcher(t).find()) return "주민등록번호";
        if (low.contains("주민등록증")) return "신분증";
        if (low.contains("운전면허") || LICENSE.matcher(t).find()) return "운전면허증";
        if ((low.contains("passport") || low.contains("여권")) && PASSNO.matcher(t).find()) return "여권";
        if (CARDNO.matcher(t).find()) return "카드번호";
        if ((low.contains("계좌") || low.contains("예금주") || low.contains("입금") || low.contains("은행")) && ACCT.matcher(t).find()) return "계좌번호";
        return null;
    }

    /** 이 한 줄이 가려야 할 번호인지 (안전하게 보내기용) */
    public static boolean maskLine(String line) {
        if (RRN.matcher(line).find() || CARDNO.matcher(line).find() || PASSNO.matcher(line).find()
                || LICENSE.matcher(line).find() || ACCT.matcher(line).find()) return true;
        return line.replaceAll("[^0-9]", "").length() >= 9; // 숫자가 길게 이어지면 가림
    }

    // ---- 메모용 임시 사진 ----
    static final Pattern PARK = Pattern.compile("(?i)(b\\d|[a-z]-?\\d{1,3}|\\d+층|구역|기둥)");

    public static String memo(Photo p) {
        if (!p.ml || p.text == null || p.text.isEmpty()) return null;
        String low = p.text.toLowerCase(Locale.ROOT);
        if ((low.contains("주차") || low.contains("parking") || low.contains("p.") ) && PARK.matcher(p.text).find() && p.textChars < 120) return "주차";
        if (low.contains("운송장") || low.contains("송장번호") || low.contains("택배") || low.contains("등기번호")) return "택배";
        if (low.contains("wifi") || low.contains("wi-fi") || low.contains("와이파이") || low.contains("ssid")
                || ((low.contains("password") || low.contains("비밀번호") || low.contains("pw")) && p.textChars < 120)) return "와이파이";
        boolean money = low.contains("원") || low.contains("₩") || low.contains("krw")
                || Pattern.compile("(?<!\\d)\\d{1,3},\\d{3}(?!\\d)").matcher(p.text).find(); // 12,900 같은 가격
        if (money && p.textChars < 200 && (low.contains("가격") || low.contains("할인") || low.contains("정가") || low.contains("판매가")
                || low.contains("세일") || low.contains("sale") || low.contains("특가") || low.contains("%") || low.contains("최저가")
                || low.contains("1+1") || low.contains("행사"))) return "가격 확인";
        return null;
    }

    static final String[] PRODUCT = {"bag", "shoe", "sneaker", "boot", "jacket", "coat", "jeans", "shirt", "dress", "clothing",
            "furniture", "couch", "sofa", "chair", "table", "desk", "shelf", "toy", "doll", "computer", "laptop", "mobile phone",
            "tablet", "television", "monitor", "camera", "watch", "glasses", "hat", "bicycle", "stroller", "appliance", "gadget",
            "headphones", "speaker", "console", "perfume", "cosmetic", "lipstick", "jewel", "ring", "necklace", "wallet",
            "backpack", "suitcase", "lamp", "vase", "box", "product", "bottle", "cup", "musical instrument", "guitar"};
    static final String[] NOT_PRODUCT = {"sky", "mountain", "beach", "sea", "lake", "river", "building", "skyscraper", "plant",
            "flower", "tree", "food", "dish", "cake", "dessert", "dog", "cat", "pet", "baby", "crowd", "sunset", "landscape"};

    /** 사람 없이 물건만 찍힌 사진인지 (판매·확인용 후보) */
    public static boolean productShot(Photo p) {
        if (!p.ml || p.faceCount > 0 || p.labels == null || p.labels.isEmpty() || p.isDoc() || p.isScreenshot()) return false;
        String l = p.labels.toLowerCase(Locale.ROOT);
        for (String x : NOT_PRODUCT) if (l.contains(x)) return false;
        for (String x : PRODUCT) if (l.contains(x)) return true;
        return false;
    }

    static final String[] SALE_FOLDERS = {"daangn", "당근", "bunjang", "번개장터", "joonggonara", "중고나라", "중고"};

    public static boolean saleFolder(Photo p) {
        String path = (p.relPath + "/" + p.bucket).toLowerCase(Locale.ROOT);
        for (String f : SALE_FOLDERS) if (path.contains(f)) return true;
        return false;
    }

    // ---- 일정 ----
    public static class Sched { public long when; public boolean hasTime; public String title = "", place = ""; }
    static final Pattern MD = Pattern.compile("(?<!\\d)(\\d{1,2})\\s?월\\s?(\\d{1,2})\\s?일");
    static final Pattern TIME = Pattern.compile("(오전|오후|AM|PM|am|pm)?\\s?(\\d{1,2})\\s?(?:시|:)\\s?(\\d{2})?\\s?(?:분)?");
    static final String[] SCHED_WORDS = {"일시", "일 시", "예식", "초대", "모시", "행사", "예약", "일정", "장소", "오시는",
            "공연", "접수", "마감", "회의", "결혼", "돌잔치", "설명회", "입학", "졸업", "체험", "진료", "방문"};
    static final Map<Long, Sched> SCHED = new HashMap<>();

    public static synchronized Sched schedule(Photo p) {
        if (SCHED.containsKey(p.id)) return SCHED.get(p.id);
        Sched r = parseSchedule(p);
        SCHED.put(p.id, r);
        return r;
    }

    static Sched parseSchedule(Photo p) {
        if (!p.ml || p.text == null || p.textChars < 15) return null;
        String t = p.text;
        int hits = 0;
        for (String w : SCHED_WORDS) if (t.contains(w)) hits++;
        if (hits == 0) return null;
        if (RECEIPT.equals(parse(p).type)) return null;
        long day = firstDate(t);
        if (day == 0) {
            Matcher m = MD.matcher(t);
            if (m.find()) {
                Calendar c = Calendar.getInstance();
                int y = c.get(Calendar.YEAR);
                Calendar taken = Calendar.getInstance();
                taken.setTimeInMillis(p.date);
                y = taken.get(Calendar.YEAR);
                List<Long> l = new ArrayList<>();
                add(l, y, m.group(1), m.group(2));
                if (!l.isEmpty()) {
                    day = l.get(0);
                    if (day < p.date - 30L * 86400_000L) { l.clear(); add(l, y + 1, m.group(1), m.group(2)); if (!l.isEmpty()) day = l.get(0); }
                }
            }
        }
        if (day == 0) return null;
        Sched s = new Sched();
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(day);
        Matcher tm = TIME.matcher(t);
        while (tm.find()) {
            int h = Integer.parseInt(tm.group(2));
            String ap = tm.group(1);
            String all = tm.group();
            if (!all.contains("시") && !all.contains(":")) continue;
            if (h > 23) continue;
            if (ap != null && (ap.equals("오후") || ap.equalsIgnoreCase("pm")) && h < 12) h += 12;
            int mi = tm.group(3) == null ? 0 : Integer.parseInt(tm.group(3));
            if (mi > 59) continue;
            c.set(Calendar.HOUR_OF_DAY, h);
            c.set(Calendar.MINUTE, mi);
            s.hasTime = true;
            break;
        }
        s.when = c.getTimeInMillis();
        String[] lines = t.split("\\n");
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].trim();
            if (l.startsWith("장소") || l.startsWith("위치") || l.contains("오시는 길")) {
                String v = l.replaceFirst("^(장소|위치|오시는 길)\\s*[:：]?\\s*", "").trim();
                if (v.length() < 2 && i + 1 < lines.length) v = lines[i + 1].trim();
                s.place = cut(v);
                break;
            }
        }
        for (String l : lines) {
            String v = l.trim();
            if (v.length() >= 2 && HANGUL.matcher(v).find() && !DATE4.matcher(v).find() && !MD.matcher(v).find()) { s.title = cut(v); break; }
        }
        return s;
    }

    public static synchronized Info info(Context c, Photo p) {
        Info i = CACHE.get(p.id);
        if (i != null) return i;
        i = parse(p);
        applyEdits(c, p.id, i);
        CACHE.put(p.id, i);
        return i;
    }

    public static synchronized void clearCache() { CACHE.clear(); SCHED.clear(); }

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
