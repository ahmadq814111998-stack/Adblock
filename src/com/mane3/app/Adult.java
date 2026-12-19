package com.mane3.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Set;

/**
 * 🔞 one switch for grown-up films: turns off everything that hides them (clean mode / family DNS,
 * safe search, the adult list, the browser's word filter) and remembers how it was, so switching it
 * off puts every one of them back exactly.
 */
public class Adult {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("m", 0); }

    public static boolean on(Context c) { return p(c).getBoolean("adult", false); }

    public static void set(final Context c, boolean allow) {
        SharedPreferences.Editor e = p(c).edit();
        Set<String> lists = Lists.enabled(c);
        try {
            if (allow) {
                JSONObject prev = new JSONObject()
                    .put("clean", p(c).getBoolean("clean", false)).put("safe", p(c).getBoolean("safe", false))
                    .put("server", p(c).getString("server", "adguard")).put("nsfw", lists.contains("hnsfw"))
                    .put("wf", p(c).getBoolean("wf_on", true));
                e.putString("adult_prev", prev.toString());
                if (p(c).getBoolean("clean", false)) e.putString("server", p(c).getString("prevServer", "adguard"));
                e.putBoolean("clean", false).putBoolean("safe", false).putBoolean("wf_on", false);
                lists.remove("hnsfw");
            } else {
                JSONObject prev = new JSONObject(p(c).getString("adult_prev", "{}"));
                e.putBoolean("clean", prev.optBoolean("clean")).putBoolean("safe", prev.optBoolean("safe"))
                 .putBoolean("wf_on", prev.optBoolean("wf", true));
                if (prev.has("server")) e.putString("server", prev.optString("server"));
                if (prev.optBoolean("nsfw")) lists.add("hnsfw");
            }
        } catch (Exception ignored) {}
        e.putBoolean("adult", allow).apply();
        Lists.setEnabled(c, lists);
        final Context ac = c.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            try { Lists.update(ac, true, new Lists.Progress() { public void on(String id, int d, int t, boolean ok) {} }); } catch (Exception ignored) {}
            try { if (AdVpn.wanted) ac.startService(new Intent(ac, AdVpn.class).setAction(AdVpn.RESTART)); } catch (Exception ignored) {}
        }}).start();
    }
}
