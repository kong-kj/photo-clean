package com.kongkj.photoclean;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Intent;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 카메라 사진을 날짜별·장소별 폴더(앨범)로 옮기기 */
public class OrganizeActivity extends Activity {
    static final int REQ_WRITE = 43;
    static final String BASE = "Pictures/사진싹/";
    static final Map<String, String> PLACE_NAMES = new HashMap<>(); // 위치칸 → 지역 이름 (앱 켜 있는 동안 기억)

    Ui ui;
    boolean byPlace;
    TextView dateBtn, placeBtn, status, moveBtn;
    LinearLayout preview;
    LinkedHashMap<String, List<Photo>> plan = new LinkedHashMap<>();
    int noLocation;
    boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Store.ready()) { finish(); return; }
        ui = new Ui(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(20), ui.dp(22), ui.dp(20), ui.dp(30));
        sv.addView(root);

        ui.gradientTitle(root, "앨범 정리", 28);
        ui.body(root, "카메라로 찍은 사진(DCIM 폴더)을 '사진싹' 폴더 아래 날짜별·장소별 폴더로 옮겨요. 갤러리 앱에서는 새 앨범으로 보이고, '카메라' 앨범에서는 빠져요. 사진이 지워지지는 않아요.")
                .setPadding(0, ui.dp(6), 0, ui.dp(16));

        LinearLayout c = ui.card(root, "나누는 방법");
        LinearLayout tabs = new LinearLayout(this);
        dateBtn = ui.pill("날짜별 (월)", true);
        placeBtn = ui.pill("장소별", false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, ui.dp(8), 0);
        tabs.addView(dateBtn, lp);
        tabs.addView(placeBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(tabs);
        dateBtn.setOnClickListener(v -> setMode(false));
        placeBtn.setOnClickListener(v -> setMode(true));

        LinearLayout pc = ui.card(root, "이렇게 나눠져요");
        status = ui.body(pc, "");
        preview = ui.column();
        pc.addView(preview);
        moveBtn = ui.primary(pc, "옮기기");
        moveBtn.setOnClickListener(v -> confirm());

        ui.setContent(sv);
        setMode(false);
    }

    void setMode(boolean place) {
        if (busy) return;
        byPlace = place;
        ui.styleButton(dateBtn, !place, true);
        ui.styleButton(placeBtn, place, true);
        if (place) { dateBtn.setTextColor(Ui.ACC_L); } else { placeBtn.setTextColor(Ui.ACC_L); }
        makePlan();
    }

    List<Photo> sources() {
        List<Photo> l = new ArrayList<>();
        for (Photo p : Store.all) {
            if (p.relPath.startsWith("DCIM/") && !p.relPath.startsWith(BASE)) l.add(p);
        }
        return l;
    }

    void makePlan() {
        busy = true;
        preview.removeAllViews();
        status.setText(byPlace ? "사진 위치로 지역 이름을 찾는 중…" : "나누는 중…");
        ui.styleButton(moveBtn, true, false);
        final boolean place = byPlace;
        new Thread(() -> {
            LinkedHashMap<String, List<Photo>> m = new LinkedHashMap<>();
            int none = 0;
            Geocoder geo = Geocoder.isPresent() ? new Geocoder(this, Locale.KOREA) : null;
            for (Photo p : sources()) { // 최신순
                String key;
                if (!place) {
                    key = DateFormat.format("yyyy년 M월", p.date).toString();
                } else {
                    if (!p.hasLocation()) { none++; continue; }
                    key = placeName(geo, p.lat, p.lon);
                }
                m.computeIfAbsent(clean(key), k -> new ArrayList<>()).add(p);
            }
            final int n = none;
            runOnUiThread(() -> {
                if (place != byPlace) return;
                busy = false;
                plan = m;
                noLocation = n;
                showPlan();
            });
        }).start();
    }

    static String placeName(Geocoder geo, double lat, double lon) {
        String cell = Math.round(lat * 10) + "," + Math.round(lon * 10); // 약 10km 칸
        synchronized (PLACE_NAMES) {
            String c = PLACE_NAMES.get(cell);
            if (c != null) return c;
        }
        String name = null;
        if (geo != null) {
            try {
                @SuppressWarnings("deprecation")
                List<Address> a = geo.getFromLocation(Math.round(lat * 10) / 10.0, Math.round(lon * 10) / 10.0, 1);
                if (a != null && !a.isEmpty()) {
                    Address ad = a.get(0);
                    String top = ad.getAdminArea();
                    String sub = ad.getLocality() != null ? ad.getLocality()
                            : ad.getSubAdminArea() != null ? ad.getSubAdminArea() : ad.getSubLocality();
                    if (!"KR".equals(ad.getCountryCode()) && ad.getCountryName() != null) {
                        top = ad.getCountryName() + (top != null ? " " + top : "");
                    }
                    if (top != null && sub != null && !top.contains(sub)) name = top + " " + sub;
                    else if (top != null) name = top;
                    else name = sub;
                }
            } catch (Exception ignored) { }
        }
        if (name == null) name = String.format(Locale.ROOT, "위치 %.1f, %.1f", lat, lon);
        synchronized (PLACE_NAMES) { PLACE_NAMES.put(cell, name); }
        return name;
    }

    static String clean(String s) {
        return s.replaceAll("[\\\\/:*?\"<>|]", " ").trim();
    }

    int total() {
        int n = 0;
        for (List<Photo> l : plan.values()) n += l.size();
        return n;
    }

    void showPlan() {
        preview.removeAllViews();
        int n = total();
        if (n == 0) {
            status.setText(byPlace ? "위치 정보가 있는 카메라 사진이 없어요." : "옮길 카메라 사진이 없어요. 이미 다 정리됐어요.");
            ui.styleButton(moveBtn, true, false);
            moveBtn.setText("옮기기");
            return;
        }
        String s = plan.size() + "개 폴더, " + n + "장";
        if (byPlace && noLocation > 0) s += "\n위치 정보가 없는 " + noLocation + "장은 그대로 둬요.";
        status.setText(s);
        int shown = 0;
        for (Map.Entry<String, List<Photo>> e : plan.entrySet()) {
            if (shown++ >= 40) {
                ui.body(preview, "… 외 " + (plan.size() - 40) + "개 폴더");
                break;
            }
            LinearLayout r = new LinearLayout(this);
            r.setPadding(0, ui.dp(7), 0, ui.dp(7));
            TextView name = ui.text(null, "📁  " + e.getKey(), 15, Ui.TEXT);
            r.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(ui.text(null, e.getValue().size() + "장", 14, Ui.ACC_L));
            preview.addView(r);
        }
        moveBtn.setText(n + "장 옮기기");
        ui.styleButton(moveBtn, true, true);
    }

    void confirm() {
        if (busy || total() == 0) return;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("사진 옮기기")
                .setMessage(total() + "장을 '" + BASE + "' 아래 " + plan.size()
                        + "개 폴더로 옮길게요.\n갤러리 앱의 '카메라' 앨범에서는 빠지고 새 앨범으로 보여요.\n계속할까요?")
                .setPositiveButton("옮기기", (d, w) -> requestWrite())
                .setNegativeButton("취소", null)
                .show();
    }

    void requestWrite() {
        List<Uri> uris = new ArrayList<>();
        for (List<Photo> l : plan.values()) for (Photo p : l) uris.add(p.uri());
        try {
            PendingIntent pi = MediaStore.createWriteRequest(getContentResolver(), uris);
            startIntentSenderForResult(pi.getIntentSender(), REQ_WRITE, null, 0, 0, 0);
        } catch (Exception e) {
            Toast.makeText(this, "옮기지 못했어요: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_WRITE || res != RESULT_OK) return;
        busy = true;
        ui.styleButton(moveBtn, true, false);
        final LinkedHashMap<String, List<Photo>> work = plan;
        final int total = total();
        new Thread(() -> {
            int ok = 0, fail = 0, done = 0;
            for (Map.Entry<String, List<Photo>> e : work.entrySet()) {
                String path = BASE + e.getKey() + "/";
                for (Photo p : e.getValue()) {
                    try {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.Images.Media.RELATIVE_PATH, path);
                        if (getContentResolver().update(p.uri(), cv, null, null) > 0) {
                            p.relPath = path;
                            p.bucket = e.getKey();
                            ok++;
                        } else fail++;
                    } catch (Exception ex) {
                        fail++;
                    }
                    done++;
                    if (done % 10 == 0) {
                        final int d = done;
                        runOnUiThread(() -> status.setText("옮기는 중… " + d + " / " + total + "장"));
                    }
                }
            }
            final int o = ok, f = fail;
            runOnUiThread(() -> {
                busy = false;
                String msg = o + "장을 옮겼어요" + (f > 0 ? " (" + f + "장은 실패)" : "");
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                makePlan();
            });
        }).start();
    }
}
