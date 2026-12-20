package com.kongkj.photoclean;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** 모임 하나: 전체 보기/보내기 + 사람별로 보내기 */
public class EventActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Events.Event e = EventsActivity.current;
        if (e == null || !Store.ready()) { finish(); return; }
        Ui ui = new Ui(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(18), ui.dp(20), ui.dp(18), ui.dp(24));
        sv.addView(root);
        ui.gradientTitle(root, EventsActivity.title(e), 26);
        ui.body(root, (e.place.isEmpty() ? "" : "📍 " + e.place + " · ") + e.photos.size() + "장");

        LinearLayout btns = new LinearLayout(this);
        TextView all = ui.pill("🖼 전체 보기", false);
        TextView send = ui.pill("📤 전체 보내기", true);
        all.setTextSize(14.5f); send.setTextSize(14.5f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, ui.dp(8), ui.dp(8), ui.dp(14));
        btns.addView(all, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.setMargins(0, ui.dp(8), 0, ui.dp(14));
        btns.addView(send, lp2);
        root.addView(btns);
        all.setOnClickListener(v -> AlbumsActivity.open(this, EventsActivity.title(e), e.photos));
        send.setOnClickListener(v -> Share.send(this, e.photos, ""));

        LinearLayout card = ui.card(root, "사람별로 보내기");
        List<Object[]> ps = Events.people(e);
        if (ps.isEmpty()) ui.body(card, "이 모임 사진에서 묶인 사람이 없어요.");
        for (Object[] o : ps) {
            People.Person p = (People.Person) o[0];
            @SuppressWarnings("unchecked") List<Photo> l = (List<Photo>) o[1];
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, ui.dp(6), 0, ui.dp(6));
            FaceView fv = new FaceView(this);
            fv.show(p.cover());
            row.addView(fv, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(56)));
            LinearLayout mid = ui.column();
            mid.setPadding(ui.dp(12), 0, 0, 0);
            TextView n = ui.text(mid, p.label(), 16, p.name.isEmpty() ? Ui.SUB : Ui.TEXT);
            n.setTypeface(Typeface.DEFAULT_BOLD);
            ui.text(mid, l.size() + "장 · 누르면 보기", 13, Ui.SUB);
            row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView s = ui.pill("보내기", false);
            s.setTextSize(14);
            s.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
            s.setOnClickListener(v -> Share.send(this, l, p.label()));
            row.addView(s);
            row.setOnClickListener(v -> AlbumsActivity.open(this, p.label() + " · " + EventsActivity.title(e), l));
            card.addView(row);
        }
        ui.body(root, "카톡으로 보낼 때는 한 번에 30장까지라서, 많으면 나눠서 보내요.");
        ui.setContent(sv);
    }
}
