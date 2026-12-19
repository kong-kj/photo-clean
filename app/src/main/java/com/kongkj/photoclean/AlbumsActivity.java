package com.kongkj.photoclean;

import android.app.Activity;
import android.content.Intent;
import android.location.Geocoder;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 앱 안 앨범 목록: 월별 / 장소별 (사진 파일은 그대로) */
public class AlbumsActivity extends Activity {
    Ui ui;
    String kind;
    final List<String> names = new ArrayList<>();
    final List<List<Photo>> groups = new ArrayList<>();
    BaseAdapter adapter;
    TextView sub;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Store.ready()) { finish(); return; }
        ui = new Ui(this);
        kind = getIntent().getStringExtra("kind");
        boolean place = "place".equals(kind);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(10));
        LinearLayout head = ui.column();
        head.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(10));
        root.addView(head);
        ui.gradientTitle(head, place ? "장소별" : "월별", 26);
        sub = ui.body(head, place ? "사진에 저장된 위치로 지역 이름을 찾는 중…" : "");

        GridView gv = new GridView(this);
        gv.setNumColumns(2);
        gv.setHorizontalSpacing(ui.dp(10));
        gv.setVerticalSpacing(ui.dp(10));
        gv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        adapter = new BaseAdapter() {
            @Override public int getCount() { return groups.size(); }
            @Override public Object getItem(int i) { return groups.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View cv, ViewGroup parent) {
                TileView t = cv instanceof TileView ? (TileView) cv : new TileView(AlbumsActivity.this);
                List<Photo> g = groups.get(i);
                t.set(names.get(i), g.size(), g.get(0));
                t.setOnClickListener(v -> open(AlbumsActivity.this, names.get(i), g));
                return t;
            }
        };
        gv.setAdapter(adapter);
        root.addView(gv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        ui.setContent(root);

        new Thread(() -> {
            LinkedHashMap<String, List<Photo>> m = new LinkedHashMap<>();
            int none = 0;
            Geocoder geo = place && Geocoder.isPresent() ? new Geocoder(this, Locale.KOREA) : null;
            for (Photo p : Store.all) {           // 최신순
                if (p.isScreenshot()) continue;
                String key;
                if (place) {
                    if (!p.hasLocation()) { none++; continue; }
                    key = OrganizeActivity.placeName(geo, p.lat, p.lon);
                } else {
                    key = DateFormat.format("yyyy년 M월", p.date).toString();
                }
                m.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
            }
            final int n = none;
            runOnUiThread(() -> {
                names.clear();
                groups.clear();
                List<Map.Entry<String, List<Photo>>> es = new ArrayList<>(m.entrySet());
                if (place) es.sort((x, y) -> y.getValue().size() - x.getValue().size());
                for (Map.Entry<String, List<Photo>> e : es) { names.add(e.getKey()); groups.add(e.getValue()); }
                String s = groups.size() + "개 앨범";
                if (place && n > 0) s += " · 위치 정보가 없는 사진 " + n + "장은 빠져요";
                if (place && groups.isEmpty()) s = "위치 정보가 있는 사진이 없어요. 카메라 설정에서 '위치 태그'를 켜면 다음 사진부터 생겨요.";
                sub.setText(s);
                adapter.notifyDataSetChanged();
            });
        }).start();
    }

    /** 사진 목록을 바로 보여주는 화면 열기 */
    public static void open(Activity a, String title, List<Photo> photos) {
        Store.temp = photos;
        a.startActivity(new Intent(a, GridActivity.class).putExtra("kind", "list").putExtra("title", title));
    }
}
