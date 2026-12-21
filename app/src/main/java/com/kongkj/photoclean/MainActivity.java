package com.kongkj.photoclean;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** 갤러리처럼: 아래 탭 [사진 | 앨범 | 정리] */
public class MainActivity extends Activity {
    Ui ui;
    TextView status, scanBtn, permBtn, topStatus, emptyText, emptyBtn;
    ProgressBar bar, topBar;
    LinearLayout results, albumsCol;
    ListView photosList;
    FrameLayout photosTab;
    LinearLayout suggest, quick, gBar;
    TextView gDel;
    final java.util.Set<Long> gSel = new java.util.HashSet<>();
    long lastSuggest;
    ScrollView albumsView, cleanView;
    final TextView[] tabs = new TextView[3];
    int tab;
    boolean scanning;

    /** 사진 탭: 날짜 제목 줄 또는 사진 4장 줄 */
    final List<Object> rows = new ArrayList<>();
    List<Photo> gallery = new ArrayList<>();
    int COLS = 4; // 두 손가락으로 오므리면 늘고 벌리면 줄어듦 (2~6)
    BaseAdapter rowAdapter;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.loadPrefs(this);
        ui = new Ui(this);
        LinearLayout root = ui.column();

        // ---- 위: 제목 + 진행 상황 ----
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(6));
        TextView title = ui.gradientTitle(null, "사진싹", 24);
        top.addView(title);
        topStatus = ui.text(null, "", 12.5f, Ui.SUB);
        topStatus.setGravity(Gravity.END);
        top.addView(topStatus, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(top);
        topBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        topBar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACC_L));
        topBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x22FFFFFF));
        topBar.setVisibility(View.INVISIBLE);
        root.addView(topBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(3)));

        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- 사진 탭 ----
        photosList = new ListView(this);
        photosList.setDivider(null);
        photosList.setSelector(new android.graphics.drawable.ColorDrawable(0));
        photosList.setFastScrollEnabled(true);
        rowAdapter = new RowAdapter();
        // 갤러리 맨 위: 사진싹만의 기능으로 이끄는 추천 카드 (옆으로 넘김)
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        suggest = new LinearLayout(this);
        suggest.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(2));
        hs.addView(suggest);
        // 자주 쓰는 기능 바로가기 (많이 쓴 순서)
        android.widget.HorizontalScrollView qs = new android.widget.HorizontalScrollView(this);
        qs.setHorizontalScrollBarEnabled(false);
        quick = new LinearLayout(this);
        quick.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(2));
        qs.addView(quick);
        LinearLayout headBox = ui.column();
        headBox.addView(qs);
        headBox.addView(hs);
        photosList.addHeaderView(headBox, null, false);
        buildQuick();
        photosList.setAdapter(rowAdapter);
        COLS = getSharedPreferences("set", MODE_PRIVATE).getInt("cols", 4);
        android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(this,
                new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    float acc = 1;
                    @Override public boolean onScaleBegin(android.view.ScaleGestureDetector g) { acc = 1; return true; }
                    @Override public boolean onScale(android.view.ScaleGestureDetector g) {
                        acc *= g.getScaleFactor();
                        int n = COLS;
                        if (acc > 1.25f && COLS > 2) n = COLS - 1;      // 벌리면 크게
                        else if (acc < 0.8f && COLS < 6) n = COLS + 1;  // 오므리면 작게
                        if (n != COLS) {
                            COLS = n;
                            acc = 1;
                            getSharedPreferences("set", MODE_PRIVATE).edit().putInt("cols", n).apply();
                            setGallery(gallery);
                        }
                        return true;
                    }
                });
        photosList.setOnTouchListener((v, e) -> {
            pinch.onTouchEvent(e);
            return pinch.isInProgress() || e.getPointerCount() > 1;
        });
        photosTab = new FrameLayout(this); // 목록과 '빈 화면'을 한 통에 넣고 통째로 숨김 (목록이 다른 탭 뒤로 비치는 문제)
        content.addView(photosTab);
        photosTab.addView(photosList);
        LinearLayout empty = ui.column();
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(ui.dp(30), 0, ui.dp(30), 0);
        emptyText = ui.text(empty, "", 16, Ui.SUB);
        emptyText.setGravity(Gravity.CENTER);
        emptyBtn = ui.primary(empty, "사진 보기 시작");
        emptyBtn.setOnClickListener(v -> startScan());
        photosTab.addView(empty);
        photosList.setEmptyView(empty);

        // ---- 앨범 탭 ----
        albumsView = new ScrollView(this);
        albumsCol = ui.column();
        albumsCol.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(20));
        albumsView.addView(albumsCol);
        content.addView(albumsView);

        // ---- 정리 탭 ----
        cleanView = new ScrollView(this);
        LinearLayout cc = ui.column();
        cc.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(20));
        cleanView.addView(cc);
        content.addView(cleanView);
        LinearLayout scan = ui.card(cc, "사진 검사");
        status = ui.body(scan, "얼굴·문서 분석까지 모두 폰 안에서만 해요. 처음엔 시간이 꽤 걸리고, 화면을 꺼도 계속해요.");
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
        cc.addView(results);
        TextView lic = ui.text(cc, "오픈소스 라이선스", 13, Ui.SUB);
        lic.setPadding(0, ui.dp(16), 0, ui.dp(8));
        lic.setGravity(Gravity.CENTER);
        lic.setOnClickListener(v -> {
            String t;
            try (java.io.InputStream in = getAssets().open("licenses.txt")) {
                t = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            } catch (Exception e) { t = ""; }
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("오픈소스 라이선스").setMessage(t).setPositiveButton("닫기", null).show();
        });

        // ---- 아래 탭 ----
        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(0xFF111318);
        nav.setPadding(0, ui.dp(6), 0, ui.dp(6));
        String[] names = {"🖼\n사진", "📚\n앨범", "🧹\n정리"};
        for (int i = 0; i < 3; i++) {
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(13);
            t.setPadding(0, ui.dp(4), 0, ui.dp(4));
            final int k = i;
            t.setOnClickListener(v -> selectTab(k));
            nav.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabs[i] = t;
        }
        gBar = new LinearLayout(this);
        gBar.setBackgroundColor(0xFF15171D);
        gBar.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        gBar.setVisibility(View.GONE);
        TextView gAll = ui.pill("전체", false), gNone = ui.pill("해제", false), gSend = ui.pill("📤", false);
        gDel = ui.pill("🗑", true);
        for (TextView bt : new TextView[]{gAll, gNone, gSend, gDel}) { bt.setTextSize(14); bt.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(10)); }
        float[] wt = {1f, 1f, 0.8f, 2f};
        TextView[] bs = {gAll, gNone, gSend, gDel};
        for (int k = 0; k < 4; k++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, wt[k]);
            lp.setMargins(0, 0, k < 3 ? ui.dp(6) : 0, 0);
            gBar.addView(bs[k], lp);
        }
        gAll.setOnClickListener(v -> { for (Photo p : gallery) gSel.add(p.id); updateGSel(); });
        gNone.setOnClickListener(v -> { gSel.clear(); updateGSel(); });
        gSend.setOnClickListener(v -> Share.send(this, chosenG(), ""));
        gDel.setOnClickListener(v -> Trash.request(this, chosenG(), () -> {
            List<Photo> l = new ArrayList<>();
            for (Photo p : gallery) if (!Trash.wasDeleted(p.id)) l.add(p);
            gSel.clear();
            setGallery(l);
            updateGSel();
        }));
        root.addView(gBar);
        root.addView(nav);

        ui.setContent(root);
        selectTab(0);

        if (canRead()) loadGalleryQuick();
        String goKey = getIntent().getStringExtra("go");
        if (goKey != null) photosList.post(() -> go(goKey));
        if (Build.VERSION.SDK_INT >= 33 && canRead() && !granted(Manifest.permission.READ_MEDIA_VIDEO)
                && !getSharedPreferences("set", MODE_PRIVATE).getBoolean("askedVideo", false)) {
            getSharedPreferences("set", MODE_PRIVATE).edit().putBoolean("askedVideo", true).apply();
            requestPermissions(new String[]{Manifest.permission.READ_MEDIA_VIDEO}, 2); // 동영상 정리용 (한 번만 물음)
        }
        // 전에 검사한 적 있으면 열 때 바로 (새 사진만) 검사
        boolean before = new java.io.File(getFilesDir(), "scan.bin").exists();
        if ((before || getIntent().getBooleanExtra("autoscan", false)) && canRead() && !Store.ready()) runScan();
    }

    void selectTab(int k) {
        tab = k;
        photosTab.setVisibility(k == 0 ? View.VISIBLE : View.GONE);
        if (gBar != null) gBar.setVisibility(k == 0 && !gSel.isEmpty() ? View.VISIBLE : View.GONE);
        if (k == 0) rowAdapter.notifyDataSetChanged();
        albumsView.setVisibility(k == 1 ? View.VISIBLE : View.GONE);
        cleanView.setVisibility(k == 2 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < 3; i++) {
            tabs[i].setTextColor(i == k ? Ui.ACC_L : Ui.SUB);
            tabs[i].setTypeface(i == k ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        lastShow = 0;
        update();
    }

    /** 검사 전이라도 사진 목록은 바로 보여줌 */
    void loadGalleryQuick() {
        new Thread(() -> {
            List<Photo> l = Scanner.query(getContentResolver());
            l.sort((a, b) -> Long.compare(b.date, a.date));
            runOnUiThread(() -> { if (!Store.ready()) setGallery(l); });
        }).start();
    }

    void setGallery(List<Photo> l) {
        gallery = l;
        rows.clear();
        Calendar now = Calendar.getInstance();
        String last = null;
        List<Photo> cur = null;
        int idx = 0;
        for (Photo p : l) {
            String h = dayLabel(p.date, now);
            if (!h.equals(last)) {
                rows.add(h);
                last = h;
                cur = null;
            }
            if (cur == null || cur.size() >= COLS) {
                cur = new ArrayList<>();
                rows.add(new Object[]{cur, idx});
            }
            cur.add(p);
            idx++;
        }
        rowAdapter.notifyDataSetChanged();
    }

    static String dayLabel(long t, Calendar now) {
        if (DateUtils.isToday(t)) return "오늘";
        if (DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS)) return "어제";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        String f = c.get(Calendar.YEAR) == now.get(Calendar.YEAR) ? "M월 d일 E요일" : "yyyy년 M월 d일 E요일";
        return DateFormat.format(f, t).toString();
    }

    class RowAdapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return rows.get(i) instanceof String ? 0 : 1; }

        @Override public View getView(int i, View cv, ViewGroup parent) {
            Object r = rows.get(i);
            if (r instanceof String) {
                TextView t = cv instanceof TextView ? (TextView) cv : new TextView(MainActivity.this);
                t.setText((String) r);
                t.setTextColor(Ui.TEXT);
                t.setTextSize(15);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(8));
                if (!gSel.isEmpty()) { // 고르는 중에는 날짜를 누르면 그날 사진 전부 고르기/빼기
                    List<Photo> day = dayPhotos(i);
                    boolean all = !day.isEmpty();
                    for (Photo p : day) if (!gSel.contains(p.id)) { all = false; break; }
                    t.setText(r + (all ? "   ✓ 모두 고름" : "   ○ 이 날 모두 고르기"));
                    t.setOnClickListener(v -> {
                        boolean on = true;
                        for (Photo p : day) if (!gSel.contains(p.id)) { on = false; break; }
                        for (Photo p : day) { if (on) gSel.remove(p.id); else gSel.add(p.id); }
                        updateGSel();
                    });
                } else t.setOnClickListener(null);
                return t;
            }
            Object[] o = (Object[]) r;
            @SuppressWarnings("unchecked") List<Photo> ps = (List<Photo>) o[0];
            int start = (Integer) o[1];
            LinearLayout line;
            if (cv instanceof LinearLayout && ((LinearLayout) cv).getChildCount() == COLS) line = (LinearLayout) cv;
            else {
                line = new LinearLayout(MainActivity.this);
                line.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                line.setPadding(ui.dp(1), ui.dp(1), ui.dp(1), ui.dp(1));
                for (int k = 0; k < COLS; k++) {
                    ThumbView tv = new ThumbView(MainActivity.this);
                    tv.showCheck = false;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lp.setMargins(ui.dp(1), 0, ui.dp(1), 0);
                    line.addView(tv, lp);
                }
            }
            for (int k = 0; k < COLS; k++) {
                ThumbView tv = (ThumbView) line.getChildAt(k);
                if (k < ps.size()) {
                    Photo p = ps.get(k);
                    tv.setVisibility(View.VISIBLE);
                    tv.show(p);
                    final int at = start + k;
                    tv.showCheck = !gSel.isEmpty();
                    tv.selected = gSel.contains(p.id);
                    tv.invalidate();
                    tv.setOnClickListener(v -> {
                        if (gSel.isEmpty()) ViewerActivity.open(MainActivity.this, gallery, at);
                        else { if (!gSel.remove(p.id)) gSel.add(p.id); updateGSel(); }
                    });
                    tv.setOnLongClickListener(v -> { if (!gSel.remove(p.id)) gSel.add(p.id); updateGSel(); return true; });
                } else {
                    tv.setVisibility(View.INVISIBLE);
                    tv.setOnClickListener(null);
                    tv.setOnLongClickListener(null);
                }
            }
            return line;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        ScanService.listener = this::update;
        lastShow = 0;
        update();
    }

    @Override protected void onPause() {
        super.onPause();
        ScanService.listener = null;
    }

    long lastShow;
    List<Photo> shownAll;

    /** 검사 상태에 맞춰 화면 갱신 */
    void update() {
        int ph = ScanService.phase;
        scanning = ph != ScanService.IDLE;
        // 위쪽 상태줄
        if (ph == ScanService.IDLE) {
            topBar.setVisibility(View.INVISIBLE);
            topStatus.setText(Store.ready() ? Store.all.size() + "장" : "");
        } else {
            topBar.setVisibility(View.VISIBLE);
            topBar.setMax(Math.max(1, ScanService.total));
            topBar.setProgress(ScanService.done);
            topStatus.setText((ph == ScanService.BASIC ? "사진 살펴보는 중 " : "얼굴·문서 분석 중 ")
                    + ScanService.done + "/" + ScanService.total);
        }
        if (!canRead()) {
            emptyText.setText("폰의 사진을 갤러리처럼 보고\n문서·인물별로 묶어 드려요.\n\n사진은 폰 밖으로 나가지 않아요.");
            emptyBtn.setVisibility(View.VISIBLE);
        } else {
            emptyText.setText("사진을 불러오는 중…");
            emptyBtn.setVisibility(View.GONE);
        }
        // 정리 탭 버튼·진행
        if (ph != ScanService.IDLE) {
            bar.setVisibility(View.VISIBLE);
            bar.setMax(Math.max(1, ScanService.total));
            bar.setProgress(ScanService.done);
            scanBtn.setText(ph == ScanService.BASIC ? "검사 멈추기" : "분석 멈추기");
            status.setText(ph == ScanService.BASIC ? "사진 살펴보는 중… " + ScanService.done + " / " + ScanService.total + "장"
                    : "얼굴·문서 분석 중… " + ScanService.done + " / " + ScanService.total + "장 (화면을 꺼도 계속해요)");
        } else {
            bar.setVisibility(View.GONE);
            scanBtn.setText(Store.ready() ? "다시 검사" : "사진 검사 시작");
        }
        if (!Store.ready()) return;
        if (shownAll != Store.all) { shownAll = Store.all; setGallery(Store.all); lastSuggest = 0; }
        if (tab == 0 && System.currentTimeMillis() - lastSuggest > 8000) { lastSuggest = System.currentTimeMillis(); buildSuggestions(); }
        long now = System.currentTimeMillis();
        if (ph != ScanService.ML || now - lastShow > 5000 || (tab == 1 && albumsCol.getChildCount() == 0)) {
            lastShow = now;
            if (tab == 1) buildAlbums();
            if (tab == 2) showResults();
        }
    }

    String[] perms() {
        List<String> p = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) { p.add(Manifest.permission.READ_MEDIA_IMAGES); p.add(Manifest.permission.READ_MEDIA_VIDEO); }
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
            loadGalleryQuick();
            runScan();
        } else {
            selectTab(2);
            status.setText("사진 접근을 허용해야 검사할 수 있어요. 아래 버튼으로 설정에서 '사진 및 동영상 → 항상 모두 허용'을 골라 주세요.");
            permBtn.setVisibility(View.VISIBLE);
        }
    }

    void runScan() {
        ScanService.start(this);
        update();
    }

    /** 갤러리 위 추천 카드: 지금 사진에서 찾은 것만 보여줌 */
    void buildSuggestions() {
        suggest.removeAllViews();
        if (!Store.ready()) return;
        // 지난 해 오늘
        List<Photo> ago = new ArrayList<>();
        Calendar now = Calendar.getInstance();
        for (Photo p : Store.all) {
            if (p.isScreenshot() || p.isMessenger()) continue;
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(p.date);
            if (c.get(Calendar.YEAR) >= now.get(Calendar.YEAR)) continue;
            int d = Math.abs(c.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR));
            if (d <= 3 || d >= 362) ago.add(p);
        }
        if (!ago.isEmpty()) card("📅 지난 해 오늘", ago.size() + "장의 추억", ago.get(0),
                () -> AlbumsActivity.open(this, "지난 해 오늘", ago));
        if (!Store.sensitive.isEmpty()) card("🔒 개인정보가 보여요", "신분증·카드번호 등 " + Store.sensitive.size() + "장",
                Store.sensitive.get(0), () -> openReview(Store.SENSITIVE));
        int closed = 0;
        Photo closedCover = null;
        for (List<Photo> g : Store.similar) for (Photo p : g) if (p.eyesClosed()) { closed++; if (closedCover == null) closedCover = p; }
        if (closed > 0) card("😑 눈 감은 사진 " + closed + "장", "베스트컷만 남기기", closedCover, () -> openReview(Store.SIMILAR));
        else if (!Store.similar.isEmpty()) card("✨ 베스트컷 고르기", "비슷한 사진 " + Store.similar.size() + "묶음",
                Store.similar.get(0).get(0), () -> openReview(Store.SIMILAR));
        if (!Store.schedules.isEmpty()) card("📅 사진 속 일정 " + Store.schedules.size() + "개", "캘린더에 넣기",
                Store.schedules.get(0), () -> AlbumsActivity.open(this, "일정이 담긴 사진", Store.schedules));
        List<Events.Event> evs = Events.build(Store.all);
        if (!evs.isEmpty()) {
            Events.Event e = evs.get(0);
            card((e.trip ? "✈️ " : "👥 ") + EventsActivity.title(e), "사람별로 사진 보내기", e.photos.get(0), () -> {
                EventsActivity.current = e;
                startActivity(new Intent(this, EventActivity.class));
            });
        }
        long week = System.currentTimeMillis() - 7L * 86400_000L;
        int oldMemo = 0;
        for (Photo p : Store.memo) if (p.date < week) oldMemo++;
        if (oldMemo > 0) card("📝 지난 메모 사진 " + oldMemo + "장", "주차·송장·와이파이 정리", Store.memo.get(0), () -> openReview(Store.MEMO));
        long vb = Store.bytes(Store.vBig);
        if (vb > 0) card("🎬 큰 동영상 " + Store.size(vb), Store.vBig.size() + "개 정리하기", Store.vBig.get(0), () -> openReview(Store.VBIG));
        if (!Store.docs.isEmpty()) card("📄 문서 " + Store.docs.size() + "장", "글자로 찾기·영수증 내보내기", Store.docs.get(0),
                () -> startActivity(new Intent(this, GridActivity.class).putExtra("kind", "docs")));
        if (!People.list.isEmpty()) {
            People.Person p = People.list.get(0);
            card("📈 " + p.label() + " 성장 기록", "연도별·콜라주", p.cover().photo,
                    () -> startActivity(new Intent(this, GrowthActivity.class).putExtra("id", p.id)));
        }
        if (ScanService.phase == ScanService.ML) card("🔍 분석 중", ScanService.done + " / " + ScanService.total + "장", null, () -> selectTab(2));
    }

    // ---- 바로가기 ----
    static final String[][] FEATURES = {
            {"people", "👤", "인물"}, {"docs", "📄", "문서"}, {"events", "🎉", "모임·여행"}, {"together", "👥", "같이 찍은"},
            {"map", "🗺", "지도"}, {"clean", "🧹", "정리"}, {"privacy", "🔒", "개인정보"}, {"schedule", "📅", "일정"},
            {"video", "🎬", "동영상"}, {"ago", "🕰", "지난 해 오늘"}};

    int uses(String k) { return getSharedPreferences("use", MODE_PRIVATE).getInt(k, 0); }

    /** 기능 열기 (쓴 횟수를 세서 바로가기 순서에 반영) */
    void go(String k) {
        getSharedPreferences("use", MODE_PRIVATE).edit().putInt(k, uses(k) + 1).apply();
        if (!Store.ready() && !k.equals("clean")) {
            android.widget.Toast.makeText(this, "사진 검사가 끝나면 쓸 수 있어요", android.widget.Toast.LENGTH_SHORT).show();
            selectTab(2);
            return;
        }
        switch (k) {
            case "people": startActivity(new Intent(this, PeopleActivity.class)); break;
            case "docs": startActivity(new Intent(this, GridActivity.class).putExtra("kind", "docs")); break;
            case "events": startActivity(new Intent(this, EventsActivity.class)); break;
            case "together": startActivity(new Intent(this, PeopleActivity.class).putExtra("pick", true)); break;
            case "map": startActivity(new Intent(this, MapActivity.class)); break;
            case "clean": selectTab(2); break;
            case "privacy": openReview(Store.SENSITIVE); break;
            case "schedule": AlbumsActivity.open(this, "일정이 담긴 사진", Store.schedules); break;
            case "video": openReview(Store.VBIG); break;
            case "ago": {
                List<Photo> ago = new ArrayList<>();
                Calendar now = Calendar.getInstance();
                for (Photo p : Store.all) {
                    Calendar c = Calendar.getInstance();
                    c.setTimeInMillis(p.date);
                    if (c.get(Calendar.YEAR) >= now.get(Calendar.YEAR)) continue;
                    int d = Math.abs(c.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR));
                    if (d <= 3 || d >= 362) ago.add(p);
                }
                AlbumsActivity.open(this, "지난 해 오늘", ago);
                break;
            }
        }
        buildQuick();
    }

    List<String[]> ordered() {
        List<String[]> l = new ArrayList<>(java.util.Arrays.asList(FEATURES));
        l.sort((a, b) -> uses(b[0]) - uses(a[0])); // 같은 횟수면 원래 순서 유지
        return l;
    }

    void buildQuick() {
        quick.removeAllViews();
        for (String[] f : ordered()) {
            LinearLayout cell = ui.column();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(ui.dp(4), 0, ui.dp(4), 0);
            TextView ic = new TextView(this);
            ic.setText(f[1]);
            ic.setTextSize(22);
            ic.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(0xFF1E212A);
            g.setStroke(ui.dp(1), Ui.CARD_STROKE);
            ic.setBackground(g);
            cell.addView(ic, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)));
            TextView lb = ui.text(cell, f[2], 11.5f, Ui.SUB);
            lb.setGravity(Gravity.CENTER);
            lb.setSingleLine(true);
            lb.setPadding(0, ui.dp(3), 0, 0);
            cell.setOnClickListener(v -> go(f[0]));
            quick.addView(cell, new LinearLayout.LayoutParams(ui.dp(66), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        updateAppShortcuts();
    }

    /** 앱 아이콘을 길게 눌렀을 때 나오는 바로가기 (많이 쓴 4개) */
    void updateAppShortcuts() {
        try {
            android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
            if (sm == null) return;
            List<android.content.pm.ShortcutInfo> list = new ArrayList<>();
            int n = 0;
            for (String[] f : ordered()) {
                if (n++ >= 4) break;
                Intent i = new Intent(Intent.ACTION_VIEW, null, this, MainActivity.class).putExtra("go", f[0])
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                list.add(new android.content.pm.ShortcutInfo.Builder(this, f[0])
                        .setShortLabel(f[2])
                        .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher))
                        .setIntent(i).build());
            }
            sm.setDynamicShortcuts(list);
        } catch (Exception ignored) { }
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String k = i.getStringExtra("go");
        if (k != null) go(k);
    }

    // ---- 갤러리에서 골라서 지우기·보내기 (사진을 길게 누르면 시작) ----
    List<Photo> chosenG() {
        List<Photo> l = new ArrayList<>();
        for (Photo p : gallery) if (gSel.contains(p.id)) l.add(p);
        return l;
    }

    void updateGSel() {
        gBar.setVisibility(gSel.isEmpty() || tab != 0 ? View.GONE : View.VISIBLE);
        long b = 0;
        for (Photo p : gallery) if (gSel.contains(p.id)) b += p.size;
        gDel.setText("🗑 " + gSel.size() + "장 · " + Store.size(b));
        rowAdapter.notifyDataSetChanged();
    }

    /** 날짜 제목 줄 아래, 다음 제목 전까지의 사진 */
    @SuppressWarnings("unchecked")
    List<Photo> dayPhotos(int headerPos) {
        List<Photo> l = new ArrayList<>();
        for (int k = headerPos + 1; k < rows.size() && !(rows.get(k) instanceof String); k++)
            l.addAll((List<Photo>) ((Object[]) rows.get(k))[0]);
        return l;
    }

    @Override public void onBackPressed() {
        if (!gSel.isEmpty()) { gSel.clear(); updateGSel(); return; }
        super.onBackPressed();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Trash.onResult(this, req, res);
    }

    void openReview(String kind) { startActivity(new Intent(this, ReviewActivity.class).putExtra("kind", kind)); }

    void card(String title, String sub, Photo cover, Runnable go) {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(ui.cardBg());
        c.setPadding(ui.dp(8), ui.dp(8), ui.dp(14), ui.dp(8));
        if (cover != null) {
            ThumbView t = new ThumbView(this);
            t.showCheck = false;
            t.setClickable(false);
            t.show(cover);
            t.setClipToOutline(true);
            android.graphics.drawable.GradientDrawable r = new android.graphics.drawable.GradientDrawable();
            r.setCornerRadius(ui.dp(12));
            t.setBackground(r);
            c.addView(t, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)));
        }
        LinearLayout col = ui.column();
        col.setPadding(ui.dp(10), 0, 0, 0);
        TextView a = ui.text(col, title, 14, Ui.TEXT);
        a.setTypeface(Typeface.DEFAULT_BOLD);
        a.setSingleLine(true);
        TextView b = ui.text(col, sub + " ›", 12.5f, Ui.ACC_L);
        b.setSingleLine(true);
        c.addView(col);
        c.setOnClickListener(v -> go.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, ui.dp(8), 0);
        suggest.addView(c, lp);
    }

    void buildAlbums() {
        albumsCol.removeAllViews();
        // ---- 인물: 얼굴 동그라미 한 줄 ----
        LinearLayout pc = ui.card(albumsCol, "인물");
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
        LinearLayout ac = ui.card(albumsCol, "앨범");
        Photo placeCover = null;
        for (Photo p : Store.all) if (p.hasLocation()) { placeCover = p; break; }
        List<Object[]> tiles = new ArrayList<>();
        tiles.add(new Object[]{"📄 문서", Store.docs, (Runnable) () -> startActivity(new Intent(this, GridActivity.class).putExtra("kind", "docs"))});
        List<Events.Event> evs = Events.build(Store.all);
        List<Photo> evCover = new ArrayList<>();
        for (Events.Event e : evs) evCover.add(e.photos.get(0));
        tiles.add(new Object[]{"🎉 모임·여행", evCover, (Runnable) () -> startActivity(new Intent(this, EventsActivity.class))});
        List<Photo> ago = new ArrayList<>();
        java.util.Calendar nowC = java.util.Calendar.getInstance();
        for (Photo p : Store.all) {
            if (p.isScreenshot() || p.isMessenger()) continue;
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(p.date);
            if (c.get(java.util.Calendar.YEAR) >= nowC.get(java.util.Calendar.YEAR)) continue;
            int d = Math.abs(c.get(java.util.Calendar.DAY_OF_YEAR) - nowC.get(java.util.Calendar.DAY_OF_YEAR));
            if (d <= 3 || d >= 362) ago.add(p);
        }
        if (!ago.isEmpty()) tiles.add(0, new Object[]{"📅 지난 해 오늘", ago, (Runnable) () -> AlbumsActivity.open(this, "지난 해 오늘", ago)});
        if (!Store.schedules.isEmpty()) tiles.add(new Object[]{"📅 일정이 담긴 사진", Store.schedules, (Runnable) () -> AlbumsActivity.open(this, "일정이 담긴 사진", Store.schedules)});
        tiles.add(new Object[]{"🗓 월별", Store.all, (Runnable) () -> startActivity(new Intent(this, AlbumsActivity.class).putExtra("kind", "month"))});
        List<Photo> withLoc = new ArrayList<>();
        if (placeCover != null) withLoc.add(placeCover);
        tiles.add(new Object[]{"📍 장소별", withLoc, (Runnable) () -> startActivity(new Intent(this, AlbumsActivity.class).putExtra("kind", "place"))});
        tiles.add(new Object[]{"🗺 지도", withLoc, (Runnable) () -> startActivity(new Intent(this, MapActivity.class))});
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
            boolean count = !"🗓 월별".equals(t[0]) && !"📍 장소별".equals(t[0]) && !"🗺 지도".equals(t[0]);
            tv.set((String) t[0], l.size(), l.isEmpty() ? null : l.get(0));
            if ("🎉 모임·여행".equals(t[0])) tv.count.setText(l.size() + "번");
            if (!count) tv.count.setText(l.isEmpty() ? "위치 정보 없음" : "보기 ›");
            Runnable r = (Runnable) t[2];
            tv.setOnClickListener(v -> r.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(col % 2 == 0 ? 0 : ui.dp(5), 0, col % 2 == 0 ? ui.dp(5) : 0, 0);
            row.addView(tv, lp);
            col++;
        }
        if (col % 2 == 1 && row != null) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout o = ui.card(albumsCol, "갤러리 폴더 정리");
        ui.row(o, "날짜·장소별 폴더로 옮기기", "갤러리에서도 '2026년 12월', '제주' 앨범으로 보이게", "")
                .setOnClickListener(v -> startActivity(new Intent(this, OrganizeActivity.class)));    }

    void showResults() {
        results.removeAllViews();
        int n = Store.all.size();
        long cleanable = Store.bytes(Store.vBig) / 2 + Store.bytes(Store.vShort) + Store.extraBytes(Store.vDup)
                + Store.extraBytes(Store.dup) + Store.extraBytes(Store.similar)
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

        LinearLayout pv = ui.card(results, "🔒 개인정보");
        listRow(pv, "개인정보가 보이는 사진", "주민등록번호·카드번호·계좌번호·신분증이 찍힌 사진", Store.sensitive, Store.SENSITIVE);
        ui.body(pv, "사진을 보낼 때 '안전하게 보내기'를 고르면 위치 정보를 지우고 번호를 가려서 보내요.");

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
        ui.divider(c);
        listRow(c, "메모용 사진", "주차 위치·택배 송장·와이파이 — 일주일 지나면 정리", Store.memo, Store.MEMO);

        LinearLayout vc = ui.card(results, "🎬 동영상");
        if (Store.videos.isEmpty()) {
            ui.body(vc, Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.READ_MEDIA_VIDEO)
                    ? "동영상 접근을 허용하면 큰 동영상·짧은 동영상·똑같은 동영상을 찾아 드려요."
                    : "동영상이 없어요.");
        } else {
            listRow(vc, "큰 동영상", "100MB 넘는 동영상 (용량 큰 순)", Store.vBig, Store.VBIG);
            ui.divider(vc);
            listRow(vc, "짧은 동영상", "3초도 안 되는, 실수로 찍힌 동영상", Store.vShort, Store.VSHORT);
            ui.divider(vc);
            groupRow(vc, "똑같은 동영상", "크기·길이가 똑같은 동영상", Store.vDup, Store.VDUP);
        }


    }

    void groupRow(LinearLayout c, String t, String sub, List<List<Photo>> g, String kind) {
        String right = g.isEmpty() ? "없음" : g.size() + "묶음 · " + Store.size(Store.extraBytes(g));
        ui.row(c, t, sub, right).setOnClickListener(v -> open(kind));
    }

    void listRow(LinearLayout c, String t, String sub, List<Photo> l, String kind) {
        String right = l.isEmpty() ? "없음" : l.size() + (kind.startsWith("v") ? "개 · " : "장 · ") + Store.size(Store.bytes(l));
        ui.row(c, t, sub, right).setOnClickListener(v -> open(kind));
    }

    void open(String kind) {
        startActivity(new Intent(this, ReviewActivity.class).putExtra("kind", kind));
    }
}
