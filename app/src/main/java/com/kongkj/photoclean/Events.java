package com.kongkj.photoclean;

import java.util.ArrayList;
import java.util.List;

/** 시간 간격으로 묶은 모임·여행 (사진 사이가 4시간 넘게 비면 다른 모임) */
public class Events {
    static final long GAP = 4 * 3600_000L;
    static final int MIN = 8;

    public static class Event {
        public final List<Photo> photos = new ArrayList<>(); // 최신순
        public String place = "";
        public long start() { return photos.get(photos.size() - 1).date; }
        public long end() { return photos.get(0).date; }
    }

    public static List<Event> build(List<Photo> all) {
        List<Event> out = new ArrayList<>();
        Event cur = null;
        long last = 0;
        for (Photo p : all) { // 최신순
            if (p.isScreenshot() || p.isMessenger()) continue;
            if (cur == null || last - p.date > GAP) {
                if (cur != null && cur.photos.size() >= MIN) out.add(cur);
                cur = new Event();
            }
            cur.photos.add(p);
            last = p.date;
        }
        if (cur != null && cur.photos.size() >= MIN) out.add(cur);
        return out;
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
