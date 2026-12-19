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
        TextView intro = ui.body(root, "문서·인물별로 사진을 묶고, 지워도 되는 사진을 골라 드려요. 얼굴 분석까지 모두 폰 안에서만 해서 사진이 밖으로 나가지 않아요.");
        intro.setPadding(0, ui.dp(6), 0, ui.dp(18));

        LinearLayout scan = ui.card(root, "사진 검사");
        status = ui.body(scan, "처음엔 사진이 많으면 얼굴·문서 분석에 시간이 꽤 걸려요. 화면을 꺼도 계속하고, 다음부턴 새 사진만 봐서 빨라요.");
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

        TextView lic = ui.text(root, "오픈소스 라이선스", 13, Ui.SUB);
        lic.setPadding(0, ui.dp(16), 0, ui.dp(8));
        lic.setGravity(android.view.Gravity.CENTER);
        lic.setOnClickListener(v -> {
            String t;
            try (java.io.InputStream in = getAssets().open("licenses.txt")) {
                t = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            } catch (Exception e) { t = ""; }
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("오픈소스 라이선스").setMessage(t).setPositiveButton("닫기", null).show();
        });

        ui.setContent(sv);
        // 전에 검사한 적 있으면 열 때 바로 (새 사진만) 검사
        boolean before = new java.io.File(getFilesDir(), "scan.bin").exists();
        if ((before || getIntent().getBooleanExtra("autoscan", false)) && canRead() && !Store.ready()) runScan();
    }

    @Override protected void onResume() {
        super.onResume();
        ScanService.listener = this::update;
        update();
    }

    @Override protected void onPause() {
        super.onPause();
        ScanService.listener = null;
    }

    /** 검사 상태에 맞춰 화면 갱신 */
    void update() {
        int ph = ScanService.phase;
        scanning = ph != ScanService.IDLE;
        if (ph == ScanService.BASIC) {
            bar.setVisibility(View.VISIBLE);
            bar.setMax(Math.max(1, ScanService.total));
            bar.setProgress(ScanService.done);
            status.setText("사진 살펴보는 중… " + ScanService.done + " / " + ScanService.total + "장");
            scanBtn.setText("검사 멈추기");
            results.removeAllViews();
            return;
        }
        if (ph == ScanService.ML) {
            bar.setVisibility(View.VISIBLE);
            bar.setMax(Math.max(1, ScanService.total));
            bar.setProgress(ScanService.done);
            scanBtn.setText("분석 멈추기");
        } else {
            bar.setVisibility(View.GONE);
            scanBtn.setText(Store.ready() ? "다시 검사" : "사진 검사 시작");
        }
        long now = System.currentTimeMillis();
        if (Store.ready() && (ph != ScanService.ML || now - lastShow > 4000 || results.getChildCount() == 0)) {
            lastShow = now;
            showResults();
        } else if (ph == ScanService.ML) {
            status.setText("얼굴·문서 분석 중… " + ScanService.done + " / " + ScanService.total + "장 (화면을 꺼도 계속해요)");
        }
    }

    long lastShow;

    String[] perms() {
        List<String> p = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.READ_MEDIA_IMAGES);
        else p.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        if (Build.VERSION.SDK_INT >= 34) p.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
        p.add(Manifest.permission.ACCESS_MEDIA_LOCATION);
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS);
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
            ScanService.stop = true;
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
        results.removeAllViews();
        status.setText("사진 목록을 읽는 중…");
        ScanService.start(this);
        update();
    }

    void showResults() {
        results.removeAllViews();
        int n = Store.all.size();
        long cleanable = Store.extraBytes(Store.dup) + Store.extraBytes(Store.similar)
                + Store.bytes(Store.blurry) + Store.bytes(Store.dark) + Store.bytes(Store.shots);
        String s = "사진 " + n + "장을 살펴봤어요. 정리하면 최대 " + Store.size(cleanable) + "를 비울 수 있어요.";
        if (partial()) s += "\n※ 일부 사진만 허용하셨어요. 전체를 보려면 설정에서 '모두 허용'으로 바꿔 주세요.";
        if (ScanService.phase == ScanService.ML) {
            s = "얼굴·문서 분석 중… " + ScanService.done + " / " + ScanService.total + "장 (화면을 꺼도 계속해요)\n" + s;
        } else if (Scanner.cancel || ScanService.stop) {
            s = "검사를 중간에 멈췄어요. 살펴본 사진까지만 보여 드려요.\n" + s;
        }
        status.setText(s);
        if (partial()) permBtn.setVisibility(View.VISIBLE);

        // ---- 인물: 얼굴 동그라미 한 줄 ----
        LinearLayout pc = ui.card(results, "인물");
        if (People.list.isEmpty()) {
            ui.body(pc, ScanService.phase == ScanService.ML ? "얼굴을 분석하는 중이에요. 곧 사람별로 묶여요." : "같은 사람이 3장 이상 나온 사진이 아직 없어요.");
        } else {
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout line = new LinearLayout(this);
            int shownP = 0;
            for (People.Person p : People.list) {
                if (shownP++ >= 15) break;
                LinearLayout cell = ui.column();
                cell.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
                FaceView fv = new FaceView(this);
                fv.show(p.cover());
                cell.addView(fv, new LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)));
                TextView nm = ui.text(cell, p.label(), 13, p.name.isEmpty() ? Ui.SUB : Ui.TEXT);
                nm.setGravity(android.view.Gravity.CENTER);
                nm.setSingleLine(true);
                nm.setMaxWidth(ui.dp(80));
                cell.setPadding(0, 0, ui.dp(8), 0);
                cell.setOnClickListener(v -> startActivity(new Intent(this, PersonActivity.class).putExtra("id", p.id)));
                line.addView(cell);
            }
            hs.addView(line);
            pc.addView(hs);
            LinearLayout links = new LinearLayout(this);
            links.setPadding(0, ui.dp(10), 0, 0);
            TextView all = ui.pill("전체 " + People.list.size() + "명", false);
            TextView tog = ui.pill("👥 같이 찍은 사진", false);
            all.setTextSize(14); tog.setTextSize(14);
            all.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            tog.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            l1.setMargins(0, 0, ui.dp(8), 0);
            links.addView(all, l1);
            links.addView(tog, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f));
            all.setOnClickListener(v -> startActivity(new Intent(this, PeopleActivity.class)));
            tog.setOnClickListener(v -> startActivity(new Intent(this, PeopleActivity.class).putExtra("pick", true)));
            pc.addView(links);
        }

        // ---- 앨범 타일 ----
        LinearLayout ac = ui.card(results, "앨범");
        Photo placeCover = null;
        for (Photo p : Store.all) if (p.hasLocation()) { placeCover = p; break; }
        List<Object[]> tiles = new ArrayList<>();
        tiles.add(new Object[]{"📄 문서", Store.docs, (Runnable) () -> startActivity(new Intent(this, GridActivity.class).putExtra("kind", "docs"))});
        tiles.add(new Object[]{"🗓 월별", Store.all, (Runnable) () -> startActivity(new Intent(this, AlbumsActivity.class).putExtra("kind", "month"))});
        List<Photo> withLoc = new ArrayList<>();
        if (placeCover != null) withLoc.add(placeCover);
        tiles.add(new Object[]{"📍 장소별", withLoc, (Runnable) () -> startActivity(new Intent(this, AlbumsActivity.class).putExtra("kind", "place"))});
        tiles.add(new Object[]{"📱 스크린샷", Store.shots, (Runnable) () -> AlbumsActivity.open(this, "스크린샷", Store.shots)});
        tiles.add(new Object[]{"💬 메신저·다운로드", Store.messenger, (Runnable) () -> AlbumsActivity.open(this, "메신저·다운로드", Store.messenger)});
        LinearLayout row = null;
        int col = 0;
        for (Object[] t : tiles) {
            if (col % 2 == 0) {
                row = new LinearLayout(this);
                row.setPadding(0, 0, 0, ui.dp(10));
                ac.addView(row);
            }
            @SuppressWarnings("unchecked") List<Photo> l = (List<Photo>) t[1];
            TileView tv = new TileView(this);
            boolean count = !"🗓 월별".equals(t[0]) && !"📍 장소별".equals(t[0]);
            tv.set((String) t[0], l.size(), l.isEmpty() ? null : l.get(0));
            if (!count) tv.count.setText(l.isEmpty() ? "위치 정보 없음" : "보기 ›");
            Runnable r = (Runnable) t[2];
            tv.setOnClickListener(v -> r.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(col % 2 == 0 ? 0 : ui.dp(5), 0, col % 2 == 0 ? ui.dp(5) : 0, 0);
            row.addView(tv, lp);
            col++;
        }
        if (col % 2 == 1 && row != null) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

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

        LinearLayout o = ui.card(results, "갤러리 폴더 정리");
        ui.row(o, "날짜·장소별 폴더로 옮기기", "갤러리에서도 '2026년 12월', '제주' 앨범으로 보이게", "")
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
