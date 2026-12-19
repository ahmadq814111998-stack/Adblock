package com.mane3.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Keeps our own downloads (⚡ fast / 📡 HLS) running with the screen off or the app in the background:
 * a foreground service + CPU wake lock + Wi-Fi lock while at least one is going. Without it the phone
 * sleeps and the download freezes half way.
 */
public class DlService extends Service {
    static final AtomicInteger N = new AtomicInteger(0);
    PowerManager.WakeLock wl;
    WifiManager.WifiLock wf;

    public static void on(Context c) {
        if (N.incrementAndGet() == 1 || !running) {
            try {
                Intent i = new Intent(c, DlService.class);
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
            } catch (Exception ignored) {}
        }
    }

    public static void off(Context c) {
        if (N.decrementAndGet() <= 0) {
            N.set(0);
            try { c.stopService(new Intent(c, DlService.class)); } catch (Exception ignored) {}
        }
    }

    static volatile boolean running = false;

    @Override public int onStartCommand(Intent in, int flags, int id) {
        running = true;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder nb;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("dlkeep", "تحميل بالخلفية", NotificationManager.IMPORTANCE_MIN));
            nb = new Notification.Builder(this, "dlkeep");
        } else nb = new Notification.Builder(this);
        Intent open = new Intent(this, BrowserActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        nb.setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("📥 مانع يحمّل")
          .setContentText("يكمّل حتى لو طفّيت الشاشة").setOngoing(true)
          .setContentIntent(PendingIntent.getActivity(this, 7, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        startForeground(7007, nb.build());
        try {
            if (wl == null) {
                wl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mane3:dl");
                wl.setReferenceCounted(false);
                wl.acquire(6 * 3600 * 1000L);
            }
            if (wf == null) {
                wf = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "mane3:dl");
                wf.setReferenceCounted(false);
                wf.acquire();
            }
        } catch (Exception ignored) {}
        if (N.get() <= 0) stopSelf();
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        try { if (wl != null && wl.isHeld()) wl.release(); } catch (Exception ignored) {}
        try { if (wf != null && wf.isHeld()) wf.release(); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
