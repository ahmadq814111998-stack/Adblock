package com.mane3.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/** 🕵️ Which apps hold camera / mic / location / contacts…, and 📊 how much internet each app used. */
public class Privacy {
    /** key, label, weight, permissions */
    static final String[][] KINDS = {
        {"cam", "📷 الكاميرا", "3", "android.permission.CAMERA"},
        {"mic", "🎤 المايك", "3", "android.permission.RECORD_AUDIO"},
        {"loc", "📍 الموقع", "3", "android.permission.ACCESS_FINE_LOCATION,android.permission.ACCESS_COARSE_LOCATION"},
        {"bgloc", "📍 الموقع طول الوقت", "4", "android.permission.ACCESS_BACKGROUND_LOCATION"},
        {"con", "👥 جهات الاتصال", "3", "android.permission.READ_CONTACTS"},
        {"sms", "💬 المسجات", "4", "android.permission.READ_SMS,android.permission.RECEIVE_SMS"},
        {"calls", "📞 سجل المكالمات", "4", "android.permission.READ_CALL_LOG"},
        {"phone", "📱 معلومات الهاتف", "1", "android.permission.READ_PHONE_STATE"},
        {"media", "🖼️ الصور والملفات", "2", "android.permission.READ_MEDIA_IMAGES,android.permission.READ_MEDIA_VIDEO,android.permission.READ_EXTERNAL_STORAGE"},
        {"cal", "📅 التقويم", "2", "android.permission.READ_CALENDAR"},
        {"body", "❤️ الحساسات الصحية", "2", "android.permission.BODY_SENSORS,android.permission.ACTIVITY_RECOGNITION"},
        {"near", "📡 الأجهزة القريبة", "1", "android.permission.BLUETOOTH_SCAN,android.permission.NEARBY_WIFI_DEVICES"},
    };

    static Map<String, Long> lastUsed(Context c) {
        Map<String, Long> m = new HashMap<>();
        try {
            android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            for (android.app.usage.UsageStats u : um.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_BEST, now - 90L * 86400000L, now)) {
                Long o = m.get(u.getPackageName());
                if (o == null || u.getLastTimeUsed() > o) m.put(u.getPackageName(), u.getLastTimeUsed());
            }
        } catch (Exception ignored) {}
        return m;
    }

    static List<String> launcherApps(Context c) {
        PackageManager pm = c.getPackageManager();
        List<String> out = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String p = r.activityInfo.packageName;
            if (!out.contains(p) && !p.equals(c.getPackageName())) out.add(p);
        }
        return out;
    }

    public static String scan(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            Map<String, Long> used = AdVpn.usageOk(c) ? lastUsed(c) : new HashMap<String, Long>();
            JSONArray arr = new JSONArray();
            for (String pkg : launcherApps(c)) {
                PackageInfo pi;
                try { pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS); } catch (Exception e) { continue; }
                if (pi.requestedPermissions == null) continue;
                Set<String> granted = new HashSet<>();
                for (int i = 0; i < pi.requestedPermissions.length; i++)
                    if (pi.requestedPermissionsFlags != null && (pi.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) granted.add(pi.requestedPermissions[i]);
                JSONArray ks = new JSONArray();
                int score = 0;
                for (String[] k : KINDS) for (String perm : k[3].split(",")) if (granted.contains(perm)) { ks.put(k[0]); score += Integer.parseInt(k[2]); break; }
                if (ks.length() == 0) continue;
                boolean sys = (pi.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                Long lu = used.get(pkg);
                long days = lu == null || lu == 0 ? -1 : (System.currentTimeMillis() - lu) / 86400000L;
                if (days >= 30) score += 3;   // has access but you don't use it
                arr.put(new JSONObject().put("pkg", pkg).put("label", AdVpn.label(c, pkg)).put("k", ks).put("score", score).put("sys", sys).put("days", days));
            }
            JSONArray kinds = new JSONArray();
            for (String[] k : KINDS) kinds.put(new JSONObject().put("id", k[0]).put("label", k[1]));
            return new JSONObject().put("apps", arr).put("kinds", kinds).put("usage", AdVpn.usageOk(c)).toString();
        } catch (Exception e) { return "{}"; }
    }

    // ---------- 📊 data per app ----------
    /** period: 0 today, 1 last 7 days, 2 this month. {apps:[{pkg,label,wifi,mobile}], wifi, mobile} in bytes. */
    public static String data(Context c, int period) {
        try {
            Calendar k = Calendar.getInstance();
            k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
            if (period == 1) k.add(Calendar.DAY_OF_MONTH, -6);
            if (period == 2) k.set(Calendar.DAY_OF_MONTH, 1);
            long from = k.getTimeInMillis(), to = System.currentTimeMillis() + 60000;
            android.app.usage.NetworkStatsManager ns = (android.app.usage.NetworkStatsManager) c.getSystemService(Context.NETWORK_STATS_SERVICE);
            Map<Integer, long[]> byUid = new HashMap<>();
            long[] tot = new long[2];
            int[] types = {android.net.ConnectivityManager.TYPE_WIFI, android.net.ConnectivityManager.TYPE_MOBILE};
            for (int ti = 0; ti < 2; ti++) {
                android.app.usage.NetworkStats st;
                try { st = ns.querySummary(types[ti], null, from, to); } catch (Exception e) { continue; }
                android.app.usage.NetworkStats.Bucket b = new android.app.usage.NetworkStats.Bucket();
                while (st.hasNextBucket()) {
                    st.getNextBucket(b);
                    long v = b.getRxBytes() + b.getTxBytes();
                    long[] e = byUid.get(b.getUid());
                    if (e == null) { e = new long[2]; byUid.put(b.getUid(), e); }
                    e[ti] += v; tot[ti] += v;
                }
                st.close();
            }
            PackageManager pm = c.getPackageManager();
            List<JSONObject> list = new ArrayList<>();
            for (Map.Entry<Integer, long[]> e : byUid.entrySet()) {
                long sum = e.getValue()[0] + e.getValue()[1];
                if (sum < 100 * 1024) continue;
                int uid = e.getKey();
                String[] pk = pm.getPackagesForUid(uid);
                String pkg = pk != null && pk.length > 0 ? pk[0] : "";
                String label = uid == 1000 ? "النظام (أندرويد)" : uid == -5 ? "الهوتسبوت" : uid == -4 ? "برامج محذوفة" : uid == 0 ? "النظام" : pkg.isEmpty() ? "uid " + uid : AdVpn.label(c, pkg);
                if (pk != null && pk.length > 1 && uid >= 10000) label += " +" + (pk.length - 1);
                list.add(new JSONObject().put("pkg", pkg).put("label", label).put("wifi", e.getValue()[0]).put("mobile", e.getValue()[1]).put("sum", sum));
            }
            Collections.sort(list, new Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { return Long.compare(b.optLong("sum"), a.optLong("sum")); } });
            JSONArray arr = new JSONArray();
            for (int i = 0; i < list.size() && i < 40; i++) arr.put(list.get(i));
            return new JSONObject().put("apps", arr).put("wifi", tot[0]).put("mobile", tot[1]).put("usage", AdVpn.usageOk(c)).toString();
        } catch (Exception e) { return "{\"apps\":[],\"err\":1}"; }
    }
}
