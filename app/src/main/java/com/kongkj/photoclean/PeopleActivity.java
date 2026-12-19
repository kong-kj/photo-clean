package com.kongkj.photoclean;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 인물 목록. '같이 찍은 사진 찾기'를 누르면 여러 명을 골라 함께 나온 사진을 봄 */
public class PeopleActivity extends Activity {
    Ui ui;
    boolean pick;
    final Set<Integer> picked = new HashSet<>();
    List<People.Person> list = new ArrayList<>();
    BaseAdapter adapter;
    TextView sub, pickBtn, goBtn, empty;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Store.ready()) { finish(); return; }
        ui = new Ui(this);
        pick = getIntent().getBooleanExtra("pick", false);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(10));
        LinearLayout head = ui.column();
        head.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(6));
        root.addView(head);
        ui.gradientTitle(head, "인물", 26);
        sub = ui.body(head, "");
        pickBtn = ui.secondary(head, "");
        pickBtn.setOnClickListener(v -> { pick = !pick; picked.clear(); refresh(); });

        empty = ui.body(null, "");
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(ui.dp(20), ui.dp(50), ui.dp(20), 0);
        GridView gv = new GridView(this);
        gv.setNumColumns(3);
        gv.setVerticalSpacing(ui.dp(10));
        gv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        adapter = new Adapter();
        gv.setAdapter(adapter);
        gv.setEmptyView(empty);
        root.addView(empty, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(gv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        goBtn = ui.primary(root, "");
        goBtn.setOnClickListener(v -> {
            if (picked.size() < 2) return;
            int[] ids = new int[picked.size()];
            int i = 0;
            for (int id : picked) ids[i++] = id;
            startActivity(new Intent(this, GridActivity.class).putExtra("kind", "together").putExtra("ids", ids));
        });
        ui.setContent(root);
    }

    @Override protected void onResume() {
        super.onResume();
        ScanService.listener = this::refresh;
        refresh();
    }

    @Override protected void onPause() {
        super.onPause();
        if (ScanService.listener != null) ScanService.listener = null;
    }

    void refresh() {
        list = new ArrayList<>(People.list);
        String s = list.size() + "명";
        if (ScanService.phase == ScanService.ML) s += " · 얼굴 분석 중이라 더 늘어나요 (" + ScanService.done + "/" + ScanService.total + ")";
        s += pick ? "\n같이 나온 사진을 볼 사람을 2명 이상 골라 주세요." : "\n사람을 누르면 사진을 보고 이름을 붙일 수 있어요.";
        sub.setText(s);
        empty.setText(ScanService.phase == ScanService.ML
                ? "얼굴을 분석하고 있어요. 조금만 기다려 주세요."
                : "같은 사람이 3장 이상 나온 사진이 아직 없어요.");
        pickBtn.setText(pick ? "고르기 그만" : "👥  같이 찍은 사진 찾기");
        goBtn.setVisibility(pick ? View.VISIBLE : View.GONE);
        goBtn.setText(picked.size() < 2 ? "2명 이상 골라 주세요" : picked.size() + "명이 같이 나온 사진 보기");
        ui.styleButton(goBtn, true, picked.size() >= 2);
        adapter.notifyDataSetChanged();
    }

    class Adapter extends BaseAdapter {
        @Override public int getCount() { return list.size(); }
        @Override public Object getItem(int i) { return list.get(i); }
        @Override public long getItemId(int i) { return list.get(i).id; }

        @Override public View getView(int i, View cv, ViewGroup parent) {
            LinearLayout cell;
            FaceView fv;
            TextView name, cnt;
            if (cv instanceof LinearLayout) {
                cell = (LinearLayout) cv;
                fv = (FaceView) cell.getChildAt(0);
                name = (TextView) cell.getChildAt(1);
                cnt = (TextView) cell.getChildAt(2);
            } else {
                cell = ui.column();
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
                fv = new FaceView(PeopleActivity.this);
                cell.addView(fv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                name = ui.text(cell, "", 14.5f, Ui.TEXT);
                name.setTypeface(Typeface.DEFAULT_BOLD);
                name.setGravity(Gravity.CENTER);
                name.setSingleLine(true);
                cnt = ui.text(cell, "", 12.5f, Ui.SUB);
                cnt.setGravity(Gravity.CENTER);
            }
            People.Person p = list.get(i);
            fv.selected = pick && picked.contains(p.id);
            fv.show(p.cover());
            name.setText(p.label());
            name.setTextColor(p.name.isEmpty() ? Ui.SUB : Ui.TEXT);
            cnt.setText(p.photoIds.size() + "장");
            cell.setOnClickListener(v -> {
                if (pick) {
                    if (!picked.remove(p.id)) picked.add(p.id);
                    refresh();
                } else {
                    startActivity(new Intent(PeopleActivity.this, PersonActivity.class).putExtra("id", p.id));
                }
            });
            return cell;
        }
    }
}
