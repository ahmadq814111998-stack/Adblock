package com.mane3.app;

import android.content.Context;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** 🐞 Saves why the app crashed, so he can send it with one tap. */
public class Crash {
    static volatile boolean installed = false;

    static File file(Context c) { return new File(c.getFilesDir(), "crash.txt"); }

    public static synchronized void install(Context ctx) {
        if (installed) return;
        installed = true;
        final Context c = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try { save(c, t.getName(), e); } catch (Throwable ignored) {}
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    static void save(Context c, String thread, Throwable e) throws IOException {
        StringWriter sw = new StringWriter();
        e.printStackTrace(new PrintWriter(sw));
        String st = sw.toString();
        if (st.length() > 6000) st = st.substring(0, 6000) + "\n…";
        String entry = "=== " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + " • v" + Updater.myName(c) + " • thread " + thread + "\n" + st + "\n";
        File f = file(c);
        String old = "";
        if (f.exists()) old = read(f);
        String all = entry + old;
        if (all.length() > 30000) all = all.substring(0, 30000);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8")) { w.write(all); }
        c.getSharedPreferences("m", 0).edit().putInt("crashes", c.getSharedPreferences("m", 0).getInt("crashes", 0) + 1)
            .putLong("crashAt", System.currentTimeMillis()).putBoolean("crashNew", true).commit();
    }

    static String read(File f) {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    /** Our own recent log lines (WebView errors, warnings). */
    static String logcat() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-t", "250", "-v", "time", "*:W", "--pid=" + android.os.Process.myPid()});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
            StringBuilder b = new StringBuilder(); String l;
            while ((l = r.readLine()) != null) b.append(l).append('\n');
            String s = b.toString();
            return s.length() > 15000 ? s.substring(s.length() - 15000) : s;
        } catch (Exception e) { return ""; }
    }

    /** Full report to send: device + crashes + health + recent log. */
    public static String report(Context c, String health) {
        StringBuilder b = new StringBuilder("🐞 تقرير مانع\n");
        b.append("v").append(Updater.myName(c)).append(" (").append(Updater.myCode(c)).append(") • ")
         .append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL).append(" • Android ").append(android.os.Build.VERSION.RELEASE)
         .append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
        b.append("المانع: ").append(AdVpn.wanted ? (AdVpn.running ? "شغّال" : (AdVpn.pausedFor != null ? "موقف لـ " + AdVpn.pausedFor : "مطلوب بس النفق طافي")) : "طافي")
         .append(" • قواعد: ").append(Rules.count).append('\n');
        if (health != null && !health.isEmpty()) b.append("\n— الفحص —\n").append(health).append('\n');
        File f = file(c);
        b.append("\n— الأعطال —\n").append(f.exists() ? read(f) : "ما في\n");
        String lc = logcat();
        if (!lc.isEmpty()) b.append("\n— السجل —\n").append(lc);
        return b.toString();
    }

    public static void clear(Context c) {
        file(c).delete();
        c.getSharedPreferences("m", 0).edit().putInt("crashes", 0).putBoolean("crashNew", false).apply();
    }
}
