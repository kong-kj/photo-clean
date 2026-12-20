package com.kongkj.photoclean;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 한 사람의 사진. 이름 붙이기, 다른 사람과 합치기, 잘못 묶인 사진 빼기 */
public class PersonActivity extends Activity {
    Ui ui;
    int id;
    People.Person person;
    List<Photo> photos = new ArrayList<>();
    final Set<Long> sel = new HashSet<>();
    BaseAdapter adapter;
    TextView name, sub, notBtn, trashBtn, allBtn;
    FaceView face;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getIntExtra("id", -1);
        if (!Store.ready() || People.get(id) == null) { finish(); return; }
        ui = new Ui(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(10));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(ui.dp(4), 0, ui.dp(4), ui.dp(8));
        face = new FaceView(this);
        head.addView(face, new LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)));
        LinearLayout info = ui.column();
        info.setPadding(ui.dp(12), 0, 0, 0);
        name = ui.text(info, "", 24, Ui.TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        sub = ui.text(info, "", 13.5f, Ui.SUB);
        head.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(head);

        LinearLayout btns = new LinearLayout(this);
        TextView rename = ui.pill("✏️ 이름 붙이기", false);
        TextView merge = ui.pill("🔗 합치기", false);
        rename.setTextSize(14.5f);
        merge.setTextSize(14.5f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, ui.dp(8), 0);
        btns.addView(rename, lp);
        btns.addView(merge, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(btns);
        LinearLayout btns2 = new LinearLayout(this);
        TextView send = ui.pill("📤 보내기", false);
        TextView album = ui.pill("🖼 갤러리 앨범", false);
        send.setTextSize(14.5f); album.setTextSize(14.5f);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp3.setMargins(0, ui.dp(8), ui.dp(8), ui.dp(10));
        btns2.addView(send, lp3);
        LinearLayout.LayoutParams lp4 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp4.setMargins(0, ui.dp(8), 0, ui.dp(10));
        btns2.addView(album, lp4);
        root.addView(btns2);
        send.setOnClickListener(v -> Share.send(this, chosen(), person.label()));
        TextView grow = ui.secondary(root, "📈  성장 기록 · 지난 해 오늘 · 콜라주");
        grow.setTextSize(14.5f);
        ((LinearLayout.LayoutParams) grow.getLayoutParams()).setMargins(0, 0, 0, ui.dp(10));
        grow.setOnClickListener(v -> startActivity(new Intent(this, GrowthActivity.class).putExtra("id", id)));
        album.setOnClickListener(v -> toGallery());
        rename.setOnClickListener(v -> askName());
        merge.setOnClickListener(v -> askMerge());

        GridView gv = new GridView(this);
        gv.setNumColumns(3);
        gv.setHorizontalSpacing(ui.dp(4));
        gv.setVerticalSpacing(ui.dp(4));
        gv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        adapter = new Adapter();
        gv.setAdapter(adapter);
        root.addView(gv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        allBtn = ui.pill("전체 선택", false);
        allBtn.setTextSize(14);
        LinearLayout.LayoutParams b0 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b0.setMargins(0, ui.dp(6), ui.dp(8), 0);
        bottom.addView(allBtn, b0);
        allBtn.setOnClickListener(v -> {
            if (sel.size() >= photos.size()) sel.clear();
            else for (Photo p : photos) sel.add(p.id);
            refresh();
        });
        notBtn = ui.pill("", true);
        trashBtn = ui.pill("🗑 휴지통", false);
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.7f);
        b1.setMargins(0, ui.dp(6), ui.dp(8), 0);
        bottom.addView(notBtn, b1);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b2.setMargins(0, ui.dp(6), 0, 0);
        bottom.addView(trashBtn, b2);
        root.addView(bottom);
        notBtn.setOnClickListener(v -> notThis());
        trashBtn.setOnClickListener(v -> Trash.request(this, chosenOnly(), () -> { sel.clear(); refresh(); }));
        ui.setContent(root);
        refresh();
    }

    void refresh() {
        person = People.get(id);
        if (person == null) { finish(); return; }
        photos = People.photosOf(Store.all, person);
        name.setText(person.label());
        name.setTextColor(person.name.isEmpty() ? Ui.SUB : Ui.TEXT);
        sub.setText(photos.size() + "장 · 누르면 크게 보기, 길게 누르면 고르기" + (sel.isEmpty() ? "" : "\n고른 " + sel.size() + "장만 보내거나 갤러리 앨범에 넣을 수 있어요"));
        face.show(person.cover());
        allBtn.setText(!photos.isEmpty() && sel.size() >= photos.size() ? "선택 해제" : "전체 선택");
        if (sel.isEmpty()) {
            notBtn.setText("길게 눌러 고르기");
            ui.styleButton(notBtn, true, false);
            trashBtn.setVisibility(View.GONE);
        } else {
            notBtn.setText(sel.size() + "장 이 사람 아님");
            ui.styleButton(notBtn, true, true);
            trashBtn.setVisibility(View.VISIBLE);
        }
        adapter.notifyDataSetChanged();
    }

    void askName() {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setText(person.name);
        e.setHint("예: 엄마, 아내, 민수");
        e.setSelection(e.getText().length());
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0);
        box.addView(e);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("이름 붙이기")
                .setView(box)
                .setPositiveButton("저장", (d, w) -> {
                    People.rename(this, id, e.getText().toString());
                    refresh();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    void askMerge() {
        List<People.Person> others = new ArrayList<>();
        for (People.Person p : People.list) if (p.id != id) others.add(p);
        if (others.isEmpty()) {
            Toast.makeText(this, "합칠 다른 사람이 없어요", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[others.size()];
        for (int i = 0; i < labels.length; i++) {
            People.Person p = others.get(i);
            labels[i] = p.label() + " (" + p.photoIds.size() + "장)";
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(person.label() + "와(과) 같은 사람")
                .setItems(labels, (d, w) -> {
                    People.Person o = others.get(w);
                    People.merge(this, id, o.id);
                    People.build(this, Store.all);
                    Toast.makeText(this, "합쳤어요", Toast.LENGTH_SHORT).show();
                    refresh();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    List<Photo> chosenOnly() {
        List<Photo> l = new ArrayList<>();
        for (Photo p : photos) if (sel.contains(p.id)) l.add(p);
        return l;
    }

    /** 고른 사진, 안 골랐으면 전부 */
    List<Photo> chosen() {
        if (sel.isEmpty()) return photos;
        List<Photo> l = new ArrayList<>();
        for (Photo p : photos) if (sel.contains(p.id)) l.add(p);
        return l;
    }

    /** 고른 사진(없으면 전부)을 갤러리의 '이름' 앨범으로 */
    void toGallery() {
        if (person.name.isEmpty()) {
            Toast.makeText(this, "앨범 이름으로 쓸 수 있게 먼저 이름을 붙여 주세요", Toast.LENGTH_LONG).show();
            askName();
            return;
        }
        List<Photo> l = new ArrayList<>();
        if (sel.isEmpty()) l.addAll(photos);
        else for (Photo p : photos) if (sel.contains(p.id)) l.add(p);
        GalleryAlbums.ask(this, l, person.name, true, () -> { sel.clear(); refresh(); });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (Trash.onResult(this, req, res)) return;
        GalleryAlbums.onResult(this, req, res);
    }

    void notThis() {
        if (sel.isEmpty()) return;
        People.notThis(this, id, new HashSet<>(sel));
        People.build(this, Store.all);
        Toast.makeText(this, sel.size() + "장을 뺐어요", Toast.LENGTH_SHORT).show();
        sel.clear();
        refresh();
    }

    class Adapter extends BaseAdapter {
        @Override public int getCount() { return photos.size(); }
        @Override public Object getItem(int i) { return photos.get(i); }
        @Override public long getItemId(int i) { return photos.get(i).id; }

        @Override public View getView(int i, View cv, ViewGroup parent) {
            ThumbView t = cv instanceof ThumbView ? (ThumbView) cv : new ThumbView(PersonActivity.this);
            Photo p = photos.get(i);
            t.selected = sel.contains(p.id);
            t.show(p);
            t.invalidate();
            t.showCheck = !sel.isEmpty();
            final int idx = i;
            t.setOnClickListener(v -> {
                if (sel.isEmpty()) { ViewerActivity.open(PersonActivity.this, photos, idx); return; }
                if (!sel.remove(p.id)) sel.add(p.id);
                refresh();
            });
            t.setOnLongClickListener(v -> { // 길게 누르면 고르기 시작
                if (!sel.remove(p.id)) sel.add(p.id);
                refresh();
                return true;
            });
            return t;
        }
    }
}
