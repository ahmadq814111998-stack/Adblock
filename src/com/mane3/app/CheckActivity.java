package com.mane3.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** «🎣 افحص الرابط» in the share sheet (and from the app): is this link a scam? */
public class CheckActivity extends Activity {
    static final Pattern BARE = Pattern.compile("(?i)\\b([a-z0-9][a-z0-9\\-]*\\.)+[a-z]{2,}(/[^\\s]*)?");

    public static String firstUrl(String t) {
        if (t == null) return null;
        Matcher m = Clean.URL.matcher(t);
        if (m.find()) return m.group();
        m = BARE.matcher(t);
        if (m.find()) return "https://" + m.group();
        return null;
    }

    /** Follows short links (bit.ly…) without opening them in a browser. Returns every hop, last = where it really goes. */
    public static List<String> hops(String url) {
        List<String> out = new ArrayList<>();
        out.add(url);
        String u = url;
        for (int i = 0; i < 6; i++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(u).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(6000); c.setReadTimeout(6000);
                c.setRequestMethod("GET");
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) Mobile");
                int code = c.getResponseCode();
                String loc = c.getHeaderField("Location");
                if (code < 300 || code >= 400 || loc == null) break;
                u = new URL(new URL(u), loc).toString();
                out.add(u);
            } catch (Exception e) { break; }
            finally { if (c != null) c.disconnect(); }
        }
        return out;
    }

    /** Full check (network for short links). Call off the main thread. */
    public static Object[] run(Context ctx, String url) {
        if (Rules.hashes.length == 0) Rules.load(ctx.getApplicationContext());
        List<String> hs = Phish.isShortener(Phish.host(url)) ? hops(url) : Collections.singletonList(url);
        Phish.Result worst = null;
        for (String h : hs) {
            int c = Rules.check(Phish.host(h));
            Phish.Result r = Phish.check(h, c == Rules.BLOCK_LIST || c == Rules.BLOCK_CUSTOM);
            if (Phish.isShortener(r.host) && hs.size() > 1) continue;
            if (worst == null || r.level > worst.level) worst = r;
        }
        if (worst == null) worst = Phish.check(url, false);
        String fin = hs.get(hs.size() - 1);
        String text = Phish.summary(worst);
        if (hs.size() > 1) text += "\n\n↪️ الرابط المختصر يودّي لـ:\n" + Phish.host(fin);
        return new Object[]{worst, text, fin};
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent in = getIntent();
        String t = null;
        if (in != null) {
            t = in.getStringExtra(Intent.EXTRA_TEXT);
            if (t == null && in.getCharSequenceExtra("android.intent.extra.PROCESS_TEXT") != null) t = in.getCharSequenceExtra("android.intent.extra.PROCESS_TEXT").toString();
            if (t == null && in.getData() != null) t = in.getData().toString();
        }
        final String url = firstUrl(t);
        if (url == null) { Toast.makeText(this, "ما لقيت رابط أفحصه", Toast.LENGTH_SHORT).show(); finish(); return; }
        Toast.makeText(this, "🎣 أفحص الرابط…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() { public void run() {
            final Object[] r = CheckActivity.run(CheckActivity.this, url);
            runOnUiThread(new Runnable() { public void run() { show(r); } });
        }}).start();
    }

    void show(Object[] res) {
        if (isFinishing()) return;
        final Phish.Result r = (Phish.Result) res[0];
        final String fin = (String) res[2];
        AlertDialog.Builder d = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("🎣 فحص الرابط").setMessage((String) res[1])
            .setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface x) { finish(); } });
        if (r.level == Phish.BAD || r.level == Phish.WARN) {
            d.setPositiveButton("🚫 امنعه بكل التلفون", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                String dm = Rules.clean(r.host);
                if (dm != null) {
                    Set<String> s = Rules.getSet(CheckActivity.this, "block"); s.add(dm); Rules.putSet(CheckActivity.this, "block", s);
                    Set<String> a = Rules.getSet(CheckActivity.this, "allow"); if (a.remove(dm)) Rules.putSet(CheckActivity.this, "allow", a);
                    Toast.makeText(CheckActivity.this, "🚫 انمنع " + dm, Toast.LENGTH_SHORT).show();
                }
            }});
            d.setNegativeButton("سكّر", null);
        } else {
            d.setPositiveButton("🌐 افتحه بمتصفح مانع", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fin)).setClass(CheckActivity.this, BrowserActivity.class)); } catch (Exception ignored) {}
            }});
            d.setNegativeButton("سكّر", null);
        }
        d.show();
    }
}
