package com.kongkj.photoclean;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 화면을 꺼도 계속 도는 검사. 1단계: 정리용 검사(빠름) → 2단계: 얼굴·문서 분석(느림) */
public class ScanService extends Service {
    public static final int IDLE = 0, BASIC = 1, ML = 2;
    public static volatile int phase = IDLE;
    public static volatile int done, total;
    public static volatile boolean stop;
    /** 화면이 보고 있으면 진행 상황을 알려줌 (메인 스레드에서 불림) */
    public static Runnable listener;

    static final Handler MAIN = new Handler(Looper.getMainLooper());
    static final String CH = "scan";
    NotificationManager nm;
    long lastNotify;

    public static void start(Context c) {
        if (phase != IDLE) return;
        stop = false;
        c.startForegroundService(new Intent(c, ScanService.class));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "사진 검사", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, notif("사진 검사 준비 중…", 0, 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        if (phase == IDLE) {
            phase = BASIC;
            new Thread(this::run).start();
        }
        return START_NOT_STICKY;
    }

    @Override public void onTimeout(int startId, int fgsType) { // 안드로이드 15+: 하루 6시간 제한
        stop = true;
        Scanner.cancel = true;
    }

    Notification notif(String text, int d, int t) {
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CH)
                .setSmallIcon(android.R.drawable.ic_menu_gallery)
                .setContentTitle("사진싹")
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true);
        if (t > 0) b.setProgress(t, d, false);
        return b.build();
    }

    void progress(String text, int d, int t) {
        done = d;
        total = t;
        long now = System.currentTimeMillis();
        if (now - lastNotify > 1500 || d == t) {
            lastNotify = now;
            nm.notify(1, notif(text, d, t));
        }
        tell();
    }

    static void tell() {
        MAIN.post(() -> { if (listener != null) listener.run(); });
    }

    void run() {
        try {
            // 1단계
            List<Photo> all = Scanner.scan(this, (d, t) -> progress("사진 살펴보는 중 " + d + " / " + t, d, t));
            Ml.load(this, all);
            Store.videos = Videos.query(getContentResolver());
            Store.set(all);
            People.build(this, all);
            phase = ML;
            tell();
            if (stop || Scanner.cancel) return;

            // 2단계
            Ml.init(this);
            List<Photo> todo = new ArrayList<>();
            for (Photo p : all) if (!p.ml || Ml.needsReocr(p) || Ml.needsFaceAttr(p) || Ml.needsLabel(p)) todo.add(p);
            final int t = all.size();
            final AtomicInteger d = new AtomicInteger(t - todo.size());
            progress("얼굴·문서 분석 중", d.get(), t);
            ExecutorService ex = Executors.newFixedThreadPool(2);
            for (Photo p : todo) {
                ex.execute(() -> {
                    if (stop) return;
                    if (!p.ml) Ml.analyze(getContentResolver(), p);
                    else {
                        if (Ml.needsReocr(p)) Ml.reocr(getContentResolver(), p);
                        if (Ml.needsFaceAttr(p)) Ml.faceAttr(getContentResolver(), p);
                        if (Ml.needsLabel(p)) Ml.relabel(getContentResolver(), p);
                    }
                    int n = d.incrementAndGet();
                    if (n % 300 == 0) { Ml.save(this, all); rebuildLater(all); }
                    progress("얼굴·문서 분석 중 " + n + " / " + t, n, t);
                });
            }
            ex.shutdown();
            ex.awaitTermination(12, TimeUnit.HOURS);
            Ml.save(this, all);
            Docs.clearCache();
            Store.rebuild();
            People.build(this, Store.all);
        } catch (Throwable ignored) {
        } finally {
            phase = IDLE;
            tell();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    /** 분석 도중에도 인물·문서가 조금씩 보이게 */
    void rebuildLater(List<Photo> all) {
        Store.rebuild();
        People.build(this, Store.all);
        tell();
    }
}
