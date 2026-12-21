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
    // one file at a time by default (many sites cut a 2nd/3rd file from the same phone); 14.5: series jobs open a 2nd lane
    static final ThreadPoolExecutor QUEUE = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>());

    static void lanes(int n) {
        n = Math.max(1, Math.min(3, n));
        synchronized (QUEUE) {
            if (n > QUEUE.getMaximumPoolSize()) { QUEUE.setMaximumPoolSize(n); QUEUE.setCorePoolSize(n); }
            else { QUEUE.setCorePoolSize(n); QUEUE.setMaximumPoolSize(n); }
        }
    }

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
        pull(init, segs, out, hh, pool, done, total, bytes, t0, nb, nm, nid, what, 0, null, null);
    }

    /** 14.3: segments into a temp file that survives the app being closed; next time it continues after the last saved piece.
     *  Side file "<f>.n" = "<key>\n<pieces done>\n<bytes>". key = what this stream is (pieces count + first piece path). */
    static void pullTo(File f, String init, List<String> segs, final Map<String, String> hh, ExecutorService pool,
                       int[] done, int total, long[] bytes, long t0, Notification.Builder nb, NotificationManager nm, int nid, String what) throws Exception {
        File rec = new File(f.getPath() + ".n");
        String p0 = segs.get(0); try { p0 = new URL(p0).getPath(); } catch (Exception ignored) {}
        String key = segs.size() + "|" + noQuery(p0);
        int skip = 0; long len = 0;
        try (BufferedReader r = new BufferedReader(new FileReader(rec))) {
            if (key.equals(r.readLine())) { skip = Integer.parseInt(r.readLine().trim()); len = Long.parseLong(r.readLine().trim()); }
        } catch (Exception e) { skip = 0; len = 0; }
        if (skip <= 0 || skip > segs.size() || f.length() < len) { skip = 0; len = 0; f.delete(); }
        else { RandomAccessFile raf = new RandomAccessFile(f, "rw"); raf.setLength(len); raf.close(); done[0] += skip; bytes[0] += len; }
        OutputStream o = new BufferedOutputStream(new FileOutputStream(f, skip > 0), 1 << 20);
        try { pull(init, segs, o, hh, pool, done, total, bytes, t0, nb, nm, nid, what, skip, f, new String[]{key, rec.getPath()}); }
        finally { o.close(); }
    }

    static void pull(String init, List<String> segs, OutputStream out, final Map<String, String> hh, ExecutorService pool,
                     int[] done, int total, long[] bytes, long t0, Notification.Builder nb, NotificationManager nm, int nid, String what,
                     int skip, File f, String[] rec) throws Exception {
        if (init != null && skip == 0) out.write(fetch(init, hh));
        Map<Integer, Future<byte[]>> fs = new HashMap<>();
        int sub = skip, n = segs.size(); long lastN = 0;
        for (int i = skip; i < n; i++) {
            while (sub < n && sub < i + 24) {
                final String s = segs.get(sub);
                fs.put(sub++, pool.submit(new Callable<byte[]>() { public byte[] call() throws Exception { return fetch(s, hh); } }));
            }
            byte[] b = fs.remove(i).get();
            out.write(b); bytes[0] += b.length; done[0]++;
            if (rec != null && ((i + 1) % 10 == 0 || i == n - 1)) {   // what's safely on disk, for next time
                out.flush();
                try (FileWriter w = new FileWriter(rec[1])) { w.write(rec[0] + "\n" + (i + 1) + "\n" + f.length() + "\n"); } catch (IOException ignored) {}
            }
            DlState.Item st = cur.get() == null ? null : DlState.NOW.get(cur.get());
            if (st != null) { st.done = done[0]; st.total = total; st.speed = (long) (bytes[0] * 1000.0 / Math.max(1, System.currentTimeMillis() - t0)); st.note = FastDownloader.mb(bytes[0]) + (what.isEmpty() ? "" : " " + what.trim()); }
            if (DlState.stopped(cur.get())) throw new IOException("⏹️ وقّفته");
            long now = System.currentTimeMillis();
            if (nb != null && (now - lastN > 1000 || i == n - 1)) {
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

    /** Some servers leave ADTS headers inside MP4 audio samples: VLC skips them, the phone's decoder chokes → silence. */
    public static boolean adtsInside(File f) {
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        try {
            ex.setDataSource(f.getPath());
            int at = track(ex, "audio/");
            if (at < 0) return false;
            ex.selectTrack(at);
            java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(1 << 16);
            int hits = 0;
            for (int i = 0; i < 8; i++) {
                int n = ex.readSampleData(b, 0);
                if (n < 7) break;
                if ((b.get(0) & 0xff) == 0xff && (b.get(1) & 0xf0) == 0xf0) hits++;
                ex.advance();
            }
            return hits >= 4;
        } catch (Exception e) { return false; }
        finally { ex.release(); }
    }

    /** csd-0 (AudioSpecificConfig) rebuilt from an ADTS header. */
    static java.nio.ByteBuffer csdFromAdts(java.nio.ByteBuffer b) {
        int prof = ((b.get(2) & 0xc0) >> 6) + 1, fi = (b.get(2) & 0x3c) >> 2, ch = ((b.get(2) & 0x01) << 2) | ((b.get(3) & 0xc0) >> 6);
        int asc = (prof << 11) | (fi << 7) | (ch << 3);
        return java.nio.ByteBuffer.wrap(new byte[]{(byte) (asc >> 8), (byte) asc});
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
            android.media.MediaFormat aFmt = ae != null ? ae.getTrackFormat(at) : null;
            boolean adts = false;
            long aRate = 44100, aStart = -1, aCount = 0;
            if (ae != null && "audio/mp4a-latm".equals(aFmt.getString(android.media.MediaFormat.KEY_MIME))) {
                java.nio.ByteBuffer pb = java.nio.ByteBuffer.allocate(1 << 16);
                int pn = ae.readSampleData(pb, 0);
                if (pn >= 7 && (pb.get(0) & 0xff) == 0xff && (pb.get(1) & 0xf0) == 0xf0) {
                    adts = true; aFmt.setByteBuffer("csd-0", csdFromAdts(pb));
                    int[] rates = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};
                    int fi = (pb.get(2) & 0x3c) >> 2;
                    if (fi < rates.length) aRate = rates[fi];
                }
            }
            int mv = mx.addTrack(ve.getTrackFormat(vt)), ma = ae != null ? mx.addTrack(aFmt) : -1;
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
                buf.clear();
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
                if (!useV && adts && sz >= 7 && (buf.get(0) & 0xff) == 0xff && (buf.get(1) & 0xf0) == 0xf0) {
                    // one MP4 sample may hold several ADTS frames: write each frame on its own, headers removed
                    // AAC frames are always 1024 samples: time them by count from the first one, not by the
                    // container's sample times (those drift when a sample holds several frames → sound runs late)
                    if (aStart < 0) aStart = o;
                    int p = 0;
                    while (p + 7 <= sz && (buf.get(p) & 0xff) == 0xff && (buf.get(p + 1) & 0xf0) == 0xf0) {
                        int hl = (buf.get(p + 1) & 1) == 0 ? 9 : 7;
                        int fl = ((buf.get(p + 3) & 0x03) << 11) | ((buf.get(p + 4) & 0xff) << 3) | ((buf.get(p + 5) & 0xe0) >> 5);
                        if (fl <= hl || p + fl > sz) break;
                        long fo = aStart + aCount * 1024L * 1000000L / aRate;
                        bi.set(p + hl, fl - hl, fo, 0);
                        buf.position(0); buf.limit(sz);
                        mx.writeSampleData(ma, buf, bi);
                        p += fl; aCount++;
                        aOut = fo;
                    }
                    ex.advance();
                    continue;
                }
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

    /**
     * Rebuilds the sound as plain stereo AAC (decode → proper downmix → encode) and copies the picture as is.
     * For files whose sound VLC plays but the phone's player doesn't (5.1 / odd AAC profiles / broken headers).
     */
    public static void stereo(File in, String outPath) throws Exception {
        android.media.MediaExtractor ax = new android.media.MediaExtractor();
        ax.setDataSource(in.getPath());
        int at = track(ax, "audio/");
        if (at < 0) { ax.release(); throw new IOException("ما لقيت صوت بالملف"); }
        ax.selectTrack(at);
        android.media.MediaFormat af = ax.getTrackFormat(at);
        long firstA = ax.getSampleTime();
        android.media.MediaCodec dec = android.media.MediaCodec.createDecoderByType(af.getString(android.media.MediaFormat.KEY_MIME));
        dec.configure(af, null, null, 0);
        dec.start();
        int rate = af.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE) ? af.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE) : 48000;
        android.media.MediaCodec enc = null;
        android.media.MediaFormat encOut = null;
        File tmp = new File(in.getParentFile(), ".snd-" + System.currentTimeMillis());
        DataOutputStream frames = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp), 1 << 20));
        android.media.MediaCodec.BufferInfo bi = new android.media.MediaCodec.BufferInfo(), eb = new android.media.MediaCodec.BufferInfo();
        long pcmFrames = 0; int ch = 2; boolean inDone = false, decDone = false, encDone = false;
        byte[] pcm = new byte[0];
        try {
            while (!encDone) {
                if (!inDone) {
                    int ii = dec.dequeueInputBuffer(5000);
                    if (ii >= 0) {
                        java.nio.ByteBuffer ib = dec.getInputBuffer(ii);
                        int sz = ax.readSampleData(ib, 0);
                        if (sz < 0) { dec.queueInputBuffer(ii, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true; }
                        else { dec.queueInputBuffer(ii, 0, sz, ax.getSampleTime(), 0); ax.advance(); }
                    }
                }
                if (!decDone) {
                    int oi = dec.dequeueOutputBuffer(bi, 5000);
                    if (oi == android.media.MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        android.media.MediaFormat of = dec.getOutputFormat();
                        ch = of.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT) ? of.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT) : 2;
                        if (of.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE)) rate = of.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE);
                    } else if (oi >= 0) {
                        if (enc == null) {
                            android.media.MediaFormat ef = android.media.MediaFormat.createAudioFormat("audio/mp4a-latm", rate, 2);
                            ef.setInteger(android.media.MediaFormat.KEY_AAC_PROFILE, android.media.MediaCodecInfo.CodecProfileLevel.AACObjectLC);
                            ef.setInteger(android.media.MediaFormat.KEY_BIT_RATE, 160000);
                            ef.setInteger(android.media.MediaFormat.KEY_MAX_INPUT_SIZE, 1 << 16);
                            enc = android.media.MediaCodec.createEncoderByType("audio/mp4a-latm");
                            enc.configure(ef, null, null, android.media.MediaCodec.CONFIGURE_FLAG_ENCODE);
                            enc.start();
                        }
                        java.nio.ByteBuffer ob = dec.getOutputBuffer(oi);
                        int n = bi.size / 2 / Math.max(1, ch);   // frames of 16-bit samples
                        if (pcm.length < n * 4) pcm = new byte[n * 4];
                        ob.position(bi.offset); ob.order(java.nio.ByteOrder.LITTLE_ENDIAN);
                        java.nio.ShortBuffer sb = ob.slice().order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                        for (int f = 0; f < n; f++) {
                            float l, r;
                            int b = f * ch;
                            if (ch == 1) { l = r = sb.get(b); }
                            else if (ch == 2) { l = sb.get(b); r = sb.get(b + 1); }
                            else {   // FL FR FC (LFE) BL BR …: centre (dialogue!) + surrounds folded in
                                float c = ch >= 3 ? sb.get(b + 2) : 0, bl = ch >= 5 ? sb.get(b + (ch >= 6 ? 4 : 3)) : 0, br = ch >= 6 ? sb.get(b + 5) : (ch >= 5 ? sb.get(b + 4) : 0);
                                l = (sb.get(b) + 0.707f * c + 0.5f * bl) * 0.6f;
                                r = (sb.get(b + 1) + 0.707f * c + 0.5f * br) * 0.6f;
                            }
                            short L = (short) Math.max(-32768, Math.min(32767, Math.round(l))), R = (short) Math.max(-32768, Math.min(32767, Math.round(r)));
                            pcm[f * 4] = (byte) L; pcm[f * 4 + 1] = (byte) (L >> 8); pcm[f * 4 + 2] = (byte) R; pcm[f * 4 + 3] = (byte) (R >> 8);
                        }
                        boolean last = (bi.flags & android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        dec.releaseOutputBuffer(oi, false);
                        int off = 0;
                        while (off < n * 4 || last) {   // feed the encoder (in pieces that fit)
                            int ei = enc.dequeueInputBuffer(10000);
                            if (ei < 0) { drain(enc, eb, frames, firstA); if (encOut == null && enc.getOutputFormat() != null) { } continue; }
                            java.nio.ByteBuffer eib = enc.getInputBuffer(ei);
                            int put = Math.min(eib.capacity() / 4 * 4, n * 4 - off);
                            eib.clear(); eib.put(pcm, off, put);
                            long pts = (pcmFrames + off / 4) * 1000000L / rate;
                            boolean end = last && off + put >= n * 4;
                            enc.queueInputBuffer(ei, 0, put, firstA + pts, end ? android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                            off += put;
                            if (end) break;
                        }
                        pcmFrames += n;
                        if (last) decDone = true;
                    }
                }
                if (enc != null) {
                    int r = drain(enc, eb, frames, firstA);
                    if (r == 1) encOut = enc.getOutputFormat();
                    if (r == 2) encDone = true;
                    if (encOut == null) try { encOut = enc.getOutputFormat(); if (!encOut.containsKey("csd-0")) encOut = null; } catch (Exception ignored) {}
                } else if (decDone) throw new IOException("الصوت فاضي");
            }
            frames.close();
            if (encOut == null) encOut = enc.getOutputFormat();
        } catch (Exception e) {
            try { frames.close(); } catch (Exception ignored) {}
            tmp.delete(); throw e;
        } finally {
            try { dec.stop(); dec.release(); } catch (Exception ignored) {}
            try { if (enc != null) { enc.stop(); enc.release(); } } catch (Exception ignored) {}
            ax.release();
        }
        // picture as is + the new sound
        android.media.MediaExtractor vx = new android.media.MediaExtractor();
        android.media.MediaMuxer mx = null;
        DataInputStream fr = new DataInputStream(new BufferedInputStream(new FileInputStream(tmp), 1 << 20));
        try {
            vx.setDataSource(in.getPath());
            int vt = track(vx, "video/");
            if (vt < 0) throw new IOException("ما لقيت صورة");
            vx.selectTrack(vt);
            mx = new android.media.MediaMuxer(outPath, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int mv = mx.addTrack(vx.getTrackFormat(vt)), ma = mx.addTrack(encOut);
            mx.start();
            long off = Math.min(Math.max(0, vx.getSampleTime()), Math.max(0, firstA));
            java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(4 * 1024 * 1024);
            android.media.MediaCodec.BufferInfo vi = new android.media.MediaCodec.BufferInfo(), ai = new android.media.MediaCodec.BufferInfo();
            long aT = Long.MAX_VALUE; int aSz = 0; byte[] ab = new byte[1 << 16];
            try { aT = fr.readLong(); aSz = fr.readInt(); if (ab.length < aSz) ab = new byte[aSz]; fr.readFully(ab, 0, aSz); } catch (EOFException e) { aT = Long.MAX_VALUE; }
            boolean vDone = false;
            while (!vDone || aT != Long.MAX_VALUE) {
                long vT = vDone ? Long.MAX_VALUE : vx.getSampleTime();
                if (!vDone && vT < 0) { vDone = true; continue; }
                if (!vDone && vT <= aT) {
                    int sz = vx.readSampleData(buf, 0);
                    if (sz < 0) { vDone = true; continue; }
                    vi.set(0, sz, Math.max(0, vT - off), (vx.getSampleFlags() & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                    mx.writeSampleData(mv, buf, vi);
                    vx.advance();
                } else {
                    ai.set(0, aSz, Math.max(0, aT - off), 0);
                    mx.writeSampleData(ma, java.nio.ByteBuffer.wrap(ab, 0, aSz), ai);
                    try { aT = fr.readLong(); aSz = fr.readInt(); if (ab.length < aSz) ab = new byte[aSz]; fr.readFully(ab, 0, aSz); } catch (EOFException e) { aT = Long.MAX_VALUE; }
                }
            }
            mx.stop();
        } finally {
            try { if (mx != null) mx.release(); } catch (Exception ignored) {}
            vx.release(); fr.close(); tmp.delete();
        }
    }

    /** Pulls encoded AAC out of the encoder into the frames file. 1 = format known, 2 = end, 0 = nothing more now. */
    static int drain(android.media.MediaCodec enc, android.media.MediaCodec.BufferInfo eb, DataOutputStream frames, long firstA) throws IOException {
        int res = 0;
        while (true) {
            int o = enc.dequeueOutputBuffer(eb, 0);
            if (o == android.media.MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { res = 1; continue; }
            if (o < 0) return res;
            boolean end = (eb.flags & android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if ((eb.flags & android.media.MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && eb.size > 0) {
                java.nio.ByteBuffer ob = enc.getOutputBuffer(o);
                byte[] b = new byte[eb.size];
                ob.position(eb.offset); ob.get(b);
                frames.writeLong(eb.presentationTimeUs); frames.writeInt(b.length); frames.write(b);
            }
            enc.releaseOutputBuffer(o, false);
            if (end) return 2;
        }
    }

    /** A saved .ts → .mp4 next to it (same name). Returns the new file; the .ts is deleted only if it worked. */
    public static File tsToMp4(File ts) throws Exception {
        String n = ts.getName(), ln = n.toLowerCase(Locale.ROOT);
        if (!ln.endsWith(".ts")) {   // an .mp4/.mkv whose sound doesn't come out: new stereo AAC sound, same name
            File tmp = new File(ts.getParentFile(), ".fix-" + System.currentTimeMillis() + ".mp4");
            try { if (adtsInside(ts)) mux(ts, ts, null, tmp.getPath()); else stereo(ts, tmp.getPath()); } catch (Exception e) { tmp.delete(); throw e; }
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

    static final ThreadLocal<String> cur = new ThreadLocal<>();

    @SuppressWarnings("unchecked")
    static String run(Context ctx, String url, String title, Map<String, String> h) throws Exception {
        cur.set(url);
        DlState.start(url, FastDownloader.split(title == null ? "فيديو" : title)[1], "📡");
        try { return run2(ctx, url, title, h); } finally { DlState.end(url); }
    }

    @SuppressWarnings("unchecked")
    static String run2(Context ctx, String url, String title, Map<String, String> h) throws Exception {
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
        // 14.3: same temp names for the same episode, so a cut download continues (old ones cleaned after 2 days)
        String tk = Integer.toHexString((folder + "/" + name).hashCode());
        File vTmp = new File(tmp, "hls-v-" + tk), aTmp = new File(tmp, "hls-a-" + tk);
        File[] old = tmp.listFiles();
        if (old != null) for (File o : old) if (o.getName().startsWith("hls-") && System.currentTimeMillis() - o.lastModified() > 2 * 86400000L) o.delete();
        boolean keepTmp = false;
        // a vault / old-phone file is written hidden first, so a half file never counts as "have it"
        File target = file;
        if (file != null) file = new File(file.getParentFile(), ".part-" + file.getName());
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            int total = segs.size() + (sep ? aSegs.size() : 0);
            int[] done = {0}; long[] bytes = {0}; long t0 = System.currentTimeMillis();
            if (sep) {
                pullTo(vTmp, init, segs, h, pool, done, total, bytes, t0, nb, nm, nid, "🎬 ");
                pullTo(aTmp, aInit, aSegs, h, pool, done, total, bytes, t0, nb, nm, nid, "🔊 ");
                nb.setProgress(0, 0, true).setContentText("🔧 أركّب الصوت على الصورة…"); nm.notify(nid, nb.build());
                if (uri != null) { pfd = ctx.getContentResolver().openFileDescriptor(uri, "rw"); mux(vTmp, aTmp, pfd.getFileDescriptor(), null); pfd.close(); pfd = null; }
                else mux(vTmp, aTmp, null, file.getPath());
            } else if (remux) {
                pullTo(vTmp, init, segs, h, pool, done, total, bytes, t0, nb, nm, nid, "");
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
            String em = String.valueOf(e.getMessage());
            keepTmp = !em.contains("⏹") && !em.contains("HTTP 4");   // cut / network: continue next time
            throw e;
        } finally {
            pool.shutdownNow();
            if (!keepTmp) for (File x : new File[]{vTmp, aTmp, new File(vTmp.getPath() + ".n"), new File(aTmp.getPath() + ".n")}) x.delete();
        }
        if (target != null) {   // finished: real name
            File fin = FastDownloader.unique(target.getParentFile(), target.getName());
            if (!file.renameTo(fin)) throw new IOException("ما قدرت أسمّي الملف");
            file = fin;
        }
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
