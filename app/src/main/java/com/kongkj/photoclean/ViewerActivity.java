package com.kongkj.photoclean;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 사진 크게 보기: 옆으로 넘기면 같은 앨범의 다음 사진, 공유 */
public class ViewerActivity extends Activity {
    static List<Photo> list = new ArrayList<>();
    static int start;

    Ui ui;
    List<Photo> photos;
    int pos;
    ZoomImageView img;
    TextView counter, info, pickBtn;
    LinearLayout actions;
    volatile int loading = -1;

    /** 정리 화면에서 열 때: 크게 보면서 지울 사진 고르기 (화면과 같은 선택 목록) */
    static java.util.Set<Long> pick;

    public static void openPick(Activity a, List<Photo> photos, int i, java.util.Set<Long> sel) {
        open(a, photos, i);
        pick = sel;
    }

    /** 앨범의 사진들 중 i번째부터 보기 */
    public static void open(Activity a, List<Photo> photos, int i) {
        pick = null;
        list = new ArrayList<>(photos);
        start = i;
        a.startActivity(new Intent(a, ViewerActivity.class));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        long id = getIntent().getLongExtra("id", -1);
        if (id >= 0) { // 한 장만 열 때
            Photo p = Store.byId(id);
            if (p == null) { finish(); return; }
            photos = new ArrayList<>();
            photos.add(p);
            pos = 0;
        } else {
            photos = list;
            pos = Math.max(0, Math.min(start, photos.size() - 1));
        }
        if (photos.isEmpty()) { finish(); return; }

        LinearLayout root = ui.column();
        root.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(10));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(ui.dp(8), 0, 0, ui.dp(6));
        counter = ui.text(null, "", 15, Ui.SUB);
        top.addView(counter, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (pick != null) {
            pickBtn = ui.pill("", false);
            pickBtn.setTextSize(14);
            pickBtn.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
            pickBtn.setOnClickListener(v -> {
                long pid = photos.get(pos).id;
                if (!pick.remove(pid)) pick.add(pid);
                showPick();
            });
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pl.setMargins(0, 0, ui.dp(8), 0);
            top.addView(pickBtn, pl);
        }
        TextView del = ui.pill("🗑", false);
        del.setTextSize(14);
        del.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        del.setOnClickListener(v -> {
            Photo cur = photos.get(pos);
            List<Photo> one = new ArrayList<>();
            one.add(cur);
            Trash.request(this, one, () -> {
                if (!Trash.wasDeleted(cur.id)) return;
                photos = new ArrayList<>(photos);
                photos.remove(cur);
                if (pick != null) pick.remove(cur.id);
                if (photos.isEmpty()) { finish(); return; }
                if (pos >= photos.size()) pos = photos.size() - 1;
                show();
            });
        });
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.setMargins(0, 0, ui.dp(8), 0);
        top.addView(del, dl);
        TextView share = ui.pill("공유", false);
        share.setTextSize(14);
        share.setPadding(ui.dp(18), ui.dp(8), ui.dp(18), ui.dp(8));
        share.setOnClickListener(v -> share());
        top.addView(share);
        root.addView(top);

        img = new ZoomImageView(this);
        root.addView(img, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        actions = new LinearLayout(this);
        actions.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), 0);
        hs.addView(actions);
        root.addView(hs);
        info = ui.body(root, "");
        info.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), 0);

        img.listener = new ZoomImageView.Listener() {
            @Override public void onSwipe(int dir) { go(dir); }
            @Override public void onTap(float x) { go(x > img.getWidth() / 2f ? 1 : -1); } // 오른쪽 누르면 다음, 왼쪽은 이전
            @Override public void onClose() { finish(); }
        };
        ui.setContent(root);
        show();
    }

    void go(int d) {
        int n = pos + d;
        if (n < 0 || n >= photos.size()) return;
        pos = n;
        show();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Trash.onResult(this, req, res);
    }

    void showPick() {
        if (pickBtn == null) return;
        boolean on = pick.contains(photos.get(pos).id);
        pickBtn.setText(on ? "✓ 지울 사진" : "지울 사진으로 고르기");
        ui.styleButton(pickBtn, on, true);
    }

    void show() {
        Photo ph = photos.get(pos);
        showPick();
        counter.setText(photos.size() > 1 ? (pos + 1) + " / " + photos.size() : "");
        String s = DateFormat.format("yyyy년 M월 d일 a h:mm", ph.date) + " · " + Store.size(ph.size)
                + "\n" + (ph.bucket.isEmpty() ? ph.relPath : ph.bucket);
        actions.removeAllViews();
        if (ph.isDoc()) {
            Docs.Info di = Docs.info(this, ph);
            if (Docs.RECEIPT.equals(di.type)) {
                s += "\n🧾 " + (di.shop.isEmpty() ? "상호 모름" : di.shop) + " · "
                        + (di.amount > 0 ? Docs.won(di.amount) : "금액 모름") + " · " + DateFormat.format("yyyy.M.d", di.date);
                action("✏️ 상호·금액 고치기 / 내보내기", () -> startActivity(new Intent(this, ExpenseActivity.class)));
            } else if (Docs.CARD.equals(di.type)) {
                s += "\n📇 " + di.phone + (di.email.isEmpty() ? "" : " · " + di.email);
                action("📇 연락처에 저장", () -> saveContact(ph, di));
            } else if (di.expiry > 0) {
                s += "\n📅 만료일 " + DateFormat.format("yyyy년 M월 d일", di.expiry);
                action("📅 만료일 캘린더에 등록", () -> addExpiry(ph, di));
            } else if (ph.text != null && !ph.text.isEmpty()) {
                String tx = ph.text.replace('\n', ' ');
                s += "\n📄 " + (tx.length() > 120 ? tx.substring(0, 120) + "…" : tx);
            }
        }
        String sen = Docs.sensitive(ph);
        if (sen != null) {
            s += "\n🔒 " + sen + "이(가) 보이는 사진이에요";
            action("🔒 번호 가려서 보내기", () -> {
                List<Photo> one = new ArrayList<>();
                one.add(ph);
                Share.start(this, one, "", true);
            });
        }
        Docs.Sched sch = Docs.schedule(ph);
        if (sch != null) {
            s += "\n📅 " + DateFormat.format(sch.hasTime ? "yyyy년 M월 d일 a h:mm" : "yyyy년 M월 d일", sch.when)
                    + (sch.place.isEmpty() ? "" : " · " + sch.place);
            action("📅 일정 캘린더에 등록", () -> addSchedule(ph, sch));
        }
        if (ph.eyesClosed()) s += "\n😑 눈 감은 사람이 있어요";
        if (ph.hasLocation()) action("📍 지도 앱에서 보기", () -> openMap(ph));
        info.setText(s);
        // 먼저 썸네일, 그다음 큰 그림
        Bitmap th = ThumbView.CACHE.get(ph.id);
        img.reset();
        img.setImageBitmap(th);
        final int mine = pos;
        loading = mine;
        int maxSide = Math.max(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels);
        ThumbView.EX.execute(() -> {
            if (loading != mine) return;
            try {
                Bitmap bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), ph.uri()),
                        (dec, inf, src) -> {
                            int w = inf.getSize().getWidth(), h = inf.getSize().getHeight();
                            float sc = Math.min(1f, maxSide / (float) Math.max(w, h));
                            dec.setTargetSize(Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)));
                        });
                runOnUiThread(() -> { if (loading == mine) img.setImageBitmap(bm); });
            } catch (Exception ignored) { }
        });
    }

    void action(String label, Runnable r) {
        TextView b = ui.pill(label, false);
        b.setTextSize(13.5f);
        b.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, ui.dp(8), 0);
        actions.addView(b, lp);
    }

    void saveContact(Photo ph, Docs.Info di) {
        Intent i = new Intent(android.provider.ContactsContract.Intents.Insert.ACTION);
        i.setType(android.provider.ContactsContract.RawContacts.CONTENT_TYPE);
        if (!di.phone.isEmpty()) i.putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, di.phone);
        if (!di.email.isEmpty()) i.putExtra(android.provider.ContactsContract.Intents.Insert.EMAIL, di.email);
        if (!di.company.isEmpty()) i.putExtra(android.provider.ContactsContract.Intents.Insert.COMPANY, di.company);
        String note = ph.text == null ? "" : ph.text;
        i.putExtra(android.provider.ContactsContract.Intents.Insert.NOTES, note.length() > 300 ? note.substring(0, 300) : note);
        try { startActivity(i); } catch (Exception e) { android.widget.Toast.makeText(this, "연락처 앱을 열 수 없어요", android.widget.Toast.LENGTH_SHORT).show(); }
    }

    void addExpiry(Photo ph, Docs.Info di) {
        String first = ph.text == null ? "" : ph.text.split("\n")[0].trim();
        if (first.length() > 30) first = first.substring(0, 30);
        Intent i = new Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI);
        i.putExtra(android.provider.CalendarContract.Events.TITLE, "만료: " + (first.isEmpty() ? "서류" : first));
        i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, di.expiry);
        i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_ALL_DAY, true);
        i.putExtra(android.provider.CalendarContract.Events.DESCRIPTION, "사진싹에서 찾은 서류 만료일 (" + ph.name + ")");
        try { startActivity(i); } catch (Exception e) { android.widget.Toast.makeText(this, "캘린더 앱을 열 수 없어요", android.widget.Toast.LENGTH_SHORT).show(); }
    }

    void addSchedule(Photo ph, Docs.Sched sc) {
        Intent i = new Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI);
        i.putExtra(android.provider.CalendarContract.Events.TITLE, sc.title.isEmpty() ? "일정" : sc.title);
        i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, sc.when);
        if (sc.hasTime) i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, sc.when + 3600_000L);
        else i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_ALL_DAY, true);
        if (!sc.place.isEmpty()) i.putExtra(android.provider.CalendarContract.Events.EVENT_LOCATION, sc.place);
        i.putExtra(android.provider.CalendarContract.Events.DESCRIPTION, "사진싹에서 찾은 일정 (" + ph.name + ")");
        try { startActivity(i); } catch (Exception e) { android.widget.Toast.makeText(this, "캘린더 앱을 열 수 없어요", android.widget.Toast.LENGTH_SHORT).show(); }
    }

    void openMap(Photo ph) {
        Uri u = Uri.parse("geo:" + ph.lat + "," + ph.lon + "?q=" + ph.lat + "," + ph.lon);
        try { startActivity(new Intent(Intent.ACTION_VIEW, u)); }
        catch (Exception e) { android.widget.Toast.makeText(this, "지도 앱이 없어요", android.widget.Toast.LENGTH_SHORT).show(); }
    }

    void share() {
        Photo ph = photos.get(pos);
        List<Photo> one = new ArrayList<>();
        one.add(ph);
        Share.send(this, one, "");
    }

    void shareOld() {
        Photo ph = photos.get(pos);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_STREAM, ph.uri());
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "사진 공유"));
    }
}
