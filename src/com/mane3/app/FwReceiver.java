package com.mane3.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.HashSet;
import java.util.Set;

/** «🚫 اقطع النت عنه» button on the new-app notification. */
public class FwReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String pkg = i.getStringExtra("pkg");
        if (pkg == null) return;
        Set<String> s = new HashSet<>(c.getSharedPreferences("m", 0).getStringSet("fw", new HashSet<String>()));
        s.add(pkg);
        c.getSharedPreferences("m", 0).edit().putStringSet("fw", s).apply();
        try { ((android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(i.getIntExtra("nid", 0)); } catch (Exception ignored) {}
        if (AdVpn.wanted) {
            Intent r = new Intent(c, AdVpn.class).setAction(AdVpn.RESTART);
            try { if (android.os.Build.VERSION.SDK_INT >= 26) c.startForegroundService(r); else c.startService(r); } catch (Exception ignored) {}
        }
        android.widget.Toast.makeText(c, "🚫 انقطع النت عن " + AdVpn.label(c, pkg), android.widget.Toast.LENGTH_SHORT).show();
    }
}
