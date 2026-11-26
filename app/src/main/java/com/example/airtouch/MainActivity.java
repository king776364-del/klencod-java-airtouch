package com.example.airtouch;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private TextView status;
    private final Handler handler = new Handler();

    interface Action { void run(AirService s); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 48, 32, 32);
        root.setBackgroundColor(Color.parseColor("#121212"));

        TextView title = new TextView(this);
        title.setText("Air Touch");
        title.setTextSize(26);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(16);
        status.setPadding(0, 24, 0, 24);
        status.setGravity(Gravity.CENTER);
        root.addView(status);

        Button enable = new Button(this);
        enable.setText("1) تفعيل خدمة التحكم (إمكانية الوصول)");
        enable.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(enable);

        Button start = new Button(this);
        start.setText("2) تشغيل الكاميرا والإيماءات");
        start.setOnClickListener(v -> startGestures());
        root.addView(start);

        Button stop = new Button(this);
        stop.setText("إيقاف الإيماءات");
        stop.setOnClickListener(v -> {
            stopService(new Intent(this, GestureService.class));
            GestureService.running = false;
            refreshStatus();
        });
        root.addView(stop);

        TextView guide = new TextView(this);
        guide.setText("الإيماءات (ارفع يدك أمام الكاميرا الأمامية):\n"
                + "• تحريك اليد يميناً: الفيديو التالي\n"
                + "• تحريك اليد يساراً: الفيديو السابق\n"
                + "• تحريك اليد للأعلى: رفع الصوت\n"
                + "• تحريك اليد للأسفل: خفض الصوت\n"
                + "• كف مفتوحة ثابتة ثانية: تشغيل/إيقاف\n"
                + "• علامة النصر ✌ ثابتة ثانية: رجوع");
        guide.setTextColor(Color.LTGRAY);
        guide.setPadding(0, 24, 0, 8);
        root.addView(guide);

        TextView hint = new TextView(this);
        hint.setText("اختبار الأوامر يدوياً (تُنفذ بعد 3 ثوانٍ):");
        hint.setTextColor(Color.LTGRAY);
        hint.setPadding(0, 16, 0, 8);
        root.addView(hint);

        LinearLayout tests = new LinearLayout(this);
        tests.setOrientation(LinearLayout.VERTICAL);

        addTest(tests, "سحب للأعلى", s -> s.swipe(AirService.UP));
        addTest(tests, "سحب للأسفل", s -> s.swipe(AirService.DOWN));
        addTest(tests, "سحب لليسار", s -> s.swipe(AirService.LEFT));
        addTest(tests, "سحب لليمين", s -> s.swipe(AirService.RIGHT));
        addTest(tests, "نقرة بالمنتصف", s -> s.tap());
        addTest(tests, "رفع الصوت", s -> s.volume(true));
        addTest(tests, "خفض الصوت", s -> s.volume(false));
        addTest(tests, "تشغيل / إيقاف", s -> s.playPause());
        addTest(tests, "رجوع", s -> s.back());
        addTest(tests, "الرئيسية", s -> s.home());
        addTest(tests, "التطبيقات الأخيرة", s -> s.recents());
        addTest(tests, "الإشعارات", s -> s.notifications());

        ScrollView scroll = new ScrollView(this);
        scroll.addView(tests);
        root.addView(scroll);

        setContentView(root);
    }

    private void startGestures() {
        if (AirService.instance == null) {
            Toast.makeText(this, "فعّل خدمة التحكم أولاً (الزر 1)", Toast.LENGTH_LONG).show();
            return;
        }
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.CAMERA);
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), 7);
            return;
        }
        launchService();
    }

    private void launchService() {
        Intent i = new Intent(this, GestureService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        handler.postDelayed(this::refreshStatus, 500);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == 7 && checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            launchService();
        } else if (code == 7) {
            Toast.makeText(this, "الكاميرا مطلوبة للإيماءات", Toast.LENGTH_LONG).show();
        }
    }

    private void addTest(LinearLayout parent, String label, Action a) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setOnClickListener(v -> {
            if (AirService.instance == null) {
                Toast.makeText(this, "فعّل الخدمة أولاً", Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(this, "ستُنفذ بعد 3 ثوانٍ", Toast.LENGTH_SHORT).show();
            handler.postDelayed(() -> {
                if (AirService.instance != null) a.run(AirService.instance);
            }, 3000);
        });
        parent.addView(btn);
    }

    private void refreshStatus() {
        boolean on = AirService.instance != null;
        String s = (on ? "خدمة التحكم: مفعّلة ✓" : "خدمة التحكم: غير مفعّلة")
                + "\n" + (GestureService.running ? "الإيماءات: تعمل ✓" : "الإيماءات: متوقفة");
        status.setText(s);
        status.setTextColor(on ? Color.GREEN : Color.RED);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }
}