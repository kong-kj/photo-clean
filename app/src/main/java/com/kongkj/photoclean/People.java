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
    /** 같은 사람으로 붙일 기준 (사람 평균 얼굴과의 코사인 유사도). 엄격하게 해서 섞이지 않게 */
    static final float SAME = 0.47f;
    /** 두 사람의 평균 얼굴이 이만큼 닮으면 같은 사람으로 합침 (나뉜 것 다시 합치기) */
    static final float MERGE = 0.56f;
    /** 그 사람의 실제 얼굴 중 가장 닮은 몇 장의 평균이 이 이상이어야 같은 사람 */
    static final float MEMBER = 0.5f;
    /** 이보다 작은 얼굴(사진 폭 대비)은 묶을 때 안 씀 */
    static final float MIN_FACE = 0.05f;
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
                float[] bx = f.box();
                if (bx[2] - bx[0] < MIN_FACE) continue; // 작은 얼굴은 빼고
                Integer pid = assign.get(f.key());
                if (pid == null) fresh.add(f);
                else if (pid >= 0) person(pid).add(f);
            }
        }
        // 새 얼굴: 평균 얼굴이 닮은 후보 중, 실제 얼굴 여러 장과도 닮은 사람에게만 붙임.
        // (사람이 많이 모이면 평균 얼굴이 흐려져 아무나 끌어당기는 문제를 막음)
        List<Person> pool = new ArrayList<>(byId.values());
        for (Face f : fresh) {
            float[] e = f.emb();
            Person best = null;
            float bs = -1;
            for (Person p : pool) {
                float s = p.sim(e);
                if (s < SAME) continue;
                float m = memberSim(p, e);
                if (m < MEMBER) continue;
                if (m > bs) { bs = m; best = p; }
            }
            if (best == null) {
                best = person(nextId++);
                pool.add(best);
            }
            best.add(f);
            assign.put(f.key(), best.id);
        }
        mergeSimilar();
        if (pendingNames != null) { carryNames(); pendingNames = null; pendingAssign = null; }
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

    /** 평균 얼굴이 아주 닮은 사람끼리 합침 (이름이 서로 다르면 안 합침) */
    static void mergeSimilar() {
        List<Person> ps = new ArrayList<>();
        for (Person p : byId.values()) if (p.faces.size() >= 2) ps.add(p);
        ps.sort((a, b) -> b.faces.size() - a.faces.size());
        boolean changed = true;
        while (changed) {
            changed = false;
            outer:
            for (int i = 0; i < ps.size(); i++) {
                Person a = ps.get(i);
                for (int j = i + 1; j < ps.size(); j++) {
                    Person b = ps.get(j);
                    if (!a.name.isEmpty() && !b.name.isEmpty() && !a.name.equals(b.name)) continue;
                    if (centroidSim(a, b) < MERGE || !sameFaces(a, b)) continue;
                    for (Face f : b.faces) { a.add(f); assign.put(f.key(), a.id); }
                    if (a.name.isEmpty() && !b.name.isEmpty()) { a.name = b.name; names.put(a.id, b.name); }
                    names.remove(b.id);
                    byId.remove(b.id);
                    ps.remove(j);
                    changed = true;
                    break outer;
                }
            }
        }
    }

    /** 그 사람 얼굴들 중 가장 닮은 3장의 평균 유사도 (얼굴이 많으면 최근 80장만 봄) */
    static float memberSim(Person p, float[] e) {
        float t1 = -1, t2 = -1, t3 = -1;
        int n = p.faces.size(), from = Math.max(0, n - 80);
        for (int k = from; k < n; k++) {
            float[] m = p.faces.get(k).emb();
            float d = 0;
            for (int i = 0; i < e.length; i++) d += e[i] * m[i];
            if (d > t1) { t3 = t2; t2 = t1; t1 = d; }
            else if (d > t2) { t3 = t2; t2 = d; }
            else if (d > t3) t3 = d;
        }
        int c = Math.min(3, n - from);
        if (c == 1) return t1;
        if (c == 2) return (t1 + t2) / 2;
        return (t1 + t2 + t3) / 3;
    }

    /** b의 얼굴 대부분이 a의 얼굴들과도 닮았는지 (합치기 전 확인) */
    static boolean sameFaces(Person a, Person b) {
        int ok = 0, n = 0;
        for (int k = 0; k < b.faces.size() && n < 30; k++, n++) if (memberSim(a, b.faces.get(k).emb()) >= MEMBER) ok++;
        return n > 0 && ok * 10 >= n * 6; // 60% 이상
    }

    static float centroidSim(Person a, Person b) {
        if (a.norm == 0 || b.norm == 0) return -1;
        float d = 0;
        for (int i = 0; i < a.sum.length; i++) d += a.sum[i] * b.sum[i];
        return d / (a.norm * b.norm);
    }

    // 묶는 방식을 바꿔 처음부터 다시 묶을 때, 예전에 붙인 이름을 새 사람에게 옮김
    static Map<Long, Integer> pendingAssign;
    static Map<Integer, String> pendingNames;

    static void carryNames() {
        for (Map.Entry<Integer, String> e : pendingNames.entrySet()) {
            Map<Integer, Integer> votes = new HashMap<>();
            int total = 0;
            for (Map.Entry<Long, Integer> a : pendingAssign.entrySet()) {
                if (!a.getValue().equals(e.getKey())) continue;
                total++;
                Integer now = assign.get(a.getKey());
                if (now != null && now >= 0) votes.merge(now, 1, Integer::sum);
            }
            int bestId = -1, bestV = 0;
            for (Map.Entry<Integer, Integer> v : votes.entrySet()) if (v.getValue() > bestV) { bestV = v.getValue(); bestId = v.getKey(); }
            Person p = byId.get(bestId);
            if (p != null && p.name.isEmpty() && bestV * 2 >= Math.max(1, total)) {
                p.name = e.getValue();
                names.put(p.id, e.getValue());
            }
        }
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
            int ver = in.readInt();
            if (ver < 2 || ver > 4) return;
            int nid = in.readInt();
            Map<Integer, String> nm = new HashMap<>();
            int nn = in.readInt();
            for (int i = 0; i < nn; i++) nm.put(in.readInt(), in.readUTF());
            Map<Long, Integer> as = new HashMap<>();
            int na = in.readInt();
            for (int i = 0; i < na; i++) as.put(in.readLong(), in.readInt());
            if (ver == 4) {
                nextId = nid; names.putAll(nm); assign.putAll(as);
            } else {
                // 묶는 방식이 바뀌어 처음부터 다시 묶음. "이 사람 아님"과 이름은 이어받음
                nextId = nid;
                for (Map.Entry<Long, Integer> e : as.entrySet()) if (e.getValue() < 0) assign.put(e.getKey(), -1);
                pendingAssign = as;
                pendingNames = nm;
            }
        } catch (Exception ignored) { }
    }

    static void save(Context c) {
        File tmp = new File(c.getFilesDir(), "people.tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            out.writeInt(4);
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
