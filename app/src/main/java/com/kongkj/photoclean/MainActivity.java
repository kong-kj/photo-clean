package com.kongkj.photoclean;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    Ui ui;
    TextView status, scanBtn, permBtn;
    ProgressBar bar;
    LinearLayout results;
    boolean scanning;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.loadPrefs(this);
        ui = new Ui(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(20), ui.dp(26), ui.dp(20), ui.dp(30));
        sv.addView(root);

        ui.gradientTitle(root, "사진싹", 34);
        TextView intro = ui.body(root, "지워도 되는 사진을 골라 드려요. 지운 사진은 휴지통으로 가서 30일 안에 되살릴 수 있어요. 사진은 폰 밖으로 나가지 않아요.");
        intro.setPadding(0, ui.dp(6), 0, ui.dp(18));

        LinearLayout scan = ui.card(root, "사진 검사");
        status = ui.body(scan, "검사를 시작하면 폰의 사진을 한 장씩 살펴봐요. 처음엔 몇 분 걸릴 수 있고, 다음부턴 새 사진만 봐서 빨라요.");
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACC_L));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.TRACK));
        bar.setVisibility(View.GONE);
        scan.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(10)));
        scanBtn = ui.primary(scan, "사진 검사 시작");
        scanBtn.setOnClickListener(v -> startScan());
        permBtn = ui.secondary(scan, "설정에서 사진 접근 허용하기");
        permBtn.setVisibility(View.GONE);
        permBtn.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null))));

        results = ui.column();
        root.addView(results);

        ui.setContent(sv);
        if (getIntent().getBooleanExtra("autoscan", false) && canRead()) runScan(); // 에뮬레이터 검사용
    }

    @Override protected void onResume() {
        super.onResume();
        if (Store.ready() && !scanning) showResults();
    }

    String[] perms() {
        List<String> p = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.READ_MEDIA_IMAGES);
        else p.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        if (Build.VERSION.SDK_INT >= 34) p.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
        p.add(Manifest.permission.ACCESS_MEDIA_LOCATION);
        return p.toArray(new String[0]);
    }

    boolean granted(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    boolean canRead() {
        if (Build.VERSION.SDK_INT >= 33) return granted(Manifest.permission.READ_MEDIA_IMAGES)
                || (Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED));
        return granted(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    boolean partial() {
        return Build.VERSION.SDK_INT >= 34 && !granted(Manifest.permission.READ_MEDIA_IMAGES)
                && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
    }

    void startScan() {
        if (scanning) {
            Scanner.cancel = true;
            return;
        }
        boolean askedLoc = getSharedPreferences("set", MODE_PRIVATE).getBoolean("askedLoc", false);
        if (!canRead() || (!granted(Manifest.permission.ACCESS_MEDIA_LOCATION) && !askedLoc)) {
            getSharedPreferences("set", MODE_PRIVATE).edit().putBoolean("askedLoc", true).apply();
            requestPermissions(perms(), 1);
            return;
        }
        runScan();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (canRead()) {
            permBtn.setVisibility(View.GONE);
            runScan();
        } else {
            status.setText("사진 접근을 허용해야 검사할 수 있어요. 아래 버튼으로 설정에서 '사진 및 동영상 → 항상 모두 허용'을 골라 주세요.");
            permBtn.setVisibility(View.VISIBLE);
        }
    }

    void runScan() {
        scanning = true;
        results.removeAllViews();
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(0);
        scanBtn.setText("검사 멈추기");
        status.setText("사진 목록을 읽는 중…");
        new Thread(() -> {
            List<Photo> all = Scanner.scan(this, (d, t) -> runOnUiThread(() -> {
                bar.setMax(Math.max(1, t));
                bar.setProgress(d);
                status.setText("사진 살펴보는 중… " + d + " / " + t + "장");
            }));
            Store.set(all);
            runOnUiThread(() -> {
                scanning = false;
                bar.setVisibility(View.GONE);
                scanBtn.setText("다시 검사");
                showResults();
            });
        }).start();
    }

    void showResults() {
        results.removeAllViews();
        int n = Store.all.size();
        long cleanable = Store.extraBytes(Store.dup) + Store.extraBytes(Store.similar)
                + Store.bytes(Store.blurry) + Store.bytes(Store.dark) + Store.bytes(Store.shots);
        String s = "사진 " + n + "장을 살펴봤어요. 정리하면 최대 " + Store.size(cleanable) + "를 비울 수 있어요.";
        if (partial()) s += "\n※ 일부 사진만 허용하셨어요. 전체를 보려면 설정에서 '모두 허용'으로 바꿔 주세요.";
        if (Scanner.cancel) s = "검사를 중간에 멈췄어요. 살펴본 사진까지만 보여 드려요.\n" + s;
        status.setText(s);
        if (partial()) permBtn.setVisibility(View.VISIBLE);

        LinearLayout c = ui.card(results, "지워도 되는 사진");
        groupRow(c, "똑같은 사진", "날짜·폴더가 달라도 같은 사진 (카톡 저장본 등)", Store.dup, Store.DUP);
        ui.divider(c);
        groupRow(c, "비슷한 사진", "연사처럼 거의 같은 사진 — 제일 잘 나온 것만 남기기", Store.similar, Store.SIMILAR);
        ui.divider(c);
        listRow(c, "흐린 사진", "초점이 나가거나 흔들린 사진", Store.blurry, Store.BLURRY);
        ui.divider(c);
        listRow(c, "어두운 사진", "너무 어두워 잘 안 보이는 사진", Store.dark, Store.DARK);
        ui.divider(c);
        listRow(c, "스크린샷", "화면 캡처", Store.shots, Store.SHOTS);
        ui.divider(c);
        listRow(c, "메신저·다운로드 사진", "카톡·텔레그램 등에서 받은 사진", Store.messenger, Store.MESSENGER);

        LinearLayout o = ui.card(results, "앨범 정리");
        ui.row(o, "날짜·장소별 폴더로 나누기", "카메라 사진을 '2026년 12월', '제주' 같은 폴더로", "")
                .setOnClickListener(v -> startActivity(new Intent(this, OrganizeActivity.class)));
    }

    void groupRow(LinearLayout c, String t, String sub, List<List<Photo>> g, String kind) {
        String right = g.isEmpty() ? "없음" : g.size() + "묶음 · " + Store.size(Store.extraBytes(g));
        ui.row(c, t, sub, right).setOnClickListener(v -> open(kind));
    }

    void listRow(LinearLayout c, String t, String sub, List<Photo> l, String kind) {
        String right = l.isEmpty() ? "없음" : l.size() + "장 · " + Store.size(Store.bytes(l));
        ui.row(c, t, sub, right).setOnClickListener(v -> open(kind));
    }

    void open(String kind) {
        startActivity(new Intent(this, ReviewActivity.class).putExtra("kind", kind));
    }
}
