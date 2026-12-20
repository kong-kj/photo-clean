package com.kongkj.photoclean;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 사진 모아 보기: 문서(글자 검색) / 같이 찍은 사진 */
public class GridActivity extends Activity {
    Ui ui;
    String kind;
    List<Photo> base = new ArrayList<>(), shown = new ArrayList<>();
    BaseAdapter adapter;
    TextView sub, empty;
    String query = "";
    String folderName = "같이 찍은 사진";
    final java.util.Set<Long> sel = new java.util.HashSet<>();
    LinearLayout selBar;
    TextView delBtn;
    String docType = "";
    TextView receiptBtn;
    final List<TextView> chipViews = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Store.ready()) { finish(); return; }
        ui = new Ui(this);
        kind = getIntent().getStringExtra("kind");
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(10));
        LinearLayout head = ui.column();
        head.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(8));
        root.addView(head);

        if ("docs".equals(kind)) {
            ui.gradientTitle(head, "문서", 26);
            base = Store.docs;
        } else if ("list".equals(kind)) {
            folderName = getIntent().getStringExtra("title");
            ui.gradientTitle(head, folderName, 26);
            base = Store.temp;
        } else {
            Set<Integer> ids = new HashSet<>();
            int[] arr = getIntent().getIntArrayExtra("ids");
            if (arr != null) for (int i : arr) ids.add(i);
            StringBuilder names = new StringBuilder();
            for (int i : ids) {
                People.Person p = People.get(i);
                if (p == null) continue;
                if (names.length() > 0) names.append(" · ");
                names.append(p.label());
            }
            folderName = names.toString().replace(" · ", "·");
            ui.gradientTitle(head, "같이 찍은 사진", 26);
            ui.text(head, names.toString(), 15, Ui.ACC_L).setPadding(0, ui.dp(2), 0, 0);
            base = People.together(Store.all, ids);
        }
        sub = ui.body(head, "");

        if ("docs".equals(kind)) {
            EditText search = new EditText(this);
            search.setHint("🔍  사진 속 글자로 찾기 (예: 영수증, 계약)");
            search.setHintTextColor(0xFF6B717D);
            search.setTextColor(Ui.TEXT);
            search.setSingleLine(true);
            search.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF12141A);
            g.setCornerRadius(ui.dp(16));
            g.setStroke(ui.dp(1), Ui.CARD_STROKE);
            search.setBackground(g);
            search.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
                @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
                @Override public void afterTextChanged(Editable s) { query = s.toString().trim(); filter(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, ui.dp(4), 0, 0);
            head.addView(search, lp);

            // 종류: 전체 / 영수증 / 명함 / 서류
            LinearLayout chips = new LinearLayout(this);
            chips.setPadding(0, ui.dp(8), 0, 0);
            String[][] kinds = {{"전체", ""}, {"🧾 영수증", Docs.RECEIPT}, {"📇 명함", Docs.CARD}, {"📄 서류", Docs.DOC}};
            for (String[] k : kinds) {
                TextView c = ui.pill(k[0], k[1].isEmpty());
                c.setTextSize(13);
                c.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cl.setMargins(0, 0, ui.dp(5), 0);
                chips.addView(c, cl);
                chipViews.add(c);
                c.setOnClickListener(v -> {
                    docType = k[1];
                    for (int j = 0; j < chipViews.size(); j++) ui.styleButton(chipViews.get(j), kinds[j][1].equals(docType), true);
                    filter();
                });
            }
            head.addView(chips);
            receiptBtn = ui.secondary(head, "📊  경비 증빙 엑셀로 내보내기 (상호·금액 확인)");
            receiptBtn.setTextSize(14);
            receiptBtn.setVisibility(View.GONE);
            receiptBtn.setOnClickListener(v -> startActivity(new Intent(this, ExpenseActivity.class)));
        }

        if (!"docs".equals(kind)) {
            TextView send = ui.secondary(head, "📤  이 사진들 보내기");
            send.setTextSize(14.5f);
            send.setOnClickListener(v -> Share.send(this, shown, ""));
        }
        TextView pickAll = ui.secondary(head, "☑  전체 선택해서 지우기");
        pickAll.setTextSize(14.5f);
        pickAll.setOnClickListener(v -> { for (Photo p : shown) sel.add(p.id); updateSel(); });
        TextView album = ui.secondary(head, "🖼  갤러리에도 앨범 만들기");
        album.setTextSize(14.5f);
        album.setOnClickListener(v -> {
            if (base.isEmpty()) return;
            if ("docs".equals(kind)) GalleryAlbums.ask(this, base, "문서", false, this::filter);
            else GalleryAlbums.ask(this, base, folderName, true, this::filter);
        });

        empty = ui.body(null, "docs".equals(kind)
                ? (ScanService.phase == ScanService.ML ? "문서를 찾는 중이에요. 조금만 기다려 주세요." : "문서 사진이 없어요.")
                : "이 사람들이 같이 나온 사진이 없어요.");
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(ui.dp(20), ui.dp(50), ui.dp(20), 0);
        GridView gv = new GridView(this);
        gv.setNumColumns(3);
        gv.setHorizontalSpacing(ui.dp(4));
        gv.setVerticalSpacing(ui.dp(4));
        gv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        adapter = new Adapter();
        gv.setAdapter(adapter);
        gv.setEmptyView(empty);
        root.addView(empty, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(gv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // 고르기 막대: 사진을 길게 누르면 나타남
        selBar = new LinearLayout(this);
        selBar.setPadding(0, ui.dp(8), 0, 0);
        TextView cancel = ui.pill("선택 해제", false);
        TextView allSel = ui.pill("전체 선택", false);
        allSel.setTextSize(14);
        LinearLayout.LayoutParams l0 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l0.setMargins(0, 0, ui.dp(8), 0);
        selBar.addView(allSel, l0);
        allSel.setOnClickListener(v -> { for (Photo p : shown) sel.add(p.id); updateSel(); });
        delBtn = ui.pill("🗑 휴지통으로", true);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l1.setMargins(0, 0, ui.dp(8), 0);
        selBar.addView(cancel, l1);
        selBar.addView(delBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f));
        selBar.setVisibility(View.GONE);
        root.addView(selBar);
        cancel.setTextSize(14);
        cancel.setOnClickListener(v -> { sel.clear(); updateSel(); });
        delBtn.setOnClickListener(v -> {
            List<Photo> l = new ArrayList<>();
            for (Photo p : shown) if (sel.contains(p.id)) l.add(p);
            Trash.request(this, l, () -> {
                List<Photo> nb = new ArrayList<>();
                for (Photo p : base) if (!Trash.wasDeleted(p.id)) nb.add(p);
                base = nb;
                sel.clear();
                updateSel();
                filter();
            });
        });
        ui.setContent(root);
        filter();
    }

    void filter() {
        if (receiptBtn != null) receiptBtn.setVisibility(Docs.RECEIPT.equals(docType) ? View.VISIBLE : View.GONE);
        List<Photo> src = base;
        if (!docType.isEmpty()) {
            src = new ArrayList<>();
            for (Photo p : base) if (docType.equals(Docs.info(this, p).type)) src.add(p);
        }
        if (query.isEmpty()) shown = src;
        else {
            String q = query.toLowerCase(Locale.ROOT).replace(" ", "");
            List<Photo> l = new ArrayList<>();
            for (Photo p : src) {
                if (p.text != null && p.text.toLowerCase(Locale.ROOT).replaceAll("\\s", "").contains(q)) l.add(p);
            }
            shown = l;
        }
        String s = shown.size() + "장";
        if (!query.isEmpty()) s += " ('" + query + "' 들어간 문서)";
        s += " · 누르면 크게 보기, 길게 누르면 골라서 지우기";
        sub.setText(s);
        adapter.notifyDataSetChanged();
    }

    void updateSel() {
        selBar.setVisibility(sel.isEmpty() ? View.GONE : View.VISIBLE);
        long b = 0;
        for (Photo p : shown) if (sel.contains(p.id)) b += p.size;
        delBtn.setText("🗑 " + sel.size() + "장 · " + Store.size(b));
        adapter.notifyDataSetChanged();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (Trash.onResult(this, req, res)) return;
        GalleryAlbums.onResult(this, req, res);
    }

    class Adapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return shown.get(i).id; }

        @Override public View getView(int i, View cv, ViewGroup parent) {
            ThumbView t = cv instanceof ThumbView ? (ThumbView) cv : new ThumbView(GridActivity.this);
            Photo p = shown.get(i);
            t.showCheck = !sel.isEmpty();
            t.selected = sel.contains(p.id);
            t.show(p);
            t.invalidate();
            t.setOnClickListener(v -> {
                if (sel.isEmpty()) ViewerActivity.open(GridActivity.this, shown, i);
                else { if (!sel.remove(p.id)) sel.add(p.id); updateSel(); }
            });
            t.setOnLongClickListener(v -> { if (!sel.remove(p.id)) sel.add(p.id); updateSel(); return true; });
            return t;
        }
    }
}
