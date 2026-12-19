package com.kongkj.photoclean;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 얼굴을 사람별로 묶고, 이름·합치기·"이 사람 아님"을 기억 */
public class People {
    /** 같은 사람으로 볼 얼굴 닮음 정도 (코사인 유사도). OpenCV 권장 0.363보다 조금 엄격하게 */
    static final float SAME = 0.42f;
    /** 목록에 보여줄 최소 사진 수 (이름 붙인 사람은 항상 보임) */
    static final int MIN_PHOTOS = 3;

    public static class Face {
        public final Photo photo;
        public final int idx;
        Face(Photo p, int i) { photo = p; idx = i; }
        long key() { return photo.id * 16 + idx; }
        float[] emb() { return photo.embs[idx]; }
        public float[] box() { return photo.boxes[idx]; }
        float area() { float[] b = box(); return (b[2] - b[0]) * (b[3] - b[1]); }
    }

    public static class Person {
        public int id;
        public String name = "";
        public final List<Face> faces = new ArrayList<>();
        public final Set<Long> photoIds = new LinkedHashSet<>();
        float[] sum = new float[Ml.DIM];
        float norm;

        void add(Face f) {
            faces.add(f);
            photoIds.add(f.photo.id);
            float[] e = f.emb();
            double n = 0;
            for (int i = 0; i < sum.length; i++) { sum[i] += e[i]; n += sum[i] * sum[i]; }
            norm = (float) Math.sqrt(n);
        }

        float sim(float[] e) {
            if (norm == 0) return -1;
            float d = 0;
            for (int i = 0; i < e.length; i++) d += e[i] * sum[i];
            return d / norm;
        }

        public Face cover() {
            Face best = faces.get(0);
            for (Face f : faces) if (f.area() > best.area()) best = f;
            return best;
        }

        public String label() { return name.isEmpty() ? "이름 없음" : name; }
    }

    // 저장되는 것: 얼굴 → 사람 번호 (-1 = 아무도 아님), 사람 이름
    static final Map<Long, Integer> assign = new HashMap<>();
    static final Map<Integer, String> names = new HashMap<>();
    static int nextId = 1;
    static boolean loaded;

    /** 보여줄 사람 목록 (사진 많은 순) */
    public static List<Person> list = new ArrayList<>();
    static final Map<Integer, Person> byId = new HashMap<>();

    public static synchronized void build(Context c, List<Photo> all) {
        if (!loaded) load(c);
        byId.clear();
        List<Face> fresh = new ArrayList<>();
        for (Photo p : all) {
            if (!p.ml) continue;
            for (int i = 0; i < p.embs.length; i++) {
                Face f = new Face(p, i);
                Integer pid = assign.get(f.key());
                if (pid == null) fresh.add(f);
                else if (pid >= 0) person(pid).add(f);
            }
        }
        // 새 얼굴: 제일 닮은 사람에게, 아무도 안 닮았으면 새 사람
        List<Person> pool = new ArrayList<>(byId.values());
        for (Face f : fresh) {
            float[] e = f.emb();
            Person best = null;
            float bs = SAME;
            for (Person p : pool) {
                float s = p.sim(e);
                if (s > bs) { bs = s; best = p; }
            }
            if (best == null) {
                best = person(nextId++);
                pool.add(best);
            }
            android.util.Log.i("photoclean", "face " + f.photo.name + "#" + f.idx + " -> person " + best.id + " sim=" + bs);
            best.add(f);
            assign.put(f.key(), best.id);
        }
        List<Person> l = new ArrayList<>();
        for (Person p : byId.values()) {
            if (p.photoIds.size() >= MIN_PHOTOS || !p.name.isEmpty()) l.add(p);
        }
        Collections.sort(l, (a, b) -> {
            if (a.name.isEmpty() != b.name.isEmpty()) return a.name.isEmpty() ? 1 : -1;
            return b.photoIds.size() - a.photoIds.size();
        });
        list = l;
        save(c);
    }

    static Person person(int id) {
        Person p = byId.get(id);
        if (p == null) {
            p = new Person();
            p.id = id;
            String n = names.get(id);
            if (n != null) p.name = n;
            byId.put(id, p);
        }
        return p;
    }

    public static Person get(int id) { return byId.get(id); }

    public static synchronized void rename(Context c, int id, String name) {
        name = name.trim();
        if (name.isEmpty()) names.remove(id); else names.put(id, name);
        Person p = byId.get(id);
        if (p != null) p.name = name;
        save(c);
    }

    /** b를 a에 합침 */
    public static synchronized void merge(Context c, int a, int b) {
        for (Map.Entry<Long, Integer> e : assign.entrySet()) if (e.getValue() == b) e.setValue(a);
        String nb = names.remove(b);
        if (nb != null && !names.containsKey(a)) names.put(a, nb);
        save(c);
    }

    /** 이 사람의 얼굴 중 이 사진들에 있는 것은 "아무도 아님"으로 */
    public static synchronized void notThis(Context c, int id, Set<Long> photoIds) {
        for (Map.Entry<Long, Integer> e : assign.entrySet()) {
            if (e.getValue() == id && photoIds.contains(e.getKey() / 16)) e.setValue(-1);
        }
        save(c);
    }

    /** 고른 사람이 모두 나온 사진 (최신순) */
    public static List<Photo> together(List<Photo> all, Set<Integer> ids) {
        List<Photo> out = new ArrayList<>();
        List<Person> ps = new ArrayList<>();
        for (int id : ids) { Person p = byId.get(id); if (p != null) ps.add(p); }
        if (ps.isEmpty()) return out;
        for (Photo ph : all) {
            boolean ok = true;
            for (Person p : ps) if (!p.photoIds.contains(ph.id)) { ok = false; break; }
            if (ok) out.add(ph);
        }
        return out;
    }

    public static List<Photo> photosOf(List<Photo> all, Person p) {
        List<Photo> out = new ArrayList<>();
        for (Photo ph : all) if (p.photoIds.contains(ph.id)) out.add(ph);
        return out;
    }

    // ---- 저장 ----
    static File file(Context c) { return new File(c.getFilesDir(), "people.bin"); }

    static void load(Context c) {
        loaded = true;
        File f = file(c);
        if (!f.exists()) return;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (in.readInt() != 2) return; // 모델이 바뀌면 처음부터 다시 묶음
            nextId = in.readInt();
            int nn = in.readInt();
            for (int i = 0; i < nn; i++) names.put(in.readInt(), in.readUTF());
            int na = in.readInt();
            for (int i = 0; i < na; i++) assign.put(in.readLong(), in.readInt());
        } catch (Exception ignored) { }
    }

    static void save(Context c) {
        File tmp = new File(c.getFilesDir(), "people.tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            out.writeInt(2);
            out.writeInt(nextId);
            out.writeInt(names.size());
            for (Map.Entry<Integer, String> e : names.entrySet()) { out.writeInt(e.getKey()); out.writeUTF(e.getValue()); }
            out.writeInt(assign.size());
            for (Map.Entry<Long, Integer> e : assign.entrySet()) { out.writeLong(e.getKey()); out.writeInt(e.getValue()); }
        } catch (Exception e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(file(c));
    }
}
