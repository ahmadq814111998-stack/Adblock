package com.mane3.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ⚡ Many connections at once (HTTP Range), like IDM/ADM. Servers often cap each connection,
 * so 8 connections ≈ up to 8x faster. If the server doesn't support Range (or the file is small),
 * returns false from the probe and the caller falls back to DownloadManager.
 */
public class FastDownloader {
    public interface Done { void on(String msg); }
    public interface Fallback { void run(); }

    static final int CONNS = 8;
    static final long CHUNK = 2L * 1024 * 1024;
    static final long MIN_SIZE = 3L * 1024 * 1024;
    // one file at a time by default (many sites cut a 2nd/3rd file from the same phone); 14.5: series jobs open a 2nd lane
    static final ThreadPoolExecutor QUEUE = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>());

    static void lanes(int n) {
        n = Math.max(1, Math.min(3, n));
        synchronized (QUEUE) {
            if (n > QUEUE.getMaximumPoolSize()) { QUEUE.setMaximumPoolSize(n); QUEUE.setCorePoolSize(n); }
            else { QUEUE.setCorePoolSize(n); QUEUE.setMaximumPoolSize(n); }
        }
    }
    static final Set<String> active = Collections.synchronizedSet(new HashSet<String>());
    /** Hosts that answered "busy" with many connections: how many they tolerate. */
    static final Map<String, Integer> MAXC = new HashMap<>();
    static final Map<String, Long> MAXT = new HashMap<>();   // 14.4: when the host last said "busy"

    public static void start(final Context ctx, final String url, final String name, final String mime, final Map<String, String> h,
                             final boolean video, final Fallback fallback, final Done done) {
        if (!active.add(url)) { done.on("هالملف يتحمّل الحين"); return; }
        DlService.on(ctx.getApplicationContext());   // keep going with the screen off
        QUEUE.submit(new Runnable() { public void run() {
            try { go(); } finally { DlState.end(url); DlService.off(ctx.getApplicationContext()); }
        }
        void go() {
            String msg;
            try {
                // Hotlink-protected servers answer 403 to the wrong Referer/Origin: try what a real player sends.
                long size = -1; IOException firstErr = null; Map<String, String> use = h; boolean ok = false;
                // 14.10: he saw "3 downloading" and no file at all: the server check itself shows now (📥 + series line)
                DlState.Item pre = DlState.start(url, name, "⚡"); pre.note = "⏳ يتصل بالسيرفر…";
                for (int round = 0; round < 3 && !ok; round++) {
                    if (round > 0) pre.note = "⏳ يتصل بالسيرفر (محاولة " + (round + 1) + ")…";
                    if (DlState.stopped(url)) throw new IOException("⏹️ وقّفته");
                    if (round > 0) try { Thread.sleep(4000L * round); } catch (InterruptedException ie) { break; }   // connection was cut: wait, try again
                    boolean net = false;
                    for (Map<String, String> v : variants(url, h)) {
                        try { size = probe(url, v, video); use = v; ok = true; break; }
                        catch (IOException e) {
                            if (e.getMessage() != null && e.getMessage().startsWith("صفحة")) throw e;
                            if (firstErr == null) firstErr = e;
                            if (e.getMessage() == null || !e.getMessage().matches("HTTP 4\\d\\d")) { net = !String.valueOf(e.getMessage()).startsWith("HTTP"); break; }
                        }
                    }
                    if (!net) break;
                }
                if (!ok || size < MIN_SIZE) { active.remove(url); fallback.run(); return; }  // system download tells its own reason if it fails
                if (DlState.stopped(url)) throw new IOException("⏹️ وقّفته");   // run() would forget the stop
                msg = FastDownloader.run(ctx.getApplicationContext(), url, name, mime, use, size);
            } catch (Exception e) {
                if (String.valueOf(e.getMessage()).startsWith("cut0:")) { active.remove(url); fallback.run(); return; }
                String why = Why.explain(e.getMessage(), url);
                if (!String.valueOf(e.getMessage()).contains("وقّفته")) Why.notifyFail(ctx.getApplicationContext(), name, why);
                msg = "❌" + why;
            }
            active.remove(url);
            done.on(msg);
        }});
    }

    // What the real player sent: url → {Referer, Origin}; and the player frames (iframes) seen lately.
    static final LinkedHashMap<String, String[]> SENT = new LinkedHashMap<String, String[]>(64, 0.75f, true) {
        protected boolean removeEldestEntry(Map.Entry<String, String[]> e) { return size() > 500; } };
    static final LinkedList<String> FRAMES = new LinkedList<>();

    static String hv(Map<String, String> h, String k) {
        if (h == null) return null;
        String v = h.get(k); if (v == null) v = h.get(k.toLowerCase(Locale.ROOT));
        return v;
    }

    public static void note(String url, Map<String, String> rh) {
        String r = hv(rh, "Referer"), o = hv(rh, "Origin");
        if (r == null && o == null) return;
        synchronized (SENT) { SENT.put(url, new String[]{r, o}); }
    }

    public static void noteFrame(String url) {
        synchronized (FRAMES) { FRAMES.remove(url); FRAMES.addFirst(url); while (FRAMES.size() > 12) FRAMES.removeLast(); }
    }

    static List<Map<String, String>> variants(String url, Map<String, String> h0) {
        Map<String, String> h = new HashMap<>(h0);
        List<Map<String, String>> l = new ArrayList<>();
        String[] sent; synchronized (SENT) { sent = SENT.get(url); }
        if (sent == null) {   // segments / same file with another token: match by host
            try { String host = new URL(url).getHost();
                synchronized (SENT) { for (Map.Entry<String, String[]> e : SENT.entrySet()) if (host.equals(new URL(e.getKey()).getHost())) sent = e.getValue(); }
            } catch (Exception ignored) {}
        }
        if (sent != null) {
            Map<String, String> x = new HashMap<>(h); x.remove("Origin"); x.remove("Referer");
            if (sent[0] != null) x.put("Referer", sent[0]);
            if (sent[1] != null) x.put("Origin", sent[1]);
            l.add(x);
        }
        Map<String, String> a = new HashMap<>(h); a.remove("Origin"); l.add(a);
        if (h.containsKey("Origin")) l.add(h);
        List<String> fr; synchronized (FRAMES) { fr = new ArrayList<>(FRAMES); }
        for (int i = 0; i < Math.min(6, fr.size()); i++) {
            Map<String, String> b = new HashMap<>(a); b.put("Referer", fr.get(i)); l.add(b);
            try { URL fu = new URL(fr.get(i));
                Map<String, String> b2 = new HashMap<>(a); b2.put("Referer", fu.getProtocol() + "://" + fu.getHost() + "/"); b2.put("Origin", fu.getProtocol() + "://" + fu.getHost()); l.add(b2);
            } catch (Exception ignored) {}
        }
        try {
            URL u = new URL(url);
            Map<String, String> b = new HashMap<>(a); b.put("Referer", u.getProtocol() + "://" + u.getHost() + "/"); l.add(b);
        } catch (Exception ignored) {}
        Map<String, String> c = new HashMap<>(a); c.remove("Referer"); l.add(c);
        return l;
    }

    /** Which headers the server accepts (plain GET of the first byte). null = none got past 4xx. */
    static Map<String, String> pick(String url, Map<String, String> h) {
        for (Map<String, String> v : variants(url, h)) {
            HttpURLConnection c = null;
            try {
                c = open(url, v, 0, 0);
                int code = c.getResponseCode();
                if (code < 400 || code == 416) return v;
                if (code < 400 || code >= 500) return null;
            } catch (IOException e) { return null; }
            finally { if (c != null) c.disconnect(); }
        }
        return null;
    }

    static HttpURLConnection open(String u, Map<String, String> h, long from, long to) throws IOException { return open(u, h, from, to, false); }

    /** fresh = new socket, no keep-alive: after a cut, a reused socket the server already closed fails again ("unexpected end"). */
    static HttpURLConnection open(String u, Map<String, String> h, long from, long to, boolean fresh) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        if (fresh) c.setRequestProperty("Connection", "close");
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        for (Map.Entry<String, String> e : h.entrySet()) if (e.getValue() != null) c.setRequestProperty(e.getKey(), e.getValue());
        c.setRequestProperty("Accept-Encoding", "identity");
        c.setRequestProperty("Range", "bytes=" + from + "-" + to);
        return c;
    }

    /** Total size if the server answers Range with 206, else -1. */
    static long probe(String u, Map<String, String> h, boolean video) throws IOException {
        HttpURLConnection c = null;
        try {
            c = open(u, h, 0, 0, true);   // don't leave the check's socket open (some servers allow one per phone)
            int code = c.getResponseCode();
            if (code >= 400 && code != 416) throw new IOException("HTTP " + code);
            String ct = c.getContentType();
            if (video && ct != null && ct.toLowerCase(Locale.ROOT).startsWith("text/html"))
                throw new IOException("صفحة: الرابط يفتح صفحة موقع مو ملف فيديو.\n👈 شغّل الفيديو أول وبعدين اضغط 📥 عشان ألقى رابط الفيديو نفسه.");
            if (code != 206) return -1;
            if (ct != null && ct.toLowerCase(Locale.ROOT).startsWith("text/")) return -1;
            String cr = c.getHeaderField("Content-Range");
            if (cr == null || !cr.contains("/")) return -1;
            String tot = cr.substring(cr.lastIndexOf('/') + 1).trim();
            return tot.equals("*") ? -1 : Long.parseLong(tot);
        } catch (NumberFormatException e) { return -1; }
        finally { if (c != null) c.disconnect(); }
    }

    /** "Folder/name" → {folder or "", name}: episodes go in a folder per series. */
    static String[] split(String name) {
        int i = name == null ? -1 : name.lastIndexOf('/');
        return i < 0 ? new String[]{"", name} : new String[]{name.substring(0, i), name.substring(i + 1)};
    }

    static File vaultDir(Context ctx, String folder) {
        File dir = ctx.getExternalFilesDir("vault"); dir.mkdirs();
        try { new File(dir, ".nomedia").createNewFile(); } catch (Exception ignored) {}
        if (folder != null && !folder.isEmpty()) { dir = new File(dir, folder); dir.mkdirs(); }
        return dir;
    }

    static String rel(String folder) { return folder == null || folder.isEmpty() ? "Download/Mane3" : "Download/Mane3/" + folder; }

    static File pubDir(String folder) {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Mane3");
        if (folder != null && !folder.isEmpty()) dir = new File(dir, folder);
        dir.mkdirs();
        return dir;
    }

    static String run(Context ctx, final String url, String name, String mime, final Map<String, String> h, final long size) throws Exception {
        String[] sp = split(name); String folder = sp[0]; name = sp[1];
        if (mime == null) mime = name.toLowerCase(Locale.ROOT).endsWith(".mkv") ? "video/x-matroska" : name.toLowerCase(Locale.ROOT).endsWith(".webm") ? "video/webm" : "video/mp4";
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        int nid = 3000 + (int) (System.currentTimeMillis() % 1000);
        Notification.Builder nb;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("dl", "التحميلات", NotificationManager.IMPORTANCE_LOW));
            nb = new Notification.Builder(ctx, "dl");
        } else nb = new Notification.Builder(ctx);
        nb.setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("⚡ " + name).setOngoing(true).setOnlyAlertOnce(true);
        nm.notify(nid, nb.build());

        boolean vault = ctx.getSharedPreferences("b", 0).getBoolean("dl_vault", false) && ctx.getExternalFilesDir("vault") != null;
        Uri uri = null; File file = null; ParcelFileDescriptor pfd = null; FileChannel fch = null; FileOutputStream fos = null;
        // 14.3: files are written as hidden ".part-<name>" + a ".map" of finished 2 MB pieces, so a download cut by the
        // phone / app closing continues from where it stopped next time (and a half file never counts as "have it")
        File part = null, map = null; final Set<Long> doneChunks = Collections.synchronizedSet(new HashSet<Long>());
        if (vault || Build.VERSION.SDK_INT < 29) {
            File dir = vault ? vaultDir(ctx, folder) : pubDir(folder);
            part = new File(dir, ".part-" + name); map = new File(dir, ".part-" + name + ".map");
            if (part.exists() && map.exists()) {
                try (BufferedReader r = new BufferedReader(new FileReader(map))) {
                    String first = r.readLine();
                    if (first != null && first.trim().equals(String.valueOf(size))) {
                        String l; while ((l = r.readLine()) != null) { try { doneChunks.add(Long.parseLong(l.trim())); } catch (Exception ignored) {} }
                    }
                } catch (Exception ignored) {}
            }
            if (doneChunks.isEmpty()) { part.delete(); try (FileWriter w = new FileWriter(map)) { w.write(size + "\n"); } }
            RandomAccessFile raf = new RandomAccessFile(part, "rw");
            if (raf.length() != size) raf.setLength(size);
            fch = raf.getChannel();
            file = part;
        } else if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put("_display_name", name); v.put("mime_type", mime);
            v.put("relative_path", rel(folder)); v.put("is_pending", 1);
            uri = ctx.getContentResolver().insert(Uri.parse("content://media/external/downloads"), v);
            if (uri == null) throw new IOException("ما قدرت أسوي الملف");
            pfd = ctx.getContentResolver().openFileDescriptor(uri, "rw");
            fos = new FileOutputStream(pfd.getFileDescriptor());
        }
        final FileChannel ch = fch != null ? fch : fos.getChannel();
        final File mapF = map;
        long had = 0;
        for (Long c0 : doneChunks) had += Math.min(size, c0 + CHUNK) - c0;
        if (had > 0) nb.setContentText("🔁 أكمّل من " + (had * 100 / size) + "%");
        final DlState.Item st = DlState.start(url, name, "⚡");
        st.total = size;
        final AtomicLong next = new AtomicLong(0), got = new AtomicLong(had);
        final long had0 = had;
        final String[] err = {null};
        final ConcurrentLinkedQueue<long[]> redo = new ConcurrentLinkedQueue<>();   // ranges a worker gave back
        final AtomicInteger alive = new AtomicInteger(0);
        final String host = new URL(url).getHost();
        Integer cap; Long capT; synchronized (MAXC) { cap = MAXC.get(host); capT = MAXT.get(host); }
        // 14.4 «تحمل بطيء»: one "busy" used to keep every later file at 1-2 connections; now start a bit above it, full after 10 min
        int conns = cap == null || capT == null || System.currentTimeMillis() - capT > 10 * 60000L ? CONNS : Math.min(CONNS, cap + 2);
        final AtomicLong lastBusy = new AtomicLong(0);
        final java.util.concurrent.atomic.AtomicBoolean fresh = new java.util.concurrent.atomic.AtomicBoolean(false);
        long t0 = System.currentTimeMillis(), lastB = 0, lastT = t0;
        double speed = 0;
        // Round 1 with many connections; servers that say "busy" (503/429) make workers give their range back and quit,
        // so the rest keep going with fewer connections. Leftovers get finished afterwards by one patient connection.
        for (int round = 0; round < 6 && err[0] == null; round++) {
            if (round > 0 && redo.isEmpty()) break;
            final int n = round == 0 ? conns : 1;
            alive.set(n);
            ExecutorService pool = Executors.newFixedThreadPool(CONNS);
            final Runnable worker = new Runnable() { public void run() {
                byte[] buf = new byte[65536];
                try {
                    while (err[0] == null) {
                        if (DlState.stopped(url)) { err[0] = "⏹️ وقّفته"; return; }
                        long from, to;
                        long[] r = redo.poll();
                        if (r != null) { from = r[0]; to = r[1]; }
                        else {
                            do { from = next.getAndAdd(CHUNK); } while (from < size && doneChunks.contains(from));   // already there from last time
                            if (from >= size) return; to = Math.min(size, from + CHUNK) - 1;
                        }
                        long pos = from; int busy = 0;
                        for (int t = 0; pos <= to && err[0] == null; t++) {
                            HttpURLConnection c = null;
                            try {
                                c = open(url, h, pos, to, fresh.get());
                                int code = c.getResponseCode();
                                if (code != 206) throw new IOException("HTTP " + code);
                                InputStream in = c.getInputStream();
                                int m;
                                while (pos <= to && (m = in.read(buf, 0, (int) Math.min(buf.length, to - pos + 1))) > 0) {
                                    ByteBuffer bb = ByteBuffer.wrap(buf, 0, m);
                                    long p = pos;
                                    while (bb.hasRemaining()) p += ch.write(bb, p);
                                    pos += m; got.addAndGet(m);
                                }
                                in.close();
                                t = -1; busy = 0;   // progress made: reset tries
                                if (pos > to && mapF != null) {   // the piece this range ends is complete (redo ranges are piece tails)
                                    long c0 = (to / CHUNK) * CHUNK;
                                    if (doneChunks.add(c0)) synchronized (doneChunks) { try (FileWriter w = new FileWriter(mapF, true)) { w.write(c0 + "\n"); } catch (IOException ignored) {} }
                                }
                            } catch (IOException e) {
                                String msg = e.getMessage() == null ? "" : e.getMessage();
                                String lm = msg.toLowerCase(Locale.ROOT);
                                if (lm.contains("reset") || lm.contains("unexpected end") || lm.contains("closed") || lm.contains("eof")) fresh.set(true);
                                boolean tooMany = msg.equals("HTTP 503") || msg.equals("HTTP 429") || msg.equals("HTTP 509")
                                    || lm.contains("reset") || lm.contains("unexpected end") || lm.contains("closed") || lm.contains("refused");
                                if (tooMany && alive.get() > 1) {          // server wants fewer connections: hand back and leave
                                    redo.add(new long[]{pos, to});
                                    synchronized (MAXC) { Integer cur = MAXC.get(host); MAXC.put(host, Math.max(1, Math.min(cur == null ? CONNS : cur, alive.get() - 1))); MAXT.put(host, System.currentTimeMillis()); }
                                    lastBusy.set(System.currentTimeMillis());
                                    return;
                                }
                                // nothing ever came: give up sooner (~1 min), the phone's downloader tries next
                                if (tooMany && ++busy <= (got.get() > had0 ? 12 : 4)) { try { Thread.sleep(Math.min(30000L, 2000L << Math.min(busy, 4))); } catch (InterruptedException ie) { return; } t = -1; continue; }
                                // network hiccup (wifi switch, timeout): keep the bytes we have and keep trying from the same byte (~8 min)
                                if (msg.startsWith("HTTP 4") || t >= 20 || busy > (got.get() > had0 ? 12 : 4)) { err[0] = msg; return; }
                                try { Thread.sleep(Math.min(30000L, 1500L * (t + 1))); } catch (InterruptedException ie) { return; }
                            } finally { if (c != null) c.disconnect(); }
                        }
                    }
                } finally { alive.decrementAndGet(); }
            }};
            for (int k = 0; k < n; k++) pool.submit(worker);
            long lastAdd = System.currentTimeMillis();
            while (alive.get() > 0) {
                Thread.sleep(1000);
                long now = System.currentTimeMillis(), bb = got.get();
                // calm for a while and pieces left: add a connection back (up to 8)
                if (round == 0 && err[0] == null && alive.get() < CONNS && now - lastBusy.get() > 45000 && now - lastAdd > 20000 && next.get() < size) {
                    alive.incrementAndGet(); pool.submit(worker); lastAdd = now;
                    synchronized (MAXC) { Integer cur = MAXC.get(host); if (cur != null && cur < alive.get()) MAXC.put(host, alive.get()); }
                }
                double inst = (bb - lastB) * 1000.0 / Math.max(1, now - lastT);
                speed = speed == 0 ? inst : speed * 0.7 + inst * 0.3;
                lastB = bb; lastT = now;
                int pct = (int) (bb * 100 / size);
                st.done = bb; st.speed = (long) speed; st.note = Math.max(1, alive.get()) + " اتصال";
                if (DlState.stopped(url)) err[0] = "⏹️ وقّفته";
                String left = speed > 1000 ? " • باقي " + eta((size - bb) / speed) : "";
                nb.setProgress(100, pct, false).setContentText(pct + "% • " + mb(bb) + " / " + mb(size) + " • " + mb((long) speed) + "/ث" + left + " • " + Math.max(1, alive.get()) + "🔗");
                nm.notify(nid, nb.build());
            }
            pool.shutdown();
        }
        DlState.end(url);
        try { ch.close(); if (fos != null) fos.close(); if (pfd != null) pfd.close(); } catch (Exception ignored) {}
        if (err[0] != null || got.get() < size) {
            if (uri != null) ctx.getContentResolver().delete(uri, null, null);
            // keep the half file for next time, unless he stopped it or the link is dead (4xx)
            boolean keep = part != null && err[0] != null && !err[0].startsWith("⏹") && !err[0].startsWith("HTTP 4") && !doneChunks.isEmpty();
            if (file != null && !keep) { file.delete(); if (map != null) map.delete(); }
            nm.cancel(nid);
            // 14.7: not one byte came (server cuts every connection we open) → the phone's own downloader gets a go
            if (got.get() == had && err[0] != null && !err[0].startsWith("⏹") && !err[0].startsWith("HTTP 4")) throw new IOException("cut0:" + err[0]);
            throw new IOException(err[0] != null ? err[0] : "ما كمل");
        }
        if (part != null) {   // finished: give it its real name
            File fin = unique(part.getParentFile(), name);
            if (!part.renameTo(fin)) throw new IOException("ما قدرت أسمّي الملف");
            if (map != null) map.delete();
            file = fin;
        }
        if (uri != null) { ContentValues v = new ContentValues(); v.put("is_pending", 0); ctx.getContentResolver().update(uri, v, null, null); }
        long secs = Math.max(1, (System.currentTimeMillis() - t0) / 1000);
        nb.setOngoing(false).setProgress(0, 0, false).setSmallIcon(android.R.drawable.stat_sys_download_done)
          .setContentTitle("✅ خلص التحميل").setContentText(name + " • " + mb(size) + " في " + eta(secs)).setAutoCancel(true);
        Intent view = Why.viewIntent(ctx, file != null ? VaultProvider.uriFor(file) : uri, mime);
        nb.setContentIntent(PendingIntent.getActivity(ctx, nid, view, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        nm.notify(nid, nb.build());
        if (file != null && HlsDownloader.adtsInside(file)) try { file = HlsDownloader.tsToMp4(file); } catch (Exception ignored) {}   // sound the phone would drop
        if (Why.checkSound(ctx, uri, file != null ? file.getPath() : null, name, !folder.isEmpty())) {   // series episode without sound
            if (uri != null) ctx.getContentResolver().delete(uri, null, null);
            if (file != null) file.delete();
            nm.cancel(nid);
            throw new IOException("🔇 بدون صوت");
        }
        return vault ? "✅ خلص: " + name + " (🔒 الخزنة)" : "✅ خلص: " + name;
    }

    static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name, ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; ; i++) { f = new File(dir, base + " (" + i + ")" + ext); if (!f.exists()) return f; }
    }

    static String mb(long b) {
        if (b < 1024 * 1024) return Math.max(0, b / 1024) + " KB";
        double m = b / 1048576.0;
        return m >= 1024 ? String.format(Locale.US, "%.2f GB", m / 1024) : String.format(Locale.US, m >= 100 ? "%.0f MB" : "%.1f MB", m);
    }

    static String eta(double s) {
        long x = (long) s;
        if (x < 60) return x + " ث";
        if (x < 3600) return (x / 60) + " د " + (x % 60) + " ث";
        return (x / 3600) + " س " + (x % 3600 / 60) + " د";
    }
}
