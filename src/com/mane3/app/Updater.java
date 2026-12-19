package com.mane3.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONObject;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;

/** In-app updates from the public hassala-updates repo (folder mane3/). */
public class Updater {
    public static final String VERSION_URL = "https://raw.githubusercontent.com/ahmadq814111998-stack/adblock/main/updates/version.json";
    public static volatile String state = "";      // "", checking, latest, available, downloading, installing, error
    public static volatile String latestName = "";
    public static volatile String notes = "";
    public static volatile int progress = 0;
    static volatile String apkUrl = null;
    static volatile int latestCode = 0;

    public static int myCode(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode; } catch (Exception e) { return 0; }
    }

    public static String myName(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }

    /** GitHub's API answers with the newest file right away; raw.githubusercontent can lag ~5 min behind a release. */
    static final String API = "https://api.github.com/repos/ahmadq814111998-stack/adblock/contents/updates/";

    static HttpURLConnection fresh(String name, String rawUrl) throws IOException {
        try {
            HttpURLConnection a = (HttpURLConnection) new URL(API + name + "?ref=main").openConnection();
            a.setConnectTimeout(10000); a.setReadTimeout(30000); a.setUseCaches(false);
            a.setRequestProperty("Accept", "application/vnd.github.raw");
            a.setRequestProperty("User-Agent", "Mane3");
            if (a.getResponseCode() == 200) return a;
            a.disconnect();
        } catch (IOException ignored) {}
        HttpURLConnection r = (HttpURLConnection) new URL(rawUrl + "?t=" + System.currentTimeMillis()).openConnection();
        r.setConnectTimeout(15000); r.setReadTimeout(30000); r.setUseCaches(false);
        return r;
    }

    static String get(String u) throws IOException {
        if (u.equals(VERSION_URL)) {
            HttpURLConnection con = fresh("version.json", u);
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                return b.toString("UTF-8");
            } finally { con.disconnect(); }
        }
        HttpURLConnection con = (HttpURLConnection) new URL(u + "?t=" + System.currentTimeMillis()).openConnection();
        con.setConnectTimeout(10000); con.setReadTimeout(15000);
        con.setUseCaches(false);
        try (InputStream in = con.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } finally { con.disconnect(); }
    }

    static volatile String[] mirrors = new String[0];

    static String read(HttpURLConnection con) throws IOException {
        try (InputStream in = con.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } finally { con.disconnect(); }
    }

    static String apiVersion(Context c) throws IOException {
        android.content.SharedPreferences sp = c.getSharedPreferences("m", 0);
        HttpURLConnection a = (HttpURLConnection) new URL(API + "version.json?ref=main").openConnection();
        a.setConnectTimeout(10000); a.setReadTimeout(30000); a.setUseCaches(false);
        a.setRequestProperty("Accept", "application/vnd.github.raw");
        a.setRequestProperty("User-Agent", "Mane3");
        String et = sp.getString("etag", ""), cached = sp.getString("etagBody", "");
        if (et.length() > 0 && cached.length() > 0) a.setRequestProperty("If-None-Match", et);
        int code = a.getResponseCode();
        if (code == 304 && cached.length() > 0) { a.disconnect(); return cached; }
        if (code != 200) { a.disconnect(); throw new IOException("HTTP " + code); }
        String e = a.getHeaderField("ETag");
        String body = read(a);
        if (e != null) sp.edit().putString("etag", e).putString("etagBody", body).apply();
        return body;
    }

    /** Blocking; call from a background thread. */
    public static void check(Context c) {
        state = "checking";
        try {
            // API (with ETag, so it doesn't eat GitHub's hourly limit) and raw; take whichever knows the newer version
            JSONObject o = null;
            try { o = new JSONObject(apiVersion(c)); } catch (Exception ignored) {}
            try {
                HttpURLConnection r = (HttpURLConnection) new URL(VERSION_URL + "?t=" + System.currentTimeMillis()).openConnection();
                r.setConnectTimeout(15000); r.setReadTimeout(30000); r.setUseCaches(false);
                JSONObject j = new JSONObject(read(r));
                if (o == null || j.optInt("versionCode") > o.optInt("versionCode")) o = j;
            } catch (Exception e) { if (o == null) throw e; }
            latestCode = o.getInt("versionCode");
            latestName = o.optString("versionName", "");
            notes = o.optString("notes", "");
            apkUrl = o.getString("apk");
            org.json.JSONArray ma = o.optJSONArray("mirrors");
            String[] m = new String[ma == null ? 0 : ma.length()];
            for (int i = 0; i < m.length; i++) m[i] = ma.optString(i, "");
            mirrors = m;
            state = latestCode > myCode(c) ? "available" : "latest";
            c.getSharedPreferences("m", 0).edit().putLong("updCheck", System.currentTimeMillis()).apply();
        } catch (Exception e) { state = "error"; }
    }

    public static boolean canInstall(Context c) {
        return Build.VERSION.SDK_INT < 26 || c.getPackageManager().canRequestPackageInstalls();
    }

    public static void askInstallPermission(Context c) {
        try {
            c.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {}
    }

    /** Blocking: download then hand the APK to the system installer. */
    public static void downloadAndInstall(Context c) {
        if (apkUrl == null) { check(c); if (!"available".equals(state)) return; }
        File f = new File(c.getCacheDir(), "update.apk");
        try {
            state = "downloading"; progress = 0;
            // commit-pinned link from version.json first (never stale), then mirrors, then the API; keep it only if it really is newer; up to 3 rounds
            java.util.ArrayList<String> srcs = new java.util.ArrayList<String>();
            srcs.add(apkUrl);
            for (String m : mirrors) if (m.length() > 0) srcs.add(m);
            srcs.add("API");
            boolean ok = false;
            for (int round = 0; round < 3 && !ok; round++) {
                if (round > 0) { progress = 0; try { Thread.sleep(20000); } catch (InterruptedException ignored) {} }
                for (String src : srcs) {
                    try {
                        HttpURLConnection con;
                        if ("API".equals(src)) con = fresh("Mane3.apk", VERSION_URL.replace("version.json", "Mane3.apk"));
                        else { con = (HttpURLConnection) new URL(src + (src.contains("?") ? "&" : "?") + "t=" + System.currentTimeMillis()).openConnection(); con.setUseCaches(false); }
                        con.setConnectTimeout(15000); con.setReadTimeout(30000);
                        if (con.getResponseCode() != 200) { con.disconnect(); continue; }
                        long total = con.getContentLength(), got = 0;
                        try (InputStream in = new BufferedInputStream(con.getInputStream()); OutputStream out = new FileOutputStream(f)) {
                            byte[] buf = new byte[65536]; int n;
                            while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); got += n; if (total > 0) progress = (int) (got * 100 / total); }
                        } finally { con.disconnect(); }
                        android.content.pm.PackageInfo pk = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
                        if (pk != null && pk.versionCode > myCode(c)) { ok = true; break; }
                    } catch (Exception ignored) {}
                }
            }
            if (!ok) throw new IOException("not yet");
            state = "installing";
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            sp.setAppPackageName(c.getPackageName());
            int id = pi.createSession(sp);
            PackageInstaller.Session s = pi.openSession(id);
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("mane3.apk", 0, f.length())) {
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? 0x02000000 /* FLAG_MUTABLE */ : 0);
            PendingIntent p = PendingIntent.getBroadcast(c, 7, new Intent(c, InstallReceiver.class), flags);
            s.commit(p.getIntentSender());
            s.close();
        } catch (Exception e) {
            state = "error";
        }
    }
}
