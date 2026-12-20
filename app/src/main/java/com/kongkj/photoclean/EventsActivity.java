package com.kongkj.photoclean;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.location.Geocoder;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** 모임·여행 목록 → 누르면 사람별로 사진 보내기 */
public class EventsActivity extends Activity {
    static Events.Event current;
    Ui ui;
    List<Events.Event> events = new ArrayList<>();
    BaseAdapter adapter;
    TextView sub;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Store.ready()) { finish(); return; }
        ui = new Ui(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(10));
        LinearLayout head = ui.column();
        head.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(8));
        root.addView(head);
        ui.gradientTitle(head, "모임·여행", 26);
        sub = ui.body(head, "✈️ 여행: 평소 찍는 곳에서 40km 넘게 떨어진 곳에서 찍은 사진\n👥 모임: 짧은 시간에 몰아 찍고 사람이 여럿 나온 사진\n누르면 사람별로 나눠서 보낼 수 있어요.");
        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        adapter = new Adapter();
        lv.setAdapter(adapter);
        TextView empty = ui.body(null, "아직 여행이나 모임으로 묶을 사진이 없어요.\n여행은 사진에 위치 정보가 있어야 찾을 수 있어요.");
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(ui.dp(20), ui.dp(50), ui.dp(20), 0);
        lv.setEmptyView(empty);
        root.addView(empty, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(lv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        ui.setContent(root);

        events = Events.build(Store.all);
        adapter.notifyDataSetChanged();
        new Thread(() -> { // 장소 이름은 천천히 채움
            Geocoder geo = Geocoder.isPresent() ? new Geocoder(this, Locale.KOREA) : null;
            for (Events.Event e : new ArrayList<>(events)) {
                for (Photo p : e.photos) {
                    if (p.hasLocation()) { e.place = OrganizeActivity.placeName(geo, p.lat, p.lon); break; }
                }
                runOnUiThread(adapter::notifyDataSetChanged);
            }
        }).start();
    }

    static String title(Events.Event e) {
        Calendar a = Calendar.getInstance(), z = Calendar.getInstance(), now = Calendar.getInstance();
        a.setTimeInMillis(e.start());
        z.setTimeInMillis(e.end());
        String y = a.get(Calendar.YEAR) == now.get(Calendar.YEAR) ? "" : a.get(Calendar.YEAR) + "년 ";
        if (a.get(Calendar.DAY_OF_YEAR) == z.get(Calendar.DAY_OF_YEAR) && a.get(Calendar.YEAR) == z.get(Calendar.YEAR))
            return y + DateFormat.format("M월 d일 (E)", e.start());
        if (a.get(Calendar.MONTH) == z.get(Calendar.MONTH))
            return y + DateFormat.format("M월 d", e.start()) + "~" + z.get(Calendar.DAY_OF_MONTH) + "일";
        return y + DateFormat.format("M월 d일", e.start()) + " ~ " + DateFormat.format("M월 d일", e.end());
    }

    class Adapter extends BaseAdapter {
        @Override public int getCount() { return events.size(); }
        @Override public Object getItem(int i) { return events.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View cv, ViewGroup parent) {
            Events.Event e = events.get(i);
            LinearLayout row = new LinearLayout(EventsActivity.this);
            row.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6));
            ThumbView tv = new ThumbView(EventsActivity.this);
            tv.showCheck = false;
            tv.setClickable(false);
            tv.show(e.photos.get(0));
            row.addView(tv, new LinearLayout.LayoutParams(ui.dp(84), ui.dp(84)));
            LinearLayout mid = ui.column();
            mid.setPadding(ui.dp(14), 0, 0, 0);
            TextView t = ui.text(mid, (e.trip ? "✈️ " : "👥 ") + title(e), 16.5f, Ui.TEXT);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            if (!e.place.isEmpty()) ui.text(mid, "📍 " + e.place, 13.5f, Ui.ACC_L);
            int np = 0;
            for (People.Person p : People.list) for (Photo ph : e.photos) if (p.photoIds.contains(ph.id)) { np++; break; }
            ui.text(mid, e.photos.size() + "장" + (np > 0 ? " · " + np + "명" : ""), 13, Ui.SUB);
            row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.setOnClickListener(v -> {
                current = e;
                startActivity(new Intent(EventsActivity.this, EventActivity.class));
            });
            return row;
        }
    }
}
