package io.github.mbanucu.serversupervisor;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Simple control and status screen for the Server Supervisor service. */
public class MainActivity extends Activity {

    private TextView status;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final float d = getResources().getDisplayMetrics().density;
        final int p = (int) (20 * d);
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(p, p, p, p);

        TextView title = new TextView(this);
        title.setText("Server Supervisor");
        title.setTextSize(24);
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(16);
        status.setLineSpacing(0, 1.3f);
        status.setPadding(0, p / 2, 0, p);
        root.addView(status);

        root.addView(button("Start", d, new View.OnClickListener() {
            public void onClick(View v) {
                startSupervisor();
            }
        }));
        root.addView(button("Stop", d, new View.OnClickListener() {
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, SupervisorService.class));
            }
        }));
        root.addView(button("Repair now", d, new View.OnClickListener() {
            public void onClick(View v) {
                SupervisorService.repair(MainActivity.this);
            }
        }));
        root.addView(button("Allow background (battery)", d, new View.OnClickListener() {
            public void onClick(View v) {
                requestBatteryExemption();
            }
        }));

        // Android 15 draws edge-to-edge; keep content clear of status/navigation bars.
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int l, t, r, b;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets i = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    l = i.left;
                    t = i.top;
                    r = i.right;
                    b = i.bottom;
                } else {
                    l = insets.getSystemWindowInsetLeft();
                    t = insets.getSystemWindowInsetTop();
                    r = insets.getSystemWindowInsetRight();
                    b = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(p + l, p + t, p + r, p + b);
                if (Build.VERSION.SDK_INT >= 30) {
                    return WindowInsets.CONSUMED;
                }
                return insets;
            }
        });

        setContentView(root);
        requestNotificationPermission();
    }

    private Button button(String label, float d, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (12 * d);
        b.setLayoutParams(lp);
        return b;
    }

    private void startSupervisor() {
        Intent s = new Intent(this, SupervisorService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(s);
        } else {
            startService(s);
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 1);
        }
    }

    private void requestBatteryExemption() {
        if (Build.VERSION.SDK_INT < 23) {
            return;
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    private String fmt(long ms) {
        if (ms <= 0) {
            return "never";
        }
        return new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(ms));
    }

    private void refresh() {
        StringBuilder sb = new StringBuilder();
        sb.append("Service: ").append(SupervisorService.running ? "running" : "stopped").append("\n");
        sb.append("Status: ").append(SupervisorService.statusText).append("\n");
        sb.append("Last healthy: ").append(fmt(SupervisorService.lastOk)).append("\n");
        sb.append("Last check: ").append(fmt(SupervisorService.lastCheck)).append("\n");
        sb.append("Checks run: ").append(SupervisorService.checkCount).append("\n");
        sb.append("Repairs (probe down): ").append(SupervisorService.repairCount).append("\n");
        if (!SupervisorService.lastError.isEmpty()) {
            sb.append("Last error: ").append(SupervisorService.lastError).append("\n");
        }
        status.setText(sb.toString());
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }
}
