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
import java.util.*;
import java.util.concurrent.*;

/** Downloads an HLS (m3u8) stream into one video file in Downloads/Mane3. Unencrypted streams only. */
public class HlsDownloader {
    public interface Done { void on(String msg); }

    static final Set<String> active = Collections.synchronizedSet(new HashSet<String>());

    public static void start(final Context ctx, final String url, final String title, final Map<String, String> headers, final Done done) {
        if (!active.add(url)) { done.on("هالفيديو يتحمّل الحين"); return; }
        DlService.on(ctx.getApplicationContext());
        new Thread(new Runnable() { public void run() {
            try { go(); } finally { DlService.off(ctx.getApplicationContext()); }
        }
        void go() {
            String msg;
            try { msg = HlsDownloader.run(ctx.getApplicationContext(), url, title, headers); }
            catch (Exception e) { msg = "❌" + Why.explain(e.getMessage(), url); Why.notifyFail(ctx.getApplicationContext(), title == null ? "فيديو" : title, msg.substring(1)); }
            active.remove(url);
            done.on(msg);
        }}, "hls").start();
    }

    /** For many episodes at once: two streams at a time, the rest wait their turn. */
    static final ExecutorService QUEUE = Executors.newFixedThreadPool(1);

    public static void queue(final Context ctx, final String url, final String title, final Map<String, String> headers, final Done done) {
        if (!active.add(url)) return;
        DlService.on(ctx.getApplicationContext());
        QUEUE.submit(new Runnable() { public void run() {
            try { go(); } finally { DlService.off(ctx.getApplicationContext()); }
        }
        void go() {
            String msg;
            try { msg = HlsDownloader.run(ctx.getApplicationContext(), url, title, headers); }
            catch (Exception e) { msg = "❌ " + title + ": " + Why.explain(e.getMessage(), url).split("\n")[0]; Why.notifyFail(ctx.getApplicationContext(), title == null ? "فيديو" : title, Why.explain(e.getMessage(), url)); }
            active.remove(url);
            done.on(msg);
        }});
    }

    static byte[] fetch(String u, Map<String, String> h) throws IOException {
        IOException last = null;
        for (int t = 0; t < 8; t++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(30000);
                for (Map.Entry<String, String> e : h.entrySet()) if (e.getValue() != null) c.setRequestProperty(e.getKey(), e.getValue());
                if (c.getResponseCode() >= 400) throw new IOException("HTTP " + c.getResponseCode());
                try (InputStream in = new BufferedInputStream(c.getInputStream())) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[65536]; int n;
                    while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                    return b.toByteArray();
                }
            } catch (IOException e) {
                last = e;
                String m = e.getMessage() == null ? "" : e.getMessage();
                boolean busy = m.equals("HTTP 503") || m.equals("HTTP 429");
                if (!busy && (t >= 3 || m.startsWith("HTTP 4"))) break;   // only "server busy" is worth waiting long for
                try { Thread.sleep(busy ? Math.min(20000L, 2000L << t) : 800L * (t + 1)); } catch (InterruptedException ignored) {}
            }
            finally { if (c != null) c.disconnect(); }
        }
        throw last;
    }

    static String resolve(String base, String rel) throws IOException { return new URL(new URL(base), rel.trim()).toString(); }

    static String attr(String line, String key) {
        int i = line.indexOf(key + "=");
        if (i < 0) return null;
        String v = line.substring(i + key.length() + 1);
        if (v.startsWith("\"")) { int j = v.indexOf('"', 1); return j > 0 ? v.substring(1, j) : v.substring(1); }
        int j = v.indexOf(','); return j >= 0 ? v.substring(0, j) : v;
    }

    /** One media playlist: {init (or null), List<String> segments}. */
    static Object[] media(String base, String pl) throws IOException {
        if (pl.contains("METHOD=AES-128") || pl.contains("METHOD=SAMPLE-AES")) throw new IOException("الفيديو مشفّر ومحمي، ما ينحمل");
        String init = null;
        List<String> segs = new ArrayList<>();
        for (String raw : pl.split("\n")) {
            String x = raw.trim();
            if (x.startsWith("#EXT-X-MAP")) { String u = attr(x, "URI"); if (u != null) init = resolve(base, u); }
            else if (!x.isEmpty() && !x.startsWith("#")) segs.add(resolve(base, x));
        }
        if (segs.isEmpty()) throw new IOException("فاضي");
        if (!pl.contains("#EXT-X-ENDLIST")) throw new IOException("هذا بث مباشر، ما له نهاية");
        return new Object[]{init, segs};
    }

    static String noQuery(String u) { int i = u.indexOf('?'); return i < 0 ? u : u.substring(0, i); }

    /** Got a variant (video-only?) playlist: look for the master the player loaded that points to it, to find the audio. */
    static String findMaster(String url, Map<String, String> h) {
        List<String> cands = new ArrayList<>();
        synchronized (FastDownloader.SENT) { for (String k : FastDownloader.SENT.keySet()) if (!k.equals(url) && k.toLowerCase(Locale.ROOT).contains(".m3u8")) cands.add(0, k); }
        String want = noQuery(url);
        for (int i = 0; i < Math.min(12, cands.size()); i++) {
            try {
                String c = cands.get(i), pl = new String(fetch(c, h), "UTF-8");
                if (!pl.contains("#EXT-X-STREAM-INF")) continue;
                for (String raw : pl.split("\n")) {
                    String x = raw.trim();
                    if (!x.isEmpty() && !x.startsWith("#") && noQuery(resolve(c, x)).equals(want)) return c;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    static double length(String pl) {
        double t = 0;
        for (String x : pl.split("\n")) if (x.startsWith("#EXTINF:")) try { t += Double.parseDouble(x.substring(8).split(",")[0].trim()); } catch (Exception ignored) {}
        return t;
    }

    /** No master seen (players that build it in JS): an audio-looking playlist the player loaded with the same length. */
    static String audioTwin(String video, String vpl, Map<String, String> h) {
        double len = length(vpl);
        if (len < 60) return null;
        List<String> cands = new ArrayList<>();
        synchronized (FastDownloader.SENT) { for (String k : FastDownloader.SENT.keySet()) {
            String l = k.toLowerCase(Locale.ROOT);
            if (!k.equals(video) && l.contains(".m3u8") && l.matches(".*(audio|aud|sound|mp4a|aac|/a/|_a\\d|-a\\d|lang).*")) cands.add(0, k);
        } }
        for (int i = 0; i < Math.min(6, cands.size()); i++) {
            try {
                String apl = new String(fetch(cands.get(i), h), "UTF-8");
                if (apl.contains("#EXT-X-STREAM-INF") || !apl.contains("#EXT-X-ENDLIST")) continue;
                if (Math.abs(length(apl) - len) <= Math.max(3, len * 0.03)) return cands.get(i);
            } catch (Exception ignored) {}
        }
        return null;
    }

    /** Reads the playlist: returns {init, segs, audioInit, audioSegs (null = audio is inside the video)}. */
    static Object[] plan(String url, Map<String, String> h) throws Exception {
        String pl = new String(fetch(url, h), "UTF-8"), base = url;
        if (!pl.contains("#EXTM3U")) throw new IOException("مو رابط بث");
        if (!pl.contains("#EXT-X-STREAM-INF")) {
            String m = findMaster(url, h);
            if (m != null) { String mp = new String(fetch(m, h), "UTF-8"); if (mp.contains("#EXT-X-MEDIA") && mp.contains("TYPE=AUDIO")) { url = m; base = m; pl = mp; } }
        }
        String audioUrl = null;
        // master playlist -> best quality (+ its separate audio track, if the site keeps sound apart)
        if (pl.contains("#EXT-X-STREAM-INF")) {
            String[] ls = pl.split("\n");
            long best = -1; String pick = null, group = null;
            Map<String, List<String[]>> audio = new HashMap<>();
            for (int i = 0; i < ls.length; i++) {
                String l = ls[i].trim();
                if (l.startsWith("#EXT-X-MEDIA") && l.contains("TYPE=AUDIO")) {
                    String g = attr(l, "GROUP-ID"), u = attr(l, "URI");
                    if (g == null || u == null) continue;
                    if (!audio.containsKey(g)) audio.put(g, new ArrayList<String[]>());
                    audio.get(g).add(new String[]{u, String.valueOf(attr(l, "DEFAULT")), String.valueOf(attr(l, "LANGUAGE")).toLowerCase(Locale.ROOT)});
                }
                if (l.startsWith("#EXT-X-STREAM-INF")) {
                    String bw = attr(l, "BANDWIDTH");
                    long b = 0; try { b = Long.parseLong(bw.trim()); } catch (Exception ignored) {}
                    // AAC sound plays on every phone; AC-3 / E-AC-3 often doesn't (silent video): AAC variants win
                    String co = String.valueOf(attr(l, "CODECS")).toLowerCase(Locale.ROOT);
                    if (co.contains("mp4a")) b += 1L << 40;
                    else if (co.contains("ac-3") || co.contains("ec-3")) b -= 1L << 40;
                    for (int j = i + 1; j < ls.length; j++) {
                        String x = ls[j].trim();
                        if (x.isEmpty() || x.startsWith("#")) continue;
                        if (b > best) { best = b; pick = x; group = attr(l, "AUDIO"); }
                        break;
                    }
                }
            }
            if (pick == null) throw new IOException("ما لقيت جودة");
            List<String[]> al = group != null ? audio.get(group) : null;
            if (al == null && audio.size() == 1) al = audio.values().iterator().next();
            if (al != null && !al.isEmpty()) {
                String[] ch = al.get(0);
                for (String[] x : al) if ("YES".equalsIgnoreCase(x[1])) { ch = x; break; }
                for (String[] x : al) if (x[2].startsWith("ar")) { ch = x; break; }
                audioUrl = resolve(base, ch[0]);
            }
            base = resolve(base, pick);
            pl = new String(fetch(base, h), "UTF-8");
        }
        Object[] v = media(base, pl);
        if (audioUrl == null) audioUrl = audioTwin(base, pl, h);
        if (audioUrl == null || noQuery(audioUrl).equals(noQuery(base))) return new Object[]{v[0], v[1], null, null};
        Object[] a = media(audioUrl, new String(fetch(audioUrl, h), "UTF-8"));
        return new Object[]{v[0], v[1], a[0], a[1]};
    }

    /** Fetches segments in order with 8 connections into out. done[0] = segments written so far (shared progress). */
    static void pull(String init, List<String> segs, OutputStream out, final Map<String, String> hh, ExecutorService pool,
                     int[] done, int total, long[] bytes, long t0, Notification.Builder nb, NotificationManager nm, int nid, String what) throws Exception {
        if (init != null) out.write(fetch(init, hh));
        List<Future<byte[]>> fs = new ArrayList<>();
        int sub = 0, n = segs.size(); long lastN = 0;
        for (int i = 0; i < n; i++) {
            while (sub < n && sub < i + 24) {
                final String s = segs.get(sub++);
                fs.add(pool.submit(new Callable<byte[]>() { public byte[] call() throws Exception { return fetch(s, hh); } }));
            }
            byte[] b = fs.get(i).get();
            fs.set(i, null);
            out.write(b); bytes[0] += b.length; done[0]++;
            long now = System.currentTimeMillis();
            if (now - lastN > 1000 || i == n - 1) {
                lastN = now;
                double sp = bytes[0] * 1000.0 / Math.max(1, now - t0);
                nb.setProgress(total, done[0], false).setContentText(what + done[0] * 100 / total + "% • " + FastDownloader.mb(bytes[0]) + " • " + FastDownloader.mb((long) sp) + "/ث");
                nm.notify(nid, nb.build());
            }
        }
    }

    static void pipeFile(File f, OutputStream out) throws IOException {
        try (InputStream in = new FileInputStream(f)) { byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
        finally { out.close(); }
    }

    static int track(android.media.MediaExtractor ex, String kind) {
        for (int i = 0; i < ex.getTrackCount(); i++) {
            String m = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);
            if (m != null && m.startsWith(kind)) return i;
        }
        return -1;
    }

    /** Joins picture + sound into one MP4 (MediaMuxer, no re-encoding). af may be the same file as vf (.ts → .mp4)
     *  or null (picture only). Timestamps are rebuilt per track so jumps between HLS pieces don't make phones
     *  drop the sound (VLC copes with them, the phone's player doesn't). */
    static void mux(File vf, File af, FileDescriptor fd, String path) throws Exception {
        android.media.MediaExtractor ve = new android.media.MediaExtractor(), ae = af != null ? new android.media.MediaExtractor() : null;
        android.media.MediaMuxer mx = null;
        try {
            ve.setDataSource(vf.getPath()); if (ae != null) ae.setDataSource(af.getPath());
            int vt = track(ve, "video/"), at = ae != null ? track(ae, "audio/") : -1;
            if (vt < 0) throw new IOException("ما لقيت صورة بالفيديو");
            if (ae != null && at < 0) { if (af.equals(vf)) { ae.release(); ae = null; } else throw new IOException("ما لقيت صوت"); }
            ve.selectTrack(vt); if (ae != null) ae.selectTrack(at);
            mx = fd != null ? new android.media.MediaMuxer(fd, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                            : new android.media.MediaMuxer(path, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int mv = mx.addTrack(ve.getTrackFormat(vt)), ma = ae != null ? mx.addTrack(ae.getTrackFormat(at)) : -1;
            mx.start();
            java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(4 * 1024 * 1024);
            android.media.MediaCodec.BufferInfo bi = new android.media.MediaCodec.BufferInfo();
            long[] lastIn = {Long.MIN_VALUE, Long.MIN_VALUE}, lastOut = {0, 0}, prevO = {0, 0}, step = {33333, 21333};
            long off = ae == null ? ve.getSampleTime() : Math.min(ve.getSampleTime(), ae.getSampleTime());
            boolean vDone = false, aDone = ae == null;
            long vOut = 0, aOut = 0;
            while (!vDone || !aDone) {
                boolean useV = !vDone && (aDone || vOut <= aOut);
                android.media.MediaExtractor ex = useV ? ve : ae;
                int k = useV ? 0 : 1;
                int sz = ex.readSampleData(buf, 0);
                if (sz < 0) { if (useV) vDone = true; else aDone = true; continue; }
                long t = ex.getSampleTime(), o;
                if (lastIn[k] == Long.MIN_VALUE) { o = t - off; if (o < 0 || o > 5000000) o = 0; }   // keep the start gap between picture and sound
                else {
                    long d = t - lastIn[k];
                    if (d > -2000000 && d < 2000000 && (d > 0 || useV)) { o = prevO[k] + d; if (d > 0 && d < 200000) step[k] = d; }   // normal (+ B-frame reorder)
                    else o = lastOut[k] + step[k];                                                                          // a jump: carry on
                }
                if (o < 0) o = 0;
                lastIn[k] = t; prevO[k] = o; lastOut[k] = Math.max(lastOut[k], o);
                if (useV) vOut = o; else aOut = o;
                bi.set(0, sz, o, (ex.getSampleFlags() & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                mx.writeSampleData(useV ? mv : ma, buf, bi);
                ex.advance();
            }
            mx.stop();
        } finally {
            try { if (mx != null) mx.release(); } catch (Exception ignored) {}
            ve.release(); if (ae != null) ae.release();
        }
    }

    /** A saved .ts → .mp4 next to it (same name). Returns the new file; the .ts is deleted only if it worked. */
    public static File tsToMp4(File ts) throws Exception {
        String n = ts.getName(), ln = n.toLowerCase(Locale.ROOT);
        if (!ln.endsWith(".ts")) {   // an .mp4/.mkv whose sound doesn't come out: rebuild it through a temp file, same name
            File tmp = new File(ts.getParentFile(), ".fix-" + System.currentTimeMillis() + ".mp4");
            try { mux(ts, ts, null, tmp.getPath()); } catch (Exception e) { tmp.delete(); throw e; }
            if (tmp.length() < ts.length() / 3) { tmp.delete(); throw new IOException("التحويل ما كمل"); }
            File dest = new File(ts.getParentFile(), (ln.lastIndexOf('.') > 0 ? n.substring(0, n.lastIndexOf('.')) : n) + ".mp4");
            tmp.setLastModified(ts.lastModified());
            ts.delete();
            if (!tmp.renameTo(dest)) throw new IOException("ما قدرت أبدّل الملف");
            return dest;
        }
        File out = FastDownloader.unique(ts.getParentFile(), n.substring(0, n.length() - 3) + ".mp4");
        try { mux(ts, ts, null, out.getPath()); }
        catch (Exception e) { out.delete(); throw e; }
        if (out.length() < ts.length() / 3) { out.delete(); throw new IOException("التحويل ما كمل"); }
        out.setLastModified(ts.lastModified());
        ts.delete();
        return out;
    }

    @SuppressWarnings("unchecked")
    static String run(Context ctx, String url, String title, Map<String, String> h) throws Exception {
        Map<String, String> ok = FastDownloader.pick(url, h);   // the headers the player really used (403 otherwise)
        if (ok != null) h = ok;
        Object[] pn = plan(url, h);
        String init = (String) pn[0];
        List<String> segs = (List<String>) pn[1];
        String aInit = (String) pn[2];
        List<String> aSegs = (List<String>) pn[3];
        boolean sep = aSegs != null && Build.VERSION.SDK_INT >= 26;

        boolean fmp4 = init != null || segs.get(0).toLowerCase(Locale.ROOT).matches(".*\\.(m4s|mp4)(\\?.*)?$");
        boolean remux = !sep && !fmp4 && Build.VERSION.SDK_INT >= 26;   // .ts pieces → one clean .mp4 (phones drop the sound of joined .ts)
        boolean mp4 = sep || fmp4 || remux;
        String[] sp = FastDownloader.split(title == null ? "" : title); String folder = sp[0];
        String name = (sp[1].trim().isEmpty() ? "video" : sp[1].trim()).replaceAll("[\\\\/:*?\"<>|\\n\\r\\t]", " ").replaceAll("\\s+", " ");
        if (name.length() > 80) name = name.substring(0, 80);
        name = name + (folder.isEmpty() ? "-" + System.currentTimeMillis() % 100000 : "") + (mp4 ? ".mp4" : ".ts");
        String mime = mp4 ? "video/mp4" : "video/mp2t";

        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        int nid = 100 + (int) (System.currentTimeMillis() % 1000);
        Notification.Builder nb;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("dl", "التحميلات", NotificationManager.IMPORTANCE_LOW));
            nb = new Notification.Builder(ctx, "dl");
        } else nb = new Notification.Builder(ctx);
        nb.setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("📥 " + name).setOngoing(true).setOnlyAlertOnce(true);

        OutputStream out = null; Uri uri = null; File file = null; ParcelFileDescriptor pfd = null;
        boolean vault = ctx.getSharedPreferences("b", 0).getBoolean("dl_vault", false) && ctx.getExternalFilesDir("vault") != null;
        if (vault) {
            file = FastDownloader.unique(FastDownloader.vaultDir(ctx, folder), name);
        } else if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put("_display_name", name); v.put("mime_type", mime);
            v.put("relative_path", FastDownloader.rel(folder)); v.put("is_pending", 1);
            uri = ctx.getContentResolver().insert(Uri.parse("content://media/external/downloads"), v);
            if (uri == null) throw new IOException("ما قدرت أسوي الملف");
        } else {
            file = FastDownloader.unique(FastDownloader.pubDir(folder), name);
        }
        File tmp = ctx.getExternalCacheDir() != null ? ctx.getExternalCacheDir() : ctx.getCacheDir();
        File vTmp = new File(tmp, "hls-v-" + nid), aTmp = new File(tmp, "hls-a-" + nid);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            int total = segs.size() + (sep ? aSegs.size() : 0);
            int[] done = {0}; long[] bytes = {0}; long t0 = System.currentTimeMillis();
            if (sep) {
                OutputStream vo = new BufferedOutputStream(new FileOutputStream(vTmp), 1 << 20);
                try { pull(init, segs, vo, h, pool, done, total, bytes, t0, nb, nm, nid, "🎬 "); } finally { vo.close(); }
                OutputStream ao = new BufferedOutputStream(new FileOutputStream(aTmp), 1 << 20);
                try { pull(aInit, aSegs, ao, h, pool, done, total, bytes, t0, nb, nm, nid, "🔊 "); } finally { ao.close(); }
                nb.setProgress(0, 0, true).setContentText("🔧 أركّب الصوت على الصورة…"); nm.notify(nid, nb.build());
                if (uri != null) { pfd = ctx.getContentResolver().openFileDescriptor(uri, "rw"); mux(vTmp, aTmp, pfd.getFileDescriptor(), null); pfd.close(); pfd = null; }
                else mux(vTmp, aTmp, null, file.getPath());
            } else if (remux) {
                OutputStream vo = new BufferedOutputStream(new FileOutputStream(vTmp), 1 << 20);
                try { pull(init, segs, vo, h, pool, done, total, bytes, t0, nb, nm, nid, ""); } finally { vo.close(); }
                nb.setProgress(0, 0, true).setContentText("🔧 أرتّب الملف (MP4)…"); nm.notify(nid, nb.build());
                try {
                    if (uri != null) { pfd = ctx.getContentResolver().openFileDescriptor(uri, "rw"); mux(vTmp, vTmp, pfd.getFileDescriptor(), null); pfd.close(); pfd = null; }
                    else mux(vTmp, vTmp, null, file.getPath());
                } catch (Exception me) {   // couldn't: keep the raw stream (VLC plays it)
                    try { if (pfd != null) pfd.close(); } catch (Exception ignored) {} pfd = null;
                    out = uri != null ? ctx.getContentResolver().openOutputStream(uri, "wt") : new FileOutputStream(file);
                    pipeFile(vTmp, out); out = null;
                }
            } else {
                out = uri != null ? ctx.getContentResolver().openOutputStream(uri) : new FileOutputStream(file);
                pull(init, segs, out, h, pool, done, total, bytes, t0, nb, nm, nid, "");
                out.close(); out = null;
            }
        } catch (Exception e) {
            try { if (out != null) out.close(); } catch (Exception ignored) {}
            try { if (pfd != null) pfd.close(); } catch (Exception ignored) {}
            if (uri != null) ctx.getContentResolver().delete(uri, null, null);
            if (file != null) file.delete();
            nm.cancel(nid);
            throw e;
        } finally { pool.shutdownNow(); vTmp.delete(); aTmp.delete(); }
        if (uri != null) { ContentValues v = new ContentValues(); v.put("is_pending", 0); ctx.getContentResolver().update(uri, v, null, null); }
        Uri open = uri != null ? uri : Uri.fromFile(file);
        Intent view = Why.viewIntent(ctx, file != null ? VaultProvider.uriFor(file) : uri, mime);
        nb.setOngoing(false).setProgress(0, 0, false).setSmallIcon(android.R.drawable.stat_sys_download_done)
          .setContentTitle("✅ خلص التحميل").setContentText(name).setAutoCancel(true);
        nb.setContentIntent(PendingIntent.getActivity(ctx, nid, view, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        nm.notify(nid, nb.build());
        if (Why.checkSound(ctx, uri, file != null ? file.getPath() : null, name, !folder.isEmpty())) {   // series episode without sound
            if (uri != null) ctx.getContentResolver().delete(uri, null, null);
            if (file != null) file.delete();
            nm.cancel(nid);
            throw new IOException("🔇 بدون صوت");
        }
        return vault ? "✅ خلص التحميل: 🔒 الخزنة" : "✅ خلص التحميل: التنزيلات ← Mane3";
    }
}
