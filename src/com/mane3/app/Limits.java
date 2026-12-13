package com.mane3.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.*;

/** ⏳ Daily time limit per app: after N minutes in front today, the app's internet is cut until midnight (needs Usage Access + Android 10). */
public class Limits {
    /** Apps over their limit right now (checked by the VPN for every query). */
    public static volatile Set<String> over = new HashSet<>();
    /** Minutes used today, from the last check. */
    public static volatile Map<String, Integer> used = new HashMap<>();
    static String overDay = "";

    static SharedPreferences p(Context c) { return c.getSharedPreferences("m", 0); }

    public static Map<String, Integer> get(Context c) {
        HashMap<String, Integer> m = new HashMap<>();
        try {
            JSONObject o = new JSONObject(p(c).getString("lim", "{}"));
            for (Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); int v = o.getInt(k); if (v > 0) m.put(k, v); }
        } catch (Exception ignored) {}
        return m;
    }

    public static void set(Context c, String pkg, int minutes) {
        Map<String, Integer> m = get(c);
        if (minutes > 0) m.put(pkg, minutes); else m.remove(pkg);
        p(c).edit().putString("lim", new JSONObject(new HashMap<String, Object>(m)).toString()).apply();
    }

    static long startOfDay() {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    /** Foreground minutes today for these apps (from resume/pause events). */
    static Map<String, Integer> usage(Context c, Set<String> pkgs) {
        HashMap<String, Integer> out = new HashMap<>();
        HashMap<String, Long> ms = new HashMap<>(), since = new HashMap<>();
        try {
            android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis(), start = startOfDay();
            android.app.usage.UsageEvents ev = um.queryEvents(start, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                String pk = e.getPackageName();
                if (!pkgs.contains(pk)) continue;
                int t = e.getEventType();
                if (t == 1) { if (!since.containsKey(pk)) since.put(pk, e.getTimeStamp()); }          // resumed
                else if (t == 2 || t == 23) {                                                            // paused / stopped
                    Long s = since.remove(pk);
                    if (s != null) ms.put(pk, (ms.containsKey(pk) ? ms.get(pk) : 0L) + (e.getTimeStamp() - s));
                }
            }
            for (Map.Entry<String, Long> o : since.entrySet()) {
                long d = now - o.getValue();
                if (d < 6 * 3600_000L) ms.put(o.getKey(), (ms.containsKey(o.getKey()) ? ms.get(o.getKey()) : 0L) + d);   // still open
            }
        } catch (Exception ignored) {}
        for (String pk : pkgs) out.put(pk, (int) ((ms.containsKey(pk) ? ms.get(pk) : 0L) / 60000L));
        return out;
    }

    /** Called by the VPN every ~30 s. Returns the apps that just ran out of time. */
    public static List<String> tick(Context c) {
        ArrayList<String> fresh = new ArrayList<>();
        Map<String, Integer> lim = get(c);
        String day = Stats.today();
        if (!day.equals(overDay)) { overDay = day; over = new HashSet<>(); }
        if (lim.isEmpty() || !AdVpn.usageOk(c)) { over = new HashSet<>(); used = new HashMap<>(); return fresh; }
        Map<String, Integer> u = usage(c, lim.keySet());
        used = u;
        HashSet<String> o = new HashSet<>();
        for (Map.Entry<String, Integer> e : lim.entrySet()) {
            Integer m = u.get(e.getKey());
            if (m != null && m >= e.getValue()) { o.add(e.getKey()); if (!over.contains(e.getKey())) fresh.add(e.getKey()); }
        }
        over = o;
        return fresh;
    }
}
