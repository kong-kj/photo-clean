package com.kongkj.photoclean;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 검사 결과를 종류별로 나눠 들고 있음 */
public class Store {
    public static final String DUP = "dup", SIMILAR = "similar", BLURRY = "blurry", DARK = "dark",
            SHOTS = "shots", MESSENGER = "messenger";

    public static List<Photo> all;
    public static List<List<Photo>> dup = new ArrayList<>(), similar = new ArrayList<>();
    public static List<Photo> blurry = new ArrayList<>(), dark = new ArrayList<>(),
            shots = new ArrayList<>(), messenger = new ArrayList<>(), docs = new ArrayList<>();
    /** 그룹에서 남기길 추천하는 사진 */
    public static Set<Long> keep = new HashSet<>();
    /** 다른 화면에 넘길 사진 목록 */
    public static List<Photo> temp = new ArrayList<>();

    public static int blurTh = 40;   // 선명도가 이보다 낮으면 흐린 사진
    public static int darkTh = 28;   // 평균 밝기가 이보다 낮으면 어두운 사진

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("set", Context.MODE_PRIVATE); }

    public static void loadPrefs(Context c) {
        blurTh = prefs(c).getInt("blur", 40);
        darkTh = prefs(c).getInt("dark", 28);
    }

    public static void savePrefs(Context c) {
        prefs(c).edit().putInt("blur", blurTh).putInt("dark", darkTh).apply();
    }

    public static boolean ready() { return all != null; }

    public static void set(List<Photo> photos) {
        all = photos;
        Collections.sort(all, (a, b) -> Long.compare(b.date, a.date));
        rebuild();
    }

    public static void rebuild() {
        if (all == null) return;
        blurry = new ArrayList<>(); dark = new ArrayList<>();
        shots = new ArrayList<>(); messenger = new ArrayList<>();
        List<Photo> d = new ArrayList<>();
        for (Photo p : all) {
            boolean shot = p.isScreenshot();
            if (!shot && p.isDoc()) d.add(p);
            if (shot) shots.add(p);
            else if (p.isMessenger()) messenger.add(p);
            if (!p.analyzed || shot) continue;
            if (p.lum < darkTh) dark.add(p);
            else if (p.sharp < blurTh) blurry.add(p);
        }
        docs = d;
        groups();
    }

    public static Photo byId(long id) {
        if (all == null) return null;
        for (Photo p : all) if (p.id == id) return p;
        return null;
    }

    /** 똑같은 사진 / 비슷한 사진 묶기 */
    static void groups() {
        List<Photo> s = new ArrayList<>();
        for (Photo p : all) if (p.analyzed) s.add(p);
        Collections.sort(s, (a, b) -> Long.compare(a.date, b.date));
        int n = s.size();

        // 1) 똑같은 사진: 모양 해시 차이가 아주 작고 가로세로 비율이 같으면 날짜·폴더 상관없이
        Uf du = new Uf(n);
        Map<Long, List<Integer>> byHash = new HashMap<>();
        for (int i = 0; i < n; i++) {
            long h = s.get(i).hash;
            if (h == 0 || h == -1L) continue; // 단색 사진은 제외
            byHash.computeIfAbsent(h, k -> new ArrayList<>()).add(i);
        }
        for (List<Integer> idx : byHash.values()) {
            for (int k = 1; k < idx.size(); k++) {
                if (sameRatio(s.get(idx.get(0)), s.get(idx.get(k)))) du.union(idx.get(0), idx.get(k));
            }
        }
        // 다시 저장하면서 살짝 바뀐 사본: 해시 차이 6비트 이하 + 밝기 비슷 + 비율 같음
        // 64비트를 8조각으로 나눠 한 조각이라도 같은 것끼리만 비교 (차이 7비트 이하면 반드시 한 조각은 같음)
        Map<Integer, List<Integer>> bands = new HashMap<>();
        for (int i = 0; i < n; i++) {
            long h = s.get(i).hash;
            if (h == 0 || h == -1L) continue;
            for (int k = 0; k < 8; k++) {
                int key = (k << 8) | (int) ((h >>> (k * 8)) & 0xFF);
                bands.computeIfAbsent(key, x -> new ArrayList<>()).add(i);
            }
        }
        for (List<Integer> idx : bands.values()) {
            if (idx.size() > 3000) continue;
            for (int a2 = 0; a2 < idx.size(); a2++) {
                Photo x = s.get(idx.get(a2));
                for (int b2 = a2 + 1; b2 < idx.size(); b2++) {
                    Photo y = s.get(idx.get(b2));
                    if (Long.bitCount(x.hash ^ y.hash) <= 6 && Math.abs(x.lum - y.lum) < 4
                            && sameRatio(x, y)) du.union(idx.get(a2), idx.get(b2));
                }
            }
        }
        Set<Long> inDup = new HashSet<>();
        dup = collect(s, du, inDup);

        // 2) 비슷한 사진: 5분 안에 찍었고 모양이 비슷한 것 (연사 등)
        Uf su = new Uf(n);
        for (int i = 0; i < n; i++) {
            Photo a = s.get(i);
            if (inDup.contains(a.id) || a.hash == 0 || a.hash == -1L) continue;
            for (int j = i + 1; j < n && j - i <= 40; j++) {
                Photo b = s.get(j);
                if (b.date - a.date > 5 * 60 * 1000L) break;
                if (inDup.contains(b.id)) continue;
                if (Long.bitCount(a.hash ^ b.hash) <= 10) su.union(i, j);
            }
        }
        similar = collect(s, su, null);

        keep = new HashSet<>();
        for (List<Photo> g : dup) keep.add(best(g).id);
        for (List<Photo> g : similar) keep.add(best(g).id);
    }

    static boolean sameRatio(Photo a, Photo b) {
        if (a.width <= 0 || b.width <= 0 || a.height <= 0 || b.height <= 0) return true;
        double ra = a.width / (double) a.height, rb = b.width / (double) b.height;
        return Math.abs(ra - rb) < 0.03 || Math.abs(ra - 1 / rb) < 0.03;
    }

    static List<List<Photo>> collect(List<Photo> s, Uf u, Set<Long> mark) {
        Map<Integer, List<Photo>> m = new HashMap<>();
        for (int i = 0; i < s.size(); i++) {
            if (u.size(i) < 2) continue;
            m.computeIfAbsent(u.find(i), k -> new ArrayList<>()).add(s.get(i));
        }
        List<List<Photo>> out = new ArrayList<>();
        for (List<Photo> g : m.values()) {
            if (g.size() < 2) continue;
            Collections.sort(g, (a, b) -> Long.compare(b.date, a.date));
            out.add(g);
            if (mark != null) for (Photo p : g) mark.add(p.id);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.get(0).date, a.get(0).date));
        return out;
    }

    /** 남길 사진: 해상도 높은 것 → 선명한 것 → 용량 큰 것 */
    public static Photo best(List<Photo> g) {
        Photo b = g.get(0);
        for (Photo p : g) {
            long pa = (long) p.width * p.height, ba = (long) b.width * b.height;
            if (pa > ba * 1.1) { b = p; continue; }
            if (pa * 1.1 < ba) continue;
            if (p.sharp > b.sharp * 1.05 || (Math.abs(p.sharp - b.sharp) <= b.sharp * 0.05 && p.size > b.size)) b = p;
        }
        return b;
    }

    public static void remove(Collection<Long> ids) {
        if (all == null) return;
        Set<Long> s = new HashSet<>(ids);
        List<Photo> keepList = new ArrayList<>();
        for (Photo p : all) if (!s.contains(p.id)) keepList.add(p);
        all = keepList;
        rebuild();
    }

    public static long bytes(List<Photo> l) {
        long t = 0;
        for (Photo p : l) t += p.size;
        return t;
    }

    public static int count(List<List<Photo>> g) {
        int n = 0;
        for (List<Photo> l : g) n += l.size();
        return n;
    }

    /** 그룹에서 지워도 되는 사진(남김 추천 제외) 용량 */
    public static long extraBytes(List<List<Photo>> g) {
        long t = 0;
        for (List<Photo> l : g) for (Photo p : l) if (!keep.contains(p.id)) t += p.size;
        return t;
    }

    public static String size(long b) {
        if (b >= 1L << 30) return String.format(java.util.Locale.KOREA, "%.1fGB", b / (double) (1L << 30));
        if (b >= 1L << 20) return String.format(java.util.Locale.KOREA, "%.0fMB", b / (double) (1L << 20));
        return b <= 0 ? "0KB" : Math.max(1, b / 1024) + "KB";
    }

    static class Uf {
        final int[] p, sz;

        Uf(int n) {
            p = new int[n]; sz = new int[n];
            for (int i = 0; i < n; i++) { p[i] = i; sz[i] = 1; }
        }

        int find(int x) {
            while (p[x] != x) { p[x] = p[p[x]]; x = p[x]; }
            return x;
        }

        void union(int a, int b) {
            a = find(a); b = find(b);
            if (a == b) return;
            if (sz[a] < sz[b]) { int t = a; a = b; b = t; }
            p[b] = a; sz[a] += sz[b];
        }

        int size(int x) { return sz[find(x)]; }
    }
}
