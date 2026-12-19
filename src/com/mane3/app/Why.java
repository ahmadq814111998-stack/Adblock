package com.mane3.app;

import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;

import java.util.Locale;

/** Turns a download error into a plain Kuwaiti reason + what to do. Also the receiver for failed system downloads. */
public class Why extends BroadcastReceiver {

    /** Set by the browser while open: a system download ended → re-check the series job. */
    public static volatile Runnable onDm;

    /** Host of the URL if our own blocker is blocking it, else null. */
    static String blockedHost(String url) {
        try {
            String h = Uri.parse(url).getHost();
            if (h == null) return null;
            int r = Rules.check(h.toLowerCase(Locale.ROOT));
            return r == Rules.BLOCK_LIST || r == Rules.BLOCK_CUSTOM ? h : null;
        } catch (Throwable t) { return null; }
    }

    public static String http(int code) {
        if (code == 401) return "الموقع يبي تسجيل دخول (401).\n👈 سجّل دخول بالموقع داخل المتصفح وحمّل مرة ثانية.";
        if (code == 403) return "الموقع رفض التحميل (403). يا الرابط محمي ويشتغل بس داخل المشغّل، يا انتهت صلاحيته.\n👈 شغّل الفيديو من جديد واضغط 📥 على طول، أو جرّب سيرفر مشاهدة ثاني.";
        if (code == 404 || code == 410) return "الرابط انتهى أو الفيديو انحذف من السيرفر (" + code + ").\n👈 حدّث الصفحة وشغّل الفيديو مرة ثانية، أو جرّب سيرفر ثاني.";
        if (code == 416) return "السيرفر ما قبل يكمّل من النص (416).\n👈 جرّب مرة ثانية، وإذا تكرر طفّ ⚡ التحميل السريع من ⋮.";
        if (code == 429) return "وايد طلبات على الموقع (429) فوقّفك شوي.\n👈 انطر دقيقتين وجرّب، أو حمّل حلقات أقل مع بعض.";
        if (code >= 500) return "السيرفر نفسه فيه مشكلة (" + code + ").\n👈 جرّب بعد شوي أو اختار سيرفر مشاهدة ثاني.";
        if (code >= 400) return "الموقع رد بخطأ (" + code + ").\n👈 شغّل الفيديو من جديد وحمّل، أو جرّب سيرفر ثاني.";
        return null;
    }

    /** raw = exception message / our own text. */
    public static String explain(String raw, String url) {
        String b = url == null ? null : blockedHost(url);
        if (b != null) return "🛡️ مانع نفسه حاجب سيرفر الفيديو (" + b + ") لأنه موجود بقوائم الدعايات.\n👈 اضغط «اسمح له» وحمّل مرة ثانية.";
        String r = raw == null ? "" : raw;
        String l = r.toLowerCase(Locale.ROOT);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("http (\\d{3})").matcher(l);
        if (m.find()) { String x = http(Integer.parseInt(m.group(1))); if (x != null) return x; }
        if (r.contains("وقّفته")) return "⏹️ وقّفته أنت.";
        if (r.contains("🔇")) return "نزلت بس بدون صوت من هالسيرفر، فحذفتها.\n👈 بعيدها من سيرفر ثاني بروحي.";
        if (r.contains("مشفّر")) return "الفيديو مشفّر ومحمي (DRM)، ما ينحمل بأي برنامج.\n👈 تقدر تشوفه أونلاين بس.";
        if (r.contains("بث مباشر")) return "هذا بث مباشر ما له نهاية، فما ينحمل كملف.";
        if (r.contains("صفحة")) return r;
        if (l.contains("enospc") || l.contains("no space")) return "ذاكرة التلفون مليانة.\n👈 فضّي مساحة (احذف فيديوهات قديمة من 📂 فيديوهاتي) وجرّب.";
        if (l.contains("timeout") || l.contains("timed out")) return "النت بطيء وايد أو السيرفر ما رد.\n👈 تأكد من النت وجرّب مرة ثانية.";
        if (l.contains("unknownhost") || l.contains("unable to resolve") || l.contains("no address")) return "ما قدرت أوصل للسيرفر: يا النت مقطوع، يا اسم الموقع ما ينفتح.\n👈 تأكد من النت وجرّب.";
        if (l.contains("reset") || l.contains("closed") || l.contains("eof") || l.contains("انقطع") || l.contains("broken pipe")) return "الاتصال انقطع بالنص.\n👈 جرّب مرة ثانية. إذا تكرر طفّ ⚡ التحميل السريع من ⋮.";
        if (l.contains("ssl") || l.contains("certificate") || l.contains("handshake")) return "مشكلة بشهادة أمان الموقع، فالتلفون رفض يتصل.";
        if (r.contains("ما كمل")) return "التحميل ما كمل للآخر.\n👈 جرّب مرة ثانية.";
        if (r.isEmpty()) return "ما عرفت السبب بالضبط.\n👈 شغّل الفيديو من جديد وحمّل، أو جرّب سيرفر ثاني.";
        return "صار خطأ: " + r + "\n👈 شغّل الفيديو من جديد وحمّل، أو جرّب سيرفر ثاني.";
    }

    static String dm(int reason) {
        switch (reason) {
            case DownloadManager.ERROR_INSUFFICIENT_SPACE: return explain("no space", null);
            case DownloadManager.ERROR_DEVICE_NOT_FOUND: return "ما لقيت مكان أحفظ فيه (الذاكرة مو موجودة).";
            case DownloadManager.ERROR_TOO_MANY_REDIRECTS: return "الرابط يحوّل لروابط وايد وما يوصل للفيديو.\n👈 شغّل الفيديو وحمّله من 📥 بدل الرابط.";
            case DownloadManager.ERROR_HTTP_DATA_ERROR: return explain("reset", null);
            case DownloadManager.ERROR_CANNOT_RESUME: return "انقطع وما قدر يكمّل من وين وقف.\n👈 جرّب مرة ثانية.";
            case DownloadManager.ERROR_FILE_ERROR: return "ما قدرت أكتب الملف بالذاكرة.\n👈 تأكد في مساحة، وجرّب.";
            case DownloadManager.ERROR_UNHANDLED_HTTP_CODE: return "الموقع رد برد غريب ما نعرفه.\n👈 جرّب سيرفر ثاني.";
            default:
                String h = http(reason);
                return h != null ? h : explain("", null);
        }
    }

    /** Notification so he sees the reason even if he left the browser. Tap = opens the browser on فيديوهاتي. */
    public static void notifyFail(Context c, String name, String reason) {
        if (reason != null && reason.contains("وقّفته")) return;   // he stopped it himself
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences("b", 0);
            String lg = new java.text.SimpleDateFormat("d/M HH:mm", java.util.Locale.US).format(new java.util.Date()) + " " + name + ": " + (reason == null ? "" : reason.split("\n")[0]) + "\n" + sp.getString("faillog", "");
            sp.edit().putString("faillog", lg.length() > 1500 ? lg.substring(0, 1500) : lg).apply();
        } catch (Exception ignored) {}
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder nb;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel("dlfail", "تحميل ما زبط", NotificationManager.IMPORTANCE_DEFAULT));
                nb = new Notification.Builder(c, "dlfail");
            } else nb = new Notification.Builder(c);
            int id = 5000 + (int) (System.currentTimeMillis() % 1000);
            Intent i = new Intent(c, BrowserActivity.class).putExtra("why_name", name).putExtra("why", reason).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            nb.setSmallIcon(android.R.drawable.stat_notify_error).setContentTitle("❌ ما تحمّل: " + name)
              .setContentText(reason.split("\n")[0]).setStyle(new Notification.BigTextStyle().bigText(reason)).setAutoCancel(true)
              .setContentIntent(PendingIntent.getActivity(c, id, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            nm.notify(id, nb.build());
        } catch (Exception ignored) {}
    }

    /** After a download: no sound track in the file → tell him right away (and what to try). */
    /** true = picture without sound. episode = don't notify (the series job deletes it and tries another server). */
    public static boolean checkSound(Context c, Uri uri, String path, String name, boolean episode) {
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        try {
            if (path != null) ex.setDataSource(path); else ex.setDataSource(c, uri, null);
            boolean video = false, audio = false;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String m = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);
                if (m == null) continue;
                if (m.startsWith("video/")) video = true;
                if (m.startsWith("audio/") && canPlay(ex.getTrackFormat(i))) audio = true;
            }
            boolean vlc = false; try { c.getPackageManager().getPackageInfo("org.videolan.vlc", 0); vlc = true; } catch (Exception ignored) {}
            if (video && !audio && vlc && hasAnyAudio(ex)) return false;   // AC-3 sound and he uses VLC: keep it
            if (video && !audio && episode) return true;
            if (video && !audio) notifyFail(c, "🔇 " + name, "نزلت بس صوتها ما يشتغل بتلفونك (يا ما فيها صوت، يا صوتها نوع AC-3 ما يشتغل عندك).\n👈 احذفها، وبصفحة الحلقة اختار سيرفر مشاهدة ثاني (مثل Streamtape أو Mixdrop أو UpDown)، شغّله واضغط 📥 ← «الفيديو اللي شغّال».");
        } catch (Exception ignored) {
        } finally { ex.release(); }
        return false;
    }

    /** The phone has a decoder for this sound track (AC-3 / E-AC-3 often not: the video plays silent). */
    public static boolean canPlay(android.media.MediaFormat f) {
        try {
            android.media.MediaFormat x = android.media.MediaFormat.createAudioFormat(f.getString(android.media.MediaFormat.KEY_MIME),
                f.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE) ? f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE) : 48000,
                f.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT) ? f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT) : 2);
            return new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).findDecoderForFormat(x) != null;
        } catch (Exception e) { return true; }
    }

    /** Tap on "download finished": VLC if he has it (and wants it), else whatever plays video. */
    public static Intent viewIntent(Context c, Uri u, String mime) {
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.getPackageManager().getPackageInfo("org.videolan.vlc", 0);
            if (c.getSharedPreferences("b", 0).getBoolean("vlcall", false)) i.setPackage("org.videolan.vlc");
        } catch (Exception ignored) {}
        return i;
    }

    static boolean hasAnyAudio(android.media.MediaExtractor ex) {
        for (int i = 0; i < ex.getTrackCount(); i++) { String m = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME); if (m != null && m.startsWith("audio/")) return true; }
        return false;
    }

    public static void checkSound(Context c, Uri uri, String path, String name) { checkSound(c, uri, path, name, false); }

    public static void notifyDone(Context c, String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder nb;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel("dlfail", "تحميل ما زبط", NotificationManager.IMPORTANCE_DEFAULT));
                nb = new Notification.Builder(c, "dlfail");
            } else nb = new Notification.Builder(c);
            nb.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(title).setContentText(text)
              .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true);
            nm.notify(4999, nb.build());
        } catch (Exception ignored) {}
    }

    /** System downloads (fallback path) finishing: tell the reason when one failed. */
    @Override public void onReceive(Context c, Intent in) {
        long id = in.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
        if (id < 0) return;
        if (onDm != null) try { onDm.run(); } catch (Exception ignored) {}
        try {
            DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
            Cursor cu = dm.query(new DownloadManager.Query().setFilterById(id));
            if (cu == null) return;
            boolean first = cu.moveToFirst();
            if (first && cu.getInt(cu.getColumnIndex(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL
                    && "متصفح مانع".equals(cu.getString(cu.getColumnIndex(DownloadManager.COLUMN_DESCRIPTION)))) {
                final String t = cu.getString(cu.getColumnIndex(DownloadManager.COLUMN_TITLE));
                final Uri fu = dm.getUriForDownloadedFile(id);
                final Context ac = c.getApplicationContext();
                final PendingResult pr = goAsync();
                new Thread(new Runnable() { public void run() { try { if (fu != null) checkSound(ac, fu, null, t == null ? "فيديو" : t); } finally { pr.finish(); } } }).start();
            }
            if (first && cu.getInt(cu.getColumnIndex(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_FAILED) {
                int reason = cu.getInt(cu.getColumnIndex(DownloadManager.COLUMN_REASON));
                String title = cu.getString(cu.getColumnIndex(DownloadManager.COLUMN_TITLE));
                String uri = cu.getString(cu.getColumnIndex(DownloadManager.COLUMN_URI));
                String b = uri == null ? null : blockedHost(uri);
                notifyFail(c, title == null ? "ملف" : title, b != null ? explain("", uri) : dm(reason));
            }
            cu.close();
        } catch (Exception ignored) {}
    }
}
