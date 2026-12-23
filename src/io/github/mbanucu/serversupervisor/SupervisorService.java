package io.github.mbanucu.serversupervisor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.net.HttpURLConnection;
import java.net.URL;

/** Foreground service: probes the phone server and repairs Termux services. */
public class SupervisorService extends Service {

    static final int NOTIF_ID = 1;
    static final String CHANNEL_ID = "supervisor";
    static final String HEALTH_URL = "http://127.0.0.1:18082/";
    static final String TERMUX_PKG = "com.termux";
    static final String TERMUX_SERVICE = "com.termux.app.RunCommandService";
    static final String ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND";
    static final String TERMUX_SH = "/data/data/com.termux/files/usr/bin/sh";
    static final String TERMUX_WORKDIR = "/data/data/com.termux/files/home";
    static final String CHECK_SCRIPT =
            "/data/data/com.termux/files/home/server-supervisor/check.sh";
    static final int INTERVAL_MS = 15000;
    static final int FULL_CHECK_EVERY = 8; // run the sv check every 2 minutes

    static volatile boolean running = false;
    static volatile String statusText = "stopped";
    static volatile long lastOk = 0;
    static volatile long lastRepair = 0;
    static volatile int repairCount = 0;
    static volatile long lastCheck = 0;
    static volatile int checkCount = 0;
    static volatile String lastError = "";

    private Thread worker;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startInForeground("starting");
        if (!running) {
            running = true;
            worker = new Thread(new Runnable() {
                public void run() {
                    loop();
                }
            }, "supervisor");
            worker.setDaemon(true);
            worker.start();
        }
        return START_STICKY;
    }

    private void startInForeground(String text) {
        Notification n = buildNotification(text);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void loop() {
        int cycle = 0;
        while (running) {
            boolean ok = probe();
            if (ok) {
                lastOk = System.currentTimeMillis();
                statusText = "healthy";
                lastError = "";
            } else {
                statusText = "down - repairing";
                // Do not stack repairs: check.sh can take a few seconds.
                if (System.currentTimeMillis() - lastRepair > 30000) {
                    repair(this);
                }
            }
            if (cycle % FULL_CHECK_EVERY == 0) {
                scheduledCheck(this);
            }
            cycle++;
            updateNotification(statusText);
            try {
                Thread.sleep(INTERVAL_MS);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private boolean probe() {
        HttpURLConnection c = null;
        try {
            URL u = new URL(HEALTH_URL);
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Connection", "close");
            int code = c.getResponseCode();
            if (code == 200) {
                return true;
            }
            lastError = "HTTP " + code;
            return false;
        } catch (Exception e) {
            lastError = e.getClass().getSimpleName();
            return false;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

    /** Repair because the probe failed. Counts as a repair. */
    static void repair(Context ctx) {
        long now = System.currentTimeMillis();
        if (runScript(ctx)) {
            lastCheck = now;
            lastRepair = now;
            repairCount++;
        }
    }

    /** Routine full check while the probe is healthy. Not a repair. */
    static void scheduledCheck(Context ctx) {
        if (runScript(ctx)) {
            lastCheck = System.currentTimeMillis();
            checkCount++;
        }
    }

    /** Send check.sh to Termux via RUN_COMMAND. Returns true if sent. */
    static boolean runScript(Context ctx) {
        try {
            Intent run = new Intent();
            run.setClassName(TERMUX_PKG, TERMUX_SERVICE);
            run.setAction(ACTION_RUN_COMMAND);
            run.putExtra("com.termux.RUN_COMMAND_PATH", TERMUX_SH);
            run.putExtra("com.termux.RUN_COMMAND_ARGUMENTS",
                    new String[] { "-c", "exec " + TERMUX_SH + " " + CHECK_SCRIPT });
            run.putExtra("com.termux.RUN_COMMAND_WORKDIR", TERMUX_WORKDIR);
            run.putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
            run.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0");
            run.putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", "supervisor");
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(run);
            } else {
                ctx.startService(run);
            }
            return true;
        } catch (Exception e) {
            lastError = "repair: " + e.getClass().getSimpleName();
            return false;
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Server Supervisor", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Watches the phone server");
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("Server Supervisor")
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true);
        return b.build();
    }

    private void updateNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NOTIF_ID, buildNotification(text));
    }

    @Override
    public void onDestroy() {
        running = false;
        statusText = "stopped";
        if (worker != null) {
            worker.interrupt();
        }
        stopForeground(true);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
