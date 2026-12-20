package com.kongkj.photoclean;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 여행: 평소 사진을 많이 찍는 곳(집 근처)에서 40km 넘게 떨어진 곳에서 찍은 사진 (하루 넘게 비면 다른 여행)
 * 모임: 2시간 안에 10장 넘게 몰아 찍고, 얼굴이 나온 사진이 많은 묶음
 */
public class Events {
    static final double FAR_KM = 40;
    static final long TRIP_GAP = 36 * 3600_000L, MEET_GAP = 2 * 3600_000L;

    public static class Event {
        public final List<Photo> photos = new ArrayList<>(); // 최신순
        public String place = "";
        public boolean trip;
        public long start() { return photos.get(photos.size() - 1).date; }
        public long end() { return photos.get(0).date; }
    }

    public static List<Event> build(List<Photo> all) {
        List<Photo> ok = new ArrayList<>();
        for (Photo p : all) if (!p.isScreenshot() && !p.isMessenger() && !p.isDoc()) ok.add(p);
        double[] home = home(ok);

        // 1) 여행
        List<Event> trips = new ArrayList<>();
        java.util.Set<Long> inTrip = new java.util.HashSet<>();
        if (home != null) {
            Event cur = null;
            long last = 0;
            for (Photo p : ok) { // 최신순
                if (!p.hasLocation() || km(home[0], home[1], p.lat, p.lon) < FAR_KM) continue;
                if (cur == null || last - p.date > TRIP_GAP) {
                    if (cur != null && cur.photos.size() >= 5) trips.add(cur);
                    cur = new Event();
                    cur.trip = true;
                }
                cur.photos.add(p);
                last = p.date;
            }
            if (cur != null && cur.photos.size() >= 5) trips.add(cur);
            // 여행 기간 안의 위치 없는 사진도 같이 (같은 날 찍은 사진)
            for (Event e : trips) {
                long s = e.start() - 3 * 3600_000L, z = e.end() + 3 * 3600_000L;
                List<Photo> add = new ArrayList<>();
                for (Photo p : ok) if (!p.hasLocation() && p.date >= s && p.date <= z) add.add(p);
                e.photos.addAll(add);
                e.photos.sort((a, b) -> Long.compare(b.date, a.date));
                for (Photo p : e.photos) inTrip.add(p.id);
            }
        }

        // 2) 모임
        List<Event> meets = new ArrayList<>();
        Event cur = null;
        long last = 0;
        for (Photo p : ok) {
            if (inTrip.contains(p.id)) continue;
            if (cur == null || last - p.date > MEET_GAP) {
                if (isMeet(cur)) meets.add(cur);
                cur = new Event();
            }
            cur.photos.add(p);
            last = p.date;
        }
        if (isMeet(cur)) meets.add(cur);

        List<Event> out = new ArrayList<>(trips);
        out.addAll(meets);
        out.sort((a, b) -> Long.compare(b.end(), a.end()));
        return out;
    }

    static boolean isMeet(Event e) {
        if (e == null || e.photos.size() < 10) return false;
        int withFace = 0;
        for (Photo p : e.photos) if (p.faceCount > 0) withFace++;
        return withFace * 3 >= e.photos.size(); // 3장 중 1장 이상 사람이 나옴
    }

    /** 위치가 가장 많이 찍힌 곳 (약 10km 칸) */
    static double[] home(List<Photo> ps) {
        Map<String, int[]> cnt = new HashMap<>();
        Map<String, double[]> sum = new HashMap<>();
        for (Photo p : ps) {
            if (!p.hasLocation()) continue;
            String k = Math.round(p.lat * 10) + "," + Math.round(p.lon * 10);
            cnt.computeIfAbsent(k, x -> new int[1])[0]++;
            double[] s = sum.computeIfAbsent(k, x -> new double[2]);
            s[0] += p.lat; s[1] += p.lon;
        }
        String best = null;
        int bn = 0;
        for (Map.Entry<String, int[]> e : cnt.entrySet()) if (e.getValue()[0] > bn) { bn = e.getValue()[0]; best = e.getKey(); }
        if (best == null) return null;
        double[] s = sum.get(best);
        return new double[]{s[0] / bn, s[1] / bn};
    }

    static double km(double la1, double lo1, double la2, double lo2) {
        double r = 6371, dLa = Math.toRadians(la2 - la1), dLo = Math.toRadians(lo2 - lo1);
        double a = Math.sin(dLa / 2) * Math.sin(dLa / 2)
                + Math.cos(Math.toRadians(la1)) * Math.cos(Math.toRadians(la2)) * Math.sin(dLo / 2) * Math.sin(dLo / 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    /** 이 모임에 나온 사람들 (사진 많은 순) */
    public static List<Object[]> people(Event e) {
        List<Object[]> out = new ArrayList<>();
        for (People.Person p : People.list) {
            List<Photo> l = new ArrayList<>();
            for (Photo ph : e.photos) if (p.photoIds.contains(ph.id)) l.add(ph);
            if (!l.isEmpty()) out.add(new Object[]{p, l});
        }
        out.sort((a, b) -> ((List<?>) b[1]).size() - ((List<?>) a[1]).size());
        return out;
    }
}
