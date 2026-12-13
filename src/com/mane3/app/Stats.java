package com.mane3.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.*;

/** Blocked-per-day + most blocked domains, kept in memory and flushed every ~30s. */
public class Stats {
    static final HashMap<String, Integer> top = new HashMap<>();
    static final TreeMap<String, Integer> days = new TreeMap<>();
    static boolean loaded = false;
    static long lastFlush = 0;

    static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }

    static synchronized void load(Context c) {
        if (loaded) return;
        loaded = true;
        try {
            JSONObject o = new JSONObject(c.getSharedPreferences("stats", 0).getString("j", "{}"));
            JSONObject d = o.optJSONObject("days"), t = o.optJSONObject("top");
            if (d != null) for (Iterator<String> it = d.keys(); it.hasNext(); ) { String k = it.next(); days.put(k, d.getInt(k)); }
            if (t != null) for (Iterator<String> it = t.keys(); it.hasNext(); ) { String k = it.next(); top.put(k, t.getInt(k)); }
            appDay = o.optString("appDay", "");
            JSONObject ap = o.optJSONObject("apps");
            if (ap != null) for (Iterator<String> it = ap.keys(); it.hasNext(); ) {
                String k = it.next(); JSONArray a = ap.getJSONArray(k);
                HashMap<String, Integer> m = new HashMap<>(), m2 = new HashMap<>();
                JSONObject dm = a.optJSONObject(2), dm2 = a.optJSONObject(3);
                if (dm != null) for (Iterator<String> i2 = dm.keys(); i2.hasNext(); ) { String dk = i2.next(); m.put(dk, dm.getInt(dk)); }
                if (dm2 != null) for (Iterator<String> i2 = dm2.keys(); i2.hasNext(); ) { String dk = i2.next(); m2.put(dk, dm2.getInt(dk)); }
                apps.put(k, new Object[]{a.getInt(0), a.getInt(1), m, m2});
            }
        } catch (Exception ignored) {}
    }

    public static synchronized int today(Context c) { load(c); Integer v = days.get(today()); return v == null ? 0 : v; }

    public static synchronized long week(Context c) {
        load(c);
        java.util.Calendar cal = java.util.Calendar.getInstance();
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        long sum = 0;
        for (int i = 0; i < 7; i++) { Integer v = days.get(f.format(cal.getTime())); if (v != null) sum += v; cal.add(java.util.Calendar.DAY_OF_YEAR, -1); }
        return sum;
    }

    public static synchronized void hit(Context c, String domain) {
        load(c);
        String d = today();
        Integer v = days.get(d); days.put(d, v == null ? 1 : v + 1);
        if (domain != null) {
            String k = domain.toLowerCase(Locale.ROOT);
            String[] p = k.split("\\.");
            if (p.length > 2) k = p[p.length - 2] + "." + p[p.length - 1];
            Integer t = top.get(k); top.put(k, t == null ? 1 : t + 1);
        }
        if (System.currentTimeMillis() - lastFlush > 30000) flush(c);
    }

    // ---------- per app, today only: pkg → {asked, blocked, {domain → blocked}} ----------
    static String appDay = "";
    static final HashMap<String, Object[]> apps = new HashMap<>();

    @SuppressWarnings("unchecked")
    public static synchronized void app(Context c, String pkg, boolean blockedHit, String domain) {
        if (pkg == null || pkg.isEmpty()) return;
        load(c);
        String d = today();
        if (!d.equals(appDay)) { appDay = d; apps.clear(); }
        Object[] e = apps.get(pkg);
        if (e == null) { if (apps.size() > 400) return; e = new Object[]{0, 0, new HashMap<String, Integer>(), new HashMap<String, Integer>()}; apps.put(pkg, e); }
        e[0] = (Integer) e[0] + 1;
        if (blockedHit) e[1] = (Integer) e[1] + 1;
        HashMap<String, Integer> m = (HashMap<String, Integer>) e[blockedHit ? 2 : 3];   // blocked / allowed names
        String k = domain == null ? "" : domain.toLowerCase(Locale.ROOT);
        Integer v = m.get(k);
        if (v != null || m.size() < 40) m.put(k, v == null ? 1 : v + 1);
        if (System.currentTimeMillis() - lastFlush > 30000) flush(c);
    }

    /** [[pkg, asked, blocked, [[domain,n]…5]]…] most blocked first. */
    @SuppressWarnings("unchecked")
    public static synchronized JSONArray appsJson(Context c) {
        load(c);
        JSONArray out = new JSONArray();
        if (!today().equals(appDay)) return out;
        List<Map.Entry<String, Object[]>> l = new ArrayList<>(apps.entrySet());
        Collections.sort(l, new Comparator<Map.Entry<String, Object[]>>() { public int compare(Map.Entry<String, Object[]> a, Map.Entry<String, Object[]> b) {
            int x = (Integer) b.getValue()[1] - (Integer) a.getValue()[1];
            return x != 0 ? x : (Integer) b.getValue()[0] - (Integer) a.getValue()[0]; } });
        for (int i = 0; i < Math.min(40, l.size()); i++) {
            Object[] e = l.get(i).getValue();
            out.put(new JSONArray().put(l.get(i).getKey()).put(e[0]).put(e[1]).put(topOf((HashMap<String, Integer>) e[2], 8)).put(topOf((HashMap<String, Integer>) e[3], 15)));
        }
        return out;
    }

    static JSONArray topOf(HashMap<String, Integer> m, int n) {
        List<Map.Entry<String, Integer>> dl = new ArrayList<>(m.entrySet());
        Collections.sort(dl, new Comparator<Map.Entry<String, Integer>>() { public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); } });
        JSONArray ds = new JSONArray();
        for (int k = 0; k < Math.min(n, dl.size()); k++) ds.put(new JSONArray().put(dl.get(k).getKey()).put(dl.get(k).getValue()));
        return ds;
    }

    @SuppressWarnings("unchecked")
    public static synchronized void flush(Context c) {
        load(c);
        lastFlush = System.currentTimeMillis();
        while (days.size() > 60) days.remove(days.firstKey());
        if (top.size() > 400) {
            List<Map.Entry<String, Integer>> l = new ArrayList<>(top.entrySet());
            Collections.sort(l, new Comparator<Map.Entry<String, Integer>>() { public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); } });
            top.clear();
            for (int i = 0; i < 250; i++) top.put(l.get(i).getKey(), l.get(i).getValue());
        }
        try {
            JSONObject o = new JSONObject();
            o.put("days", new JSONObject(new HashMap<String, Object>(days)));
            o.put("top", new JSONObject(new HashMap<String, Object>(top)));
            JSONObject ap = new JSONObject();
            for (Map.Entry<String, Object[]> en : apps.entrySet()) {
                Object[] e = en.getValue();
                ap.put(en.getKey(), new JSONArray().put(e[0]).put(e[1]).put(new JSONObject(new HashMap<String, Object>((HashMap<String, Integer>) e[2])))
                    .put(new JSONObject(new HashMap<String, Object>((HashMap<String, Integer>) e[3]))));
            }
            o.put("appDay", appDay); o.put("apps", ap);
            c.getSharedPreferences("stats", 0).edit().putString("j", o.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** {days:[[date,n]...last 7], top:[[domain,n]...10], total:n} */
    public static synchronized String json(Context c) {
        load(c);
        try {
            JSONObject o = new JSONObject();
            JSONArray d = new JSONArray();
            Calendar cal = Calendar.getInstance();
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            cal.add(Calendar.DAY_OF_YEAR, -6);
            for (int i = 0; i < 7; i++) {
                String k = f.format(cal.getTime());
                Integer v = days.get(k);
                d.put(new JSONArray().put(k).put(v == null ? 0 : v));
                cal.add(Calendar.DAY_OF_YEAR, 1);
            }
            o.put("days", d);
            List<Map.Entry<String, Integer>> l = new ArrayList<>(top.entrySet());
            Collections.sort(l, new Comparator<Map.Entry<String, Integer>>() { public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); } });
            JSONArray t = new JSONArray();
            for (int i = 0; i < Math.min(10, l.size()); i++) t.put(new JSONArray().put(l.get(i).getKey()).put(l.get(i).getValue()));
            o.put("top", t);
            long sum = 0; for (int v : days.values()) sum += v;
            o.put("total", sum);
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    public static synchronized void reset(Context c) {
        days.clear(); top.clear(); apps.clear(); loaded = true;
        c.getSharedPreferences("stats", 0).edit().clear().apply();
    }
}
