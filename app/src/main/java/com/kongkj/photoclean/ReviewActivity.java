package com.kongkj.photoclean;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.IntentSender;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 종류별 사진을 보여주고 골라서 휴지통으로 */
public class ReviewActivity extends Activity {
    static final int REQ_TRASH = 42;

    Ui ui;
    String kind;
    final Set<Long> sel = new HashSet<>();
    List<List<Photo>> groups = Collections.emptyList();
    List<Photo> list = Collections.emptyList();
    BaseAdapter adapter;
    TextView sub, delBtn, allBtn, empty;

    boolean isGroup() { return Store.DUP.equals(kind) || Store.SIMILAR.equals(kind) || Store.VDUP.equals(kind); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Store.ready()) { finish(); return; }
        kind = getIntent().getStringExtra("kind");
        ui = new Ui(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(10));

        LinearLayout head = ui.column();
        head.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(8));
        root.addView(head);
        ui.gradientTitle(head, title(), 26);
        sub = ui.body(head, "");

        if (Store.BLURRY.equals(kind) || Store.DARK.equals(kind)) addThreshold(head);
        if (Store.MEMO.equals(kind)) {
            TextView keepBtn = ui.secondary(head, "📌  고른 사진은 계속 보관 (임시 사진에서 빼기)");
            keepBtn.setTextSize(14);
            keepBtn.setOnClickListener(v -> {
                if (sel.isEmpty()) { Toast.makeText(this, "보관할 사진을 먼저 골라 주세요", Toast.LENGTH_SHORT).show(); return; }
                Store.keepTemp.addAll(sel);
                Store.keepTempSave(this);
                Toast.makeText(this, sel.size() + "장을 보관했어요. 다시 임시 사진으로 잡지 않아요", Toast.LENGTH_SHORT).show();
                sel.clear();
                Store.rebuild();
                load(false);
            });
        }

        empty = ui.body(null, "정리할 사진이 없어요 👍");
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, ui.dp(60), 0, 0);

        AbsListView view;
        if (isGroup()) {
            ListView lv = new ListView(this);
            lv.setDivider(null);
            adapter = new GroupAdapter();
            lv.setAdapter(adapter);
            view = lv;
        } else {
            GridView gv = new GridView(this);
            gv.setNumColumns(3);
            gv.setHorizontalSpacing(ui.dp(4));
            gv.setVerticalSpacing(ui.dp(4));
            adapter = new GridAdapter();
            gv.setAdapter(adapter);
            view = gv;
        }
        view.setEmptyView(empty);
        view.setSelector(new android.graphics.drawable.ColorDrawable(0));
        root.addView(empty, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setPadding(0, ui.dp(8), 0, 0);
        allBtn = ui.pill("모두 선택", false);
        allBtn.setOnClickListener(v -> toggleAll());
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.setMargins(0, 0, ui.dp(8), 0);
        bottom.addView(allBtn, lp1);
        delBtn = ui.pill("휴지통으로", true);
        delBtn.setOnClickListener(v -> trash());
        bottom.addView(delBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f));
        root.addView(bottom);

        ui.setContent(root);
        load(true);
    }

    String title() {
        switch (kind) {
            case Store.DUP: return "똑같은 사진";
            case Store.SIMILAR: return "비슷한 사진";
            case Store.BLURRY: return "흐린 사진";
            case Store.DARK: return "어두운 사진";
            case Store.SHOTS: return "스크린샷";
            case Store.SENSITIVE: return "개인정보가 보이는 사진";
            case Store.MEMO: return "임시 사진";
            case Store.VBIG: return "큰 동영상";
            case Store.VSHORT: return "짧은 동영상";
            case Store.VDUP: return "똑같은 동영상";
            default: return "메신저·다운로드 사진";
        }
    }

    void load(boolean preselect) {
        switch (kind) {
            case Store.DUP: groups = Store.dup; break;
            case Store.SIMILAR: groups = Store.similar; break;
            case Store.BLURRY: list = Store.blurry; break;
            case Store.DARK: list = Store.dark; break;
            case Store.SHOTS: list = Store.shots; break;
            case Store.SENSITIVE: list = Store.sensitive; break;
            case Store.MEMO: list = Store.memo; break;
            case Store.VBIG: list = Store.vBig; break;
            case Store.VSHORT: list = Store.vShort; break;
            case Store.VDUP: groups = Store.vDup; break;
            default: list = Store.messenger; break;
        }
        Set<Long> exist = new HashSet<>();
        for (Photo p : photos()) exist.add(p.id);
        sel.retainAll(exist);
        if (preselect && isGroup()) {
            // 남김 추천을 뺀 나머지를 미리 골라 둠
            for (List<Photo> g : groups) for (Photo p : g) if (!Store.keep.contains(p.id)) sel.add(p.id);
        }
        if (preselect && Store.MEMO.equals(kind)) { // 일주일(판매용은 한 달) 지난 임시 사진은 미리 골라 둠
            long now = System.currentTimeMillis();
            for (Photo p : list) {
                long age = "판매용".equals(Store.memoKind.get(p.id)) ? 30L : 7L;
                if (p.date < now - age * 86400_000L) sel.add(p.id);
            }
        }
        if (Store.SENSITIVE.equals(kind)) {
            sub.setText(list.size() + "장. 주민등록번호·카드번호·계좌번호·신분증이 보이는 사진이에요. 필요 없는 건 지우고, 보낼 때는 '안전하게 보내기'로 번호를 가려 보내세요.");
        } else if (Store.MEMO.equals(kind)) {
            sub.setText(list.size() + "장. 중고 판매용 물건 사진, 가격표 같은 확인용 사진, 주차·택배 송장·와이파이처럼 잠깐 쓰려고 찍은 사진이에요. "
                    + "일주일(판매용은 한 달) 지난 사진은 미리 골라 뒀어요. 계속 둘 사진은 골라서 '보관'을 누르세요.");
        } else if (Store.VBIG.equals(kind) || Store.VSHORT.equals(kind)) {
            sub.setText(list.size() + "개 · " + Store.size(Store.bytes(list)) + ". 누르면 재생, 오른쪽 위 동그라미를 누르면 고르기.");
        } else if (Store.VDUP.equals(kind)) {
            sub.setText(groups.size() + "묶음. 크기와 길이가 똑같은 동영상이에요. 가장 먼저 찍힌 것만 남기고 나머지를 골라 뒀어요.");
        } else if (isGroup()) {
            sub.setText(groups.size() + "묶음, " + Store.count(groups) + "장. 묶음마다 제일 좋은 사진에 '남김 추천'을 붙이고 나머지를 골라 뒀어요. 사진을 누르면 선택/해제, 길게 누르면 크게 봐요.");
        } else {
            sub.setText(list.size() + "장 · " + Store.size(Store.bytes(list)) + ". 오른쪽 위 동그라미를 눌러 지울 사진을 골라 주세요. 사진을 누르면 크게 봐요.");
        }
        adapter.notifyDataSetChanged();
        updateBottom();
    }

    List<Photo> photos() {
        if (!isGroup()) return list;
        List<Photo> l = new ArrayList<>();
        for (List<Photo> g : groups) l.addAll(g);
        return l;
    }

    @Override protected void onResume() {
        super.onResume();
        if (adapter != null) { adapter.notifyDataSetChanged(); updateBottom(); }
    }

    void updateBottom() {
        long bytes = 0;
        for (Photo p : photos()) if (sel.contains(p.id)) bytes += p.size;
        if (sel.isEmpty()) {
            delBtn.setText("휴지통으로");
            ui.styleButton(delBtn, true, false);
        } else {
            delBtn.setText(sel.size() + "장 휴지통으로 · " + Store.size(bytes));
            ui.styleButton(delBtn, true, true);
        }
        List<Photo> all = photos();
        allBtn.setText(!all.isEmpty() && sel.size() >= all.size() ? "선택 해제" : "모두 선택");
    }

    void toggleAll() {
        List<Photo> all = photos();
        if (!all.isEmpty() && sel.size() >= all.size()) sel.clear();
        else {
            sel.clear();
            for (Photo p : all) sel.add(p.id);
        }
        adapter.notifyDataSetChanged();
        updateBottom();
    }

    void addThreshold(LinearLayout parent) {
        boolean blur = Store.BLURRY.equals(kind);
        int min = 5, max = blur ? 200 : 80;
        TextView label = ui.text(parent, "", 13.5f, Ui.ACC_L);
        label.setPadding(0, ui.dp(4), 0, 0);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        int cur = blur ? Store.blurTh : Store.darkTh;
        s.setProgress(cur - min);
        s.setProgressTintList(ColorStateList.valueOf(Ui.ACC_L));
        s.setThumbTintList(ColorStateList.valueOf(Ui.ACC_L));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.TRACK));
        Runnable txt = () -> label.setText("고르는 기준 " + (s.getProgress() + min) + "  (오른쪽으로 갈수록 더 많이 골라요)");
        txt.run();
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int p, boolean u) { txt.run(); }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                int v = bar.getProgress() + min;
                if (blur) Store.blurTh = v; else Store.darkTh = v;
                Store.savePrefs(ReviewActivity.this);
                Store.rebuild();
                load(false);
            }
        });
        parent.addView(s);
    }

    ThumbView thumb(Photo p) {
        ThumbView t = new ThumbView(this);
        bind(t, p);
        return t;
    }

    void bind(ThumbView t, Photo p) {
        t.selected = sel.contains(p.id);
        t.keep = isGroup() && Store.keep.contains(p.id);
        t.note = p.isVideo ? "▶ " + Videos.time(p.duration)
                : Store.MEMO.equals(kind) ? "▶ " + Store.memoKind.get(p.id)
                : (p.eyesClosed() ? "눈 감음" : null);
        t.show(p);
        t.invalidate();
        t.setOnClickListener(v -> {
            if (t.hitCheck()) { // 동그라미를 누르면 고르기
                if (sel.contains(p.id)) sel.remove(p.id); else sel.add(p.id);
                t.selected = sel.contains(p.id);
                t.invalidate();
                updateBottom();
            } else if (p.isVideo) { // 동영상은 재생
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(p.uri(), "video/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { startActivity(i); } catch (Exception e) { Toast.makeText(this, "재생할 앱이 없어요", Toast.LENGTH_SHORT).show(); }
            } else { // 사진을 누르면 크게 보기 (거기서도 고를 수 있음)
                List<Photo> all = photos();
                ViewerActivity.openPick(this, all, all.indexOf(p), sel);
            }
        });
        t.setOnLongClickListener(v -> {
            if (sel.contains(p.id)) sel.remove(p.id); else sel.add(p.id);
            t.selected = sel.contains(p.id);
            t.invalidate();
            updateBottom();
            return true;
        });
    }

    // 한 번에 너무 많이 보내면 안드로이드가 거절해서 나눠 보냄
    static final int BATCH = 500;
    final List<List<Photo>> queue = new ArrayList<>();
    int doneCount;
    long doneBytes;

    void trash() {
        if (sel.isEmpty()) return;
        queue.clear();
        doneCount = 0;
        doneBytes = 0;
        List<Photo> cur = new ArrayList<>();
        for (Photo p : photos()) {
            if (!sel.contains(p.id)) continue;
            cur.add(p);
            if (cur.size() >= BATCH) { queue.add(cur); cur = new ArrayList<>(); }
        }
        if (!cur.isEmpty()) queue.add(cur);
        nextBatch();
    }

    void nextBatch() {
        if (queue.isEmpty()) { finishTrash(); return; }
        List<Photo> batch = queue.get(0);
        List<Uri> uris = new ArrayList<>();
        for (Photo p : batch) uris.add(p.uri());
        try {
            PendingIntent pi = MediaStore.createTrashRequest(getContentResolver(), uris, true);
            startIntentSenderForResult(pi.getIntentSender(), REQ_TRASH, null, 0, 0, 0);
        } catch (IntentSender.SendIntentException | RuntimeException e) {
            queue.clear();
            Toast.makeText(this, "휴지통으로 보내지 못했어요: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finishTrash();
        }
    }

    void finishTrash() {
        if (doneCount > 0) {
            Toast.makeText(this, doneCount + "장을 휴지통으로 보냈어요 (" + Store.size(doneBytes) + ")", Toast.LENGTH_LONG).show();
        }
        load(false);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_TRASH || queue.isEmpty()) return;
        List<Photo> batch = queue.remove(0);
        if (res == RESULT_OK) {
            List<Long> ids = new ArrayList<>();
            for (Photo p : batch) { ids.add(p.id); doneBytes += p.size; }
            doneCount += ids.size();
            Store.remove(ids);
            People.build(this, Store.all);
            sel.removeAll(ids);
            if (!queue.isEmpty()) {
                Toast.makeText(this, "나머지 사진도 이어서 보낼게요 (" + queue.size() + "번 남음)", Toast.LENGTH_SHORT).show();
            }
            nextBatch();
        } else {
            queue.clear();
            finishTrash();
        }
    }

    class GridAdapter extends BaseAdapter {
        @Override public int getCount() { return list.size(); }
        @Override public Object getItem(int i) { return list.get(i); }
        @Override public long getItemId(int i) { return list.get(i).id; }
        @Override public View getView(int i, View cv, ViewGroup parent) {
            ThumbView t = cv instanceof ThumbView ? (ThumbView) cv : new ThumbView(ReviewActivity.this);
            bind(t, list.get(i));
            return t;
        }
    }

    class GroupAdapter extends BaseAdapter {
        @Override public int getCount() { return groups.size(); }
        @Override public Object getItem(int i) { return groups.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View cv, ViewGroup parent) {
            List<Photo> g = groups.get(i);
            LinearLayout box = ui.column();
            box.setBackground(ui.cardBg());
            box.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12));
            LinearLayout wrap = ui.column();
            wrap.setPadding(0, 0, 0, ui.dp(10));
            wrap.addView(box);

            ui.text(box, g.size() + "장 · " + DateFormat.format("yyyy년 M월 d일 a h:mm", g.get(0).date)
                    + " · " + folders(g), 13, Ui.SUB).setPadding(0, 0, 0, ui.dp(8));
            HorizontalScrollView hs = new HorizontalScrollView(ReviewActivity.this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout line = new LinearLayout(ReviewActivity.this);
            int s = ui.dp(112);
            for (Photo p : g) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
                lp.setMargins(0, 0, ui.dp(6), 0);
                line.addView(thumb(p), lp);
            }
            hs.addView(line);
            box.addView(hs);
            return wrap;
        }

        String folders(List<Photo> g) {
            Set<String> f = new java.util.LinkedHashSet<>();
            for (Photo p : g) f.add(p.bucket.isEmpty() ? "폴더 없음" : p.bucket);
            return String.join(", ", f);
        }
    }
}
