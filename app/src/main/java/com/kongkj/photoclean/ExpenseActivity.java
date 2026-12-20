package com.kongkj.photoclean;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 영수증 보관함: 찍어 둔 영수증을 상호·날짜·금액으로 찾기. 고치기, 빼기, 경비 증빙 CSV 내보내기 */
public class ExpenseActivity extends Activity {
    static final int REQ_CSV = 61;
    Ui ui;
    TextView sub;
    final List<Object> rows = new ArrayList<>(); // String(월 제목) 또는 Photo
    final Map<String, Long> monthTotal = new LinkedHashMap<>();
    List<Photo> receipts = new ArrayList<>();
    BaseAdapter adapter;
    TextView empty;
    String query = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Store.ready()) { finish(); return; }
        ui = new Ui(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(10));
        LinearLayout head = ui.column();
        head.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(8));
        root.addView(head);
        ui.gradientTitle(head, "영수증 내보내기", 26);
        sub = ui.body(head, "");
        android.widget.EditText search = new android.widget.EditText(this);
        search.setHint("🔍  상호·금액으로 찾기");
        search.setHintTextColor(0xFF6B717D);
        search.setTextColor(Ui.TEXT);
        search.setSingleLine(true);
        search.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xFF12141A);
        g.setCornerRadius(ui.dp(16));
        g.setStroke(ui.dp(1), Ui.CARD_STROKE);
        search.setBackground(g);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence x, int a, int c, int d) { }
            @Override public void afterTextChanged(android.text.Editable x) { query = x.toString().trim(); load(); }
        });
        head.addView(search);
        TextView csv = ui.secondary(head, "📊  경비 증빙 엑셀로 내보내기 (CSV)");
        csv.setTextSize(14.5f);
        csv.setOnClickListener(v -> exportCsv());

        empty = ui.body(null, ScanService.phase == ScanService.ML
                ? "영수증을 찾는 중이에요. 분석이 끝나면 더 늘어나요."
                : "영수증 사진이 없어요.\n반품·AS·경비 청구에 쓸 영수증을 찍어 두면 여기에 자동으로 모여요.");
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(ui.dp(20), ui.dp(50), ui.dp(20), 0);
        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        adapter = new Adapter();
        lv.setAdapter(adapter);
        lv.setEmptyView(empty);
        root.addView(empty, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(lv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        ui.setContent(root);
        load();
    }

    String monthKey(long t) { return DateFormat.format("yyyy년 M월", t).toString(); }

    void load() {
        receipts = Docs.receipts(this);
        if (!query.isEmpty()) {
            String q = query.replace(",", "").replace(" ", "").toLowerCase(Locale.ROOT);
            List<Photo> l = new ArrayList<>();
            for (Photo p : receipts) {
                Docs.Info i = Docs.info(this, p);
                String hay = (i.shop + i.amount + (p.text == null ? "" : p.text)).replace(",", "").replace(" ", "").toLowerCase(Locale.ROOT);
                if (hay.contains(q)) l.add(p);
            }
            receipts = l;
        }
        rows.clear();
        monthTotal.clear();
        for (Photo p : receipts) {
            Docs.Info i = Docs.info(this, p);
            String m = monthKey(i.date);
            Long cur = monthTotal.get(m);
            if (cur == null) { rows.add(m); cur = 0L; }
            monthTotal.put(m, cur + 1);
            rows.add(p);
        }
        long year = 0, month = 0;
        Calendar now = Calendar.getInstance();
        for (Photo p : receipts) {
            Docs.Info i = Docs.info(this, p);
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(i.date);
            if (c.get(Calendar.YEAR) == now.get(Calendar.YEAR)) {
                year += i.amount;
                if (c.get(Calendar.MONTH) == now.get(Calendar.MONTH)) month += i.amount;
            }
        }
        sub.setText("영수증 " + receipts.size() + "장 · 내보내기 전에 상호·금액이 맞는지 확인해 주세요.\n누르면 고치기, 길게 누르면 사진 보기.");
        adapter.notifyDataSetChanged();
    }

    void edit(Photo p) {
        Docs.Info i = Docs.info(this, p);
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0);
        EditText shop = field(box, "상호", i.shop, InputType.TYPE_CLASS_TEXT);
        EditText amt = field(box, "금액 (원)", i.amount > 0 ? String.valueOf(i.amount) : "", InputType.TYPE_CLASS_NUMBER);
        EditText date = field(box, "날짜 (예: 2026-12-19)", new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(i.date),
                InputType.TYPE_CLASS_DATETIME);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("영수증 고치기")
                .setView(box)
                .setPositiveButton("저장", (d, w) -> {
                    i.shop = shop.getText().toString().trim();
                    try { i.amount = Long.parseLong(amt.getText().toString().replaceAll("[^0-9]", "")); } catch (Exception ignored) { }
                    try {
                        java.util.Date dt = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).parse(date.getText().toString().trim());
                        if (dt != null) i.date = dt.getTime() + 12 * 3600_000L;
                    } catch (Exception ignored) { }
                    Docs.save(this, p.id, i);
                    load();
                })
                .setNeutralButton("영수증 아님", (d, w) -> {
                    i.excluded = true;
                    Docs.save(this, p.id, i);
                    Toast.makeText(this, "영수증에서 뺐어요", Toast.LENGTH_SHORT).show();
                    load();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    EditText field(LinearLayout box, String label, String value, int type) {
        TextView l = ui.text(box, label, 12.5f, Ui.SUB);
        l.setPadding(0, ui.dp(8), 0, 0);
        EditText e = new EditText(this);
        e.setInputType(type);
        e.setText(value);
        box.addView(e);
        return e;
    }

    void exportCsv() {
        if (receipts.isEmpty()) {
            Toast.makeText(this, "내보낼 영수증이 없어요", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/csv");
        i.putExtra(Intent.EXTRA_TITLE, "사진싹_영수증_" + DateFormat.format("yyyyMMdd", System.currentTimeMillis()) + ".csv");
        startActivityForResult(i, REQ_CSV);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_CSV || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        StringBuilder sb = new StringBuilder("\uFEFF날짜,상호,금액,사진 파일,사진 폴더\n"); // 엑셀에서 한글 안 깨지게
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA);
        for (Photo p : receipts) {
            Docs.Info i = Docs.info(this, p);
            sb.append(f.format(i.date)).append(',').append(q(i.shop)).append(',').append(i.amount).append(',')
                    .append(q(p.name)).append(',').append(q(p.relPath)).append('\n');
        }
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, "영수증 " + receipts.size() + "장을 내보냈어요", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "내보내지 못했어요: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    static String q(String s) { return "\"" + (s == null ? "" : s.replace("\"", "\"\"")) + "\""; }

    class Adapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return rows.get(i) instanceof String ? 0 : 1; }

        @Override public View getView(int pos, View cv, ViewGroup parent) {
            Object r = rows.get(pos);
            if (r instanceof String) {
                LinearLayout h = cv instanceof LinearLayout ? (LinearLayout) cv : null;
                TextView a, b;
                if (h == null) {
                    h = new LinearLayout(ExpenseActivity.this);
                    h.setPadding(ui.dp(6), ui.dp(18), ui.dp(6), ui.dp(6));
                    a = ui.text(null, "", 16, Ui.TEXT);
                    a.setTypeface(Typeface.DEFAULT_BOLD);
                    b = ui.text(null, "", 16, Ui.ACC_L);
                    b.setTypeface(Typeface.DEFAULT_BOLD);
                    h.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    h.addView(b);
                } else {
                    a = (TextView) h.getChildAt(0);
                    b = (TextView) h.getChildAt(1);
                }
                a.setText((String) r);
                Long t = monthTotal.get(r);
                b.setText((t == null ? 0 : t) + "장");
                b.setTextColor(Ui.SUB);
                return h;
            }
            Photo p = (Photo) r;
            Docs.Info i = Docs.info(ExpenseActivity.this, p);
            LinearLayout row;
            ThumbView tv;
            TextView shop, info, amt;
            if (cv instanceof LinearLayout && ((LinearLayout) cv).getChildAt(0) instanceof ThumbView) {
                row = (LinearLayout) cv;
                tv = (ThumbView) row.getChildAt(0);
                LinearLayout mid = (LinearLayout) row.getChildAt(1);
                shop = (TextView) mid.getChildAt(0);
                info = (TextView) mid.getChildAt(1);
                amt = (TextView) row.getChildAt(2);
            } else {
                row = new LinearLayout(ExpenseActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
                row.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                tv = new ThumbView(ExpenseActivity.this);
                tv.showCheck = false;
                tv.setClickable(false);
                row.addView(tv, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)));
                LinearLayout mid = ui.column();
                mid.setPadding(ui.dp(12), 0, ui.dp(8), 0);
                shop = ui.text(mid, "", 15, Ui.TEXT);
                shop.setSingleLine(true);
                info = ui.text(mid, "", 12.5f, Ui.SUB);
                row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                amt = ui.text(null, "", 15.5f, Ui.TEXT);
                amt.setTypeface(Typeface.DEFAULT_BOLD);
                row.addView(amt);
            }
            tv.show(p);
            shop.setText(i.shop.isEmpty() ? "상호 모름" : i.shop);
            shop.setTextColor(i.shop.isEmpty() ? Ui.SUB : Ui.TEXT);
            info.setText(DateFormat.format("M월 d일", i.date) + (i.edited ? " · 고침" : ""));
            amt.setText(i.amount > 0 ? Docs.won(i.amount) : "금액 모름");
            amt.setTextColor(i.amount > 0 ? Ui.TEXT : Ui.DANGER);
            row.setOnClickListener(v -> edit(p));
            row.setOnLongClickListener(v -> {
                ViewerActivity.open(ExpenseActivity.this, receipts, receipts.indexOf(p));
                return true;
            });
            return row;
        }
    }
}
