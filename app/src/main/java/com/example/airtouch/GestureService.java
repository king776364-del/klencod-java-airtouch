package com.example.airtouch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.widget.Toast;

import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleService;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GestureService extends LifecycleService {

    private static final String MODEL_URL =
            "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task";

    public static boolean running = false;

    private static final int HAND_RIGHT = 1, HAND_LEFT = 2, HAND_UP = 3, HAND_DOWN = 4,
            OPEN_HOLD = 5, VICTORY_HOLD = 6;

    private static class Pt {
        long t;
        float x, y;
        Pt(long t, float x, float y) { this.t = t; this.x = x; this.y = y; }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService analysisExec = Executors.newSingleThreadExecutor();
    private HandLandmarker landmarker;
    private ProcessCameraProvider provider;
    private boolean started = false;

    private final ArrayDeque<Pt> track = new ArrayDeque<>();
    private int pose = 0;
    private long poseStart = 0, lastFire = 0;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        int r = super.onStartCommand(intent, flags, startId);
        startForegroundCompat();
        if (!started) {
            started = true;
            running = true;
            worker.execute(this::prepare);
        }
        return START_STICKY;
    }

    private void startForegroundCompat() {
        String ch = "air";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(ch, "Air Touch",
                    NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, ch) : new Notification.Builder(this);
        Notification n = nb.setContentTitle("Air Touch يعمل")
                .setContentText("التحكم بالإيماءات مفعّل")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
        } else {
            startForeground(1, n);
        }
    }

    private void prepare() {
        try {
            File f = new File(getFilesDir(), "hand_landmarker.task");
            if (!f.exists() || f.length() < 1000000) {
                toast("جارٍ تحميل نموذج اليد (مرة واحدة فقط)...");
                download(f);
            }
            byte[] bytes = new byte[(int) f.length()];
            try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
                in.readFully(bytes);
            }
            ByteBuffer buf = ByteBuffer.allocateDirect(bytes.length);
            buf.put(bytes);
            buf.position(0);

            BaseOptions base = BaseOptions.builder().setModelAssetBuffer(buf).build();
            HandLandmarker.HandLandmarkerOptions o =
                    HandLandmarker.HandLandmarkerOptions.builder()
                            .setBaseOptions(base)
                            .setNumHands(1)
                            .setRunningMode(RunningMode.IMAGE)
                            .build();
            landmarker = HandLandmarker.createFromOptions(this, o);
            main.post(this::startCamera);
        } catch (Exception e) {
            toast("خطأ: " + e.getMessage());
            main.post(this::stopSelf);
        }
    }

    private void download(File dest) throws Exception {
        File tmp = new File(dest.getPath() + ".tmp");
        HttpURLConnection c = (HttpURLConnection) new URL(MODEL_URL).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        }
        if (!tmp.renameTo(dest)) throw new Exception("تعذر حفظ النموذج");
    }

    private void startCamera() {
        final ListenableFuture<ProcessCameraProvider> fut = ProcessCameraProvider.getInstance(this);
        fut.addListener(() -> {
            try {
                provider = fut.get();
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setTargetResolution(new Size(480, 360))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build();
                analysis.setAnalyzer(analysisExec, this::analyze);
                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis);
                toast("الإيماءات جاهزة");
            } catch (Exception e) {
                toast("تعذر تشغيل الكاميرا: " + e.getMessage());
                stopSelf();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyze(ImageProxy image) {
        try {
            Bitmap bmp = image.toBitmap();
            Matrix m = new Matrix();
            m.postRotate(image.getImageInfo().getRotationDegrees());
            m.postScale(-1f, 1f);
            Bitmap up = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            HandLandmarkerResult r = landmarker.detect(new BitmapImageBuilder(up).build());
            long now = System.currentTimeMillis();
            if (r.landmarks().isEmpty()) {
                track.clear();
                pose = 0;
            } else {
                process(r.landmarks().get(0), now);
            }
        } catch (Exception ignored) {
        } finally {
            image.close();
        }
    }

    private void process(List<NormalizedLandmark> lm, long now) {
        float x = lm.get(9).x(), y = lm.get(9).y();
        track.addLast(new Pt(now, x, y));
        while (!track.isEmpty() && now - track.peekFirst().t > 500) track.removeFirst();

        Pt first = track.peekFirst();
        float dx = x - first.x, dy = y - first.y;
        long dt = now - first.t;

        if (now - lastFire > 900 && dt > 150) {
            float ax = Math.abs(dx), ay = Math.abs(dy);
            if (ax > 0.28f && ax > 1.5f * ay) {
                fire(dx > 0 ? HAND_RIGHT : HAND_LEFT);
                return;
            } else if (ay > 0.28f && ay > 1.5f * ax) {
                fire(dy > 0 ? HAND_DOWN : HAND_UP);
                return;
            }
        }

        int p = detectPose(lm);
        boolean still = Math.abs(dx) < 0.08f && Math.abs(dy) < 0.08f;
        if (p != 0 && p == pose && still) {
            if (now - poseStart > 900 && now - lastFire > 1200) {
                fire(p == 1 ? OPEN_HOLD : VICTORY_HOLD);
            }
        } else {
            pose = p;
            poseStart = now;
        }
    }

    private int detectPose(List<NormalizedLandmark> lm) {
        boolean idx = lm.get(8).y() < lm.get(6).y();
        boolean mid = lm.get(12).y() < lm.get(10).y();
        boolean ring = lm.get(16).y() < lm.get(14).y();
        boolean pink = lm.get(20).y() < lm.get(18).y();
        if (idx && mid && ring && pink) return 1;
        if (idx && mid && !ring && !pink) return 2;
        return 0;
    }

    private void fire(final int code) {
        lastFire = System.currentTimeMillis();
        track.clear();
        pose = 0;
        main.post(() -> {
            AirService s = AirService.instance;
            if (s == null) return;
            switch (code) {
                case HAND_RIGHT: s.swipe(AirService.UP); break;
                case HAND_LEFT: s.swipe(AirService.DOWN); break;
                case HAND_UP: s.volume(true); break;
                case HAND_DOWN: s.volume(false); break;
                case OPEN_HOLD: s.playPause(); break;
                case VICTORY_HOLD: s.back(); break;
            }
        });
    }

    private void toast(final String msg) {
        main.post(() -> Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_LONG).show());
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        running = false;
        if (provider != null) provider.unbindAll();
        if (landmarker != null) landmarker.close();
        worker.shutdownNow();
        analysisExec.shutdownNow();
    }
}