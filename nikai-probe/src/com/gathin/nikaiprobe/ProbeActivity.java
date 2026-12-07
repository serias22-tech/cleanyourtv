package com.gathin.nikaiprobe;

import android.app.Activity;
import android.os.Bundle;
import android.os.Process;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class ProbeActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(48,32,48,32);
        TextView title = new TextView(this);
        title.setText("NIKAI - Local ADB diagnostic");
        title.setTextSize(26);
        panel.addView(title);
        Button test = new Button(this);
        test.setText("Test local ADB / اختبار الاتصال");
        panel.addView(test);
        TextView result = new TextView(this);
        result.setTextSize(18);
        result.setText("App UID: " + Process.myUid() + "\n127.0.0.1:5555\nRead-only: id");
        panel.addView(result);
        setContentView(panel);
        test.requestFocus();
        test.setOnClickListener(v -> {
            test.setEnabled(false);
            result.setText("Testing...");
            new Thread(() -> {
                String output;
                try { output = LocalProbe.run(); }
                catch (Exception e) { output = "FAILED: " + e.getClass().getSimpleName() + ": " + e.getMessage(); }
                final String report = "App UID: " + Process.myUid() + "\n" + output;
                runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) { result.setText(report); test.setEnabled(true); } });
            }, "local-probe").start();
        });
    }
}
