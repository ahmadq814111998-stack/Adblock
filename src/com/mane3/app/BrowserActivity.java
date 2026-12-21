package com.mane3.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.app.NotificationManager;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.*;
import android.widget.*;

import org.json.JSONArray;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.*;

public class BrowserActivity extends Activity {
    static final String HOME = "file:///android_asset/home.html";
    static final String DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";
    static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f};

    WebView web;
    EditText url;
    ProgressBar prog;
    LinearLayout top, bottom, overlay;
    FrameLayout full;
    TextView bDl, bSpeed, bShield, oSpeed;
    View customView;
    WebChromeClient.CustomViewCallback customCb;
    float rate = 1f;
    int zoomMode = 0; // 0 off, 1 cinema-fit, 2 fill, 3 zoom 1.3, 4 zoom 1.6
    int blockedHere = 0;
    String defaultUA;
    boolean desktop = false;
    final LinkedHashMap<String, String> media = new LinkedHashMap<>();
    float dp;

    static String INJ = null;
    final Set<String> frameSet = Collections.synchronizedSet(new HashSet<String>());

    static String noFrag(String u) { int i = u.indexOf('#'); return i >= 0 ? u.substring(0, i) : u; }

    String zapJson(String host) {
        Set<String> z = getSharedPreferences("zap", 0).getStringSet("z:" + baseHost(host), null);
        return z == null ? "[]" : new JSONArray(z).toString();
    }

    static final String WF_DEFAULT = "رقص، رقصة، رقصات، يرقص، ترقص، يرقصون، راقصة، رقاصة، الرقص، dance، dancing، dancer، twerk، belly dance، bellydance، choreography، hot girl، sexy، bikini، مثيرة، إغراء، اغراء";

    String wfJson() {
        android.content.SharedPreferences sp = getSharedPreferences("m", 0);
        if (!sp.getBoolean("wf_on", true)) return "[]";
        JSONArray a = new JSONArray();
        for (String w : sp.getString("wf_words", WF_DEFAULT).split("[،,\\n]+")) { w = w.trim(); if (w.length() > 1) a.put(w); }
        return a.toString();
    }

    boolean bgOn() { return getSharedPreferences("b", 0).getBoolean("bg", true); }
    boolean pipOn() { return getSharedPreferences("b", 0).getBoolean("pip", true); }

    static final String[][] ENGINES = {
        {"google", "Google", "https://www.google.com/search?q="},
        {"duck", "DuckDuckGo (بدون تتبّع)", "https://duckduckgo.com/?q="},
        {"bing", "Bing", "https://www.bing.com/search?q="},
        {"brave", "Brave Search", "https://search.brave.com/search?q="},
    };

    String engineUrl() {
        String id = getSharedPreferences("b", 0).getString("engine", "google");
        for (String[] e : ENGINES) if (e[0].equals(id)) return e[2];
        return ENGINES[0][2];
    }

    void engineDialog() {
        String id = getSharedPreferences("b", 0).getString("engine", "google");
        String[] items = new String[ENGINES.length];
        int sel = 0;
        for (int i = 0; i < ENGINES.length; i++) { items[i] = ENGINES[i][1]; if (ENGINES[i][0].equals(id)) sel = i; }
        new AlertDialog.Builder(this).setTitle("🔎 محرك البحث").setSingleChoiceItems(items, sel, new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                getSharedPreferences("b", 0).edit().putString("engine", ENGINES[w][0]).apply();
                toast("🔎 " + ENGINES[w][1]); d.dismiss();
            }}).show();
    }

    // ---------- data saver / desktop per site ----------
    boolean noImg() { return getSharedPreferences("b", 0).getBoolean("noimg", false); }
    boolean deskFor(String host) { return getSharedPreferences("b", 0).getBoolean("desk:" + host, false); }

    // ---------- add site to the phone's home screen ----------
    void pinSite() {
        final String u = web.getUrl();
        if (u == null || !u.startsWith("http")) { toast("افتح موقع أول"); return; }
        try {
            if (Build.VERSION.SDK_INT < 26) { toast("جهازك ما يدعمها"); return; }
            android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
            if (sm == null || !sm.isRequestPinShortcutSupported()) { toast("الشاشة الرئيسية ما تدعم الأيقونات"); return; }
            String title = web.getTitle() == null || web.getTitle().isEmpty() ? baseHost(Uri.parse(u).getHost()) : web.getTitle();
            if (title.length() > 24) title = title.substring(0, 24);
            int sz = 192;
            Bitmap bm = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(bm);
            android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            pt.setColor(Color.parseColor("#0369A1")); cv.drawCircle(sz / 2f, sz / 2f, sz / 2f, pt);
            Bitmap fav = web.getFavicon();
            if (fav != null) {
                android.graphics.Rect dst = new android.graphics.Rect(sz / 4, sz / 4, sz * 3 / 4, sz * 3 / 4);
                cv.drawBitmap(fav, null, dst, new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
            } else {
                pt.setColor(Color.WHITE); pt.setTextSize(96); pt.setTextAlign(android.graphics.Paint.Align.CENTER);
                String letter = baseHost(Uri.parse(u).getHost());
                cv.drawText(letter.isEmpty() ? "🌐" : letter.substring(0, 1).toUpperCase(Locale.ROOT), sz / 2f, sz / 2f + 34, pt);
            }
            Intent it = new Intent(this, BrowserActivity.class).setAction(Intent.ACTION_VIEW).setData(Uri.parse(u));
            android.content.pm.ShortcutInfo si = new android.content.pm.ShortcutInfo.Builder(this, "site_" + u.hashCode())
                .setShortLabel(title).setIcon(android.graphics.drawable.Icon.createWithBitmap(bm)).setIntent(it).build();
            sm.requestPinShortcut(si, null);
            toast("📌 وافق على إضافة الأيقونة");
        } catch (Exception e) { toast("ما قدرت أضيف الأيقونة"); }
    }

    // ---------- read the page aloud ----------
    android.speech.tts.TextToSpeech tts;
    boolean speaking = false;

    void readAloud() {
        if (speaking) { if (tts != null) tts.stop(); speaking = false; toast("⏹️ وقّفت القراءة"); return; }
        web.evaluateJavascript("window.__readText?__readText():(document.body?document.body.innerText.slice(0,20000):'')", new ValueCallback<String>() {
            public void onReceiveValue(String v) {
                String txt;
                try { txt = new JSONArray("[" + v + "]").getString(0); } catch (Exception e) { txt = ""; }
                if (txt.trim().length() < 20) { toast("ما لقيت كلام أقراه"); return; }
                speak(txt);
            }
        });
    }

    void speak(final String txt) {
        if (tts == null) {
            tts = new android.speech.tts.TextToSpeech(getApplicationContext(), new android.speech.tts.TextToSpeech.OnInitListener() {
                public void onInit(int st) { if (st == android.speech.tts.TextToSpeech.SUCCESS) speak(txt); else { tts = null; toast("ما في محرك قراءة بالتلفون"); } }
            });
            return;
        }
        int ar = 0;
        for (int i = 0; i < Math.min(txt.length(), 2000); i++) { char ch = txt.charAt(i); if (ch >= 0x0600 && ch <= 0x06FF) ar++; }
        int r = tts.setLanguage(ar > 50 ? new Locale("ar") : Locale.ENGLISH);
        if (r == android.speech.tts.TextToSpeech.LANG_MISSING_DATA || r == android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED)
            toast("حمّل صوت العربي من إعدادات «تحويل النص لكلام»");
        tts.stop();
        String rest = txt.replaceAll("\\s+", " ");
        int n = 0;
        while (!rest.isEmpty()) {
            int cut = Math.min(rest.length(), 3500);
            if (cut < rest.length()) { int dot = Math.max(rest.lastIndexOf(". ", cut), rest.lastIndexOf("۔", cut)); if (dot > 1000) cut = dot + 1; }
            tts.speak(rest.substring(0, cut), android.speech.tts.TextToSpeech.QUEUE_ADD, null, "p" + (n++));
            rest = rest.substring(cut);
        }
        speaking = true;
        toast("🔊 أقرا الصفحة • من ⋮ توقفها");
    }

    boolean wipeOn() { return getSharedPreferences("b", 0).getBoolean("wipe", false); }

    void wipeAll() {
        try {
            putArr("hist", new JSONArray());
            getSharedPreferences("b", 0).edit().remove("tabs").remove("cur").apply();
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
            WebStorage.getInstance().deleteAllData();
            for (Tab t : tabs) if (t.view != null) { t.view.clearCache(true); t.view.clearHistory(); }
        } catch (Exception ignored) {}
    }

    // ---------- browser lock ----------
    boolean unlocked = false;
    View lockCover;

    boolean lockOn() { return getSharedPreferences("b", 0).getBoolean("lock", false) && PinLock.has(this); }

    void checkLock() {
        if (!lockOn() || unlocked) { if (lockCover != null) lockCover.setVisibility(View.GONE); return; }
        if (lockCover == null) {
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER);
            c.setBackgroundColor(Color.parseColor("#0B1220")); c.setClickable(true);
            TextView t = new TextView(this); t.setText("🔒\nمتصفح مانع مقفول"); t.setTextSize(22); t.setTextColor(Color.WHITE); t.setGravity(Gravity.CENTER);
            c.addView(t);
            TextView b = btn("🔓 افتح", new View.OnClickListener() { public void onClick(View v) { askUnlock(); } });
            b.setTextSize(18); b.setPadding(px(30), px(16), px(30), px(16));
            c.addView(b);
            ((FrameLayout) web.getRootView().findViewById(android.R.id.content)).addView(c, new FrameLayout.LayoutParams(-1, -1));
            lockCover = c;
        }
        lockCover.setVisibility(View.VISIBLE);
        lockCover.bringToFront();
        askUnlock();
    }

    void askUnlock() {
        PinLock.ask(this, "افتح متصفح مانع", new Runnable() { public void run() { unlocked = true; if (lockCover != null) lockCover.setVisibility(View.GONE); } });
    }

    boolean darkOn() { return getSharedPreferences("b", 0).getBoolean("dark", false); }
    int introFor(String host) { return getSharedPreferences("b", 0).getInt("intro:" + host, 0); }

    volatile int pageFlags = 0;

    static int reqType(WebResourceRequest r, String path) {
        if (r.isForMainFrame()) return Filters.T_DOC;
        Map<String, String> h = r.getRequestHeaders();
        String acc = "";
        if (h != null) { String x = h.get("Accept"); if (x == null) x = h.get("accept"); if (x != null) acc = x.toLowerCase(Locale.ROOT); }
        if (acc.startsWith("text/html")) return Filters.T_FRAME;
        if (acc.startsWith("text/css") || path.endsWith(".css")) return Filters.T_CSS;
        if (acc.startsWith("image/") || path.matches(".*\\.(png|jpe?g|gif|webp|svg|ico|avif)$")) return Filters.T_IMAGE;
        if (path.endsWith(".js") || path.endsWith(".mjs")) return Filters.T_SCRIPT;
        if (path.matches(".*\\.(woff2?|ttf|otf|eot)$")) return Filters.T_FONT;
        if (path.matches(".*\\.(mp4|webm|m3u8|ts|m4s|mp3|m4a|aac)$")) return Filters.T_MEDIA;
        return Filters.T_SCRIPT | Filters.T_XHR | Filters.T_OTHER | Filters.T_PING;   // */*: can't tell script from fetch
    }

    static final java.util.HashMap<String, String> SB_CACHE = new java.util.HashMap<>();

    /** [[start,end],…] for this video from sponsor.ajay.app ("[]" when none / offline). */
    static String sponsorSegments(String id) {
        synchronized (SB_CACHE) { String c = SB_CACHE.get(id); if (c != null) return c; }
        String res = "[]";
        java.net.HttpURLConnection h = null;
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(id.getBytes("UTF-8"));
            String pre = String.format(java.util.Locale.US, "%02x%02x", d[0] & 0xFF, d[1] & 0xFF);
            String cats = Uri.encode("[\"sponsor\",\"selfpromo\",\"interaction\"]");
            h = (java.net.HttpURLConnection) new java.net.URL("https://sponsor.ajay.app/api/skipSegments/" + pre + "?categories=" + cats).openConnection();
            h.setConnectTimeout(6000); h.setReadTimeout(6000);
            h.setRequestProperty("User-Agent", "Mane3");
            int code = h.getResponseCode();
            if (code == 200) {
                java.io.InputStream in = h.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) > 0 && bo.size() < 2000000) bo.write(b, 0, n);
                JSONArray all = new JSONArray(bo.toString("UTF-8"));
                JSONArray out = new JSONArray();
                for (int i = 0; i < all.length(); i++) {
                    org.json.JSONObject v = all.getJSONObject(i);
                    if (!id.equals(v.optString("videoID"))) continue;
                    JSONArray segs = v.optJSONArray("segments");
                    if (segs == null) continue;
                    for (int k = 0; k < segs.length(); k++) {
                        org.json.JSONObject sg = segs.getJSONObject(k);
                        if (!"skip".equals(sg.optString("actionType", "skip"))) continue;
                        JSONArray se = sg.getJSONArray("segment");
                        out.put(new JSONArray().put(se.getDouble(0)).put(se.getDouble(1)));
                    }
                }
                res = out.toString();
            } else if (code != 404) return "[]";   // 404 = no segments (cache that too)
        } catch (Exception e) { return "[]"; }
        finally { if (h != null) h.disconnect(); }
        synchronized (SB_CACHE) { if (SB_CACHE.size() > 300) SB_CACHE.clear(); SB_CACHE.put(id, res); }
        return res;
    }

    String pre(String host) {
        return "window.__off=" + isOff() + ";window.__stealth=" + isStealth() + ";window.__zr=" + zapJson(host) + ";window.__wf=" + wfJson() + ";window.__bg=" + bgOn()
            + ";window.__gest=" + getSharedPreferences("b", 0).getBoolean("gest", false)
            + ";window.__dtap=" + getSharedPreferences("b", 0).getBoolean("dtap", true)
            + ";window.__autonext=" + getSharedPreferences("b", 0).getBoolean("autonext", true)
            + ";window.__sb=" + getSharedPreferences("b", 0).getBoolean("sb", true)
            + ";window.__nosh=" + getSharedPreferences("b", 0).getBoolean("nosh", false)
            + ";window.__cos=" + org.json.JSONObject.quote(Filters.css(host == null ? "" : host, host != null && host.equals(pageHost) ? pageFlags : 0, !isStealth()))
            + ";window.__dark=" + darkOn() + ";window.__intro=" + introFor(pageHost) + ";window.__cine=" + (zoomMode > 0 || customView != null) + ";";
    }

    // ---------- brightness / volume (vertical swipe on the video) ----------
    float bright = -1f;
    double volAcc = 0;

    String doBright(final float d) {
        if (bright < 0) {
            try { bright = android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f; }
            catch (Exception e) { bright = 0.5f; }
        }
        bright = Math.max(0.01f, Math.min(1f, bright + d));
        final float b = bright;
        runOnUiThread(new Runnable() { public void run() {
            WindowManager.LayoutParams lp = getWindow().getAttributes(); lp.screenBrightness = b; getWindow().setAttributes(lp); } });
        return "☀️ " + Math.round(b * 100) + "%";
    }

    String doVol(float d) {
        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
        int curV = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
        volAcc += d * max;
        int step = (int) volAcc;
        if (step != 0) {
            volAcc -= step;
            curV = Math.max(0, Math.min(max, curV + step));
            am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, curV, 0);
        }
        return (curV == 0 ? "🔇 " : "🔊 ") + curV + "/" + max;
    }

    // ---------- find in page ----------
    LinearLayout findBar; EditText findIn; TextView findCount;

    void buildFindBar(LinearLayout main) {
        findBar = new LinearLayout(this);
        findBar.setGravity(Gravity.CENTER_VERTICAL);
        findBar.setBackgroundColor(Color.parseColor("#13233F"));
        findBar.setPadding(px(8), px(4), px(4), px(4));
        findBar.setVisibility(View.GONE);
        findIn = new EditText(this);
        findIn.setSingleLine(true); findIn.setTextColor(Color.WHITE); findIn.setHint("ابحث في الصفحة"); findIn.setHintTextColor(Color.parseColor("#64748B"));
        findIn.setTextSize(15);
        findIn.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) {}
            public void onTextChanged(CharSequence a, int b, int c, int d) { web.findAllAsync(a.toString()); }
            public void afterTextChanged(android.text.Editable e) {}
        });
        findBar.addView(findIn, new LinearLayout.LayoutParams(0, -2, 1));
        findCount = new TextView(this); findCount.setTextColor(Color.parseColor("#94A3B8")); findCount.setTextSize(13); findCount.setPadding(px(6), 0, px(6), 0);
        findBar.addView(findCount);
        findBar.addView(btn("▲", new View.OnClickListener() { public void onClick(View v) { web.findNext(false); } }));
        findBar.addView(btn("▼", new View.OnClickListener() { public void onClick(View v) { web.findNext(true); } }));
        findBar.addView(btn("✕", new View.OnClickListener() { public void onClick(View v) { closeFind(); } }));
        main.addView(findBar);
    }

    void openFind() {
        findBar.setVisibility(View.VISIBLE);
        findIn.requestFocus();
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(findIn, 0);
    }

    void closeFind() {
        web.clearMatches(); findIn.setText(""); findCount.setText(""); findBar.setVisibility(View.GONE);
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(findIn.getWindowToken(), 0);
    }

    // ---------- sleep timer ----------
    boolean sleepAtEnd = false;
    long sleepAt = 0;
    final Runnable sleepRun = new Runnable() { public void run() { sleepNow(); } };

    void sleepNow() {
        sleepAt = 0; sleepAtEnd = false;
        for (Tab t : tabs) if (t.view != null) t.view.evaluateJavascript("window.__cmd&&__cmd('pause',0)", null);
        toast("⏲️ وقّفت الفيديو • تصبح على خير 🌙");
    }

    void sleepDialog() {
        final int[] mins = {15, 30, 45, 60, 90, 0, -1};
        String state = sleepAtEnd ? " (لين نهاية الفيديو)" : sleepAt > 0 ? " (باقي " + Math.max(1, (sleepAt - System.currentTimeMillis()) / 60000) + " دقيقة)" : "";
        String[] items = {"15 دقيقة", "30 دقيقة", "45 دقيقة", "ساعة", "ساعة ونص", "🎬 لين يخلص الفيديو", "❌ ألغِ المؤقت"};
        new AlertDialog.Builder(this).setTitle("⏲️ مؤقت النوم" + state).setItems(items, new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                h.removeCallbacks(sleepRun); sleepAtEnd = false; sleepAt = 0;
                if (mins[w] > 0) { sleepAt = System.currentTimeMillis() + mins[w] * 60000L; h.postDelayed(sleepRun, mins[w] * 60000L); toast("⏲️ بيوقف الفيديو بعد " + mins[w] + " دقيقة"); }
                else if (mins[w] == 0) { sleepAtEnd = true; toast("⏲️ بيوقف لما يخلص الفيديو"); }
                else toast("انلغى المؤقت");
            }
        }).show();
    }

    // ---------- skip intro ----------
    void introDialog() {
        if (pageHost.isEmpty()) { toast("افتح موقع أول"); return; }
        final int curI = introFor(pageHost);
        final int[] secs = {-1, 30, 60, 85, 90, 120, 0};
        String[] items = {"⏱ من وين واقف الحين (حط الفيديو عند نهاية المقدمة)", "30 ثانية", "دقيقة", "85 ثانية", "دقيقة ونص", "دقيقتين", "❌ إيقاف"};
        new AlertDialog.Builder(this).setTitle("⏭️ تخطّي المقدمة في " + pageHost + (curI > 0 ? " (" + tfmt(curI) + ")" : ""))
            .setItems(items, new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                if (secs[w] == -1) {
                    web.evaluateJavascript("window.__vinfo?__vinfo():''", new ValueCallback<String>() { public void onReceiveValue(String v) {
                        try {
                            org.json.JSONObject o = new org.json.JSONObject(new JSONArray("[" + v + "]").getString(0));
                            setIntro((int) o.getDouble("t"));
                        } catch (Exception e) { toast("شغّل الفيديو ووقّفه عند نهاية المقدمة"); }
                    }});
                } else setIntro(secs[w]);
            }}).show();
    }

    void setIntro(int sec) {
        getSharedPreferences("b", 0).edit().putInt("intro:" + pageHost, sec).apply();
        web.evaluateJavascript("window.__cmd&&__cmd('intro'," + sec + ")", null);
        toast(sec > 0 ? "⏭️ بيتخطّى أول " + tfmt(sec) + " في كل حلقة من " + pageHost : "انطفى تخطّي المقدمة");
    }

    // ---------- tabs ----------
    static class Tab { String url, title; WebView view; long used; boolean incognito; Tab(String u, String t) { url = u; title = t; } }

    boolean incognitoNow() { return !tabs.isEmpty() && curTab < tabs.size() && tabs.get(curTab).incognito; }

    void newIncognito() {
        saveTab();
        Tab t = new Tab(HOME, "");
        t.incognito = true;
        tabs.add(t);
        activate(tabs.size() - 1);
        toast("🕶️ تبويب خفي • ما ينحفظ في السجل");
    }
    FrameLayout webBox;
    static final int MAX_LIVE = 5;

    /** Show tab i (its own WebView, back history kept). Creates the view if it was never opened or got freed. */
    void activate(int i) {
        if (zoomMode > 0 || customView != null) exitFull();
        if (findBar != null && findBar.getVisibility() == View.VISIBLE) closeFind();
        Tab t = tabs.get(i);
        for (Tab o : tabs) if (o.view != null && o != t) { o.view.setVisibility(View.GONE); o.view.onPause(); }
        boolean fresh = t.view == null;
        if (fresh) { t.view = createWeb(); webBox.addView(t.view, new FrameLayout.LayoutParams(-1, -1)); }
        t.view.setVisibility(View.VISIBLE);
        t.view.onResume();
        t.used = System.currentTimeMillis();
        web = t.view;
        curTab = i;
        if (fresh) web.loadUrl(t.url == null ? HOME : t.url);
        String u = web.getUrl();
        pageHost = baseHost(u == null ? "" : Uri.parse(u).getHost());
        curUrl = u == null ? "" : u;
        blockedHere = 0; skippedHere = 0; popsBlocked = 0;
        synchronized (media) { media.clear(); }
        updateDl(); updateShield();
        url.clearFocus();
        showUrl(u);
        vpanel.setVisibility(View.GONE);
        if (!fresh) {
            inject();
            web.evaluateJavascript("!!(document.querySelector('video')||window.__fv)", new ValueCallback<String>() { public void onReceiveValue(String v) { vpanel.setVisibility("true".equals(v) ? View.VISIBLE : View.GONE); } });
        }
        // free the oldest hidden pages if too many are alive
        int live = 0;
        for (Tab o : tabs) if (o.view != null) live++;
        while (live > MAX_LIVE) {
            Tab old = null;
            for (Tab o : tabs) if (o.view != null && o != t && (old == null || o.used < old.used)) old = o;
            if (old == null) break;
            old.url = old.view.getUrl() == null ? old.url : old.view.getUrl();
            webBox.removeView(old.view); old.view.destroy(); old.view = null; live--;
        }
        updateTabsBtn();
        persistTabs();
    }
    final ArrayList<Tab> tabs = new ArrayList<>();
    int curTab = 0;
    TextView bTabs;

    void saveTab() {
        for (Tab t : tabs) if (t.view != null) {
            if (t.view.getUrl() != null) t.url = t.view.getUrl();
            if (t.view.getTitle() != null) t.title = t.view.getTitle();
        }
    }

    void persistTabs() {
        try {
            saveTab();
            JSONArray a = new JSONArray();
            for (Tab t : tabs) if (!t.incognito) a.put(new JSONArray().put(t.url == null ? HOME : t.url).put(t.title == null ? "" : t.title));
            int ci = 0, k = 0;
            for (int i = 0; i < tabs.size(); i++) { if (tabs.get(i).incognito) continue; if (i == curTab) ci = k; k++; }
            getSharedPreferences("b", 0).edit().putString("tabs", a.toString()).putInt("cur", ci).apply();
        } catch (Exception ignored) {}
    }

    void loadTabs() {
        try {
            JSONArray a = new JSONArray(getSharedPreferences("b", 0).getString("tabs", "[]"));
            for (int i = 0; i < a.length(); i++) tabs.add(new Tab(a.getJSONArray(i).getString(0), a.getJSONArray(i).optString(1)));
            curTab = Math.min(getSharedPreferences("b", 0).getInt("cur", 0), Math.max(0, tabs.size() - 1));
        } catch (Exception ignored) {}
    }

    void updateTabsBtn() { if (bTabs != null) bTabs.setText(tabs.size() > 9 ? "⧉" : "⧉" + tabs.size()); }

    void newTab(String u) {
        saveTab();
        tabs.add(new Tab(u, ""));
        activate(tabs.size() - 1);
        toast("⧉ تبويب جديد");
    }

    void switchTab(int i) {
        if (i == curTab || i < 0 || i >= tabs.size()) return;
        saveTab();
        activate(i);
    }

    void closeTab(int i) {
        Tab t = tabs.remove(i);
        if (t.view != null) { webBox.removeView(t.view); t.view.destroy(); }
        if (tabs.isEmpty()) tabs.add(new Tab(HOME, ""));
        int next;
        if (i == curTab) next = Math.min(i, tabs.size() - 1);       // closed the open tab: show its neighbour
        else next = i < curTab ? curTab - 1 : curTab;              // closed another tab: stay where you are
        activate(Math.max(0, Math.min(next, tabs.size() - 1)));
    }

    void closeAll() {
        for (Tab t : tabs) if (t.view != null) { webBox.removeView(t.view); t.view.destroy(); }
        tabs.clear();
        tabs.add(new Tab(HOME, ""));
        activate(0);
    }

    void tabsDialog() {
        saveTab();
        final List<String> items = new ArrayList<>();
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            String name = t.title != null && !t.title.isEmpty() ? t.title : (t.url == null || t.url.startsWith("file:") ? "الصفحة الرئيسية" : t.url);
            if (name.length() > 45) name = name.substring(0, 45) + "…";
            items.add((i == curTab ? "▶ " : "    ") + (t.incognito ? "🕶️ " : "") + name);
        }
        final int n = tabs.size();
        items.add("➕ تبويب جديد");
        items.add("🕶️ تبويب خفي جديد");
        items.add("✕ سكّر هالتبويب");
        if (n > 1) items.add("🧹 سكّر كل التبويبات");
        new AlertDialog.Builder(this).setTitle("⧉ التبويبات (" + n + ")").setItems(items.toArray(new String[0]), new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                if (w < n) switchTab(w);
                else if (w == n) newTab(HOME);
                else if (w == n + 1) newIncognito();
                else if (w == n + 2) closeTab(curTab);
                else closeAll();
            }
        }).show();
    }

    // ---------- bookmarks & history ----------
    JSONArray jarr(String key) {
        try { return new JSONArray(getSharedPreferences("b", 0).getString(key, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    void putArr(String key, JSONArray a) { getSharedPreferences("b", 0).edit().putString(key, a.toString()).apply(); }

    int bmIndex(String u) {
        JSONArray a = jarr("bm");
        for (int i = 0; i < a.length(); i++) if (u.equals(a.optJSONObject(i).optString("u"))) return i;
        return -1;
    }

    void toggleBookmark() {
        String u = web.getUrl();
        if (u == null || !u.startsWith("http")) { toast("افتح موقع أول"); return; }
        JSONArray a = jarr("bm");
        int i = bmIndex(u);
        try {
            if (i >= 0) { a.remove(i); toast("☆ انشال من المفضلة"); }
            else { a.put(new org.json.JSONObject().put("u", u).put("t", web.getTitle() == null ? u : web.getTitle())); toast("⭐ انضاف للمفضلة"); }
        } catch (Exception ignored) {}
        putArr("bm", a);
    }

    void bookmarksDialog(final boolean edit) {
        final JSONArray a = jarr("bm");
        if (a.length() == 0) { toast("المفضلة فاضية • من ⋮ اختار «⭐ أضف للمفضلة»"); return; }
        String[] items = new String[a.length()];
        for (int i = 0; i < a.length(); i++) items[i] = (edit ? "🗑️ " : "⭐ ") + a.optJSONObject(i).optString("t");
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(edit ? "اضغط على اللي تبي تشيله" : "⭐ المفضلة")
            .setItems(items, new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                if (edit) { a.remove(w); putArr("bm", a); toast("انشال"); bookmarksDialog(true); }
                else web.loadUrl(a.optJSONObject(w).optString("u"));
            }});
        if (!edit) b.setNeutralButton("🗑️ تعديل", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) { bookmarksDialog(true); } });
        b.setNegativeButton("إغلاق", null).show();
    }

    void addHistory(String u, String t) {
        if (u == null || !u.startsWith("http")) return;
        for (Tab x : tabs) if (x.incognito && x.view != null && u.equals(x.view.getUrl())) return;
        try {
            JSONArray a = jarr("hist"), out = new JSONArray();
            out.put(new org.json.JSONObject().put("u", u).put("t", t == null || t.isEmpty() ? u : t).put("ts", System.currentTimeMillis()));
            for (int i = 0; i < a.length() && out.length() < 200; i++) if (!u.equals(a.optJSONObject(i).optString("u"))) out.put(a.get(i));
            putArr("hist", out);
        } catch (Exception ignored) {}
    }

    void historyDialog() {
        final JSONArray a = jarr("hist");
        if (a.length() == 0) { toast("السجل فاضي"); return; }
        int n = Math.min(60, a.length());
        String[] items = new String[n];
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d/M HH:mm", Locale.US);
        for (int i = 0; i < n; i++) { org.json.JSONObject o = a.optJSONObject(i); items[i] = f.format(new Date(o.optLong("ts"))) + "  " + o.optString("t"); }
        new AlertDialog.Builder(this).setTitle("🕘 السجل").setItems(items, new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                web.loadUrl(a.optJSONObject(w).optString("u")); } })
            .setNeutralButton("🧹 امسحه", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) { putArr("hist", new JSONArray()); toast("انمسح السجل"); } })
            .setNegativeButton("إغلاق", null).show();
    }

    /** Data for the home page (only served to our own home page). */
    String homeJson() {
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("bm", jarr("bm"));
            JSONArray h = jarr("hist"), cont = new JSONArray();
            android.content.SharedPreferences pos = getSharedPreferences("pos", 0);
            for (int i = 0; i < h.length() && cont.length() < 6; i++) {
                org.json.JSONObject x = h.optJSONObject(i);
                String u = x.optString("u"), key = u.length() > 300 ? u.substring(0, 300) : u;
                float p = pos.getFloat(key, 0);
                if (p > 30) cont.put(new org.json.JSONObject().put("u", u).put("t", x.optString("t")).put("p", tfmt(p)));
            }
            o.put("cont", cont);
            o.put("engine", engineUrl());
            Object[] lw = lastWatching();
            if (lw != null) {
                int at = getSharedPreferences("b", 0).getInt("lp:" + lw[0], 0);
                o.put("local", new org.json.JSONObject().put("t", ((String) lw[3]).isEmpty() ? shortEp((String) lw[0], "") : lw[3] + " • " + shortEp((String) lw[0], (String) lw[3])).put("p", tfmt(at / 1000.0)).put("v", (Boolean) lw[4]));
            }
            JSONArray ser = new JSONArray();
            File[] vd = vaultDir().listFiles();
            if (vd != null) for (File d : vd) if (d.isDirectory() && !d.getName().startsWith(".")) { File[] in = d.listFiles(); if (in != null && in.length > 0) ser.put(new org.json.JSONObject().put("n", d.getName()).put("c", in.length).put("v", true)); }
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Object[] f : savedFiles()) { String fo = (String) f[6]; if (!fo.isEmpty() && seen.add(fo)) ser.put(new org.json.JSONObject().put("n", fo).put("v", false)); }
            o.put("series", ser);
            // most visited sites (from the history)
            Map<String, Integer> cnt = new HashMap<>(); Map<String, String> titleOf = new HashMap<>();
            for (int i = 0; i < h.length(); i++) {
                org.json.JSONObject x = h.optJSONObject(i);
                String host = Uri.parse(x.optString("u")).getHost();
                if (host == null || host.isEmpty()) continue;
                host = host.replaceFirst("^(www|m)\\.", "");
                cnt.put(host, cnt.containsKey(host) ? cnt.get(host) + 1 : 1);
                if (!titleOf.containsKey(host)) titleOf.put(host, x.optString("u"));
            }
            List<Map.Entry<String, Integer>> top = new ArrayList<>(cnt.entrySet());
            Collections.sort(top, new Comparator<Map.Entry<String, Integer>>() { public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); } });
            JSONArray ts = new JSONArray();
            for (int i = 0; i < Math.min(8, top.size()); i++) if (top.get(i).getValue() >= 3) ts.put(new org.json.JSONObject().put("h", top.get(i).getKey()).put("u", "https://" + top.get(i).getKey()));
            o.put("top", ts);
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    // ---------- picture-in-picture & background audio ----------
    volatile boolean playing = false;
    boolean pipZoomed = false;

    // ---------- picture-in-picture ----------
    // The WebView freezes in the small window on many phones, so when we know the video's address
    // we play it in Android's own player there (same minute, sound + picture), and hand it back on return.
    FrameLayout rootView;
    FrameLayout nvBox;
    android.widget.VideoView nv;
    volatile String lastSrc = "";
    volatile double lastT = 0;
    boolean nativePip = false;
    volatile int lastW = 0, lastH = 0;

    boolean inPip() { return Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode(); }

    /** Window shape follows the video: tall for Shorts / Reels, wide for films. */
    android.util.Rational pipRatio() {
        if (lastW > 0 && lastH > 0) {
            float r = Math.max(0.42f, Math.min(2.39f, lastW / (float) lastH));
            return new android.util.Rational((int) (r * 1000), 1000);
        }
        return new android.util.Rational(16, 9);
    }

    String pipSrc() {
        if (lastSrc != null && lastSrc.startsWith("http")) return lastSrc;
        String m3u8 = null;
        synchronized (media) { for (String u : media.keySet()) if (u.toLowerCase(Locale.ROOT).contains(".m3u8")) m3u8 = u; }
        return m3u8;
    }

    boolean startNative(String src, double t) {
        try {
            Map<String, String> hd = new HashMap<>();
            hd.put("User-Agent", web.getSettings().getUserAgentString());
            String ref = web.getUrl();
            if (ref != null && ref.startsWith("http")) hd.put("Referer", ref);
            String ck = CookieManager.getInstance().getCookie(src);
            if (ck != null) hd.put("Cookie", ck);
            nvBox = new FrameLayout(this);
            nvBox.setBackgroundColor(Color.BLACK);
            nv = new android.widget.VideoView(this);
            nvBox.addView(nv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            rootView.addView(nvBox, new FrameLayout.LayoutParams(-1, -1));
            final int ms = (int) (t * 1000);
            nv.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() { public void onPrepared(android.media.MediaPlayer mp) {
                if (ms > 0) mp.seekTo(ms);
                mp.start();
                try {
                    int w = mp.getVideoWidth(), hh = mp.getVideoHeight();
                    if (w > 0 && hh > 0 && Build.VERSION.SDK_INT >= 26) {
                        float r = Math.max(0.42f, Math.min(2.39f, w / (float) hh));
                        setPictureInPictureParams(new android.app.PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational((int) (r * 1000), 1000)).build());
                    }
                } catch (Exception ignored) {}
            }});
            nv.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() { public boolean onError(android.media.MediaPlayer mp, int a, int b) {
                stopNative(false); web.evaluateJavascript("window.__cmd&&__cmd('play',0)", null); return true; } });
            nv.setVideoURI(Uri.parse(src), hd);
            web.evaluateJavascript("window.__cmd&&__cmd('pause',0)", null);
            webBox.setVisibility(View.INVISIBLE);
            nativePip = true;
            return true;
        } catch (Exception e) { stopNative(false); return false; }
    }

    /** Back from the small window: continue in the page from where the native player got to. */
    void stopNative(boolean handBack) {
        if (!nativePip && nvBox == null) return;
        int pos = 0; boolean was = false;
        try { if (nv != null) { pos = nv.getCurrentPosition(); was = nv.isPlaying(); nv.stopPlayback(); } } catch (Exception ignored) {}
        if (nvBox != null) rootView.removeView(nvBox);
        nv = null; nvBox = null; nativePip = false;
        webBox.setVisibility(View.VISIBLE);
        if (handBack && pos > 0) {
            web.evaluateJavascript("window.__cmd&&__cmd('seekto'," + (pos / 1000) + ")", null);
            if (was) web.evaluateJavascript("setTimeout(function(){window.__cmd&&__cmd('play',0)},300)", null);
        }
    }

    void enterPip() {
        if (Build.VERSION.SDK_INT < 26) { toast("جهازك ما يدعم النافذة الصغيرة"); return; }
        try {
            top.setVisibility(View.GONE); bottom.setVisibility(View.GONE); vpanel.setVisibility(View.GONE);
            overlay.setVisibility(View.GONE); seekB.row.setVisibility(View.GONE);
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            String src = pipSrc();
            pipZoomed = false;
            if (src == null || !startNative(src, lastT)) {
                pipZoomed = zoomMode == 0 && customView == null;
                if (pipZoomed) web.evaluateJavascript("window.__cmd&&__cmd('zoom',1)", null);
            }
            web.evaluateJavascript("window.__cmd&&__cmd('pip',1)", null);
            enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder().setAspectRatio(pipRatio()).build());
        } catch (Exception e) { stopNative(true); toast("ما قدرت أفتح النافذة الصغيرة"); }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (playing && pipOn() && Build.VERSION.SDK_INT >= 26) enterPip();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPip, android.content.res.Configuration cfg) {
        super.onPictureInPictureModeChanged(inPip, cfg);
        if (inPip) return;
        web.evaluateJavascript("window.__cmd&&__cmd('pip',0)", null);
        boolean wasNative = nativePip;
        stopNative(true);
        if (wasNative) {
            top.setVisibility(View.VISIBLE); bottom.setVisibility(View.VISIBLE);
            if (cinema()) { setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); showOverlay(); }
            else setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            web.evaluateJavascript("!!(document.querySelector('video')||window.__fv)", new ValueCallback<String>() { public void onReceiveValue(String v) { if (!cinema()) vpanel.setVisibility("true".equals(v) ? View.VISIBLE : View.GONE); } });
            return;
        }
        if (cinema()) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        if (pipZoomed) {
            pipZoomed = false;
            web.evaluateJavascript("window.__cmd&&__cmd('zoom',0)", null);
            top.setVisibility(View.VISIBLE); bottom.setVisibility(View.VISIBLE);
            web.evaluateJavascript("!!(document.querySelector('video')||window.__fv)", new ValueCallback<String>() { public void onReceiveValue(String v) { vpanel.setVisibility("true".equals(v) ? View.VISIBLE : View.GONE); } });
        } else if (zoomMode > 0 || customView != null) showOverlay();
    }

    void wordFilterDialog() {
        final android.content.SharedPreferences sp = getSharedPreferences("m", 0);
        final boolean on = sp.getBoolean("wf_on", true);
        final EditText et = new EditText(this);
        et.setText(sp.getString("wf_words", WF_DEFAULT));
        et.setMinLines(4);
        et.setTextSize(15);
        et.setGravity(Gravity.TOP | Gravity.START);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(20), px(8), px(20), 0);
        TextView tip = new TextView(this);
        tip.setText("أي فيديو أو منشور فيه وحدة من هالكلمات (بالعنوان أو الوصف أو الهاشتاق) ينحجب ويسكت صوته.\nافصل بين الكلمات بفاصلة «،».");
        tip.setTextSize(14);
        box.addView(tip);
        box.addView(et);
        new AlertDialog.Builder(this).setTitle("🙈 فلتر المحتوى " + (on ? "(شغّال)" : "(طافي)")).setView(box)
            .setPositiveButton("حفظ", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                final String words = et.getText().toString();
                PinLock.ask(BrowserActivity.this, "تعديل الفلتر", new Runnable() { public void run() {
                    sp.edit().putString("wf_words", words).putBoolean("wf_on", true).apply();
                    toast("🙈 انحفظ"); web.reload(); } }); } })
            .setNeutralButton(on ? "طفّه" : "شغّله", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                Runnable r = new Runnable() { public void run() { sp.edit().putBoolean("wf_on", !on).apply(); toast(on ? "انطفى الفلتر" : "🙈 الفلتر شغّال"); web.reload(); } };
                if (on) PinLock.ask(BrowserActivity.this, "إيقاف الفلتر", r); else r.run(); } })
            .setNegativeButton("إلغاء", null).show();
    }
    LinearLayout vbtns;
    SeekUi seekA, seekB;
    final ArrayList<String[]> recentBlocked = new ArrayList<>();
    final android.os.Handler h = new android.os.Handler();

    static String tfmt(double s) {
        if (s < 0 || Double.isNaN(s)) s = 0;
        int t = (int) s, hh = t / 3600, mm = (t % 3600) / 60, ss = t % 60;
        return hh > 0 ? String.format(Locale.US, "%d:%02d:%02d", hh, mm, ss) : String.format(Locale.US, "%d:%02d", mm, ss);
    }

    /** Time label + draggable seek bar, always left-to-right. */
    class SeekUi {
        LinearLayout row; TextView cur, dur; SeekBar bar; boolean dragging = false;
        SeekUi() {
            row = new LinearLayout(BrowserActivity.this);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(px(10), px(2), px(10), 0);
            cur = new TextView(BrowserActivity.this); cur.setTextColor(Color.WHITE); cur.setTextSize(13); cur.setText("0:00");
            dur = new TextView(BrowserActivity.this); dur.setTextColor(Color.parseColor("#94A3B8")); dur.setTextSize(13); dur.setText("0:00");
            bar = new SeekBar(BrowserActivity.this);
            bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            bar.setPadding(px(14), px(10), px(14), px(10));
            row.addView(cur);
            row.addView(bar, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(dur);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar b, int p, boolean user) { if (user) cur.setText(tfmt(p)); }
                public void onStartTrackingTouch(SeekBar b) { dragging = true; h.removeCallbacks(hideCtl); }
                public void onStopTrackingTouch(SeekBar b) {
                    dragging = false;
                    h.removeCallbacks(hideCtl); h.postDelayed(hideCtl, 3500);
                    web.evaluateJavascript("window.__cmd&&__cmd('seekto'," + b.getProgress() + ")", null);
                }
            });
        }
        void set(double t, double d) {
            if (dragging) return;
            bar.setMax((int) Math.max(1, d));
            bar.setProgress((int) t);
            cur.setText(tfmt(t)); dur.setText(tfmt(d));
        }
    }

    String resumeChecked = null;
    long lastSave = 0;
    void resume(double t, double d) {
        String page = web.getUrl();
        if (page == null || !page.startsWith("http") || d < 120) return;
        android.content.SharedPreferences sp = getSharedPreferences("pos", 0);
        String key = page.length() > 300 ? page.substring(0, 300) : page;
        if (!key.equals(resumeChecked)) {
            resumeChecked = key;
            float saved = sp.getFloat(key, 0);
            if (saved > 30 && saved < d - 60 && t < introFor(pageHost) + 10) {
                web.evaluateJavascript("window.__cmd&&__cmd('seekto'," + (int) saved + ")", null);
                toast("▶ كمّلت من " + tfmt(saved));
                return;
            }
        }
        if (System.currentTimeMillis() - lastSave > 4000 && t > 30) {
            lastSave = System.currentTimeMillis();
            android.content.SharedPreferences.Editor e = sp.edit();
            if (t > d - 90) e.remove(key); else e.putFloat(key, (float) t);
            if (sp.getAll().size() > 300) e.clear();
            e.apply();
        }
    }

    final Runnable poll = new Runnable() { public void run() {
        boolean need = vpanel.getVisibility() == View.VISIBLE || zoomMode > 0 || customView != null;
        if (need) {
            web.evaluateJavascript("window.__vinfo?__vinfo():''", new ValueCallback<String>() { public void onReceiveValue(String v) {
                try {
                    String js = new org.json.JSONArray("[" + v + "]").getString(0);
                    if (js.isEmpty()) { seekB.row.setVisibility(View.GONE); playing = false; return; }
                    org.json.JSONObject o = new org.json.JSONObject(js);
                    double t = o.getDouble("t"), d = o.getDouble("d");
                    playing = o.optInt("p", 1) == 0;
                    lastT = t; lastSrc = o.optString("s", "");
                    lastW = o.optInt("w", 0); lastH = o.optInt("h", 0);
                    if (sleepAtEnd && d > 30 && t >= d - 2) sleepNow();
                    resume(t, d);
                    seekA.set(t, d); seekB.set(t, d);
                    seekA.row.setVisibility(View.VISIBLE);
                    seekB.row.setVisibility(cinema() && ctlShown ? View.VISIBLE : View.GONE);
                } catch (Exception e) { }
            }});
        } else seekB.row.setVisibility(View.GONE);
        if (bShield != null) updateShield();   // live count while the page keeps loading ads
        if (isStealth() && (resumedNow || (playing && bgOn()))) AdVpn.dnsOpenUntil = System.currentTimeMillis() + 5000;
        h.postDelayed(this, 500);
    }};
    LinearLayout popbar;
    TextView popText;
    volatile String popUrl = null, allowOnce = null;
    int popsBlocked = 0;
    final Runnable hidePop = new Runnable() { public void run() { popbar.setVisibility(View.GONE); } };
    volatile String pageHost = "";
    volatile String curUrl = "";
    Set<String> stealth;
    LinearLayout vpanel;
    int skippedHere = 0;

    static final String STUB_ADSBYGOOGLE = "window.adsbygoogle=window.adsbygoogle||[];try{window.adsbygoogle.loaded=true;window.adsbygoogle.push=function(){}}catch(e){}";
    static final String STUB_GPT = "(function(){var n=function(){},s={addService:function(){return s},setTargeting:function(){return s},defineSizeMapping:function(){return s},setCollapseEmptyDiv:function(){return s},addSize:function(){return s},build:function(){return[]},getSlotElementId:function(){return''},setClickUrl:function(){return s},setForceSafeFrame:function(){return s},clearTargeting:function(){return s}};"
        + "var p={addEventListener:n,removeEventListener:n,enableSingleRequest:n,collapseEmptyDivs:n,setTargeting:function(){return p},disableInitialLoad:n,refresh:n,clear:n,getSlots:function(){return[]},setRequestNonPersonalizedAds:n,setPrivacySettings:n,enableLazyLoad:n,set:n,get:n,display:n,setCentering:n,updateCorrelator:n};"
        + "var g=window.googletag=window.googletag||{};g.apiReady=true;g.pubadsReady=true;g.defineSlot=function(){return s};g.defineOutOfPageSlot=function(){return s};g.pubads=function(){return p};g.companionAds=function(){return p};g.content=function(){return p};g.sizeMapping=function(){return s};g.enableServices=n;g.display=n;g.destroySlots=n;g.setAdIframeTitle=n;"
        + "var q=g.cmd||[];g.cmd={push:function(f){try{f()}catch(e){}return 1}};for(var i=0;i<q.length;i++)try{q[i]()}catch(e){}})();";
    static final byte[] GIF = {71,73,70,56,57,97,1,0,1,0,-128,0,0,0,0,0,0,0,0,33,-7,4,1,0,0,0,0,44,0,0,0,0,1,0,1,0,0,2,2,68,1,0,59};

    static String baseHost(String h) {
        if (h == null) return "";
        h = h.toLowerCase(Locale.ROOT);
        if (h.startsWith("www.")) h = h.substring(4); else if (h.startsWith("m.")) h = h.substring(2);
        return h;
    }

    boolean isStealth() { return stealth.contains(pageHost) || isOff(); }

    /** ⏸ Mane3 fully off for this site (no blocking, no cleaning, ads open) – for players that only work without a blocker. */
    boolean isOff() { return offSites().contains(pageHost); }
    Set<String> offSites() { return getSharedPreferences("b", 0).getStringSet("off", new HashSet<String>()); }

    void toggleOff() {
        if (pageHost.isEmpty()) return;
        final Set<String> s = new HashSet<>(offSites());
        final boolean nowOff = !s.contains(pageHost);
        Runnable go = new Runnable() { public void run() {
            if (nowOff) s.add(pageHost); else s.remove(pageHost);
            getSharedPreferences("b", 0).edit().putStringSet("off", s).apply();
            updateShield();
            toast(nowOff ? "⏸ مانع موقف لـ " + pageHost + " • باقي المواقع محمية" : "▶ رجع المانع لـ " + pageHost);
            AdVpn.dnsOpenUntil = nowOff ? System.currentTimeMillis() + 5000 : 0;
            h.postDelayed(new Runnable() { public void run() { web.reload(); } }, nowOff ? 1500 : 0);
        }};
        if (nowOff) PinLock.ask(this, "إيقاف المانع لهالموقع", go); else go.run();
    }

    void setStealth(String host, boolean on) {
        if (on) stealth.add(host); else stealth.remove(host);
        getSharedPreferences("m", 0).edit().putStringSet("stealth", new HashSet<>(stealth)).apply();
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Crash.install(this);
        dp = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(Color.parseColor("#0B1220"));
        getWindow().setNavigationBarColor(Color.parseColor("#0B1220"));
        new Thread(new Runnable() { public void run() {
            Rules.load(getApplicationContext());
            if (!Filters.ready) Filters.load(getApplicationContext());
        } }).start();
        stealth = Collections.synchronizedSet(new HashSet<>(getSharedPreferences("m", 0).getStringSet("stealth", new HashSet<String>())));
        if (INJ == null) {
            try (java.io.InputStream in = getAssets().open("inject.js")) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                INJ = bo.toString("UTF-8");
            } catch (Exception e) { INJ = ""; }
        }

        FrameLayout root = new FrameLayout(this);
        rootView = root;
        root.setBackgroundColor(Color.parseColor("#0B1220"));
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        root.addView(main, new FrameLayout.LayoutParams(-1, -1));

        // top bar
        top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(px(6), px(6), px(6), px(6));
        top.setBackgroundColor(Color.parseColor("#0B1220"));
        bShield = btn("🛡️", new View.OnClickListener() { public void onClick(View v) {
            shieldDialog();
        }});
        top.addView(bShield);
        url = new EditText(this);
        url.setSingleLine(true);
        url.setTextSize(15);
        url.setTextColor(Color.WHITE);
        url.setHintTextColor(Color.parseColor("#64748B"));
        url.setHint("ابحث أو اكتب رابط");
        url.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        url.setImeOptions(EditorInfo.IME_ACTION_GO);
        url.setSelectAllOnFocus(true);
        url.setPadding(px(14), px(8), px(14), px(8));
        GradientDrawable ug = new GradientDrawable();
        ug.setColor(Color.parseColor("#1E293B")); ug.setCornerRadius(px(22));
        url.setBackground(ug);
        url.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent e) { go(url.getText().toString()); return true; }
        });
        top.addView(url, new LinearLayout.LayoutParams(0, px(44), 1));
        bTabs = btn("⧉1", new View.OnClickListener() { public void onClick(View v) { tabsDialog(); } });
        bTabs.setTextSize(16);
        top.addView(bTabs);
        top.addView(btn("⟳", new View.OnClickListener() { public void onClick(View v) { web.reload(); } }));
        main.addView(top);
        buildFindBar(main);

        prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        prog.setMax(100);
        main.addView(prog, new LinearLayout.LayoutParams(-1, px(3)));

        webBox = new FrameLayout(this);
        main.addView(webBox, new LinearLayout.LayoutParams(-1, 0, 1));
        web = createWeb();
        webBox.addView(web, new FrameLayout.LayoutParams(-1, -1));

        // video panel (shown when the page has a video)
        vpanel = new LinearLayout(this);
        vpanel.setOrientation(LinearLayout.VERTICAL);
        vpanel.setBackgroundColor(Color.parseColor("#13233F"));
        vpanel.setVisibility(View.GONE);
        seekA = new SeekUi();
        vpanel.addView(seekA.row);
        vbtns = new LinearLayout(this);
        vpanel.addView(vbtns);
        addPanel("⏪10", new View.OnClickListener() { public void onClick(View v) { seek(-10); } });
        addPanel("⏯", new View.OnClickListener() { public void onClick(View v) { web.evaluateJavascript("window.__cmd&&__cmd('pp',0)", null); } });
        addPanel("⏩10", new View.OnClickListener() { public void onClick(View v) { seek(10); } });
        addPanel("⏩30", new View.OnClickListener() { public void onClick(View v) { seek(30); } });
        addPanel("⏭️دعاية", new View.OnClickListener() { public void onClick(View v) { skipAd(); } });
        addPanel("🎬", new View.OnClickListener() { public void onClick(View v) { setZoom(1); } });
        main.addView(vpanel);

        // bar shown when a popup / redirect gets blocked
        popbar = new LinearLayout(this);
        popbar.setGravity(Gravity.CENTER_VERTICAL);
        popbar.setBackgroundColor(Color.parseColor("#3B1D1D"));
        popbar.setPadding(px(12), 0, px(4), 0);
        popbar.setVisibility(View.GONE);
        popText = new TextView(this);
        popText.setTextColor(Color.parseColor("#FECACA"));
        popText.setTextSize(13);
        popText.setSingleLine(true);
        popText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        popbar.addView(popText, new LinearLayout.LayoutParams(0, -2, 1));
        TextView po = btn("افتحها", new View.OnClickListener() { public void onClick(View v) {
            popbar.setVisibility(View.GONE);
            if (popUrl != null) { allowOnce = popUrl; web.loadUrl(popUrl); }
        }});
        po.setTextSize(14); po.setTextColor(Color.parseColor("#93C5FD"));
        popbar.addView(po);
        TextView px2 = btn("✕", new View.OnClickListener() { public void onClick(View v) { popbar.setVisibility(View.GONE); } });
        px2.setTextSize(16);
        popbar.addView(px2);
        main.addView(popbar, new LinearLayout.LayoutParams(-1, px(42)));

        // bottom bar
        bottom = new LinearLayout(this);
        bottom.setBackgroundColor(Color.parseColor("#0E1626"));
        bottom.setPadding(0, px(4), 0, px(4));
        addBottom("◀", new View.OnClickListener() { public void onClick(View v) { if (web.canGoBack()) web.goBack(); } });
        addBottom("▶", new View.OnClickListener() { public void onClick(View v) { if (web.canGoForward()) web.goForward(); } });
        addBottom("🏠", new View.OnClickListener() { public void onClick(View v) { web.loadUrl(HOME); } });
        bSpeed = addBottom("⚡1x", new View.OnClickListener() { public void onClick(View v) { speedDialog(); } });
        bSpeed.setVisibility(View.GONE);   // in ⋮ now (the bar was crowded)
        addBottom("⧉", new View.OnClickListener() { public void onClick(View v) { tabsDialog(); } });
        bDl = addBottom("📥", new View.OnClickListener() { public void onClick(View v) { downloadDialog(); } });
        addBottom("⋮", new View.OnClickListener() { public void onClick(View v) { menuDialog(); } });
        main.addView(bottom);

        // fullscreen container (native video fullscreen)
        full = new FrameLayout(this);
        full.setBackgroundColor(Color.BLACK);
        full.setVisibility(View.GONE);
        root.addView(full, new FrameLayout.LayoutParams(-1, -1));

        // floating controls for fullscreen / cinema mode
        overlay = new LinearLayout(this);
        overlay.setVisibility(View.GONE);
        overlay.setPadding(px(6), px(6), px(6), px(6));
        GradientDrawable og = new GradientDrawable();
        og.setColor(Color.parseColor("#99000000")); og.setCornerRadius(px(14));
        overlay.setBackground(og);
        overlay.addView(obtn("⏪", new View.OnClickListener() { public void onClick(View v) { seek(-10); } }));
        overlay.addView(obtn("⏯", new View.OnClickListener() { public void onClick(View v) { web.evaluateJavascript("window.__cmd&&__cmd('pp',0)", null); } }));
        overlay.addView(obtn("⏩", new View.OnClickListener() { public void onClick(View v) { seek(10); } }));
        overlay.addView(obtn("⏭️", new View.OnClickListener() { public void onClick(View v) { skipAd(); } }));
        oSpeed = obtn("⚡1x", new View.OnClickListener() { public void onClick(View v) { cycleSpeed(); } });
        overlay.addView(oSpeed);
        overlay.addView(obtn("🔍", new View.OnClickListener() { public void onClick(View v) { cycleZoom(); } }));
        overlay.addView(obtn("📺", new View.OnClickListener() { public void onClick(View v) { castDialog(); } }));
        overlay.addView(obtn("✕", new View.OnClickListener() { public void onClick(View v) { exitFull(); } }));
        FrameLayout.LayoutParams olp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        olp.setMargins(px(12), px(12), px(12), px(12));
        root.addView(overlay, olp);

        // seek bar at the bottom in cinema / fullscreen
        seekB = new SeekUi();
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(Color.parseColor("#99000000")); sg.setCornerRadius(px(14));
        seekB.row.setBackground(sg);
        seekB.row.setVisibility(View.GONE);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        slp.setMargins(px(16), px(8), px(16), px(14));
        root.addView(seekB.row, slp);
        poll.run();

        setContentView(root);

        Intent i = getIntent();
        whyIntent(i);
        h.postDelayed(new Runnable() { public void run() { epResume(false); } }, 5000);   // closed mid-series last time: carry on
        h.postDelayed(new Runnable() { public void run() { try { offerContinue(); } catch (Exception ignored) {} } }, 1500);
        h.postDelayed(new Runnable() { public void run() { try { followCheck(); } catch (Exception ignored) {} } }, 20000);
        h.postDelayed(new Runnable() { public void run() { updateCheck(); } }, 4000);
        Why.onDm = new Runnable() { public void run() { h.postDelayed(new Runnable() { public void run() { if (epQueue == null) epAfter(); } }, 1500); } };   // closed mid-series last time: carry on
        loadTabs();
        if (i != null && i.getData() != null) { tabs.add(new Tab(i.getData().toString(), "")); curTab = tabs.size() - 1; }
        if (tabs.isEmpty()) { tabs.add(new Tab(HOME, "")); curTab = 0; }
        Tab first = tabs.get(curTab);
        first.view = web; first.used = System.currentTimeMillis();
        web.loadUrl(first.url == null ? HOME : first.url);
        updateTabsBtn();

        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 3);
    }

    WebView createWeb() {
        WebView w = new WebView(this);
        w.setBackgroundColor(Color.parseColor("#0B1220"));
        setupWeb(w);
        if (desktop) w.getSettings().setUserAgentString(DESKTOP_UA);
        w.getSettings().setBlockNetworkImage(noImg());
        return w;
    }

    @SuppressLint("SetJavaScriptEnabled")
    void setupWeb(final WebView wv) {
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setAllowFileAccess(false);
        defaultUA = s.getUserAgentString();
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);
        wv.addJavascriptInterface(new Object() {
            @JavascriptInterface public String bright(float d) { return doBright(d); }
            @JavascriptInterface public void orient(final boolean big) {
                if (wv != web) return;
                runOnUiThread(new Runnable() { public void run() {
                    if (inPip()) return;          // the video fills the small window: that's not "fullscreen", never rotate there (caused the freeze)
                    pseudoFull = big;
                    if (cinema()) return;
                    setRequestedOrientation(big ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                    immersive(big);
                    top.setVisibility(big ? View.GONE : View.VISIBLE);
                    bottom.setVisibility(big ? View.GONE : View.VISIBLE);
                    if (big) vpanel.setVisibility(View.GONE);
                }});
            }
            @JavascriptInterface public String vol(float d) { return doVol(d); }
            @JavascriptInterface public String home() {
                String cu = curUrl;
                return cu != null && cu.startsWith("file:///android_asset/") ? homeJson() : "{}";
            }
            @JavascriptInterface public void homeAct(final String what, final String arg) {
                String cu = curUrl;
                if (cu == null || !cu.startsWith("file:///android_asset/")) return;   // only our own start page
                runOnUiThread(new Runnable() { public void run() {
                    if ("cont".equals(what)) continueWatching(true);
                    else if ("vault".equals(what)) vaultGate(new Runnable() { public void run() { File d = new File(vaultDir(), arg); if (d.isDirectory()) vaultSeries(d); else vaultList(); } });
                    else if ("dl".equals(what)) seriesList(arg);
                    else if ("vaultall".equals(what)) openVault();
                    else if ("mine".equals(what)) openDownloads();
                    else if ("downloads".equals(what)) downloadsNow();
                }});
            }
            @JavascriptInterface public void frame(String u) {
                if (u != null && u.startsWith("http")) frameSet.add(noFrag(u));
            }
            @JavascriptInterface public void zapped(String host, String sel) {
                if (sel == null || sel.trim().isEmpty() || sel.length() > 400) return;
                android.content.SharedPreferences sp = getSharedPreferences("zap", 0);
                String h = baseHost(host);
                Set<String> z = new HashSet<>(sp.getStringSet("z:" + h, new HashSet<String>()));
                z.add(sel);
                Set<String> hs = new HashSet<>(sp.getStringSet("p:" + pageHost, new HashSet<String>()));
                hs.add(h);
                sp.edit().putStringSet("z:" + h, z).putStringSet("p:" + pageHost, hs).apply();
                runOnUiThread(new Runnable() { public void run() {
                    web.evaluateJavascript("window.__cmd&&__cmd('zap',0)", null);
                    toast("✅ انمسحت • بتنمسح بروحها كل مرة في هالموقع");
                }});
            }
            @JavascriptInterface public void video(final boolean has) {
                if (wv != web) return;
                runOnUiThread(new Runnable() { public void run() { vpanel.setVisibility(has && zoomMode == 0 ? View.VISIBLE : View.GONE); } });
            }
            @JavascriptInterface public void skipped() {
                if (wv != web) return;
                skippedHere++;
                runOnUiThread(new Runnable() { public void run() { updateShield(); } });
            }
            /** ⏭️ SponsorBlock: segments of a YouTube video (k-anonymity: only the first 4 hex chars of its hash are sent). */
            @JavascriptInterface public void sb(final String id) {
                if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) return;
                new Thread(new Runnable() { public void run() {
                    final String js = sponsorSegments(id);
                    runOnUiThread(new Runnable() { public void run() {
                        wv.evaluateJavascript("window.__sbSet&&__sbSet(" + org.json.JSONObject.quote(id) + "," + js + ")", null);
                    }});
                }}).start();
            }
            @JavascriptInterface public void wall() {
                if (wv != web) return;
                runOnUiThread(new Runnable() { public void run() { onWall(); } });
            }
            @JavascriptInterface public void media(String json, String title) {
                if ("__reset".equals(title)) return;
                try {
                    JSONArray a = new JSONArray(json);
                    for (int k = 0; k < a.length(); k++) addMedia(a.getString(k), title);
                } catch (Exception ignored) {}
            }
        }, "MB");

        wv.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String u, Bitmap f) {
                if (v != web) { inject(v); return; }
                blockedHere = 0; skippedHere = 0; popsBlocked = 0;
                synchronized (recentBlocked) { recentBlocked.clear(); }
                pageHost = baseHost(Uri.parse(u).getHost());
                loadRate();
                boolean wantDesk = deskFor(pageHost);
                boolean isDesk = DESKTOP_UA.equals(v.getSettings().getUserAgentString());
                if (wantDesk != isDesk && !pageHost.isEmpty()) {
                    v.getSettings().setUserAgentString(wantDesk ? DESKTOP_UA : defaultUA);
                    desktop = wantDesk;
                    v.stopLoading(); v.loadUrl(u);
                    return;
                }
                if (u.startsWith("http")) v.getSettings().setAllowFileAccess(false);
                curUrl = u;
                phishGuard(v, u);
                vpanel.setVisibility(View.GONE);
                updateShield();
                inject();
                synchronized (media) { media.clear(); }
                updateDl();
                showUrl(u);
            }
            @Override public void onPageFinished(WebView v, String u) {
                addHistory(u, v.getTitle());
                if (v != web) { inject(v); return; }
                curUrl = u;
                saveTab();
                showUrl(u);
                updateShield();
                inject();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith("http://") || u.startsWith("https://")) return guardNav(r, u);
                if (u.startsWith("file:")) return false;
                try {
                    Intent i = u.startsWith("intent:") ? Intent.parseUri(u, Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, Uri.parse(u));
                    i.addCategory(Intent.CATEGORY_BROWSABLE); i.setComponent(null); i.setSelector(null);
                    startActivity(i);
                } catch (Exception e) {
                    try {
                        Intent i = Intent.parseUri(u, Intent.URI_INTENT_SCHEME);
                        String fb = i.getStringExtra("browser_fallback_url");
                        if (fb != null) v.loadUrl(fb);
                    } catch (Exception ignored) {}
                }
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String host = u.getHost();
                if (r.isForMainFrame() && v == web) { pageHost = baseHost(host); pageFlags = Filters.pageFlags(u.toString(), host); }
                if (isOff() && v == web) {   // ⏸ fully off: hands off every request (only note videos for the panel)
                    String po = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
                    if (po.endsWith(".mp4") || po.endsWith(".m3u8") || po.endsWith(".webm")) addMedia(u.toString(), null);
                    return null;
                }
                if (host != null && !r.isForMainFrame()) {
                    int c = Rules.check(host);
                    if (c == Rules.BLOCK_LIST || c == Rules.BLOCK_CUSTOM) {
                        blockedHere++;
                        // 🥷 stealth: the site must believe its ads loaded, so answer "OK" with harmless empty content
                        // (letting it go out would fail at our DNS and the site would notice)
                        if (isStealth()) return AdVpn.running && AdVpn.pausedFor == null && System.currentTimeMillis() < AdVpn.dnsOpenUntil ? null : stub(u, r);
                        String pth = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
                        boolean critical = pth.endsWith("adsbygoogle.js") || pth.contains("show_ads") || pth.contains("gpt.js") || pth.contains("pubads_impl");
                        // With the VPN on, let the request go out: our DNS answers 0.0.0.0 so it truly fails (like a real blocker).
                        // Only scripts that sites break without get a harmless stand-in; with the VPN off, everything gets one.
                        if (critical || !AdVpn.running || AdVpn.pausedFor != null) return stub(u, r);
                        return null;
                    }
                }
                // full filter lists (EasyList & co): paths, scripts, trackers served from any domain
                if (host != null && !r.isForMainFrame() && (pageFlags & 1) == 0 && !isStealth()) {
                    String pth0 = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
                    if (Filters.shouldBlock(u.toString(), host, v == web ? pageHost : null, reqType(r, pth0))) {
                        blockedHere++;
                        return stub(u, r);
                    }
                }
                if (!r.isForMainFrame() && "GET".equals(r.getMethod()) && host != null) {
                    Map<String, String> rh = r.getRequestHeaders();
                    FastDownloader.note(u.toString(), rh);
                    String acc = rh == null ? null : rh.get("Accept");
                    if (acc == null && rh != null) acc = rh.get("accept");
                    boolean known = frameSet.contains(noFrag(u.toString()));
                    if (acc != null && acc.startsWith("text/html")) FastDownloader.noteFrame(u.toString());
                    if (((acc != null && acc.startsWith("text/html")) || known) && !skipFrame(u.toString())) {
                        WebResourceResponse fr = frame(u.toString(), rh);
                        if (fr != null) return fr;
                    }
                }
                String p = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
                if (p.endsWith(".mp4") || p.endsWith(".webm") || p.endsWith(".m3u8") || p.endsWith(".mkv")
                        || p.endsWith(".mov") || p.endsWith(".mp3") || p.endsWith(".m4a")) addMedia(u.toString(), null);
                return null;
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onCreateWindow(WebView v, boolean dialog, final boolean gesture, android.os.Message msg) {
                final WebView tmp = new WebView(BrowserActivity.this);
                final boolean[] done = {false};
                tmp.setWebViewClient(new WebViewClient() {
                    void handle(WebView w, String u) {
                        if (done[0] || u == null || u.equals("about:blank")) return;
                        done[0] = true;
                        onPopup(u);
                        w.stopLoading();
                        w.post(new Runnable() { public void run() { tmp.destroy(); } });
                    }
                    @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) { handle(w, r.getUrl().toString()); return true; }
                    @Override public void onPageStarted(WebView w, String u, Bitmap f) { handle(w, u); }
                });
                WebView.WebViewTransport t = (WebView.WebViewTransport) msg.obj;
                t.setWebView(tmp);
                msg.sendToTarget();
                return true;
            }
            @Override public void onPermissionRequest(PermissionRequest req) { req.deny(); }
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) { cb.invoke(origin, false, false); }
            @Override public boolean onJsAlert(WebView v, String u, String m, JsResult r) { if (m != null && m.length() < 120) toast(m); r.confirm(); return true; }
            @Override public boolean onJsConfirm(WebView v, String u, String m, JsResult r) { r.cancel(); return true; }
            @Override public void onProgressChanged(WebView v, int p) {
                if (v != web) { if (p > 30) inject(v); return; }
                prog.setProgress(p);
                prog.setVisibility(p >= 100 ? View.INVISIBLE : View.VISIBLE);
                if (p > 30) inject();
            }
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (customView != null) { cb.onCustomViewHidden(); return; }
                customView = view; customCb = cb;
                full.addView(view, new FrameLayout.LayoutParams(-1, -1));
                full.setVisibility(View.VISIBLE);
                immersive(true);
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                showOverlay();
                web.evaluateJavascript("window.__cmd&&__cmd('cine',1)", null);
            }
            @Override public void onHideCustomView() {
                if (customView == null) return;
                full.removeView(customView);
                full.setVisibility(View.GONE);
                customView = null;
                if (customCb != null) customCb.onCustomViewHidden();
                customCb = null;
                if (zoomMode == 0) { immersive(false); overlay.setVisibility(View.GONE); web.evaluateJavascript("window.__cmd&&__cmd('cine',0)", null); }
                setRequestedOrientation(pseudoFull ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            }
        });

        wv.setFindListener(new WebView.FindListener() {
            public void onFindResultReceived(int active, int num, boolean done) {
                if (wv == web && findCount != null) findCount.setText(num > 0 ? (active + 1) + "/" + num : (findIn.length() > 0 ? "0" : ""));
            }
        });
        wv.setDownloadListener(new DownloadListener() {
            public void onDownloadStart(String u, String ua, String cd, String mime, long len) {
                String l = (u + " " + mime + " " + cd).toLowerCase(Locale.ROOT);
                boolean apk = l.contains(".apk") || l.contains("android.package-archive") || l.contains(".exe") || l.contains(".bat");
                String hst = Uri.parse(u).getHost();
                if ((apk && !tappedLink(u)) || (hst != null && blockedHost(hst))) { blockPop("🚫 ملف نزل بروحه: " + URLUtil.guessFileName(u, cd, mime), u); return; }
                download(u, cd, mime);
            }
        });

        wv.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                WebView.HitTestResult h = web.getHitTestResult();
                final String extra = h.getExtra();
                if (extra == null || !extra.startsWith("http")) return false;
                final boolean img = h.getType() == WebView.HitTestResult.IMAGE_TYPE || h.getType() == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE;
                final String[] items = img ? new String[]{"📥 حمّل الصورة", "🔗 انسخ الرابط", "↗️ افتح"} : new String[]{"↗️ افتح", "⧉ افتح في تبويب جديد", "🔗 انسخ الرابط", "📥 حمّل الرابط", "📤 شارك"};
                new AlertDialog.Builder(BrowserActivity.this).setTitle(extra).setItems(items, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                    String it = items[w];
                    if (it.startsWith("⧉")) newTab(extra);
                    else if (it.contains("حمّل")) download(extra, null, null);
                    else if (it.contains("انسخ")) copy(extra);
                    else if (it.contains("افتح")) web.loadUrl(extra);
                    else share(extra);
                }}).show();
                return true;
            }
        });
    }

    void inject(final WebView w) {
        // cheap check first: the full script carries the hiding rules (~200KB), send it once per page only
        w.evaluateJavascript("!!window.__m", new ValueCallback<String>() { public void onReceiveValue(String v) {
            if ("true".equals(v)) return;
            String u = w.getUrl();
            String h = w == web ? pageHost : baseHost(u == null ? "" : Uri.parse(u).getHost());
            w.evaluateJavascript(pre(h) + INJ + (w == web ? siteCode(h) : ""), null);
        }});
    }

    void inject() {
        inject(web);
        if (rate != 1f) applyRate();
        if (zoomMode > 0) applyZoom();
    }

    void addMedia(String u, String title) {
        if (u == null || u.startsWith("blob:") || u.startsWith("data:")) return;
        synchronized (media) {
            if (media.containsKey(u)) return;
            media.put(u, title == null ? "" : title);
            while (media.size() > 40) media.remove(media.keySet().iterator().next());
        }
        runOnUiThread(new Runnable() { public void run() { updateDl(); } });
    }

    void updateDl() {
        int n; synchronized (media) { n = media.size(); }
        bDl.setText(n > 0 ? "📥" + n : "📥");
        bDl.setTextColor(Color.parseColor(n > 0 ? "#4ADE80" : "#E6EDF7"));
    }

    void showUrl(String u) {
        if (url.hasFocus()) return;
        url.setText(u == null || u.startsWith("file:") ? "" : u);
    }

    void go(String q) {
        q = q.trim();
        if (q.isEmpty()) return;
        String target;
        if (q.startsWith("http://") || q.startsWith("https://")) target = q;
        else if (!q.contains(" ") && q.contains(".") && !q.endsWith(".")) target = "https://" + q;
        else target = engineUrl() + Uri.encode(q);
        web.loadUrl(target);
        url.clearFocus();
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(), 0);
        web.requestFocus();
    }

    // ---------- speed ----------
    void speedDialog() {
        String[] items = new String[SPEEDS.length];
        int sel = 3;
        for (int k = 0; k < SPEEDS.length; k++) { items[k] = fmt(SPEEDS[k]) + "x" + (SPEEDS[k] == 1f ? " (عادي)" : ""); if (SPEEDS[k] == rate) sel = k; }
        new AlertDialog.Builder(this).setTitle("⚡ سرعة الفيديو").setSingleChoiceItems(items, sel, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
            setRate(SPEEDS[w]); d.dismiss();
        }}).show();
    }

    void cycleSpeed() {
        float[] quick = {1f, 1.25f, 1.5f, 2f, 3f};
        int k = 0;
        for (int j = 0; j < quick.length; j++) if (quick[j] == rate) k = j + 1;
        setRate(quick[k % quick.length]);
    }

    void setRate(float r) {
        rate = r;
        if (!pageHost.isEmpty()) getSharedPreferences("b", 0).edit().putFloat("rate:" + pageHost, r).apply();
        String t = "⚡" + fmt(r) + "x";
        bSpeed.setText(t); oSpeed.setText(t);
        bSpeed.setTextColor(Color.parseColor(r == 1f ? "#E6EDF7" : "#FBBF24"));
        applyRate();
        toast("السرعة " + fmt(r) + "x");
    }

    void loadRate() {
        rate = getSharedPreferences("b", 0).getFloat("rate:" + pageHost, 1f);
        String t = "⚡" + fmt(rate) + "x";
        bSpeed.setText(t); oSpeed.setText(t);
        bSpeed.setTextColor(Color.parseColor(rate == 1f ? "#E6EDF7" : "#FBBF24"));
    }

    void applyRate() {
        web.evaluateJavascript("window.__mrate=" + rate + ";window.__cmd&&__cmd('rate'," + rate + ")", null);
    }

    static String fmt(float f) { return f == (int) f ? String.valueOf((int) f) : String.valueOf(f); }

    // ---------- zoom / cinema ----------
    static final String[] ZOOMS = {"إيقاف", "🎬 وضع السينما (الفيديو يملا الشاشة)", "🔲 ملء الشاشة (يقص الأطراف)", "🔍 تكبير 1.3x", "🔍 تكبير 1.6x"};

    void zoomDialog() {
        String[] items = {"🎬 وضع السينما (الفيديو يملا الشاشة)", "🔲 ملء الشاشة بدون أطراف سودا", "🔍 تكبير الفيديو 1.3x", "🔍 تكبير الفيديو 1.6x",
                "🔠 تكبير الخط", "⏹️ رجّع عادي"};
        new AlertDialog.Builder(this).setTitle("⛶ تكبير").setItems(items, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
            if (w <= 3) setZoom(w + 1);
            else if (w == 4) textSizeDialog();
            else setZoom(0);
        }}).show();
    }

    void cycleZoom() { setZoom(zoomMode >= 4 || zoomMode == 0 ? 1 : zoomMode + 1); }

    void setZoom(final int m) {
        if (m > 0) {
            web.evaluateJavascript("window.__cmd?__cmd('zoom'," + m + "):0", new ValueCallback<String>() {
                public void onReceiveValue(String v) {
                    if ("0".equals(v) || "null".equals(v)) { toast("ما لقيت فيديو • شغّل الفيديو أول"); return; }
                    boolean was = zoomMode > 0;
                    zoomMode = m;
                    top.setVisibility(View.GONE); bottom.setVisibility(View.GONE); vpanel.setVisibility(View.GONE); popbar.setVisibility(View.GONE);
                    immersive(true);
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    showOverlay();
                    web.evaluateJavascript("window.__cmd&&__cmd('cine',1)", null);
                    if (!was) toast("🎬 اضغط 🔍 تكبّر • ✕ تطلع");
                    else toast(ZOOMS[m].replaceAll("\\(.*\\)", "").trim());
                }
            });
        } else {
            zoomMode = 0;
            web.evaluateJavascript("window.__cmd&&__cmd('zoom',0)", null);
            if (customView == null) web.evaluateJavascript("window.__cmd&&__cmd('cine',0)", null);
            if (customView == null) {
                top.setVisibility(View.VISIBLE); bottom.setVisibility(View.VISIBLE);
                web.evaluateJavascript("!!(document.querySelector('video')||window.__fv)", new ValueCallback<String>() { public void onReceiveValue(String v) { vpanel.setVisibility("true".equals(v) ? View.VISIBLE : View.GONE); } });
                immersive(false);
                overlay.setVisibility(View.GONE);
                setRequestedOrientation(pseudoFull ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            }
        }
    }

    void applyZoom() {
        web.evaluateJavascript("window.__cmd&&__cmd('zoom'," + zoomMode + ")", null);
    }

    void exitFull() {
        if (customView != null && customCb != null) web.getWebChromeClient().onHideCustomView();
        setZoom(0);
    }

    // ---------- cinema controls: hidden until you tap, hide again after a few seconds ----------
    boolean ctlShown = false;
    final Runnable hideCtl = new Runnable() { public void run() {
        if (zoomMode > 0 || customView != null) {
            ctlShown = false;
            overlay.setVisibility(View.GONE);
            seekB.row.setVisibility(View.GONE);
        }
    }};

    boolean cinema() { return zoomMode > 0 || customView != null; }
    boolean pseudoFull = false;

    void showOverlay() {
        ctlShown = true;
        overlay.setVisibility(View.VISIBLE);
        overlay.bringToFront();
        if (seekB != null) seekB.row.bringToFront();
        h.removeCallbacks(hideCtl);
        h.postDelayed(hideCtl, 3500);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (cinema() && e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            if (!ctlShown) showOverlay();
            else { h.removeCallbacks(hideCtl); h.postDelayed(hideCtl, 3500); }
        }
        return super.dispatchTouchEvent(e);
    }

    void immersive(boolean on) {
        View d = getWindow().getDecorView();
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            d.setSystemUiVisibility(0);
        }
    }

    void textSizeDialog() {
        final int[] sizes = {85, 100, 115, 130, 150, 175, 200};
        String[] items = new String[sizes.length];
        int cur = web.getSettings().getTextZoom(), sel = 1;
        for (int k = 0; k < sizes.length; k++) { items[k] = sizes[k] + "%"; if (sizes[k] == cur) sel = k; }
        new AlertDialog.Builder(BrowserActivity.this).setTitle("🔠 حجم الخط").setSingleChoiceItems(items, sel, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
            web.getSettings().setTextZoom(sizes[w]); d.dismiss();
        }}).show();
    }

    // ---------- downloads ----------
    List<String[]> mediaList() {
        List<String[]> l = new ArrayList<>();
        synchronized (media) { for (Map.Entry<String, String> e : media.entrySet()) l.add(new String[]{e.getKey(), e.getValue()}); }
        Collections.reverse(l);
        return l;
    }

    /** Ads, trailers, previews, thumbnails: never "the video itself". */
    static boolean adLike(String u) {
        String l = u.toLowerCase(Locale.ROOT);
        if (l.matches(".*(doubleclick|imasdk|googlesyndication|adservice|adsystem|adnxs|vast|vpaid|spotx|springserve|teads|innovid|jwpltx).*")) return true;
        if (l.matches(".*[/._?=&-](ads?|adv|advert|adverts|preroll|midroll|postroll|promo|trailer|teaser|preview|previews|sprite|thumbs?|thumbnails?|intro-ad)[/._?=&-].*")) return true;
        String h = Uri.parse(u).getHost();
        if (h != null) { int c = Rules.check(h); if (c == Rules.BLOCK_LIST || c == Rules.BLOCK_CUSTOM) return true; }
        return false;
    }

    /** Media list without ads (newest first). */
    List<String[]> cleanMedia() {
        List<String[]> out = new ArrayList<>();
        for (String[] m : mediaList()) if (!adLike(m[0])) out.add(m);
        return out;
    }

    /** The video he is watching: the player's own file, else the stream it plays (first non-ad m3u8 = master), else the only video file. */
    String mainMedia(String src) {
        if (src != null && src.startsWith("http") && !adLike(src) && !isProtected(src)) return src;
        List<String> all;
        synchronized (media) { all = new ArrayList<>(media.keySet()); }
        return pickMain(all, false);
    }

    /** First non-ad m3u8 (master preferred), else the only video file (or the first one when {@code anyFile}). */
    static String pickMain(Collection<String> set, boolean anyFile) {
        List<String> m3 = new ArrayList<>(), files = new ArrayList<>();
        for (String u : set) {
            if (adLike(u) || isProtected(u)) continue;
            String l = u.toLowerCase(Locale.ROOT);
            if (l.contains(".m3u8")) m3.add(u);
            else if (!l.matches(".*\\.(mp3|m4a|aac)(\\?.*)?$")) files.add(u);
        }
        if (!m3.isEmpty()) {
            for (String u : m3) if (u.toLowerCase(Locale.ROOT).matches(".*(master|playlist|manifest).*")) return u;
            return m3.get(0);
        }
        if (files.size() == 1 || (anyFile && !files.isEmpty())) return files.get(0);
        return null;
    }

    void downloadDialog() {
        String page = web.getUrl() == null ? "" : web.getUrl();
        if (isProtected(page)) {
            msg("📥 التحميل", "هالموقع ما يسمح بتحميل الفيديو (يوتيوب ونتفلكس وشاهد وأمثالها محمية).\n\nتقدر تسرّعه وتكبّره وتعرضه على التلفزيون عادي.");
            return;
        }
        web.evaluateJavascript("window.__eplist?__eplist():'[]'", new ValueCallback<String>() { public void onReceiveValue(String v) {
            final List<String[]> eps = parseEps(v);
            if (eps.size() < 2) { downloadOne(); return; }
            new AlertDialog.Builder(BrowserActivity.this).setTitle("📥 التحميل")
                .setItems(new String[]{"🎬 الفيديو اللي شغّال", "📚 كل الحلقات دفعة وحدة (" + eps.size() + ")", "📂 فيديوهاتي"}, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                    if (w == 0) downloadOne(); else if (w == 1) serverThenEpisodes(eps); else openDownloads();
                }}).show();
        }});
    }

    void downloadOne() {
        web.evaluateJavascript("window.__vinfo?__vinfo():''", new ValueCallback<String>() { public void onReceiveValue(String v) {
            String src = ""; double d = 0; int hh = 0;
            try {
                String js = new JSONArray("[" + v + "]").getString(0);
                if (!js.isEmpty()) { org.json.JSONObject o = new org.json.JSONObject(js); src = o.optString("s", ""); d = o.optDouble("d", 0); hh = o.optInt("h", 0); }
            } catch (Exception e) { }
            if (src.isEmpty() && lastSrc != null) src = lastSrc;
            String main = mainMedia(src);
            if (main == null) { mediaListDialog(false); return; }
            mainDialog(main, d, hh);
        }});
    }

    String vidName(String u) {
        String t = web.getTitle();
        if (t != null) t = t.replaceAll("[\\\\/:*?\"<>|\\n\\r\\t]", " ").replaceAll("\\s+", " ").trim();
        if (t == null || t.length() < 2 || t.startsWith("http")) return URLUtil.guessFileName(u, null, null);
        if (t.length() > 70) t = t.substring(0, 70).trim();
        String l = u.toLowerCase(Locale.ROOT);
        String ext = l.matches(".*\\.webm(\\?.*)?$") ? ".webm" : l.matches(".*\\.mkv(\\?.*)?$") ? ".mkv" : l.matches(".*\\.mov(\\?.*)?$") ? ".mov" : ".mp4";
        return t + ext;
    }

    /** One clear choice: the video that's playing. Everything else hides behind «ملفات ثانية». */
    void mainDialog(final String u, double d, int hh) {
        final boolean stream = u.toLowerCase(Locale.ROOT).contains(".m3u8");
        final int others = Math.max(0, cleanMedia().size() - 1);
        String info = vidName(u);
        String meta = (d > 1 && isFinite(d) ? "⏱ " + tfmt(d) : "") + (hh > 0 ? (d > 1 ? "  •  " : "") + hh + "p" : "");
        if (!meta.isEmpty()) info += "\n" + meta;
        info += vaultDl() ? "\n\nينحفظ في 🔒 الخزنة" : "\n\nينحفظ في التنزيلات ← Mane3" + (stream ? "\n(بث: أجمعه لك فيديو واحد بأعلى جودة، التقدّم بالإشعارات)" : "");
        AlertDialog.Builder b = new AlertDialog.Builder(BrowserActivity.this).setTitle("🎬 الفيديو اللي شغّال")
            .setMessage(info)
            .setPositiveButton("📥 حمّله", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface x,int y){
                if (stream) hls(u); else download(u, null, null, vidName(u));
            }})
            .setNegativeButton("إلغاء", null);
        b.setNeutralButton(others > 0 ? "ملفات ثانية (" + others + ")" : "خيارات", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface x,int y){
            if (others > 0) mediaListDialog(false); else fileActions(u);
        }});
        b.show();
    }

    static boolean isFinite(double d) { return !Double.isNaN(d) && !Double.isInfinite(d); }

    void mediaListDialog(final boolean all) {
        final List<String[]> l = all ? mediaList() : cleanMedia();
        final int hidden = mediaList().size() - cleanMedia().size();
        if (l.isEmpty()) {
            if (!all && hidden > 0) { mediaListDialog(true); return; }
            msg("📥 التحميل", "ما لقيت فيديو في هالصفحة للحين.\n\nشغّل الفيديو أول، وبعدين اضغط 📥 مرة ثانية.\n\nوتقدر بعد تضغط ضغطة طويلة على أي رابط أو صورة وتختار «حمّل».");
            return;
        }
        final boolean more = !all && hidden > 0;
        String[] items = new String[l.size() + (more ? 2 : 1)];
        for (int k = 0; k < l.size(); k++) {
            String u = l.get(k)[0];
            String name = URLUtil.guessFileName(u, null, null);
            String kind = u.toLowerCase(Locale.ROOT).contains(".m3u8") ? "📡 بث" : u.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|m4a)(\\?.*)?$") ? "🎵" : adLike(u) ? "📢" : "🎬";
            items[k] = kind + "  " + name;
        }
        if (more) items[l.size()] = "👀 أظهر الدعايات بعد (" + hidden + ")";
        items[items.length - 1] = "📂 فيديوهاتي";
        new AlertDialog.Builder(BrowserActivity.this).setTitle("📥 الفيديوهات في الصفحة (" + l.size() + ")").setItems(items, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
            if (w == l.size() + (more ? 1 : 0)) { openDownloads(); return; }
            if (more && w == l.size()) { mediaListDialog(true); return; }
            fileActions(l.get(w)[0]);
        }}).show();
    }

    void fileActions(final String u) {
        if (u.toLowerCase(Locale.ROOT).contains(".m3u8")) {
            new AlertDialog.Builder(BrowserActivity.this).setTitle("📡 فيديو بث (m3u8)")
                .setMessage("أحمّله لك كفيديو واحد في التنزيلات ← Mane3؟\nيطلع لك التقدّم في الإشعارات، وخل البرنامج مفتوح أو المانع شغّال لين يخلص.")
                .setPositiveButton("📥 حمّله", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface x,int y){hls(u);}})
                .setNegativeButton("افتح ببرنامج ثاني", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface x,int y){openExternal(u);}})
                .setNeutralButton("انسخ الرابط", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface x,int y){copy(u);}})
                .show();
            return;
        }
        new AlertDialog.Builder(BrowserActivity.this).setTitle(URLUtil.guessFileName(u, null, null))
            .setItems(new String[]{"📥 حمّل", "▶️ افتح ببرنامج ثاني", "🔗 انسخ الرابط"}, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface x,int y){
                if (y == 0) download(u, null, null, vidName(u)); else if (y == 1) openExternal(u); else copy(u);
            }}).show();
    }

    static final String[] PROTECTED = {"youtube.com", "youtu.be", "googlevideo.com", "netflix.com", "shahid.mbc.net", "primevideo.com",
        "disneyplus.com", "osnplus.com", "osn.com", "tod.tv", "starzplay.com", "anghami.com", "spotify.com"};

    /** By host, not by text anywhere in the address (the old check caught any URL containing "osn"). */
    static boolean isProtected(String page) {
        if (page == null) return false;
        String h = Uri.parse(page).getHost();
        if (h == null) return false;
        h = h.toLowerCase(Locale.ROOT);
        for (String d : PROTECTED) if (h.equals(d) || h.endsWith("." + d)) return true;
        return false;
    }

    void download(String u, String cd, String mime) { download(u, cd, mime, null); }

    void download(String u, String cd, String mime, String nice) { download(u, cd, mime, nice, web.getUrl()); }

    void download(final String u, String cd, final String mime, String nice, final String referer) { download(u, cd, mime, nice, referer, null); }

    /** epKey = episode page of a series job: its status gets saved so unfinished episodes come back by themselves. */
    void download(final String u, String cd, final String mime, String nice, final String referer, final String epKey) {
        try {
            if (isProtected(u) || u.contains("googlevideo.com")) { toast("هالموقع ما يسمح بالتحميل"); epMark(epKey, false); return; }
            final String name = nice != null ? nice : URLUtil.guessFileName(u, cd, mime);
            final String shown = FastDownloader.split(name)[1];
            final String ck = CookieManager.getInstance().getCookie(u);
            final String ua = web.getSettings().getUserAgentString();
            if (Why.blockedHost(u) != null) { epMark(epKey, false); showWhy(shown, Why.explain("", u), u); return; }
            if (u.startsWith("blob:") || u.startsWith("data:")) { epMark(epKey, false); showWhy(shown, "هالفيديو مخزّن داخل الصفحة نفسها (blob)، فما له رابط ينحمل.\n👈 شغّل الفيديو واضغط 📥 من فوق عشان ألقى رابط البث نفسه.", null); return; }
            final boolean video = nice != null;
            if (!u.startsWith("http") || !getSharedPreferences("b", 0).getBoolean("fast", true)) { epMarkDm(epKey, dmEnqueue(u, name, mime, ck, ua, referer)); return; }
            Map<String, String> h = new HashMap<>();
            h.put("User-Agent", ua);
            if (ck != null) h.put("Cookie", ck);
            if (referer != null && referer.startsWith("http")) { h.put("Referer", referer); h.put("Origin", Uri.parse(referer).getScheme() + "://" + Uri.parse(referer).getHost()); }
            if (epKey == null) toast(vaultDl() ? "⚡ بدا التحميل للخزنة 🔒" : "⚡ بدا التحميل • التقدّم بالإشعارات");
            FastDownloader.start(this, u, name, mime, h, video, new FastDownloader.Fallback() { public void run() {
                runOnUiThread(new Runnable() { public void run() { epMarkDm(epKey, dmEnqueue(u, name, mime, ck, ua, referer)); } });
            }}, new FastDownloader.Done() { public void on(final String m) {
                runOnUiThread(new Runnable() { public void run() {
                    if (epKey != null && m.contains("بدون صوت")) srvBadNow();
                    epMark(epKey, !m.startsWith("❌"));
                    if (m.startsWith("❌")) { if (epKey == null) showWhy(shown, m.substring(1), u); }   // episodes: notification + automatic retry instead
                    else toast(m);
                } });
            }});
        } catch (Exception e) {
            toast("ما قدرت أحمّل: " + e.getMessage());
        }
    }

    /** ❌ with the reason in plain words; if our own lists block the video server, one tap allows it. */
    void showWhy(final String name, String why, final String url) {
        if (isFinishing()) return;
        final String host = url == null ? null : Why.blockedHost(url);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("❌ ما تحمّل").setMessage((name == null ? "" : name + "\n\n") + why)
            .setNegativeButton("تمام", null);
        if (host != null) b.setPositiveButton("✅ اسمح له", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
            Set<String> a = new HashSet<>(Rules.getSet(BrowserActivity.this, "allow"));
            a.add(host.toLowerCase(Locale.ROOT));
            Rules.putSet(BrowserActivity.this, "allow", a);
            toast("✅ انسمح لـ " + host + " • اضغط 📥 مرة ثانية");
        }});
        b.show();
    }

    /** Plain system download (one connection): for servers without Range support and small files. */
    long dmEnqueue(String u, String name, String mime, String ck, String ua, String referer) {
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(u));
            if (ck != null) r.addRequestHeader("Cookie", ck);
            r.addRequestHeader("User-Agent", ua);
            if (referer != null && referer.startsWith("http")) r.addRequestHeader("Referer", referer);
            String[] sp = FastDownloader.split(name);
            r.setTitle(sp[1]);
            r.setDescription("متصفح مانع");
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            boolean v = vaultDl();
            if (v) { vaultDir(); FastDownloader.vaultDir(this, sp[0]); r.setDestinationInExternalFilesDir(this, "vault", name); r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED); }
            else { if (Build.VERSION.SDK_INT < 29) FastDownloader.pubDir(sp[0]); r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Mane3/" + name); }
            if (mime != null) r.setMimeType(mime);
            return ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
        } catch (Exception e) {
            toast("ما قدرت أحمّل: " + e.getMessage());
            return -1;
        }
    }

    /** 📂 فيديوهاتي: everything saved in Download/Mane3 (DownloadManager + HLS/MediaStore + old files). Series folders first. */
    void openDownloads() {
        int tid = tidyDownloads();
        if (tid > 0) toast("🧹 رتّبت " + tid + " حلقة بمجلدات");
        final List<Object[]> all = savedFiles();
        final List<Object[]> l = new ArrayList<>();
        final List<String> folders = new ArrayList<>();
        final Map<String, Integer> cnt = new HashMap<>();
        for (Object[] f : all) {
            String fo = (String) f[6];
            if (fo.isEmpty()) l.add(f);
            else { if (!cnt.containsKey(fo)) { folders.add(fo); cnt.put(fo, 0); } cnt.put(fo, cnt.get(fo) + 1); }
        }
        String[][] grid = {{"🔒", "الخزنة"}, {"📥", "التحميلات الحين"}, {"⏯️", "كمّل المشاهدة"}, {"📁", "افتح المجلد"}};
        List<String[]> rows = new ArrayList<>();
        for (int k = 0; k < folders.size(); k++) rows.add(rowOf("📚 " + folders.get(k), cnt.get(folders.get(k)) + " حلقة" + seriesWhereName(folders.get(k)), null, k == 0 ? "📚 المسلسلات" : null));
        for (int k = 0; k < l.size(); k++) rows.add(rowOf(fileTitle(l.get(k)), fileSubObj(l.get(k)), null, k == 0 ? "🎬 فيديوهات" : null));
        final int nf = folders.size();
        sheet("📂 فيديوهاتي", all.isEmpty() ? "ما في شي للحين • شغّل فيديو واضغط 📥" : all.size() + " ملف • التنزيلات ← Mane3", null, grid, rows, new SheetCb() {
            public void grid(int i) { if (i == 0) openVault(); else if (i == 1) downloadsNow(); else if (i == 2) continueWatching(true); else openFolder(); }
            public void row(int i) { if (i < nf) seriesList(folders.get(i)); else savedActions(l.get(i - nf), null, 0); }
        });
    }

    String fileTitle(Object[] f) {
        String n = (String) f[0], fo = f.length > 6 ? (String) f[6] : "";
        String ic = n.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|mkv|webm|mov|ts|3gp)$") ? "🎬 " : n.toLowerCase(Locale.ROOT).matches(".*\\.(jpg|jpeg|png|gif|webp)$") ? "🖼️ " : n.toLowerCase(Locale.ROOT).endsWith(".apk") ? "📦 " : "📄 ";
        String pr = progress(n);
        if (pr.startsWith("✅")) ic = "✅ "; else if (pr.startsWith("⏯")) ic = "⏯️ ";
        return ic + shortEp(n, fo);
    }

    String fileSubObj(Object[] f) {
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d/M", new Locale("ar"));
        String pr = progress((String) f[0]);
        long sz = (Long) f[2], dt = (Long) f[3];
        return (pr.isEmpty() ? "" : pr + "  •  ") + mb(sz) + (dt > 0 ? "  •  " + df.format(new Date(dt)) : "");
    }

    /** "  •  ⏯️ الحلقة 4 عند 12:30" for a 📂 series folder. */
    String seriesWhereName(String folder) {
        List<Object[]> l = new ArrayList<>();
        for (Object[] f : savedFiles()) if (folder.equals(f[6])) l.add(f);
        Collections.sort(l, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return natural((String) a[0], (String) b[0]); } });
        for (Object[] f : l) {
            int at = getSharedPreferences("b", 0).getInt("lp:" + f[0], 0);
            if (at >= 5000) return "  •  ⏯️ الحلقة " + Math.max(0, epNo((String) f[0])) + " عند " + tfmt(at / 1000.0);
        }
        return "";
    }

    String fileRow(Object[] f) {
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d/M  h:mm a", new Locale("ar"));
        String n = (String) f[0];
        String ic = n.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|mkv|webm|mov|ts|3gp)$") ? "🎬" : n.toLowerCase(Locale.ROOT).matches(".*\\.(jpg|jpeg|png|gif|webp)$") ? "🖼️" : n.toLowerCase(Locale.ROOT).endsWith(".apk") ? "📦" : "📄";
        long sz = (Long) f[2], dt = (Long) f[3];
        String pr = progress(n);
        return ic + "  " + n + "\n      " + (pr.isEmpty() ? "" : pr + "  •  ") + mb(sz) + (dt > 0 ? "  •  " + df.format(new Date(dt)) : "");
    }

    /** One series folder, first episode to last (names start with the episode number). */
    void seriesList(final String folder) {
        final List<Object[]> l = new ArrayList<>();
        for (Object[] f : savedFiles()) if (folder.equals(f[6])) l.add(f);
        Collections.sort(l, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return natural((String) a[0], (String) b[0]); } });
        if (l.isEmpty()) { openDownloads(); return; }
        final int left = epLeft(folder);
        String[][] grid = {{"▶️", "شغّلها كلها"}, {"🧹", "شيل المكرر"}, {"🔒", "خبّها بالخزنة"}, left > 0 ? new String[]{"📥", "كمّل الباقي (" + left + ")"} : new String[]{"📥", "التحميلات"}};
        List<String[]> rows = new ArrayList<>();
        for (int k = 0; k < l.size(); k++) rows.add(rowOf(fileTitle(l.get(k)), fileSubObj(l.get(k)), null, k == 0 ? "الحلقات" : null));
        String busy = epBusy(folder).trim();
        sheet("📚 " + folder, l.size() + " حلقة" + seriesWhereName(folder) + (busy.isEmpty() ? "" : "  •  " + busy), new Runnable() { public void run() { openDownloads(); } }, grid, rows, new SheetCb() {
            public void grid(int w) {
                if (w == 0) playList(l, 0);
                else if (w == 1) {
                    List<Object[]> it = new ArrayList<>();
                    for (final Object[] f : l) it.add(new Object[]{f[0], f[1], f[2], f[5], new Runnable() { public void run() {
                        long id = (Long) f[4];
                        if (id >= 0) ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).remove(id);
                        else if (f[5] != null) ((File) f[5]).delete();
                        else getContentResolver().delete((Uri) f[1], null, null);
                    } }});
                    dedupe(it, new Runnable() { public void run() { seriesList(folder); } });
                }
                else if (w == 2) vaultGate(new Runnable() { public void run() { moveManyIn(l); } });
                else if (left > 0) epResume(true); else downloadsNow();
            }
            public void row(int i) { savedActions(l.get(i), l, i); }
        });
    }

    static int natural(String a, String b) {
        java.util.regex.Matcher x = java.util.regex.Pattern.compile("^(\\d+)").matcher(a), y = java.util.regex.Pattern.compile("^(\\d+)").matcher(b);
        if (x.find() && y.find()) { int c = Long.compare(Long.parseLong(x.group(1)), Long.parseLong(y.group(1))); if (c != 0) return c; }
        return a.compareToIgnoreCase(b);
    }

    /** Plays l[i], then the next one by itself (series binge). */
    void playList(final List<Object[]> l, final int i) {
        if (i >= l.size()) return;
        Object[] f = l.get(i);
        Runnable next = i + 1 < l.size() ? new Runnable() { public void run() { toast("⏭️ " + l.get(i + 1)[0]); playList(l, i + 1); } } : null;
        smartPlay((Uri) f[1], (File) f[5], (String) f[0], next);
    }

    static String mb(long b) {
        if (b <= 0) return "—";
        if (b < 1024 * 1024) return Math.max(1, b / 1024) + " KB";
        double m = b / 1048576.0;
        return m >= 1024 ? String.format(Locale.US, "%.1f GB", m / 1024) : String.format(Locale.US, m >= 100 ? "%.0f MB" : "%.1f MB", m);
    }

    /** {name, Uri, size, date ms, DownloadManager id or -1, File or null} */
    List<Object[]> savedFiles() {
        List<Object[]> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try {
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            android.database.Cursor c = dm.query(new DownloadManager.Query().setFilterByStatus(DownloadManager.STATUS_SUCCESSFUL));
            if (c != null) {
                while (c.moveToNext()) {
                    String lu = c.getString(c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI));
                    if (lu == null || !Uri.decode(lu).contains("/Mane3/")) continue;
                    long id = c.getLong(c.getColumnIndex(DownloadManager.COLUMN_ID));
                    String n = Uri.decode(lu), fo = n.substring(n.indexOf("/Mane3/") + 7); n = n.substring(n.lastIndexOf('/') + 1);
                    fo = fo.contains("/") ? fo.substring(0, fo.lastIndexOf('/')) : "";
                    if (lu.startsWith("file://") && !new File(Uri.parse(lu).getPath()).exists()) continue;
                    Uri u = dm.getUriForDownloadedFile(id);
                    if (u == null || !seen.add(fo + "/" + n)) continue;
                    out.add(new Object[]{n, u, c.getLong(c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)), c.getLong(c.getColumnIndex(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)), id, null, fo});
                }
                c.close();
            }
        } catch (Exception e) { }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Uri base = Uri.parse("content://media/external/downloads");
                android.database.Cursor c = getContentResolver().query(base, new String[]{"_id", "_display_name", "_size", "date_modified", "relative_path"},
                    "relative_path LIKE ?", new String[]{"Download/Mane3%"}, null);
                if (c != null) {
                    while (c.moveToNext()) {
                        String n = c.getString(1), rp = c.getString(4) == null ? "" : c.getString(4);
                        String fo = rp.length() > 15 ? rp.substring(15).replaceAll("/+$", "") : "";   // after "Download/Mane3/"
                        if (n == null || !seen.add(fo + "/" + n)) continue;
                        out.add(new Object[]{n, android.content.ContentUris.withAppendedId(base, c.getLong(0)), c.getLong(2), c.getLong(3) * 1000L, -1L, null, fo});
                    }
                    c.close();
                }
            } catch (Exception e) { }
        }
        try {
            File[] fs = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Mane3").listFiles();
            if (fs != null) for (File f : fs) {
                if (f.isDirectory()) { File[] in = f.listFiles(); if (in != null) for (File g : in) if (g.isFile() && !g.getName().startsWith(".") && seen.add(f.getName() + "/" + g.getName()))
                    out.add(new Object[]{g.getName(), Uri.fromFile(g), g.length(), g.lastModified(), -1L, g, f.getName()}); }
                else if (f.isFile() && !f.getName().startsWith(".") && seen.add("/" + f.getName())) out.add(new Object[]{f.getName(), Uri.fromFile(f), f.length(), f.lastModified(), -1L, f, ""});
            }
        } catch (Exception e) { }
        Collections.sort(out, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return Long.compare((Long) b[3], (Long) a[3]); } });
        return out;
    }

    String mimeOf(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        if (l.endsWith(".ts")) return "video/mp2t";
        String e = MimeTypeMap.getSingleton().getMimeTypeFromExtension(l.substring(l.lastIndexOf('.') + 1));
        return e != null ? e : "*/*";
    }

    void savedActions(final Object[] f, final List<Object[]> list, final int idx) {
        final String n = (String) f[0];
        final android.content.DialogInterface.OnClickListener act = new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                Uri u = (Uri) f[1];
                if (w == 4) { vaultGate(new Runnable() { public void run() { moveToVault(f); } }); return; }
                if (w == 0) {
                    if (mimeOf(n).startsWith("video") || mimeOf(n).startsWith("audio")) { if (list != null) playList(list, idx); else smartPlay(u, (File) f[5], n, null); return; }
                    w = 3;
                }
                if (w == 3) {
                    try {
                        if (f[5] != null && Build.VERSION.SDK_INT >= 24) android.os.StrictMode.setVmPolicy(new android.os.StrictMode.VmPolicy.Builder().build());
                        startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, mimeOf(n)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } catch (Exception e) { toast("ما في برنامج يفتحه"); }
                } else if (w == 1) {
                    try {
                        if (f[5] != null && Build.VERSION.SDK_INT >= 24) android.os.StrictMode.setVmPolicy(new android.os.StrictMode.VmPolicy.Builder().build());
                        Intent i = new Intent(Intent.ACTION_SEND).setType(mimeOf(n)).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(i, "شارك"));
                    } catch (Exception e) { toast("ما قدرت أشاركه"); }
                } else {
                    new AlertDialog.Builder(BrowserActivity.this).setTitle("🗑️ تحذفه؟").setMessage(n + "\n\nينحذف من التلفون نهائياً.")
                        .setPositiveButton("احذف", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface x,int y){
                            boolean ok = false;
                            try {
                                long id = (Long) f[4];
                                if (id >= 0) ok = ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).remove(id) > 0;
                                else if (f[5] != null) ok = ((File) f[5]).delete();
                                else ok = getContentResolver().delete((Uri) f[1], null, null) > 0;
                            } catch (Exception e) { }
                            toast(ok ? "🗑️ انحذف" : "ما قدرت أحذفه • احذفه من «الملفات»");
                            String fo = f.length > 6 ? (String) f[6] : "";
                            if (fo.isEmpty()) openDownloads(); else seriesList(fo);
                        }})
                        .setNegativeButton("لا", null).show();
                }
            }};
        final String fo = f.length > 6 ? (String) f[6] : "";
        String[][] grid = {{"▶️", "شغّل"}, {"🔒", "خبّه بالخزنة"}, {"📤", "شارك"}, {"🗑️", "احذف"}};
        List<String[]> rows = new ArrayList<>();
        rows.add(rowOf("↗️ افتح ببرنامج ثاني", null, null, "أكثر"));
        final int[] mapG = {0, 4, 1, 2};
        sheet(shortEp(n, fo), (fo.isEmpty() ? "" : "📚 " + fo + "  •  ") + fileSubObj(f), new Runnable() { public void run() { if (fo.isEmpty()) openDownloads(); else seriesList(fo); } }, grid, rows, new SheetCb() {
            public void grid(int i) { act.onClick(null, mapG[i]); }
            public void row(int i) { act.onClick(null, 3); }
        });
    }

    /** Built-in player for saved files (some phones have no video app, only casters). */
    void playLocal(final Uri u, final String name, final Runnable next) {
        final android.app.Dialog dg = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        final FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(Color.BLACK);
        final android.widget.VideoView vv = new android.widget.VideoView(this);
        box.addView(vv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        final int oldOr = getRequestedOrientation();
        final String key = "lp:" + name;
        final android.media.MediaPlayer[] mpRef = {null};
        // Android jumps to the key frame BEFORE the target by default; with far-apart key frames "+10" landed on
        // the same spot again. SEEK_CLOSEST goes to the exact time (Android 8+); taps in a row add up.
        final long[] want = {-1, 0};
        class Seeker { void go(int ms) {
            ms = Math.max(0, ms);
            want[0] = ms; want[1] = System.currentTimeMillis();
            try {
                if (Build.VERSION.SDK_INT >= 26 && mpRef[0] != null) mpRef[0].seekTo((long) ms, android.media.MediaPlayer.SEEK_CLOSEST);
                else vv.seekTo(ms);
            } catch (Exception e) { try { vv.seekTo(ms); } catch (Exception ignored) {} }
        }
        int now() { return want[0] >= 0 && System.currentTimeMillis() - want[1] < 1500 ? (int) want[0] : vv.getCurrentPosition(); } }
        final Seeker seek = new Seeker();
        final float[] speed = {1f};
        final boolean[] locked = {false}, shown = {true};
        // ---- controls (our own: bigger buttons, lock, speed, skip intro, next episode, swipe for light / sound)
        final FrameLayout ctl = new FrameLayout(this);
        ctl.setBackgroundColor(Color.parseColor("#66000000"));
        box.addView(ctl, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(px(8), px(8), px(8), 0);
        TextView x = ctlBtn("✕", 22);
        TextView ttl = new TextView(this);
        ttl.setText(shortEpFull(name)); ttl.setTextColor(Color.WHITE); ttl.setTextSize(15); ttl.setMaxLines(1); ttl.setPadding(px(8), 0, px(8), 0);
        final TextView sp = ctlBtn("⚡ 1x", 15);
        final TextView lock = ctlBtn("🔒", 20);
        top.addView(x); top.addView(ttl, new LinearLayout.LayoutParams(0, -2, 1)); top.addView(sp); top.addView(lock);
        ctl.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.HORIZONTAL); mid.setGravity(Gravity.CENTER);
        // back on the LEFT, forward on the RIGHT whatever the phone's language (in Arabic the row flipped and both read "10")
        mid.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        TextView back10 = ctlBtn("« 10", 26), fwd10 = ctlBtn("10 »", 26);
        back10.setTag(-10000); fwd10.setTag(10000);
        final TextView pp = ctlBtn("⏸", 46);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, -2); ml.setMargins(px(22), 0, px(22), 0);
        mid.addView(back10, ml); mid.addView(pp, ml); mid.addView(fwd10, ml);
        ctl.addView(mid, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.VERTICAL); bot.setPadding(px(12), 0, px(12), px(12));
        LinearLayout acts = new LinearLayout(this); acts.setOrientation(LinearLayout.HORIZONTAL); acts.setGravity(Gravity.CENTER_VERTICAL);
        TextView intro = ctlBtn("⏩ تخطّي المقدمة", 14);
        acts.addView(intro);
        acts.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        TextView nx = ctlBtn("الحلقة الجاية ⏭️", 14);
        if (next != null) acts.addView(nx);
        bot.addView(acts);
        LinearLayout sk = new LinearLayout(this); sk.setOrientation(LinearLayout.HORIZONTAL); sk.setGravity(Gravity.CENTER_VERTICAL);
        final TextView tNow = new TextView(this), tAll = new TextView(this);
        tNow.setTextColor(Color.WHITE); tAll.setTextColor(Color.parseColor("#CBD5E1")); tNow.setTextSize(13); tAll.setTextSize(13);
        tNow.setText("0:00"); tAll.setText("0:00");
        final SeekBar bar = new SeekBar(this);
        sk.addView(tNow); sk.addView(bar, new LinearLayout.LayoutParams(0, -2, 1)); sk.addView(tAll);
        sk.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bot.addView(sk);
        ctl.addView(bot, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        final TextView unlock = ctlBtn("🔓", 22);
        unlock.setVisibility(View.GONE);
        box.addView(unlock, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT));
        final TextView hint = new TextView(this);
        hint.setTextColor(Color.WHITE); hint.setTextSize(22); hint.setPadding(px(18), px(10), px(18), px(10));
        hint.setBackground(round(Color.parseColor("#99000000"), 14)); hint.setVisibility(View.GONE);
        box.addView(hint, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        final Runnable hideHint = new Runnable() { public void run() { hint.setVisibility(View.GONE); } };
        final Runnable autoHide = new Runnable() { public void run() { if (vv.isPlaying()) { ctl.setVisibility(View.GONE); shown[0] = false; } } };
        final Runnable showCtl = new Runnable() { public void run() {
            if (locked[0]) { unlock.setVisibility(View.VISIBLE); h.removeCallbacks(this); return; }
            ctl.setVisibility(View.VISIBLE); shown[0] = true; h.removeCallbacks(autoHide); h.postDelayed(autoHide, 3500);
        }};
        // VideoView throws its player away when the app goes to the background and reopens from 0,
        // so keep the position ourselves (every second) and save it (every 5s) for next time too.
        final int[] pos = {0, 0};
        final boolean[] live = {true};
        final Runnable tick = new Runnable() { public void run() {
            if (!live[0]) return;
            try {
                if (vv.isPlaying()) {
                    pos[0] = vv.getCurrentPosition();
                    if (++pos[1] % 5 == 0) getSharedPreferences("b", 0).edit().putInt(key, pos[0]).putLong("lt:" + key.substring(3), System.currentTimeMillis()).apply();
                }
                int d = vv.getDuration();
                if (d > 0 && shown[0]) { bar.setMax(d); bar.setProgress(vv.getCurrentPosition()); tNow.setText(tfmt(vv.getCurrentPosition() / 1000.0)); tAll.setText(tfmt(d / 1000.0)); }
                pp.setText(vv.isPlaying() ? "⏸" : "▶️");
            } catch (Exception e) { }
            h.postDelayed(this, 500);
        }};
        h.postDelayed(tick, 500);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) { tNow.setText(tfmt(p / 1000.0)); } }
            public void onStartTrackingTouch(SeekBar s) { h.removeCallbacks(autoHide); }
            public void onStopTrackingTouch(SeekBar s) { seek.go(s.getProgress()); h.postDelayed(autoHide, 3500); }
        });
        final Runnable applySpeed = new Runnable() { public void run() {
            try { if (Build.VERSION.SDK_INT >= 23 && mpRef[0] != null) mpRef[0].setPlaybackParams(mpRef[0].getPlaybackParams().setSpeed(speed[0])); } catch (Exception e) { }
        }};
        vv.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() { public void onPrepared(android.media.MediaPlayer mp) {
            mpRef[0] = mp;
            if (mp.getDuration() > 0) getSharedPreferences("b", 0).edit().putInt("ld:" + key.substring(3), mp.getDuration()).apply();
            if (mp.getVideoWidth() > mp.getVideoHeight()) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            boolean back = pos[0] > 0;
            int at = back ? pos[0] : getSharedPreferences("b", 0).getInt(key, 0);
            if (at > (back ? 0 : 5000) && at < mp.getDuration() - (back ? 1000 : 10000)) {
                mp.seekTo(at);
                if (!back) toast("▶ كمّلت من " + tfmt(at / 1000.0));
            }
            vv.start();
            if (speed[0] != 1f) applySpeed.run();
            showCtl.run();
        }});
        final View.OnClickListener seekBy = new View.OnClickListener() { public void onClick(View v) {
            int d = (Integer) v.getTag();
            seek.go(seek.now() + d); showCtl.run();
        }};
        back10.setOnClickListener(seekBy); fwd10.setOnClickListener(seekBy);
        pp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (vv.isPlaying()) vv.pause(); else vv.start(); showCtl.run(); } });
        sp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            float[] all = {1f, 1.25f, 1.5f, 2f, 0.75f};
            int k = 0; for (int i = 0; i < all.length; i++) if (all[i] == speed[0]) k = i;
            speed[0] = all[(k + 1) % all.length];
            sp.setText("⚡ " + (speed[0] == (int) speed[0] ? String.valueOf((int) speed[0]) : String.valueOf(speed[0])) + "x");
            if (Build.VERSION.SDK_INT >= 23) applySpeed.run(); else toast("السرعة تحتاج أندرويد أحدث");
            showCtl.run();
        }});
        intro.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            int skip = introFor(pageHost) > 0 ? (int) (introFor(pageHost) * 1000) : 85000;
            seek.go(Math.min(Math.max(0, vv.getDuration() - 5000), seek.now() + skip));
            hint.setText("⏩ +" + (skip / 1000) + " ث"); hint.setVisibility(View.VISIBLE); h.removeCallbacks(hideHint); h.postDelayed(hideHint, 900);
            showCtl.run();
        }});
        nx.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            dg.dismiss();
            if (next != null) h.postDelayed(new Runnable() { public void run() { next.run(); } }, 400);
        }});
        lock.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            locked[0] = true; ctl.setVisibility(View.GONE); shown[0] = false; unlock.setVisibility(View.VISIBLE);
            toast("🔒 الشاشة مقفولة • اضغط 🔓 عشان تفتحها");
            h.postDelayed(new Runnable() { public void run() { if (locked[0]) unlock.setVisibility(View.GONE); } }, 2500);
        }});
        unlock.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { locked[0] = false; unlock.setVisibility(View.GONE); showCtl.run(); } });
        // gestures: tap = show/hide, double tap sides = ±10s, swipe up/down: left = light, right = sound
        final android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        final float[] acc = {0};
        final android.view.GestureDetector gd = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(android.view.MotionEvent e) { acc[0] = 0; return true; }
            @Override public boolean onSingleTapConfirmed(android.view.MotionEvent e) {
                if (locked[0]) { unlock.setVisibility(View.VISIBLE); h.postDelayed(new Runnable() { public void run() { if (locked[0]) unlock.setVisibility(View.GONE); } }, 2500); return true; }
                if (shown[0]) { ctl.setVisibility(View.GONE); shown[0] = false; } else showCtl.run();
                return true;
            }
            @Override public boolean onDoubleTap(android.view.MotionEvent e) {
                if (locked[0]) return true;
                float w = box.getWidth();
                if (e.getX() < w / 3) { seek.go(seek.now() - 10000); hint.setText("« 10-"); }
                else if (e.getX() > w * 2 / 3) { seek.go(seek.now() + 10000); hint.setText("+10 »"); }
                else { if (vv.isPlaying()) vv.pause(); else vv.start(); hint.setText(vv.isPlaying() ? "▶️" : "⏸"); }
                hint.setVisibility(View.VISIBLE); h.removeCallbacks(hideHint); h.postDelayed(hideHint, 700);
                return true;
            }
            @Override public boolean onScroll(android.view.MotionEvent a, android.view.MotionEvent b, float dx, float dy) {
                if (locked[0] || a == null || Math.abs(dy) < Math.abs(dx)) return false;
                float hgt = Math.max(1, box.getHeight());
                if (a.getX() < box.getWidth() / 2f) {   // light
                    WindowManager.LayoutParams lp = dg.getWindow().getAttributes();
                    float cur = lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness;
                    lp.screenBrightness = Math.max(0.02f, Math.min(1f, cur + dy / hgt));
                    dg.getWindow().setAttributes(lp);
                    hint.setText("🔆 " + (int) (lp.screenBrightness * 100) + "%");
                } else {                                 // sound
                    acc[0] += dy / hgt * am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) * 1.5f;
                    if (Math.abs(acc[0]) >= 1) {
                        int v = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) + (int) acc[0];
                        acc[0] -= (int) acc[0];
                        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.max(0, Math.min(am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC), v)), 0);
                    }
                    hint.setText("🔊 " + am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100 / Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)) + "%");
                }
                hint.setVisibility(View.VISIBLE); h.removeCallbacks(hideHint); h.postDelayed(hideHint, 800);
                return true;
            }
        });
        View.OnTouchListener touch = new View.OnTouchListener() { public boolean onTouch(View v, android.view.MotionEvent e) { gd.onTouchEvent(e); return true; } };
        box.setOnTouchListener(touch);
        ctl.setOnTouchListener(touch);
        vv.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() { public void onCompletion(android.media.MediaPlayer mp) {
            pos[0] = -1; live[0] = false; dg.dismiss();
            watched(u, key.substring(3));
            if (next != null) h.postDelayed(new Runnable() { public void run() { next.run(); } }, 600);
        }});
        vv.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() { public boolean onError(android.media.MediaPlayer mp, int a, int b) {
            dg.dismiss(); msg("▶️ ما اشتغل", "التلفون ما يقدر يشغّل هالملف.\n\nجرّب «🔧 صلّح الصوت» من قائمة الحلقة، أو افتحه ببرنامج ثاني."); return true;
        }});
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dg.dismiss(); } });
        dg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() { public void onDismiss(android.content.DialogInterface d) {
            live[0] = false; h.removeCallbacks(tick); h.removeCallbacks(autoHide);
            if (pos[0] != -1) try {
                int p = vv.isPlaying() ? vv.getCurrentPosition() : pos[0], dur = vv.getDuration();
                if (dur > 0 && p >= dur - Math.max(60000, dur / 20)) { pos[0] = -1; watched(u, key.substring(3)); }   // closed during the end credits = finished
                else if (p > 0) getSharedPreferences("b", 0).edit().putInt(key, p).putLong("lt:" + key.substring(3), System.currentTimeMillis()).apply();
            } catch (Exception e) { }
            try { vv.stopPlayback(); } catch (Exception e) { }
            setRequestedOrientation(oldOr);
        }});
        dg.setContentView(box);
        if (dg.getWindow() != null) dg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dg.show();
        vv.setVideoURI(u);
    }

    TextView ctlBtn(String t, float size) {
        TextView b = new TextView(this);
        b.setText(t); b.setTextColor(Color.WHITE); b.setTextSize(size); b.setGravity(Gravity.CENTER);
        b.setPadding(px(12), px(8), px(12), px(8));
        return b;
    }

    /** "Ted Lasso الموسم الثاني • الحلقة 3" from "03 - Ted Lasso الموسم الثاني الحلقة 3.mp4" */
    static String shortEpFull(String name) {
        String n = name.replaceAll("^\\d{2,3} - ", "");
        int dot = n.lastIndexOf('.'); if (dot > 0) n = n.substring(0, dot);
        return n.replace(" الحلقة ", " • الحلقة ");
    }



    // ---------- ⬆️ updates from inside the browser: a bar when there's a new version, one tap installs ----------
    void updateCheck() {
        final android.content.SharedPreferences m = getSharedPreferences("m", 0);
        if (System.currentTimeMillis() - m.getLong("updCheckB", 0) < 2 * 60000L && !"available".equals(Updater.state)) return;
        m.edit().putLong("updCheckB", System.currentTimeMillis()).apply();
        new Thread(new Runnable() { public void run() {
            if (!"available".equals(Updater.state)) Updater.check(BrowserActivity.this);
            if ("available".equals(Updater.state)) runOnUiThread(new Runnable() { public void run() { offerUpdate(); } });
        }}).start();
    }

    void offerUpdate() {
        final FrameLayout root = (FrameLayout) findViewById(android.R.id.content);
        final TextView bar = new TextView(this);
        bar.setText("⬆️ في نسخة جديدة " + Updater.latestName + " • اضغط وحدّث");
        bar.setTextColor(Color.WHITE); bar.setTextSize(14); bar.setPadding(px(16), px(12), px(16), px(12));
        bar.setBackground(round(Color.parseColor("#15803D"), 16));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        lp.setMargins(px(12), px(70), px(12), 0);
        root.addView(bar, lp);
        bar.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { root.removeView(bar); updateNow(); } });
        h.postDelayed(new Runnable() { public void run() { try { root.removeView(bar); } catch (Exception ignored) {} } }, 15000);
    }

    void updateNow() {
        if (!Updater.canInstall(this)) { toast("👈 اسمح لمانع يثبّت التحديثات، وبعدين ارجع واضغط مرة ثانية"); Updater.askInstallPermission(this); return; }
        toast("⬇️ أنزّل التحديث…");
        new Thread(new Runnable() { public void run() {
            Updater.downloadAndInstall(BrowserActivity.this);
            if ("error".equals(Updater.state)) runOnUiThread(new Runnable() { public void run() { toast("ما قدرت أنزّل التحديث • جرّب بعد شوي"); } });
        }}).start();
    }

    // ---------- 💾 space ----------
    long freeBytes() {
        try { File d = getExternalFilesDir(null); if (d == null) d = getFilesDir(); return new android.os.StatFs(d.getPath()).getAvailableBytes(); } catch (Exception e) { return -1; }
    }

    // ---------- 🐞 report: everything I need to fix it, ready to send ----------
    void report() {
        StringBuilder b = new StringBuilder(Crash.report(this, ""));
        b.append("\n— المتصفح —\n").append("الصفحة: ").append(pageHost).append('\n');
        org.json.JSONObject j = epJob();
        if (j != null) b.append("الحلقات: ").append(j.optString("f")).append(" • باقي ").append(epRemaining(j).size()).append(epQueue != null ? " • شغّال " + (epIdx + 1) + "/" + epQueue.size() : "").append('\n');
        for (DlState.Item i : DlState.NOW.values()) b.append("يتحمّل: ").append(i.kind).append(' ').append(i.name).append(' ').append(i.total > 0 ? i.done * 100 / i.total + "%" : "").append('\n');
        b.append("آخر الأخطاء:\n").append(getSharedPreferences("b", 0).getString("faillog", "ما في")).append('\n');
        b.append("خزنة: ").append(vaultFiles().length).append(" • فاضي ").append(mb(freeBytes())).append(" • VLC ").append(vlcHere() ? "موجود" : "لا").append('\n');
        final String txt = b.length() > 12000 ? b.substring(0, 12000) : b.toString();
        new AlertDialog.Builder(this).setTitle("🐞 بلّغ عن مشكلة")
            .setMessage("جهّزت لك تقرير فيه نسخة البرنامج والتلفون وآخر الأخطاء (بدون مواقعك ولا ملفاتك).\n\nأرسله لـClaude بالمحادثة، وقول له شنو صار.")
            .setPositiveButton("📤 أرسل", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, txt), "أرسل التقرير"));
            }})
            .setNeutralButton("🔗 انسخه", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){ copy(txt); }})
            .setNegativeButton("إلغاء", null).show();
    }

    // ---------- 🔔 follow a series: new episodes come by themselves ----------
    JSONArray follows() { try { return new JSONArray(getSharedPreferences("b", 0).getString("follow", "[]")); } catch (Exception e) { return new JSONArray(); } }

    boolean following(String folder) {
        JSONArray a = follows();
        for (int i = 0; i < a.length(); i++) if (folder.equals(a.optJSONObject(i).optString("f"))) return true;
        return false;
    }

    void follow(String folder, boolean on) {
        JSONArray a = follows(), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!folder.equals(a.optJSONObject(i).optString("f"))) out.put(a.optJSONObject(i));
        String src = getSharedPreferences("b", 0).getString("srcurl:" + folder, "");
        if (on) {
            if (src.isEmpty()) { toast("افتح صفحة المسلسل ونزّل منه «كل الحلقات» مرة، بعدين فعّل المتابعة"); return; }
            try { out.put(new org.json.JSONObject().put("f", folder).put("u", src).put("t", 0)); } catch (Exception ignored) {}
            toast("🔔 تابعت " + folder + " • أي حلقة جديدة تنزل للخزنة بروحها");
        } else toast("🔕 وقّفت متابعة " + folder);
        getSharedPreferences("b", 0).edit().putString("follow", out.toString()).apply();
    }

    /** Once every 6 hours, when the browser is open: look at each followed series' page for episodes he doesn't have. */
    void followCheck() {
        if (epQueue != null) return;
        final JSONArray a = follows();
        long now = System.currentTimeMillis();
        for (int i = 0; i < a.length(); i++) {
            final org.json.JSONObject f = a.optJSONObject(i);
            if (now - f.optLong("t") < 6 * 3600000L) continue;
            try { f.put("t", now); getSharedPreferences("b", 0).edit().putString("follow", a.toString()).apply(); } catch (Exception ignored) {}
            final WebView probe = new WebView(this);
            setupGrab(probe);
            rootView.addView(probe, 0, new FrameLayout.LayoutParams(1, 1));
            probe.loadUrl(f.optString("u"));
            h.postDelayed(new Runnable() { public void run() {
                probe.evaluateJavascript("window.__eplist?__eplist():'[]'", new ValueCallback<String>() { public void onReceiveValue(String v) {
                    try { rootView.removeView(probe); probe.destroy(); } catch (Exception ignored) {}
                    List<String[]> eps = parseEps(v);
                    String folder = f.optString("f");
                    Set<Integer> have = haveNums(savedFiles(), folder);
                    List<String[]> miss = new ArrayList<>();
                    for (String[] e : eps) { String x = e[2].replaceAll("[^0-9]", ""); if (!x.isEmpty() && !have.contains(Integer.parseInt(x))) miss.add(e); }
                    if (miss.isEmpty() || epQueue != null) { h.postDelayed(new Runnable() { public void run() { followCheck(); } }, 2000); return; }
                    boolean wasVault = getSharedPreferences("b", 0).getBoolean("dl_vault", false);
                    getSharedPreferences("b", 0).edit().putBoolean("dl_vault", true).apply();   // followed series go to the vault
                    if (!wasVault) toast("🔒 التحميل الجديد صار يروح للخزنة");
                    try {
                        JSONArray ja = new JSONArray();
                        for (String[] e : eps) { String x = e[2].replaceAll("[^0-9]", ""); boolean got = !x.isEmpty() && have.contains(Integer.parseInt(x));
                            ja.put(new org.json.JSONObject().put("u", e[0]).put("t", e[1]).put("n", e[2]).put("s", got ? "ok" : "")); }
                        epPut(new org.json.JSONObject().put("f", folder).put("eps", ja).put("tries", 0).put("paused", false));
                    } catch (Exception ignored) {}
                    Why.notifyDone(BrowserActivity.this, "🔔 " + miss.size() + " حلقة جديدة: " + folder, "تنزل الحين للخزنة بالترتيب");
                    epRun(miss, folder);
                }});
            }}, 9000);
            return;   // one at a time
        }
    }

    // ---------- 🔍 search the vault ----------
    void vaultSearch() {
        final EditText e = new EditText(this);
        e.setHint("اسم المسلسل أو رقم الحلقة");
        e.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle("🔍 ابحث بالخزنة").setView(e)
            .setPositiveButton("ابحث", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                final String q = e.getText().toString().trim().toLowerCase(Locale.ROOT);
                if (q.isEmpty()) { vaultList(); return; }
                final List<File> hit = new ArrayList<>();
                for (File f : vaultFiles()) {
                    String folder = f.getParentFile() != null ? f.getParentFile().getName() : "";
                    if ((folder + " " + f.getName()).toLowerCase(Locale.ROOT).contains(q)) hit.add(f);
                }
                Collections.sort(hit, new Comparator<File>() { public int compare(File a, File b) {
                    int c = a.getParentFile().getName().compareToIgnoreCase(b.getParentFile().getName());
                    return c != 0 ? c : natural(a.getName(), b.getName()); } });
                List<String[]> rows = new ArrayList<>();
                for (File f : hit) {
                    File par = f.getParentFile();
                    boolean ser = par != null && !par.equals(vaultDir());
                    rows.add(rowOf("🎬 " + (ser ? par.getName() + " • " + shortEp(f.getName(), par.getName()) : shortEp(f.getName(), "")), fileSub(f), null, null));
                }
                sheet("🔍 «" + q + "»", hit.isEmpty() ? "ما لقيت شي" : hit.size() + " نتيجة", new Runnable() { public void run() { vaultList(); } }, null, rows, new SheetCb() {
                    public void grid(int i) {}
                    public void row(int i) { vaultActions(hit.get(i), null, 0); }
                });
            }})
            .setNegativeButton("إلغاء", null).show();
    }

    // ---------- ⏯️ continue watching: the episode he stopped in last (vault or 📂) ----------
    /** {name, File or null, Uri, folder, inVault} of the newest unfinished episode, or null. */
    Object[] lastWatching() {
        android.content.SharedPreferences p = getSharedPreferences("b", 0);
        String best = null; long bt = 0;
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            if (!e.getKey().startsWith("lt:") || !(e.getValue() instanceof Long)) continue;
            String n = e.getKey().substring(3);
            if (p.getBoolean("lw:" + n, false) || p.getInt("lp:" + n, 0) < 5000) continue;
            long t = (Long) e.getValue();
            if (t > bt) { bt = t; best = n; }
        }
        if (best == null) return null;
        for (File f : vaultFiles()) if (f.getName().equals(best)) {
            File par = f.getParentFile();
            return new Object[]{best, f, Uri.fromFile(f), par != null && !par.equals(vaultDir()) ? par.getName() : "", true};
        }
        for (Object[] f : savedFiles()) if (best.equals(f[0])) return new Object[]{best, f[5], f[1], f[6], false};
        return null;
    }

    void continueWatching(boolean say) {
        final Object[] w = lastWatching();
        if (w == null) { if (say) toast("ما في حلقة موقّفها بالنص"); return; }
        Runnable go = new Runnable() { public void run() { smartPlay((Uri) w[2], (File) w[1], (String) w[0], null); } };
        if ((Boolean) w[4]) vaultGate(go); else go.run();
    }

    /** Small bar at the bottom when the browser opens: ⏯️ كمّل Ted Lasso • الحلقة 4 (12:30). */
    void offerContinue() {
        final Object[] w = lastWatching();
        if (w == null) return;
        final FrameLayout root = (FrameLayout) findViewById(android.R.id.content);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(14), px(10), px(6), px(10));
        bar.setBackground(round(Color.parseColor("#0C4A6E"), 16));
        int at = getSharedPreferences("b", 0).getInt("lp:" + w[0], 0);
        String what = ((String) w[3]).isEmpty() ? shortEp((String) w[0], "") : w[3] + " • " + shortEp((String) w[0], (String) w[3]);
        TextView t = new TextView(this);
        t.setText("⏯️ كمّل: " + what + " (" + tfmt(at / 1000.0) + ")");
        t.setTextColor(Color.WHITE); t.setTextSize(14); t.setMaxLines(2);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = new TextView(this);
        x.setText("✕"); x.setTextColor(Color.parseColor("#BAE6FD")); x.setTextSize(18); x.setPadding(px(12), px(4), px(12), px(4));
        bar.addView(x);
        final View fb = bar;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.setMargins(px(12), 0, px(12), px(64));
        root.addView(bar, lp);
        final Runnable hide = new Runnable() { public void run() { try { root.removeView(fb); } catch (Exception ignored) {} } };
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { hide.run(); } });
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { hide.run(); continueWatching(true); } });
        h.postDelayed(hide, 12000);
    }

    // ---------- 📥 what's downloading now ----------
    void downloadsNow() {
        final List<String[]> rows = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        for (DlState.Item i : DlState.NOW.values()) {
            String pct = i.total > 0 ? (i.kind.equals("📡") ? (i.done * 100 / i.total) + "%" : (i.done * 100 / i.total) + "% • " + mb(i.done) + " من " + mb(i.total)) : "";
            String sp = i.speed > 1000 ? " • " + mb(i.speed) + "/ث" : "";
            String left = i.kind.equals("⚡") && i.speed > 1000 && i.total > i.done ? " • باقي " + FastDownloader.eta((i.total - i.done) / (double) i.speed) : "";
            rows.add(rowOf(i.kind + " " + i.name, pct + sp + left + (i.note.isEmpty() ? "" : " • " + i.note) + "\nاضغط عشان توقّفه", null, rows.isEmpty() ? "⬇️ يتحمّل الحين" : null));
            keys.add(i.key);
        }
        int dmN = 0;
        try {
            android.database.Cursor c = ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).query(new DownloadManager.Query()
                .setFilterByStatus(DownloadManager.STATUS_RUNNING | DownloadManager.STATUS_PENDING | DownloadManager.STATUS_PAUSED));
            if (c != null) {
                while (c.moveToNext()) {
                    if (!"متصفح مانع".equals(c.getString(c.getColumnIndex(DownloadManager.COLUMN_DESCRIPTION)))) continue;
                    long d = c.getLong(c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)), t = c.getLong(c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    int st = c.getInt(c.getColumnIndex(DownloadManager.COLUMN_STATUS));
                    rows.add(rowOf("📶 " + c.getString(c.getColumnIndex(DownloadManager.COLUMN_TITLE)),
                        (t > 0 ? (d * 100 / t) + "% • " + mb(d) + " من " + mb(t) : mb(d)) + (st == DownloadManager.STATUS_PAUSED ? " • ⏸️ ينطر النت" : st == DownloadManager.STATUS_PENDING ? " • ينطر دوره" : "") + "\nاضغط عشان توقّفه",
                        null, dmN == 0 ? "📶 التحميل العادي" : null));
                    keys.add("dm:" + c.getLong(c.getColumnIndex(DownloadManager.COLUMN_ID)));
                    dmN++;
                }
                c.close();
            }
        } catch (Exception ignored) {}
        org.json.JSONObject j = epJob();
        String sub;
        if (epQueue != null) sub = "📚 كل الحلقات: " + (epIdx + 1) + " من " + epQueue.size() + (epWaiting != null ? " • تتحمّل الحين" : " • أدوّر على الحلقة");
        else if (j != null) sub = "📚 " + j.optString("f") + ": باقي " + epRemaining(j).size();
        else sub = rows.isEmpty() ? "ما في تحميل شغّال الحين" : rows.size() + " شغّال";
        String[][] grid = epQueue != null ? new String[][]{{"⏹️", "وقّف كل الحلقات"}, {"🔄", "حدّث"}, {"🗑️", "ألغِ الكل"}}
            : j != null ? new String[][]{{"🔁", "كمّل الحلقات"}, {"🔄", "حدّث"}, {"🗑️", "ألغِ الكل"}}
            : !DlState.NOW.isEmpty() ? new String[][]{{"🔄", "حدّث"}, {"📂", "فيديوهاتي"}, {"🗑️", "ألغِ الكل"}} : new String[][]{{"🔄", "حدّث"}, {"📂", "فيديوهاتي"}};
        final boolean q = epQueue != null, job = j != null;
        sheet("📥 التحميلات", sub, null, grid, rows, new SheetCb() {
            public void grid(int i) {
                if (i == 2) { epCancelAll(); return; }
                if (q && i == 0) { epStop(true); downloadsNow(); }
                else if (!q && job && i == 0) { epResume(true); }
                else if ((q || job) ? i == 1 : i == 0) downloadsNow();
                else openDownloads();
            }
            public void row(int i) {
                final String k = keys.get(i);
                new AlertDialog.Builder(BrowserActivity.this).setTitle("⏹️ توقّف هالتحميل؟").setMessage(rows.get(i)[0])
                    .setPositiveButton("وقّفه", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                        if (k.startsWith("dm:")) ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).remove(Long.parseLong(k.substring(3)));
                        else DlState.STOP.add(k);
                        org.json.JSONObject jj = epJob();
                        if (jj != null) try { jj.put("paused", true); epPut(jj); } catch (Exception ignored) {}
                        toast("⏹️ وقّفته");
                        h.postDelayed(new Runnable() { public void run() { downloadsNow(); } }, 1200);
                    }}).setNegativeButton("لا", null).show();
            }
        });
    }

    // ---------- 🔒 الخزنة: hidden videos in app storage (not in gallery / Files), behind the PIN or fingerprint ----------
    File vaultDir() {
        File d = getExternalFilesDir("vault");
        if (d == null) d = new File(getFilesDir(), "vault");
        d.mkdirs();
        try { new File(d, ".nomedia").createNewFile(); } catch (Exception e) { }
        return d;
    }

    File[] vaultFiles() {
        List<File> l = new ArrayList<>();
        File[] top = vaultDir().listFiles();
        if (top != null) for (File f : top) {
            if (f.getName().startsWith(".")) continue;
            if (f.isFile()) l.add(f);
            else if (f.isDirectory()) { File[] in = f.listFiles(); if (in != null) for (File g : in) if (g.isFile() && !g.getName().startsWith(".")) l.add(g); }
        }
        File[] fs = l.toArray(new File[0]);
        Arrays.sort(fs, new Comparator<File>() { public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); } });
        return fs;
    }

    boolean vaultDl() { return getSharedPreferences("b", 0).getBoolean("dl_vault", false) && PinLock.has(this); }

    /** Needs a PIN; makes one first (with fingerprint option) if there's none. Skips the ask for 90s after an unlock. */
    void vaultGate(final Runnable ok) {
        if (PinLock.has(this)) {
            if (System.currentTimeMillis() < PinLock.unlockedUntil - 60000) { ok.run(); return; }   // just unlocked (30s)
            PinLock.ask(this, "افتح الخزنة", ok, true);
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(20), px(8), px(20), 0);
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint("رقم سري (4 أرقام أو أكثر)");
        box.addView(e);
        final EditText e2 = new EditText(this);
        e2.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e2.setHint("عيده مرة ثانية");
        box.addView(e2);
        final CheckBox bio = new CheckBox(this);
        bio.setText("👆 افتح بالبصمة بعد");
        bio.setChecked(true);
        if (PinLock.bioAvailable(this)) box.addView(bio);
        new AlertDialog.Builder(this).setTitle("🔒 سوّ رقم سري للخزنة")
            .setMessage("نفس الرقم يقفل مانع بعد (تقدر تغيّره من الإعدادات).")
            .setView(box)
            .setPositiveButton("تمام", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                String a = e.getText().toString().trim();
                if (a.length() < 4) { toast("الرقم لازم 4 أرقام أو أكثر"); return; }
                if (!a.equals(e2.getText().toString().trim())) { toast("❌ الرقمين مو نفس بعض"); return; }
                PinLock.set(BrowserActivity.this, null, a);
                if (PinLock.bioAvailable(BrowserActivity.this)) PinLock.setBio(BrowserActivity.this, bio.isChecked());
                PinLock.grant();
                toast("🔒 انحفظ الرقم السري");
                ok.run();
            }})
            .setNegativeButton("إلغاء", null).show();
    }

    void openVault() { vaultGate(new Runnable() { public void run() { if (!Sync.code(BrowserActivity.this).isEmpty()) syncNow(true); vaultList(); } }); }

    // ---------- one look for the vault screens: header, round quick buttons, card rows with a line under ----------
    interface SheetCb { void grid(int i); void row(int i); }

    /** rows: {title, subtitle or null, "on"/"off"/null (pill), section header or null (starts a new section)} */
    void sheet(String title, String sub, final Runnable back, String[][] grid, List<String[]> rows, final SheetCb cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, px(8), 0, px(18));
        final android.app.Dialog dg = sheetDialog(box);
        TextView grip = new TextView(this);
        grip.setBackground(round(Color.parseColor("#334155"), 3));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(px(42), px(5)); gl.gravity = Gravity.CENTER_HORIZONTAL; gl.setMargins(0, px(4), 0, px(8));
        box.addView(grip, gl);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(px(14), 0, px(14), px(4));
        LinearLayout tt = new LinearLayout(this); tt.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this); t.setText(title); t.setTextColor(Color.WHITE); t.setTextSize(19); t.setTypeface(null, android.graphics.Typeface.BOLD);
        tt.addView(t);
        if (sub != null && !sub.isEmpty()) { TextView st = new TextView(this); st.setText(sub); st.setTextColor(Color.parseColor("#94A3B8")); st.setTextSize(13); tt.addView(st); }
        top.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        if (back != null) {
            TextView b = new TextView(this); b.setText("رجوع ›"); b.setTextColor(Color.parseColor("#7DD3FC")); b.setTextSize(14);
            b.setPadding(px(12), px(8), px(12), px(8)); b.setBackground(round(Color.parseColor("#162236"), 16));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dg.dismiss(); back.run(); } });
            top.addView(b);
        }
        box.addView(top);
        if (grid != null && grid.length > 0) {
            LinearLayout row = null;
            for (int k = 0; k < grid.length; k++) {
                if (k % 4 == 0) { row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setPadding(px(6), px(4), px(6), 0); box.addView(row); }
                final int fk = k;
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER);
                cell.setPadding(px(4), px(10), px(4), px(10));
                cell.setBackground(round(Color.parseColor(k == 0 ? "#0C4A6E" : "#162236"), 14));
                TextView ic = new TextView(this); ic.setText(grid[k][0]); ic.setTextSize(22); ic.setGravity(Gravity.CENTER);
                TextView lb = new TextView(this); lb.setText(grid[k][1]); lb.setTextSize(11.5f); lb.setTextColor(Color.parseColor("#CBD5E1")); lb.setGravity(Gravity.CENTER); lb.setMaxLines(2);
                cell.addView(ic); cell.addView(lb);
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1); cl.setMargins(px(4), px(4), px(4), px(4));
                row.addView(cell, cl);
                cell.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dg.dismiss(); cb.grid(fk); } });
            }
            if (row != null) for (int k = grid.length % 4; k > 0 && k < 4; k++) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
        for (int k = 0; k < rows.size(); k++) {
            final int fk = k;
            String[] r = rows.get(k);
            if (r.length > 3 && r[3] != null) sheetHead(box, r[3]);
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL); line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(px(14), px(11), px(14), px(11));
            line.setBackground(round(Color.parseColor("#162236"), 12));
            if (r.length > 4 && r[4] != null) {
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(round(Color.parseColor("#0B1220"), 8));
                if (Build.VERSION.SDK_INT >= 21) iv.setClipToOutline(true);
                LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(88), px(50)); il.setMarginEnd(px(10));
                line.addView(iv, il);
                thumbInto(iv, r[4]);
            }
            LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
            TextView a = new TextView(this); a.setText(r[0]); a.setTextColor(Color.WHITE); a.setTextSize(15); tx.addView(a);
            if (r.length > 1 && r[1] != null && !r[1].isEmpty()) { TextView b = new TextView(this); b.setText(r[1]); b.setTextColor(Color.parseColor("#94A3B8")); b.setTextSize(12.5f); b.setPadding(0, px(2), 0, 0); tx.addView(b); }
            line.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            if (r.length > 2 && r[2] != null) {
                boolean on = r[2].equals("on");
                TextView pill = new TextView(this);
                pill.setText(on ? "شغّال" : "طافي"); pill.setTextSize(12); pill.setTypeface(null, android.graphics.Typeface.BOLD);
                pill.setTextColor(on ? Color.WHITE : Color.parseColor("#94A3B8"));
                pill.setPadding(px(12), px(4), px(12), px(4));
                pill.setBackground(round(Color.parseColor(on ? "#16A34A" : "#334155"), 20));
                line.addView(pill);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(px(10), px(3), px(10), px(3));
            box.addView(line, lp);
            line.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dg.dismiss(); cb.row(fk); } });
        }
        dg.show();
    }

    static String[] rowOf(String title, String sub, String pill, String head) { return new String[]{title, sub, pill, head}; }
    static String[] rowOf(String title, String sub, String pill, String head, String thumb) { return new String[]{title, sub, pill, head, thumb}; }

    /** "03 - Ted Lasso الموسم الثاني الحلقة 3.mp4" → "الحلقة 3" when it's inside its series folder. */
    static String shortEp(String name, String folder) {
        int n = epNo(name);
        if (n >= 0 && folder != null && !folder.isEmpty()) return "الحلقة " + n;
        int dot = name.lastIndexOf('.'); return dot > 0 ? name.substring(0, dot) : name;
    }

    String fileSub(File f) {
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d/M", new Locale("ar"));
        String pr = progress(f.getName());
        String ext = f.getName().toLowerCase(Locale.ROOT).endsWith(".ts") ? "  •  ⚠️ .ts" : "";
        return (pr.isEmpty() ? "" : pr + "  •  ") + mb(f.length()) + "  •  " + df.format(new Date(f.lastModified())) + ext;
    }

    void vaultList() {
        int tid = tidyVault();
        if (tid > 0) toast("🧹 رتّبت " + tid + " حلقة بمجلدات");
        final boolean dl = vaultDl();
        final List<File> dirs = new ArrayList<>(), files = new ArrayList<>();
        File[] top = vaultDir().listFiles();
        if (top != null) for (File f : top) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) { File[] in = f.listFiles(); if (in != null && in.length > 0) dirs.add(f); else f.delete(); }
            else files.add(f);
        }
        Collections.sort(dirs, new Comparator<File>() { public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); } });
        Collections.sort(files, new Comparator<File>() { public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); } });
        purgeTrash();
        File[] tr = new File(vaultDir(), ".trash").listFiles();
        final int trN = tr == null ? 0 : tr.length;
        final boolean linked = !Sync.code(this).isEmpty();
        if (!getSharedPreferences("b", 0).getBoolean("vault_warned", false)) {
            getSharedPreferences("b", 0).edit().putBoolean("vault_warned", true).apply();
            new AlertDialog.Builder(this).setTitle("🔒 الخزنة")
                .setMessage("الفيديوهات اللي هني مخفية: ما تطلع بالاستوديو ولا «الملفات»، وما تنفتح إلا بالرقم السري أو البصمة.\n\n⚠️ إذا حذفت برنامج مانع تنحذف وياه. قبل لا تحذفه رجّعها للتنزيلات.")
                .setPositiveButton("فهمت", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){ vaultList(); }}).show();
            return;
        }
        String[][] grid = {{"🔍", "ابحث"}, {"⏯️", "كمّل المشاهدة"}, {"➕", "ضيف فيديوهات"}, {"♻️", "المحذوفة" + (trN > 0 ? " (" + trN + ")" : "")},
            {linked ? "🔄" : "🔗", linked ? "زامن الحين" : "اربط تلفوني"}, {"📥", "التحميلات"}, {"📂", "فيديوهاتي"}};
        final List<String[]> rows = new ArrayList<>();
        for (int k = 0; k < dirs.size(); k++) {
            File[] in = dirs.get(k).listFiles(new java.io.FileFilter() { public boolean accept(File x) { return !x.getName().startsWith("."); } });
            String where = seriesWhere(dirs.get(k)).replace("\n", "").trim();
            rows.add(rowOf("📚 " + dirs.get(k).getName(), (in == null ? 0 : in.length) + " حلقة" + (where.isEmpty() ? "" : "  •  " + where), null, k == 0 ? "📚 المسلسلات" : null));
        }
        for (int k = 0; k < files.size(); k++) rows.add(rowOf("🎬 " + shortEp(files.get(k).getName(), ""), fileSub(files.get(k)), null, k == 0 ? "🎬 فيديوهات" : null));
        rows.add(rowOf("📥 التحميل الجديد يروح للخزنة على طول", null, dl ? "on" : "off", "⚙️ إعدادات الخزنة"));
        rows.add(rowOf("🗑️ احذف الحلقة لما أخلصها", "ترجع من ♻️ المحذوفة لين ٣ أيام", delWatched() ? "on" : "off", null));
        final int nd = dirs.size(), nf = files.size();
        int total = vaultFiles().length;
        long vb = 0; for (File f : vaultFiles()) vb += f.length();
        long fr = freeBytes();
        sheet("🔒 الخزنة", total + " فيديو" + (dirs.isEmpty() ? "" : " • " + dirs.size() + " مسلسل") + "\n💾 الخزنة " + mb(vb) + (fr > 0 ? " • فاضي بالتلفون " + mb(fr) + (fr < 2L * 1024 * 1024 * 1024 ? " ⚠️" : "") : ""), null, grid, rows, new SheetCb() {
            public void grid(int i) {
                if (i == 0) vaultSearch();
                else if (i == 1) continueWatching(true);
                else if (i == 2) pickIntoVault();
                else if (i == 3) trashList();
                else if (i == 4) { if (Sync.code(BrowserActivity.this).isEmpty()) syncSetup(); else syncNow(false); }
                else if (i == 5) downloadsNow();
                else openDownloads();
            }
            public void row(int i) {
                if (i < nd) vaultSeries(dirs.get(i));
                else if (i < nd + nf) vaultActions(files.get(i - nd), null, 0);
                else if (i == nd + nf) {
                    getSharedPreferences("b", 0).edit().putBoolean("dl_vault", !dl).apply();
                    toast(!dl ? "📥 أي تحميل جديد يروح للخزنة 🔒" : "📥 التحميل يرجع للتنزيلات ← Mane3");
                    vaultList();
                } else { getSharedPreferences("b", 0).edit().putBoolean("delw", !delWatched()).apply(); toast(delWatched() ? "🗑️ الحلقة تنحذف لما تخلصها" : "الحلقات تظل بعد ما تخلصها"); vaultList(); }
            }
        });
    }

    String vaultRow(File f) {
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d/M  h:mm a", new Locale("ar"));
        String pr = progress(f.getName());
        return (pr.startsWith("⏯") ? "⏯️ " : "🎬  ") + f.getName() + "\n      " + (pr.isEmpty() ? "" : pr + "  •  ") + mb(f.length()) + "  •  " + df.format(new Date(f.lastModified()));
    }

    /** "⏯️ وقفت عند 20:15 من 45:00" / "✅ شفتها" / "" */
    String progress(String name) {
        android.content.SharedPreferences p = getSharedPreferences("b", 0);
        if (p.getBoolean("lw:" + name, false)) return "✅ شفتها";
        int at = p.getInt("lp:" + name, 0), d = p.getInt("ld:" + name, 0);
        if (at < 5000) return "";
        return "⏯️ وقفت عند " + tfmt(at / 1000.0) + (d > 0 ? " من " + tfmt(d / 1000.0) + " (" + (at * 100L / d) + "%)" : "");
    }

    boolean delWatched() { return getSharedPreferences("b", 0).getBoolean("delw", true); }

    File trashDir() { File t = new File(vaultDir(), ".trash"); t.mkdirs(); return t; }

    /** Finished an episode: remember it; vault copy goes to the vault's bin (restorable 3 days) if he wants that. */
    void watched(Uri u, String name) {
        getSharedPreferences("b", 0).edit().remove("lp:" + name).putBoolean("lw:" + name, true).putLong("lt:" + name, System.currentTimeMillis()).apply();
        if ("file".equals(u.getScheme())) toBin(new File(u.getPath()), true);
    }

    /** Any vault file → ♻️ bin (restorable 3 days). */
    boolean binFile(File f) {
        try {
            File p = f.getParentFile();
            String folder = p != null && !p.getCanonicalPath().equals(vaultDir().getCanonicalPath()) ? p.getName() : "";
            File t = FastDownloader.unique(trashDir(), (folder.isEmpty() ? "" : folder + "__") + f.getName());
            if (f.renameTo(t)) { t.setLastModified(System.currentTimeMillis()); return true; }
        } catch (Exception ignored) {}
        return false;
    }

    /** Vault copy of a finished episode → bin (if he wants that). */
    void toBin(File f, boolean say) {
        try {
            if (!delWatched()) return;
            String vp = vaultDir().getCanonicalPath();
            if (!f.getCanonicalPath().startsWith(vp + File.separator) || f.getCanonicalPath().contains("/.trash/")) return;
            File p = f.getParentFile();
            String folder = p != null && !p.getCanonicalPath().equals(vp) ? p.getName() : "";
            File t = new File(trashDir(), (folder.isEmpty() ? "" : folder + "__") + f.getName());
            if (f.renameTo(t)) { t.setLastModified(System.currentTimeMillis()); if (say) toast("✅ خلصت الحلقة • انحذفت من الخزنة (ترجعها من ♻️ المحذوفة لين ٣ أيام)"); }
        } catch (Exception ignored) {}
    }

    /** ♻️ bin: restore or let it empty itself after 3 days. */
    void trashList() {
        final File[] fs = trashDir().listFiles();
        if (fs == null || fs.length == 0) { toast("♻️ ما في شي محذوف"); vaultList(); return; }
        long all = 0;
        String[] items = new String[fs.length];
        for (int k = 0; k < fs.length; k++) { items[k] = "♻️ " + fs[k].getName().replace("__", " / ") + "\n      " + mb(fs[k].length()); all += fs[k].length(); }
        final long total = all;
        new AlertDialog.Builder(this).setTitle("♻️ المحذوفة (تنمسح بروحها بعد ٣ أيام)")
            .setItems(items, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){ trashOne(fs[w]); }})
            .setPositiveButton("🗑️ امسح الكل", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                new AlertDialog.Builder(BrowserActivity.this).setTitle("🗑️ امسح كل المحذوفة؟")
                    .setMessage(fs.length + " ملف • " + mb(total) + "\n\nتنمسح نهائياً وما ترجع.")
                    .setPositiveButton("امسح", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d2,int w2){
                        int n = 0; for (File f : fs) if (f.delete()) n++;
                        toast("🗑️ انمسح " + n + " • فضى " + mb(total));
                        trashList();
                    }})
                    .setNegativeButton("لا", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d2,int w2){ trashList(); }})
                    .show();
            }})
            .setNegativeButton("رجوع", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){ vaultList(); }})
            .show();
    }

    /** One deleted file: put it back in the vault, or delete it for good. */
    void trashOne(final File f) {
        String shown = f.getName().replace("__", " / ");
        new AlertDialog.Builder(this).setTitle(shown)
            .setItems(new String[]{"↩️ رجّعها للخزنة", "🗑️ امسحها نهائياً (" + mb(f.length()) + ")"}, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                if (w == 0) {
                    String n = f.getName(), folder = "";
                    int i = n.indexOf("__"); if (i > 0) { folder = n.substring(0, i); n = n.substring(i + 2); }
                    File back = FastDownloader.unique(FastDownloader.vaultDir(BrowserActivity.this, folder), n);
                    getSharedPreferences("b", 0).edit().remove("lw:" + n).apply();
                    toast(f.renameTo(back) ? "↩️ رجعت للخزنة" : "ما قدرت");
                } else {
                    long sz = f.length();
                    toast(f.delete() ? "🗑️ انمسحت • فضى " + mb(sz) : "ما قدرت");
                }
                trashList();
            }})
            .setNegativeButton("رجوع", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){ trashList(); }})
            .show();
    }

    void purgeTrash() {
        File[] fs = new File(vaultDir(), ".trash").listFiles();
        if (fs != null) for (File f : fs) if (System.currentTimeMillis() - f.lastModified() > 3L * 86400000L) f.delete();
        // 14.3: half downloads nobody came back for
        File[] ds = vaultDir().listFiles();
        if (ds != null) for (File d : ds) { File[] in = d.isDirectory() ? d.listFiles() : new File[]{d}; if (in != null) for (File f : in)
            if (f.getName().startsWith(".part-") && System.currentTimeMillis() - f.lastModified() > 3L * 86400000L) f.delete(); }
    }

    /** "  • ⏯️ الحلقة 4 عند 12:30" — where he is in this series. */
    String seriesWhere(File dir) {
        File[] in = dir.listFiles();
        if (in == null) return "";
        List<File> l = new ArrayList<>(Arrays.asList(in));
        Collections.sort(l, new Comparator<File>() { public int compare(File a, File b) { return natural(a.getName(), b.getName()); } });
        for (File f : l) {
            int at = getSharedPreferences("b", 0).getInt("lp:" + f.getName(), 0);
            if (at >= 5000) return "\n      ⏯️ الحلقة " + Math.max(0, epNo(f.getName())) + " عند " + tfmt(at / 1000.0);
        }
        return "";
    }

    /** A series in the vault, first episode to last. */
    void vaultSeries(final File dir) {
        final List<File> l = new ArrayList<>();
        File[] in = dir.listFiles();
        if (in != null) for (File f : in) if (f.isFile() && !f.getName().startsWith(".")) l.add(f);
        if (l.isEmpty()) { dir.delete(); vaultList(); return; }
        Collections.sort(l, new Comparator<File>() { public int compare(File a, File b) { return natural(a.getName(), b.getName()); } });
        final List<File> tss = new ArrayList<>();
        for (File f : l) if (f.getName().toLowerCase(Locale.ROOT).endsWith(".ts")) tss.add(f);
        String[][] grid = {
            tss.isEmpty() ? new String[]{"▶️", "شغّلها كلها"} : new String[]{"🔧", "صلّح الصوت (" + tss.size() + ")"},
            {"🩺", "افحص وصلّح"}, {"📤", "أرسل لتلفون ثاني"}, {"🔓", "طلّعها للتنزيلات"}};
        List<String[]> rows = new ArrayList<>();
        for (int k = 0; k < l.size(); k++) {
            String pr = progress(l.get(k).getName());
            String ic = pr.startsWith("✅") ? "✅ " : pr.startsWith("⏯") ? "⏯️ " : "🎬 ";
            rows.add(rowOf(ic + shortEp(l.get(k).getName(), dir.getName()), fileSub(l.get(k)), null, k == 0 ? "الحلقات" : null, l.get(k).getPath()));
        }
        final boolean fol = following(dir.getName());
        rows.add(0, rowOf("🔔 تابع المسلسل", "أي حلقة جديدة تنزل بروحها للخزنة", fol ? "on" : "off", "🔔"));
        if (rows.size() > 1) rows.set(1, rowOf(rows.get(1)[0], rows.get(1)[1], null, "الحلقات", rows.get(1)[4]));
        String busy = epBusy(dir.getName()).trim();
        String where = seriesWhere(dir).replace("\n", "").trim();
        sheet("📚 " + dir.getName(), l.size() + " حلقة" + (where.isEmpty() ? "" : "  •  " + where) + (busy.isEmpty() ? "" : "  •  " + busy),
            new Runnable() { public void run() { vaultList(); } }, grid, rows, new SheetCb() {
            public void grid(int w) {
                if (w == 0) { if (tss.isEmpty()) playFiles(l, 0); else fixTs(tss, new Runnable() { public void run() { vaultSeries(dir); } }); }
                else if (w == 1) healthCheck(dir);   // 14.3: covers «شيل المكرر» too
                else if (w == 2) sendFiles(l, dir.getName());
                else moveManyOut(l);
            }
            public void row(int i) { if (i == 0) { follow(dir.getName(), !fol); vaultSeries(dir); } else vaultActions(l.get(i - 1), l, i - 1); }
        });
    }


    // ---------- 14.3 🩺 series check: missing / silent / short / broken / doubled episodes, and fix them ----------
    static class Health {
        final List<File> silent = new ArrayList<>(), shortF = new ArrayList<>(), broken = new ArrayList<>(), extra = new ArrayList<>();
        final List<Integer> missing = new ArrayList<>();
        long median;
        int files;
        boolean ok() { return silent.isEmpty() && shortF.isEmpty() && broken.isEmpty() && extra.isEmpty() && missing.isEmpty(); }
        List<File> bad() { List<File> l = new ArrayList<>(silent); l.addAll(shortF); l.addAll(broken); return l; }
    }

    /** Looks at every episode file of a vault series folder (off the UI thread). */
    Health scanSeries(File dir, Set<Integer> expected) {
        Health hh = new Health();
        File[] in = dir.listFiles();
        Map<Integer, List<File>> by = new TreeMap<>();
        Map<File, long[]> info = new HashMap<>();
        if (in != null) for (File f : in) {
            if (!f.isFile() || f.getName().startsWith(".")) continue;
            int n = epNo(f.getName());
            if (n < 0) continue;
            hh.files++;
            long[] x = avInfo(null, f);
            info.put(f, x);
            if (!by.containsKey(n)) by.put(n, new ArrayList<File>());
            by.get(n).add(f);
        }
        List<File> kept = new ArrayList<>();
        for (Map.Entry<Integer, List<File>> e : by.entrySet()) {   // doubled: keep sound > picture > length > size
            File best = null; long bs = -1;
            for (File f : e.getValue()) {
                long[] x = info.get(f);
                long sc = (x[1] == 1 ? 8L : 0) * 1000000000000L + (x[0] == 1 ? 4L : 0) * 1000000000000L + Math.max(0, x[2]) * 1000L + f.length() / 1000000L;
                if (sc > bs) { bs = sc; best = f; }
            }
            for (File f : e.getValue()) if (f != best) hh.extra.add(f);
            kept.add(best);
        }
        List<Long> ds = new ArrayList<>();
        for (File f : kept) { long[] x = info.get(f); if (x[0] == 1 && x[2] > 0) ds.add(x[2]); }
        Collections.sort(ds);
        hh.median = ds.isEmpty() ? 0 : ds.get(ds.size() / 2);
        for (File f : kept) {
            long[] x = info.get(f);
            if (x[0] != 1) hh.broken.add(f);   // no picture / can't be read
            else if (x[1] == 0) hh.silent.add(f);
            else if (ds.size() >= 3 && x[2] > 0 && x[2] < hh.median * 6 / 10) hh.shortF.add(f);   // a trailer, an ad or a cut file
        }
        Set<Integer> all = new TreeSet<>(by.keySet());
        if (expected != null) all.addAll(expected);
        int max = all.isEmpty() ? 0 : Collections.max(all);
        int top = by.isEmpty() ? 0 : Collections.max(by.keySet());
        for (int n = 1; n <= max; n++) if (!by.containsKey(n) && (expected == null || expected.contains(n) || n < top)) hh.missing.add(n);
        return hh;
    }

    static String nums(List<File> l) {
        List<String> o = new ArrayList<>(); for (File f : l) o.add(String.valueOf(epNo(f.getName())));
        return android.text.TextUtils.join("، ", o);
    }

    /** Episode numbers the current job (if it's this series) expects. */
    Set<Integer> jobNums(String folder) {
        org.json.JSONObject j = epJob();
        if (j == null || !folder.equals(j.optString("f"))) return null;
        Set<Integer> s = new HashSet<>();
        try { JSONArray a = j.getJSONArray("eps"); for (int k = 0; k < a.length(); k++) { String x = a.getJSONObject(k).optString("n").replaceAll("[^0-9]", ""); if (!x.isEmpty()) s.add(Integer.parseInt(x)); } } catch (Exception ignored) {}
        return s;
    }

    void healthCheck(final File dir) {
        if (epQueue != null && dir.getName().equals(epFolder)) { toast("⏳ بعده ينزّل هالمسلسل، افحصه لمن يخلص"); return; }
        toast("🩺 أفحص الحلقات…");
        final Set<Integer> exp = jobNums(dir.getName());
        new Thread(new Runnable() { public void run() {
            final Health hh = scanSeries(dir, exp);
            runOnUiThread(new Runnable() { public void run() {
                if (hh.ok()) { msg("🩺 " + dir.getName(), "✅ كل الحلقات (" + hh.files + ") سليمة: فيها صورة وصوت، ومدتها قريبة من بعض، وما في ناقص ولا مكرر."); return; }
                StringBuilder m = new StringBuilder();
                if (!hh.missing.isEmpty()) m.append("🕳️ ناقصة: ").append(android.text.TextUtils.join("، ", hh.missing)).append("\n\n");
                if (!hh.silent.isEmpty()) m.append("🔇 بدون صوت: ").append(nums(hh.silent)).append("\n\n");
                if (!hh.shortF.isEmpty()) m.append("⏱️ أقصر بوايد من الباقي (").append(tfmt(hh.median / 1000.0)).append("): ").append(nums(hh.shortF)).append("\n(إعلان أو تريلر أو ناقصة)\n\n");
                if (!hh.broken.isEmpty()) m.append("💔 ما تشتغل: ").append(nums(hh.broken)).append("\n\n");
                if (!hh.extra.isEmpty()) m.append("👯 نسخ مكررة: ").append(nums(hh.extra)).append(" (أخلي الأحسن)\n\n");
                m.append("🔧 «صلّحها» تودي الخربانة والمكررة لـ♻️ المحذوفة (ترجعها لين ٣ أيام) وتنزّل الخربانة والناقصة من جديد.");
                new AlertDialog.Builder(BrowserActivity.this).setTitle("🩺 " + dir.getName()).setMessage(m.toString())
                    .setPositiveButton("🔧 صلّحها", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                        Set<Integer> redo = new TreeSet<>(hh.missing);
                        for (File f : hh.extra) binFile(f);
                        for (File f : hh.bad()) { redo.add(epNo(f.getName())); binFile(f); }
                        if (redo.isEmpty()) { toast("🧹 شلت المكرر"); vaultSeries(dir); return; }
                        refetch(dir.getName(), redo);
                    }})
                    .setNegativeButton("بعدين", null).show();
            }});
        }}).start();
    }

    /** Download these episode numbers of a series again: from its saved job, or from the series page it came from. */
    void refetch(final String folder, final Set<Integer> redo) {
        if (epQueue != null) { toast("⏳ في تحميل حلقات شغّال، جرّب بعده"); return; }
        org.json.JSONObject j = epJob();
        if (j != null && folder.equals(j.optString("f"))) {
            try {
                JSONArray a = j.getJSONArray("eps");
                Set<Integer> inJob = new HashSet<>();
                for (int k = 0; k < a.length(); k++) {
                    org.json.JSONObject e = a.getJSONObject(k); String x = e.optString("n").replaceAll("[^0-9]", "");
                    if (x.isEmpty()) continue;
                    inJob.add(Integer.parseInt(x));
                    if (redo.contains(Integer.parseInt(x))) e.put("s", "");
                }
                epPut(j);
                if (inJob.containsAll(redo)) { epResume(true); return; }
            } catch (Exception ignored) {}
        }
        String u = getSharedPreferences("b", 0).getString("srcurl:" + folder, "");
        if (u.isEmpty()) {
            msg("📚 " + folder, "ما أعرف صفحة هالمسلسل.\n\nافتح صفحة المسلسل بالمتصفح، وبعدين 📥 ← «كل الحلقات»: يعطيك الناقصة بس (" + android.text.TextUtils.join("، ", redo) + ").");
            return;
        }
        toast("🔍 أفتح صفحة المسلسل وأدوّر على الحلقات…");
        final WebView probe = new WebView(this);
        setupGrab(probe);
        rootView.addView(probe, 0, new FrameLayout.LayoutParams(1, 1));
        probe.loadUrl(u);
        h.postDelayed(new Runnable() { public void run() {
            probe.evaluateJavascript("window.__eplist?__eplist():'[]'", new ValueCallback<String>() { public void onReceiveValue(String v) {
                try { rootView.removeView(probe); probe.destroy(); } catch (Exception ignored) {}
                List<String[]> eps = parseEps(v);
                Set<Integer> have = haveNums(savedFiles(), folder);
                List<String[]> miss = new ArrayList<>();
                for (String[] e : eps) { String x = e[2].replaceAll("[^0-9]", ""); if (!x.isEmpty() && !have.contains(Integer.parseInt(x))) miss.add(e); }
                if (eps.isEmpty()) { msg("📚 " + folder, "ما قدرت أقرا قائمة الحلقات من الموقع.\n\nافتح صفحة المسلسل، وبعدين 📥 ← «كل الحلقات»."); return; }
                if (miss.isEmpty()) { msg("📚 " + folder, "✅ كل الحلقات اللي بالموقع عندك."); return; }
                if (epQueue != null) return;
                try {
                    JSONArray ja = new JSONArray();
                    for (String[] e : eps) { String x = e[2].replaceAll("[^0-9]", ""); boolean got = !x.isEmpty() && have.contains(Integer.parseInt(x));
                        ja.put(new org.json.JSONObject().put("u", e[0]).put("t", e[1]).put("n", e[2]).put("s", got ? "ok" : "")); }
                    epPut(new org.json.JSONObject().put("f", folder).put("eps", ja).put("tries", 0).put("paused", false));
                } catch (Exception ignored) {}
                epRun(miss, folder);
            }});
        }}, 9000);
    }

    // ---------- 14.3 🖼️ a picture from the middle of each episode, so a wrong one shows at a glance ----------
    static final java.util.concurrent.ExecutorService THUMBS = java.util.concurrent.Executors.newSingleThreadExecutor();

    void thumbInto(final android.widget.ImageView iv, final String path) {
        final File f = new File(path);
        final File c = new File(new File(getCacheDir(), "thumbs"), Integer.toHexString(path.hashCode()) + "_" + f.length() + ".jpg");
        THUMBS.submit(new Runnable() { public void run() {
            Bitmap b = null;
            try {
                if (c.exists()) b = android.graphics.BitmapFactory.decodeFile(c.getPath());
                else {
                    android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                    try {
                        r.setDataSource(path);
                        String d = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
                        long us = d == null ? 60000000L : Long.parseLong(d) * 1000L / 2;
                        Bitmap fr = r.getFrameAtTime(us, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                        if (fr != null) {
                            int w = 240, hgt = Math.max(1, fr.getHeight() * w / Math.max(1, fr.getWidth()));
                            b = Bitmap.createScaledBitmap(fr, w, hgt, true);
                            if (b != fr) fr.recycle();
                            c.getParentFile().mkdirs();
                            java.io.FileOutputStream o = new java.io.FileOutputStream(c);
                            b.compress(Bitmap.CompressFormat.JPEG, 75, o); o.close();
                        }
                    } finally { try { r.release(); } catch (Exception ignored) {} }
                }
            } catch (Throwable ignored) {}
            final Bitmap fb = b;
            if (fb != null) iv.post(new Runnable() { public void run() { iv.setImageBitmap(fb); } });
        }});
    }

    void playFiles(final List<File> l, final int i) {
        if (i >= l.size()) return;
        File f = l.get(i);
        Runnable next = i + 1 < l.size() ? new Runnable() { public void run() { toast("⏭️ " + l.get(i + 1).getName()); playFiles(l, i + 1); } } : null;
        smartPlay(Uri.fromFile(f), f, f.getName(), next);
    }

    /** Back to the list the file was in. */
    void vaultBack(File f) {
        File p = f.getParentFile();
        if (p != null && !p.equals(vaultDir())) vaultSeries(p); else vaultList();
    }

    void vaultActions(final File f, final List<File> list, final int idx) {
        final File par = f.getParentFile();
        final boolean inSeries = par != null && !par.equals(vaultDir());
        String[][] grid = {{"▶️", "شغّل"}, {"🎬", "افتح بـVLC"}, {"✏️", "غيّر الاسم"}, {"🗑️", "احذف"}};
        List<String[]> rows = new ArrayList<>();
        rows.add(rowOf("🔓 طلّعه من الخزنة", "يروح للتنزيلات ← Mane3", null, "أكثر"));
        rows.add(rowOf("ℹ️ نوع الصوت والصورة", null, null, null));
        rows.add(rowOf("🔧 صلّح الصوت", "إذا ما يطلع صوت أو مكسّر", null, null));
        final int[] mapG = {0, 4, 2, 3}, mapR = {1, 5, 6};
        final android.content.DialogInterface.OnClickListener act = new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                if (w == 6) { fixTs(Collections.singletonList(f), new Runnable() { public void run() { vaultBack(f); } }); return; }
                if (w == 5) { fileInfo(Uri.fromFile(f), f, f.getName()); return; }
                if (w == 4) { openOther(VaultProvider.uriFor(f), f.getName(), false); return; }
                if (w == 0) {
                    if (mimeOf(f.getName()).startsWith("video") || mimeOf(f.getName()).startsWith("audio")) { if (list != null) playFiles(list, idx); else smartPlay(Uri.fromFile(f), f, f.getName(), null); }
                    else toast("هذا مو فيديو");
                } else if (w == 1) moveManyOut(Collections.singletonList(f));
                else if (w == 2) {
                    final EditText e = new EditText(BrowserActivity.this);
                    String n = f.getName(); int dot = n.lastIndexOf('.');
                    final String ext = dot > 0 ? n.substring(dot) : "";
                    e.setText(dot > 0 ? n.substring(0, dot) : n);
                    new AlertDialog.Builder(BrowserActivity.this).setTitle("✏️ الاسم").setView(e)
                        .setPositiveButton("تمام", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface x,int y){
                            String nn = e.getText().toString().replaceAll("[\\\\/:*?\"<>|\\n]", " ").trim();
                            if (nn.isEmpty()) return;
                            File t = new File(f.getParentFile(), nn + ext);
                            toast(!t.exists() && f.renameTo(t) ? "✏️ تغيّر" : "ما قدرت");
                            vaultBack(t);
                        }}).setNegativeButton("إلغاء", null).show();
                } else {
                    new AlertDialog.Builder(BrowserActivity.this).setTitle("🗑️ تحذفه؟").setMessage(f.getName() + "\n\nيروح ♻️ المحذوفة، وترجعه منها لين ٣ أيام.")
                        .setPositiveButton("احذف", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface x,int y){
                            toast(binFile(f) ? "🗑️ راح ♻️ المحذوفة" : "ما قدرت أحذفه"); vaultBack(f);
                        }}).setNegativeButton("لا", null).show();
                }
            }};
        sheet((inSeries ? shortEp(f.getName(), par.getName()) : shortEp(f.getName(), "")), (inSeries ? "📚 " + par.getName() + "  •  " : "") + fileSub(f),
            new Runnable() { public void run() { vaultBack(f); } }, grid, rows, new SheetCb() {
                public void grid(int i) { act.onClick(null, mapG[i]); }
                public void row(int i) { act.onClick(null, mapR[i]); }
            });
    }

    static final String VLC = "org.videolan.vlc";

    boolean vlcHere() { try { getPackageManager().getPackageInfo(VLC, 0); return true; } catch (Exception e) { return false; } }

    /** Video has a sound track the phone can't decode (AC-3 / E-AC-3 from VideoTube): our player would be silent. */
    boolean soundNeedsVlc(Uri u, File f) {
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        try {
            if (f != null) ex.setDataSource(f.getPath()); else ex.setDataSource(this, u, null);
            boolean any = false, ok = false;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                android.media.MediaFormat mf = ex.getTrackFormat(i);
                String m = mf.getString(android.media.MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) { any = true; if (Why.canPlay(mf)) ok = true; }
            }
            return any && !ok;
        } catch (Exception e) { return false; }
        finally { ex.release(); }
    }

    /** What's inside a .ts by its own tables (PAT/PMT): Android hides sound tracks it can't decode. */
    static String tsStreams(File f) {
        StringBuilder out = new StringBuilder();
        try {
            java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "r");
            byte[] b = new byte[188 * 4000];
            int n = r.read(b); r.close();
            int pmt = -1;
            for (int pass = 0; pass < 2; pass++) for (int o = 0; o + 188 <= n; o += 188) {
                if ((b[o] & 0xff) != 0x47) continue;
                int pid = ((b[o + 1] & 0x1f) << 8) | (b[o + 2] & 0xff);
                boolean start = (b[o + 1] & 0x40) != 0;
                if (!start) continue;
                int p = o + 4;
                if ((b[o + 3] & 0x20) != 0) p += 1 + (b[o + 4] & 0xff);
                p += 1 + (b[p] & 0xff);   // pointer field
                if (pass == 0 && pid == 0 && (b[p] & 0xff) == 0) {
                    int secLen = ((b[p + 1] & 0x0f) << 8) | (b[p + 2] & 0xff);
                    for (int q = p + 8; q < p + 3 + secLen - 4; q += 4) {
                        int prog = ((b[q] & 0xff) << 8) | (b[q + 1] & 0xff);
                        if (prog != 0) { pmt = ((b[q + 2] & 0x1f) << 8) | (b[q + 3] & 0xff); break; }
                    }
                    if (pmt >= 0) break;
                }
                if (pass == 1 && pid == pmt && (b[p] & 0xff) == 2) {
                    int secLen = ((b[p + 1] & 0x0f) << 8) | (b[p + 2] & 0xff);
                    int pil = ((b[p + 10] & 0x0f) << 8) | (b[p + 11] & 0xff);
                    int q = p + 12 + pil, end = p + 3 + secLen - 4;
                    while (q + 5 <= end) {
                        int st = b[q] & 0xff, esl = ((b[q + 3] & 0x0f) << 8) | (b[q + 4] & 0xff);
                        String k;
                        switch (st) {
                            case 0x1b: k = "صورة H.264"; break; case 0x24: k = "صورة HEVC"; break;
                            case 0x0f: k = "صوت AAC"; break; case 0x11: k = "صوت AAC-LATM"; break;
                            case 0x03: case 0x04: k = "صوت MP3"; break; case 0x81: k = "صوت AC-3"; break; case 0x87: k = "صوت E-AC-3"; break;
                            case 0x82: case 0x85: case 0x86: k = "صوت DTS"; break;
                            case 0x06: {
                                k = "بيانات 0x06";
                                for (int d = q + 5; d + 2 <= q + 5 + esl; d += 2 + (b[d + 1] & 0xff)) {
                                    int tag = b[d] & 0xff;
                                    if (tag == 0x6a) k = "صوت AC-3"; else if (tag == 0x7a) k = "صوت E-AC-3"; else if (tag == 0x7b) k = "صوت DTS"; else if (tag == 0x7f) k = "صوت (extension)";
                                    else if (tag == 0x05 && d + 6 <= q + 5 + esl) k = "نوع " + new String(b, d + 2, 4, "ISO-8859-1");
                                }
                                break;
                            }
                            default: k = "نوع 0x" + Integer.toHexString(st);
                        }
                        if (out.length() > 0) out.append("\n");
                        out.append("• ").append(k);
                        q += 5 + esl;
                    }
                    return out.toString();
                }
            }
        } catch (Exception e) { return "ما قدرت أقراه"; }
        return out.length() > 0 ? out.toString() : "ما لقيت جدول القنوات";
    }

    /** ℹ️ what's in the file: tracks Android sees + (for .ts) what the file itself says. */
    void fileInfo(Uri u, File f, String name) {
        StringBuilder m = new StringBuilder();
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        try {
            if (f != null) ex.setDataSource(f.getPath()); else ex.setDataSource(this, u, null);
            for (int i = 0; i < ex.getTrackCount(); i++) {
                android.media.MediaFormat mf = ex.getTrackFormat(i);
                String mm = mf.getString(android.media.MediaFormat.KEY_MIME);
                m.append("• ").append(mm);
                if (mm != null && mm.startsWith("audio/")) {
                    if (mf.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT)) m.append(" • ").append(mf.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)).append(" قنوات");
                    if (mf.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE)) m.append(" • ").append(mf.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)).append("Hz");
                    m.append(Why.canPlay(mf) ? " ✅ يشتغل" : " ❌ ما يشتغل بتلفونك");
                }
                m.append("\n");
            }
        } catch (Exception e) { m.append("ما قدرت أقراه\n"); }
        finally { ex.release(); }
        if (f != null && name.toLowerCase(Locale.ROOT).endsWith(".ts")) m.append("\nداخل الملف:\n").append(tsStreams(f));
        if (f != null && HlsDownloader.adtsInside(f)) m.append("\n⚠️ الصوت فيه رؤوس ADTS (التلفون يسكت، VLC يشغّل) • «🔧 صلّح الصوت» يشيلها");
        msg("ℹ️ " + name, "التلفون يشوف:\n" + m);
    }

    /** Sound track type, for him to tell me (AC-3 vs E-AC-3 need different decoders). */
    String soundKind(Uri u, File f) {
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        try {
            if (f != null) ex.setDataSource(f.getPath()); else ex.setDataSource(this, u, null);
            for (int i = 0; i < ex.getTrackCount(); i++) {
                android.media.MediaFormat mf = ex.getTrackFormat(i);
                String m = mf.getString(android.media.MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    String k = m.equals("audio/ac3") ? "AC-3" : m.equals("audio/eac3") ? "E-AC-3" : m.equals("audio/eac3-joc") ? "E-AC-3 Atmos" : m.substring(6).toUpperCase(Locale.ROOT);
                    int ch = mf.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT) ? mf.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT) : 0;
                    return k + (ch > 0 ? " • " + ch + " قنوات" : "");
                }
            }
        } catch (Exception e) { }
        finally { ex.release(); }
        return "?";
    }

    /** Opens the file in another app (VLC first if asked). Vault files go through our VaultProvider. */
    void openOther(Uri u, String name, boolean vlcOnly) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mimeOf(name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra("title", name);
            if (vlcOnly) { i.setPackage(VLC); startActivity(i); }
            else startActivity(Intent.createChooser(i, "افتح بـ…"));
        } catch (Exception e) { toast("ما في برنامج يفتحه • نزّل VLC من المتجر"); }
    }

    /** ▶️: our player, unless the sound only plays in VLC — then VLC (or tell him to get it). */
    boolean vlcAll() { return getSharedPreferences("b", 0).getBoolean("vlcall", false) && vlcHere(); }

    /** .ts files (joined HLS pieces) play silent in the phone's player: rewrite them as .mp4 once, in place. */
    void fixTs(final List<File> l, final Runnable after) {
        final AlertDialog pd = new AlertDialog.Builder(this).setTitle("🔧 أصلّح الصوت").setMessage("أحوّل " + l.size() + " ملف لـMP4…\n(مرة وحدة بس، دقيقة لكل حلقة تقريباً)").setCancelable(false).show();
        new Thread(new Runnable() { public void run() {
            int ok = 0; String err = null;
            for (int i = 0; i < l.size(); i++) {
                final int k = i;
                runOnUiThread(new Runnable() { public void run() { pd.setMessage("أحوّل " + (k + 1) + " من " + l.size() + "…\n" + l.get(k).getName()); } });
                try { HlsDownloader.tsToMp4(l.get(i)); ok++; } catch (Exception e) { err = e.getMessage(); }
            }
            final int fo = ok; final String fe = err;
            runOnUiThread(new Runnable() { public void run() {
                try { pd.dismiss(); } catch (Exception ignored) {}
                toast(fo > 0 ? "🔧 تصلّح " + fo + " ملف ✅" : "ما قدرت أصلّحه" + (fe != null ? ": " + fe : ""));
                if (after != null) after.run();
            } });
        }}).start();
    }

    void smartPlay(final Uri u, final File f, final String name, final Runnable next) {
        if (f != null && name.toLowerCase(Locale.ROOT).endsWith(".ts") && Build.VERSION.SDK_INT >= 18) {
            final File parent = f.getParentFile();
            final String base = name.substring(0, name.length() - 3);
            fixTs(Collections.singletonList(f), new Runnable() { public void run() {
                File m = new File(parent, base + ".mp4");
                if (m.isFile()) playLocal(Uri.fromFile(m), m.getName(), next); else playLocal(u, name, next);
            } });
            return;
        }
        final Uri share = f != null ? VaultProvider.uriFor(f) : u;
        if (vlcAll()) { openOther(share, name, true); return; }   // he wants everything in VLC
        if (!soundNeedsVlc(u, f)) { playLocal(u, name, next); return; }
        final String kind = soundKind(u, f);
        if (vlcHere()) { toast("🎬 صوتها " + kind + " • أفتحها بـVLC"); openOther(share, name, true); return; }
        new AlertDialog.Builder(this).setTitle("🔇 صوتها ما يشتغل هني")
            .setMessage("نوع الصوت: " + kind + "\nهالنوع ما يشتغل بتلفونك. غالباً من سيرفر VideoTube.\n👈 احذفه ونزّله مرة ثانية من سيرفر UpDown أو Mixdrop أو Streamtape، وبيشتغل بصوت.")
            .setPositiveButton("شغّل بدون صوت", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){ playLocal(u, name, next); }})
            .setNegativeButton("إلغاء", null).show();
    }

    /** Share sheet (Quick Share / Nearby / Bluetooth…) with every episode; the files stay in the vault here. */
    void sendFiles(List<File> l, String title) {
        try {
            ArrayList<Uri> us = new ArrayList<>();
            ClipData cd = null;
            for (File f : l) {
                Uri u = VaultProvider.uriFor(f); us.add(u);
                if (cd == null) cd = ClipData.newRawUri(f.getName(), u); else cd.addItem(new ClipData.Item(u));
            }
            Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, us)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (cd != null) i.setClipData(cd);
            startActivity(Intent.createChooser(i, "📤 أرسل " + title + " (" + l.size() + ")"));
            toast("👈 اختار «Quick Share» أو «المشاركة القريبة» وحط التلفون الثاني جنبك");
        } catch (Exception e) { toast("ما قدرت أرسلها: " + e.getMessage()); }
    }

    static final int PICK_VAULT = 4711;

    /** On the other phone: pick the received videos → copied into the vault, sorted into series folders. */
    void pickIntoVault() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, PICK_VAULT);
            toast("👈 روح لمجلد التنزيلات (Download أو Quick Share) واختار الحلقات، ضغطة طويلة تختار أكثر من وحدة");
        } catch (Exception e) { toast("ما قدرت أفتح الملفات"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK_VAULT || res != RESULT_OK || data == null) return;
        final List<Uri> us = new ArrayList<>();
        if (data.getClipData() != null) for (int k = 0; k < data.getClipData().getItemCount(); k++) us.add(data.getClipData().getItemAt(k).getUri());
        else if (data.getData() != null) us.add(data.getData());
        if (us.isEmpty()) return;
        final AlertDialog pd = new AlertDialog.Builder(this).setTitle("➕ أضيف للخزنة").setMessage("أنسخ " + us.size() + " ملف…").setCancelable(false).show();
        new Thread(new Runnable() { public void run() {
            int ok = 0; String last = null;
            for (int k = 0; k < us.size(); k++) {
                final int kk = k;
                runOnUiThread(new Runnable() { public void run() { pd.setMessage("أنسخ " + (kk + 1) + " من " + us.size() + "…"); } });
                try {
                    String name = "video-" + System.currentTimeMillis() + ".mp4";
                    android.database.Cursor c = getContentResolver().query(us.get(k), new String[]{"_display_name"}, null, null, null);
                    if (c != null) { if (c.moveToFirst() && c.getString(0) != null) name = c.getString(0); c.close(); }
                    String folder = "";
                    if (name.matches("^\\d{2,3} - .*")) {   // "03 - Ted Lasso الموسم الثاني الحلقة 3.mp4": folder from the name
                        String t = name.replaceAll("^\\d{2,3} - ", "");
                        int i = t.indexOf(" الحلقة ");
                        if (i > 0) folder = t.substring(0, i).trim();
                    } else { String[] t = tidyName(name); if (t != null) { folder = t[0]; name = t[1]; } }
                    File dst = FastDownloader.unique(FastDownloader.vaultDir(BrowserActivity.this, folder), name);
                    pipe(getContentResolver().openInputStream(us.get(k)), new java.io.FileOutputStream(dst));
                    ok++; last = folder;
                } catch (Exception ignored) {}
            }
            final int fo = ok; final String fl = last;
            runOnUiThread(new Runnable() { public void run() {
                try { pd.dismiss(); } catch (Exception ignored) {}
                toast("🔒 انضاف " + fo + " للخزنة • تقدر تحذف النسخ الأصلية من «الملفات»");
                if (fl != null && !fl.isEmpty() && new File(vaultDir(), fl).isDirectory()) vaultSeries(new File(vaultDir(), fl)); else vaultList();
            } });
        }}).start();
    }

    static void pipe(java.io.InputStream in, java.io.OutputStream out) throws java.io.IOException {
        try { byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
        finally { try { in.close(); } catch (Exception e) { } out.close(); }
    }

    void moveToVault(Object[] f) { moveManyIn(Collections.singletonList(f)); }

    /** Into the vault, keeping the series folder. Copies, then removes the original. */
    void moveManyIn(final List<Object[]> l) {
        toast("⏳ أنقل " + (l.size() > 1 ? l.size() + " ملف " : "") + "للخزنة…");
        new Thread(new Runnable() { public void run() {
            int ok = 0, kept = 0; String err = null; String folder = "";
            for (Object[] f : l) {
                String n = (String) f[0]; folder = f.length > 6 ? (String) f[6] : "";
                File dir = FastDownloader.vaultDir(BrowserActivity.this, folder);
                File t = FastDownloader.unique(dir, n);
                try {
                    pipe(getContentResolver().openInputStream((Uri) f[1]), new java.io.FileOutputStream(t));
                    boolean gone = false;
                    try {
                        long id = (Long) f[4];
                        if (id >= 0) gone = ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).remove(id) > 0;
                        else if (f[5] != null) gone = ((File) f[5]).delete();
                        else gone = getContentResolver().delete((Uri) f[1], null, null) > 0;
                    } catch (Exception e) { }
                    ok++; if (!gone) kept++;
                } catch (Exception e) { t.delete(); err = e.getMessage(); }
            }
            final String m = (ok > 0 ? "🔒 انخبى بالخزنة" + (ok > 1 ? " (" + ok + ")" : "") : "ما قدرت أنقله" + (err != null ? ": " + err : ""))
                + (kept > 0 ? " • احذف الأصلي من «الملفات»" : "");
            final String fo = folder;
            runOnUiThread(new Runnable() { public void run() {
                toast(m);
                File d = new File(vaultDir(), fo);
                if (!fo.isEmpty() && d.isDirectory()) vaultSeries(d); else vaultList();
            } });
        }}).start();
    }

    /** Out of the vault to Download/Mane3 (same series folder). */
    void moveManyOut(final List<File> l) {
        toast("⏳ أطلّع " + (l.size() > 1 ? l.size() + " ملف " : "") + "للتنزيلات…");
        new Thread(new Runnable() { public void run() {
            int ok = 0; String err = null; File last = null;
            for (File f : l) {
                File p = f.getParentFile();
                String folder = p != null && !p.equals(vaultDir()) ? p.getName() : "";
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        android.content.ContentValues v = new android.content.ContentValues();
                        v.put("_display_name", f.getName()); v.put("mime_type", mimeOf(f.getName()));
                        v.put("relative_path", FastDownloader.rel(folder)); v.put("is_pending", 1);
                        Uri u = getContentResolver().insert(Uri.parse("content://media/external/downloads"), v);
                        if (u == null) throw new java.io.IOException("ما قدرت أسوي الملف");
                        try { pipe(new java.io.FileInputStream(f), getContentResolver().openOutputStream(u)); }
                        catch (java.io.IOException e) { getContentResolver().delete(u, null, null); throw e; }
                        v = new android.content.ContentValues(); v.put("is_pending", 0);
                        getContentResolver().update(u, v, null, null);
                    } else {
                        File t = FastDownloader.unique(FastDownloader.pubDir(folder), f.getName());
                        pipe(new java.io.FileInputStream(f), new java.io.FileOutputStream(t));
                        sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(t)));
                    }
                    f.delete(); ok++; last = f;
                } catch (Exception e) { err = e.getMessage(); }
            }
            final String m = ok > 0 ? "🔓 طلع للتنزيلات ← Mane3" + (ok > 1 ? " (" + ok + ")" : "") : "ما قدرت: " + err;
            final File lf = last != null ? last : (l.isEmpty() ? null : l.get(0));
            runOnUiThread(new Runnable() { public void run() { toast(m); if (lf != null) vaultBack(lf); else vaultList(); } });
        }}).start();
    }

    /** Opens Download/Mane3 in the phone's file manager; falls back to the Downloads app. */
    void openFolder() {
        String doc = "primary:" + Environment.DIRECTORY_DOWNLOADS + "/Mane3";
        Uri tree = android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", doc);
        Intent[] tries = {
            new Intent(Intent.ACTION_VIEW).setDataAndType(tree, "vnd.android.document/directory"),
            new Intent(Intent.ACTION_VIEW).setDataAndType(tree, "resource/folder"),
            new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
        };
        for (Intent i : tries) {
            try {
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if (i.resolveActivity(getPackageManager()) == null) continue;
                startActivity(i);
                if (i.getAction().equals(DownloadManager.ACTION_VIEW_DOWNLOADS)) toast("ادخل مجلد Mane3");
                return;
            } catch (Exception e) { }
        }
        msg("📁 مكان التحميلات", "افتح برنامج «الملفات» ← التنزيلات (Download) ← Mane3");
    }

    void openExternal(String u) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.parse(u), u.toLowerCase(Locale.ROOT).contains(".m3u8") ? "application/x-mpegURL" : "video/*");
            startActivity(Intent.createChooser(i, "افتح الفيديو في…"));
        } catch (Exception e) { toast("ما في برنامج فيديو"); }
    }

    // ---------- 📚 all episodes at once ----------
    // A hidden WebView opens each episode page, starts its player muted (servers / play buttons / "watch" page if needed),
    // catches the video address like the 📥 button does, hands it to the downloader, then moves to the next one.
    WebView grab;
    final Set<String> grabMedia = Collections.synchronizedSet(new LinkedHashSet<String>());
    volatile String grabSrc, grabSite = "";
    List<String[]> epQueue;
    final List<String> epFailed = new ArrayList<>();
    int epIdx, epOk, epStep;
    long epStart, epFound;
    boolean epWatched;
    int epWrong;

    /** Episode number written as «الحلقة 7» / «حلقة ٧» / "Episode 7" / "ep 7"; -1 if none. */
    static int epNumOf(String t) {
        if (t == null) return -1;
        StringBuilder b = new StringBuilder();
        for (char c : t.toCharArray()) b.append(c >= '\u0660' && c <= '\u0669' ? (char) ('0' + (c - '\u0660')) : c);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:الحلقة|حلقة|(?<![a-z])episode|(?<![a-z])ep)\\.?\\s*(\\d{1,4})(?!\\d)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(b);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }
    TextView epChip;

    List<String[]> parseEps(String v) {
        List<String[]> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(new JSONArray("[" + v + "]").getString(0));
            for (int k = 0; k < a.length(); k++) {
                org.json.JSONObject o = a.getJSONObject(k);
                l.add(new String[]{o.getString("u"), o.optString("t", "الحلقة " + o.optInt("n")), String.valueOf(o.optInt("n"))});
            }
        } catch (Exception ignored) {}
        return l;
    }

    void allEpisodes() {
        if (epQueue != null) { epStatusDialog(); return; }
        if (isProtected(web.getUrl())) { toast("هالموقع ما يسمح بالتحميل"); return; }
        web.evaluateJavascript("window.__eplist?__eplist():'[]'", new ValueCallback<String>() { public void onReceiveValue(String v) {
            List<String[]> eps = parseEps(v);
            if (eps.size() < 2) { msg("📚 كل الحلقات", "ما لقيت قائمة حلقات في هالصفحة.\n\nافتح صفحة المسلسل أو أي حلقة فيها أرقام الحلقات، وبعدين جرّب مرة ثانية."); return; }
            serverThenEpisodes(eps);
        }});
    }

    /** His pick per site; topcinema's default VideoTube gave silent episodes, UpDown had sound (he checked). */
    String srvFor(String site) {
        String v = getSharedPreferences("b", 0).getString("srv:" + site, "");
        if (v.isEmpty() && site != null && site.contains("topcin")) v = "UpDown";
        return v;
    }

    /** Some servers send picture without sound (topcinema's VideoTube): let him pick the server once per site. */
    void serverThenEpisodes(final List<String[]> eps) {
        web.evaluateJavascript("window.__servers?__servers():'[]'", new ValueCallback<String>() { public void onReceiveValue(String v) {
            final List<String> sv = new ArrayList<>();
            try { JSONArray a = new JSONArray(new JSONArray("[" + v + "]").getString(0)); for (int k = 0; k < a.length(); k++) sv.add(a.getString(k)); } catch (Exception e) { }
            if (sv.size() < 2) { episodesDialog(eps); return; }
            final String key = "srv:" + site(Uri.parse(eps.get(0)[0]).getHost());
            String cur = srvFor(site(Uri.parse(eps.get(0)[0]).getHost()));
            String[] items = new String[sv.size()];
            for (int k = 0; k < sv.size(); k++) items[k] = "📡 " + sv.get(k) + (sv.get(k).equalsIgnoreCase(cur) ? "  ✅ (آخر مرة)" : "");
            new AlertDialog.Builder(BrowserActivity.this).setTitle("أي سيرفر أنزّل منه؟")
                .setItems(items, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                    getSharedPreferences("b", 0).edit().putString(key, sv.get(w)).apply();
                    episodesDialog(eps);
                }})
                .setNegativeButton("إلغاء", null).show();
        }});
    }

    boolean epSkipBusy;

    void episodesDialog(final List<String[]> eps) {
        // 14.9 «اوقف اللي قاعد انزله لمن اطق كل حلقات»: the new list replaces whatever is downloading
        boolean skip = epSkipBusy; epSkipBusy = false;
        if (!skip && (epQueue != null || !DlState.NOW.isEmpty() || epRunningCount() > 0)) {
            org.json.JSONObject j = epJob();
            String what = j != null ? "«" + j.optString("f") + "»" : "تحميل";
            new AlertDialog.Builder(this).setTitle("⏹️ في " + what + " يتحمّل الحين")
                .setMessage("أوقفه (وأمسح اللي ما كمل منه) وأبدأ هالحلقات؟\nالحلقات اللي خلصت تظل عندك.")
                .setPositiveButton("وقّفه وابدأ", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                    epCancelNow();
                    h.postDelayed(new Runnable() { public void run() { epSkipBusy = true; episodesDialog(eps); } }, 1500);   // let the stopped ones let go
                }})
                .setNegativeButton("خله يكمّل", null).show();
            return;
        }
        if (isProtected(web.getUrl())) { toast("هالموقع ما يسمح بالتحميل"); return; }
        tidyVault(); tidyDownloads();
        String folder = seriesName(web.getTitle());
        Set<Integer> have = haveNums(savedFiles(), folder);
        final String[] items = new String[eps.size()];
        final boolean[] on = new boolean[eps.size()];
        int missing = 0;
        for (int k = 0; k < eps.size(); k++) {
            String x = eps.get(k)[2].replaceAll("[^0-9]", "");
            boolean got = !x.isEmpty() && have.contains(Integer.parseInt(x));
            items[k] = (got ? "✅ " : "") + eps.get(k)[1] + (got ? "  (عندك)" : "");
            on[k] = !got;
            if (!got) missing++;
        }
        if (missing == 0) {
            msg("📚 " + folder, "كل الحلقات (" + eps.size() + ") عندك ✅\n\n📂 فيديوهاتي أو 🔒 الخزنة ← 📚 " + folder);
            return;
        }
        String title = missing < eps.size() ? "📚 الناقص: " + missing + " من " + eps.size() + " (اللي عندك ✅ ما عليها صح)" : "📚 الحلقات (" + eps.size() + ") — شيل الصح عن اللي ما تبيها";
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(title)
            .setMultiChoiceItems(items, on, new android.content.DialogInterface.OnMultiChoiceClickListener() { public void onClick(android.content.DialogInterface x, int w, boolean c) { on[w] = c; } })
            .setPositiveButton("📥 نزّلهم", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface x, int y) {
                List<String[]> pick = new ArrayList<>();
                for (int k = 0; k < eps.size(); k++) if (on[k]) pick.add(eps.get(k));
                if (pick.isEmpty()) { toast("ما اخترت شي"); return; }
                final List<String[]> fp = pick;
                long need = pick.size() * 750L * 1024 * 1024, free = freeBytes();
                if (free > 0 && need > free - 300L * 1024 * 1024) {
                    new AlertDialog.Builder(BrowserActivity.this).setTitle("💾 المساحة ما تكفي")
                        .setMessage(pick.size() + " حلقة تحتاج تقريباً " + mb(need) + "، وباقي بتلفونك " + mb(free) + ".\n\nفضّي مساحة (احذف حلقات شفتها) أو اختار حلقات أقل.")
                        .setPositiveButton("نزّل اللي يكفي", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                            int n = (int) Math.max(1, (freeBytes() - 300L * 1024 * 1024) / (750L * 1024 * 1024));
                            epBegin(new ArrayList<>(fp.subList(0, Math.min(n, fp.size()))));
                        }}).setNegativeButton("إلغاء", null).show();
                    return;
                }
                epBegin(pick);
            }})
            .setNeutralButton("بدون شي", null)
            .setNegativeButton("إلغاء", null).create();
        d.show();
        // «بدون شي» ⇄ «الكل» without closing the list
        final Button nb = d.getButton(AlertDialog.BUTTON_NEUTRAL);
        nb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            boolean any = false;
            for (boolean b : on) any |= b;
            ListView lv = d.getListView();
            for (int k = 0; k < on.length; k++) { on[k] = !any; lv.setItemChecked(k, !any); }
            nb.setText(any ? "الكل" : "بدون شي");
        }});
    }

    /** {has picture, has sound, length ms} of a saved file (MediaExtractor, no decoding). */
    long[] avInfo(Uri u, File f) {
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        long v = 0, a = 0, d = 0;
        try {
            if (f != null) ex.setDataSource(f.getPath()); else ex.setDataSource(this, u, null);
            for (int i = 0; i < ex.getTrackCount(); i++) {
                android.media.MediaFormat mf = ex.getTrackFormat(i);
                String m = mf.getString(android.media.MediaFormat.KEY_MIME);
                if (m == null) continue;
                if (m.startsWith("video/")) v = 1;
                if (m.startsWith("audio/") && Why.canPlay(mf)) a = 1;   // an AC-3 track the phone can't decode = no sound for him
                if (mf.containsKey(android.media.MediaFormat.KEY_DURATION)) d = Math.max(d, mf.getLong(android.media.MediaFormat.KEY_DURATION) / 1000);
            }
        } catch (Exception e) { v = -1; }
        finally { ex.release(); }
        return new long[]{v, a, d};
    }

    static int epNo(String name) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+) - ").matcher(name);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    /** Same episode twice: keep the one with picture + sound (then the longest / biggest), delete the rest.
     *  items: {name, Uri, size, File or null, Runnable delete}. Runs off the UI thread; then calls back. */
    void dedupe(final List<Object[]> items, final Runnable after) {
        toast("⏳ أفحص الحلقات…");
        new Thread(new Runnable() { public void run() {
            Map<Integer, List<Object[]>> by = new TreeMap<>();
            for (Object[] it : items) { int n = epNo((String) it[0]); if (n < 0) continue; if (!by.containsKey(n)) by.put(n, new ArrayList<Object[]>()); by.get(n).add(it); }
            int gone = 0; final List<String> silent = new ArrayList<>();
            for (Map.Entry<Integer, List<Object[]>> e : by.entrySet()) {
                List<Object[]> g = e.getValue();
                Object[] best = null; long bestScore = -1;
                long[][] info = new long[g.size()][];
                for (int k = 0; k < g.size(); k++) {
                    Object[] it = g.get(k);
                    long[] in = avInfo((Uri) it[1], (File) it[3]);
                    info[k] = in;
                    // sound that plays beats everything; then picture; then .mp4 over .ts; then length / size
                    boolean mp4 = ((String) it[0]).toLowerCase(Locale.ROOT).endsWith(".mp4");
                    long score = (in[1] == 1 ? 8L : 0) * 1000000000000L + (in[0] == 1 ? 4L : 0) * 1000000000000L + (mp4 ? 1000000000000L : 0) + in[2] * 1000L + ((Long) it[2]) / 1000000L;
                    if (score > bestScore) { bestScore = score; best = it; }
                }
                boolean unsure = false;
                for (long[] in : info) if (in[0] < 0) unsure = true;
                if (unsure && g.size() > 1) continue;   // couldn't read one of them: delete nothing here
                for (int k = 0; k < g.size(); k++) {
                    Object[] it = g.get(k);
                    if (it == best) { if (info[k][0] == 1 && info[k][1] == 0) silent.add(String.valueOf(e.getKey())); continue; }
                    try { ((Runnable) it[4]).run(); gone++; } catch (Exception ignored) {}
                }
            }
            final int fg = gone;
            runOnUiThread(new Runnable() { public void run() {
                String m = fg > 0 ? "🧹 حذفت " + fg + " نسخة مكررة، وخليت اللي فيها صوت وصورة." : "ما في حلقات مكررة ✅";
                if (!silent.isEmpty()) m += "\n\n🔇 هذي بدون صوت ولا لها نسخة ثانية: الحلقة " + android.text.TextUtils.join("، ", silent)
                    + "\nاحذفها ونزّلها مرة ثانية من سيرفر UpDown.";
                msg("🧹 المكرر", m);
                if (after != null) after.run();
            }});
        }}).start();
    }

    // ---------- series job: saved, so unfinished episodes come back by themselves ----------
    static final Set<String> EP_RUNNING = Collections.synchronizedSet(new HashSet<String>());
    String epFolder = "";

    /** "Ted Lasso الموسم الاول" from "مسلسل Ted Lasso الموسم الاول الحلقة 6 مترجمة - توب سينما". */
    String seriesName(String t) {
        String r = seriesOf(t);
        return r.isEmpty() ? "حلقات " + pageHost : r;
    }

    static String seriesOf(String t) {
        if (t == null) t = "";
        t = t.split(" [-|–] ")[0];
        t = t.replaceAll("(?i)(الحلقة|حلقة|episode|ep\\.?)\\s*[0-9٠-٩]+.*$", "").replaceAll("^\\s*(مسلسل|انمي|برنامج)\\s+", "")
             .replaceAll("مترجم[ةه]?|مدبلج[ةه]?|اون لاين|كامل[ةه]?", "").replaceAll("[\\\\/:*?\"<>|\\n\\r\\t]", " ").replaceAll("\\s+", " ").trim();
        if (t.length() > 60) t = t.substring(0, 60).trim();
        return t;
    }

    /** Old messy episode file → {series folder, "NN - series الحلقة N.ext"}; null if it isn't an episode or is already tidy.
     *  The LAST «الحلقة N» wins (older versions appended the right number after a wrong page title). */
    static String[] tidyName(String name) {
        if (name == null || name.matches("^\\d{2,3} - .*")) return null;
        int dot = name.lastIndexOf('.');
        String ext = dot > 0 ? name.substring(dot) : "", base = dot > 0 ? name.substring(0, dot) : name;
        base = base.replaceAll("-\\d{3,6}$", "").trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)(الحلقة|حلقة|episode|ep\\.?)\\s*([0-9]+)").matcher(base);
        int first = -1; String n = null;
        while (m.find()) { if (first < 0) first = m.start(); n = m.group(2); }
        if (n == null) return null;
        String series = seriesOf(base.substring(0, first));
        if (series.isEmpty()) return null;
        n = String.valueOf(Integer.parseInt(n));
        return new String[]{series, pad(n, 0) + " - " + series + " الحلقة " + n + ext};
    }

    /** Puts loose old episodes of the vault into series folders, numbered. Returns how many moved. */
    int tidyVault() {
        int c = 0;
        File[] top = vaultDir().listFiles();
        if (top == null) return 0;
        for (File f : top) {
            if (!f.isFile() || f.getName().startsWith(".")) continue;
            String[] t = tidyName(f.getName());
            if (t == null) continue;
            File d = FastDownloader.vaultDir(this, t[0]);
            File to = FastDownloader.unique(d, t[1]);
            if (f.renameTo(to)) c++;
        }
        return c;
    }

    /** Same for 📂 فيديوهاتي (own MediaStore rows: rename + move by updating them; old phones: files). */
    int tidyDownloads() {
        int c = 0;
        for (Object[] f : savedFiles()) {
            if (!((String) f[6]).isEmpty()) continue;
            String[] t = tidyName((String) f[0]);
            if (t == null) continue;
            try {
                if (f[5] != null) {
                    File to = FastDownloader.unique(FastDownloader.pubDir(t[0]), t[1]);
                    if (((File) f[5]).renameTo(to)) { c++; sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(to))); }
                } else if (Build.VERSION.SDK_INT >= 29) {
                    Uri u = (Uri) f[1];
                    if (!"media".equals(u.getAuthority())) {   // a DownloadManager link: find its MediaStore row by name
                        android.database.Cursor q = getContentResolver().query(Uri.parse("content://media/external/downloads"), new String[]{"_id"},
                            "_display_name=? AND relative_path LIKE ?", new String[]{(String) f[0], "Download/Mane3%"}, null);
                        if (q == null) continue;
                        u = q.moveToFirst() ? android.content.ContentUris.withAppendedId(Uri.parse("content://media/external/downloads"), q.getLong(0)) : null;
                        q.close();
                        if (u == null) continue;
                    }
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put("_display_name", t[1]); v.put("relative_path", FastDownloader.rel(t[0]) + "/");
                    if (getContentResolver().update(u, v, null, null) > 0) c++;
                }
            } catch (Exception ignored) {}
        }
        return c;
    }

    static String pad(String n, int total) {
        String x = n.replaceAll("[^0-9]", ""); if (x.isEmpty()) x = "0";
        while (x.length() < (total > 99 ? 3 : 2)) x = "0" + x;
        return x;
    }

    org.json.JSONObject epJob() {
        try { return new org.json.JSONObject(getSharedPreferences("b", 0).getString("epjob", "")); } catch (Exception e) { return null; }
    }

    void epPut(org.json.JSONObject j) { getSharedPreferences("b", 0).edit().putString("epjob", j == null ? "" : j.toString()).apply(); }

    /** Is episode n of this folder already saved (finished file)? */
    boolean epHave(List<Object[]> files, String folder, String n, int total) {
        String x = n.replaceAll("[^0-9]", "");
        return !x.isEmpty() && haveNums(files, folder).contains(Integer.parseInt(x));
    }

    /** Episode numbers of this series he already has: 📂 فيديوهاتي folder + the vault folder. */
    Set<Integer> haveNums(List<Object[]> files, String folder) {
        Set<Integer> s = new HashSet<>();
        for (Object[] f : files) if (folder.equals(f[6])) { int k = epNo((String) f[0]); if (k >= 0) s.add(k); }
        File[] in = new File(vaultDir(), folder).listFiles();
        if (in != null) for (File f : in) { int k = epNo(f.getName()); if (k >= 0 && f.length() > 0) s.add(k); }
        return s;
    }

    synchronized void epMark(String key, boolean ok) {
        if (key == null) return;
        EP_RUNNING.remove(key);
        org.json.JSONObject j = epJob();
        if (j == null) return;
        try {
            JSONArray a = j.getJSONArray("eps");
            for (int k = 0; k < a.length(); k++) if (key.equals(a.getJSONObject(k).getString("u"))) a.getJSONObject(k).put("s", ok ? "ok" : "x");
            epPut(j);
        } catch (Exception ignored) {}
        if (epQueue == null) epAfter();
    }

    /** Episode handed to the system downloader: it's "done" only when that download finishes. */
    synchronized void epMarkDm(String key, long id) {
        if (key == null) return;
        if (id < 0) { epMark(key, false); return; }
        EP_RUNNING.remove(key);
        org.json.JSONObject j = epJob();
        if (j == null) return;
        try {
            JSONArray a = j.getJSONArray("eps");
            for (int k = 0; k < a.length(); k++) if (key.equals(a.getJSONObject(k).getString("u"))) a.getJSONObject(k).put("s", "dm:" + id);
            epPut(j);
        } catch (Exception ignored) {}
    }

    /** Episode numbers of this folder downloading right now, for the list titles. */
    String epBusy(String folder) {
        org.json.JSONObject j = epJob();
        if (j == null || !folder.equals(j.optString("f"))) return "";
        List<String> l = new ArrayList<>();
        try { JSONArray a = j.getJSONArray("eps"); for (int k = 0; k < a.length(); k++) {
            org.json.JSONObject e = a.getJSONObject(k); String st = e.optString("s", "");
            if (EP_RUNNING.contains(e.getString("u")) || (st.startsWith("dm:") && dmState(st).equals("run"))) l.add(e.getString("n"));
        } } catch (Exception ignored) {}
        return l.isEmpty() ? "" : "  ⏳ يتحمّل: " + android.text.TextUtils.join("، ", l);
    }

    /** "dm:<id>" → "run" (still going), "ok" or "x". */
    String dmState(String st) {
        try {
            long id = Long.parseLong(st.substring(3));
            android.database.Cursor c = ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).query(new DownloadManager.Query().setFilterById(id));
            if (c == null) return "x";
            String r = "x";
            if (c.moveToFirst()) {
                int ss = c.getInt(c.getColumnIndex(DownloadManager.COLUMN_STATUS));
                r = ss == DownloadManager.STATUS_SUCCESSFUL ? "ok" : ss == DownloadManager.STATUS_FAILED ? "x" : "run";
            }
            c.close();
            return r;
        } catch (Exception e) { return "x"; }
    }

    /** Episodes still to do: never tried, failed, or "downloading" in a process that died. */
    List<String[]> epRemaining(org.json.JSONObject j) {
        List<String[]> out = new ArrayList<>();
        if (j == null) return out;
        try {
            JSONArray a = j.getJSONArray("eps");
            String folder = j.getString("f");
            List<Object[]> files = null;
            for (int k = 0; k < a.length(); k++) {
                org.json.JSONObject e = a.getJSONObject(k);
                String st = e.optString("s", ""), u = e.getString("u");
                if (st.startsWith("dm:")) { String d = dmState(st); if (d.equals("run")) continue; if (d.equals("ok")) { e.put("s", "ok"); continue; } }
                if (st.equals("ok")) continue;
                if (st.equals("q") && EP_RUNNING.contains(u)) continue;
                if (files == null) files = savedFiles();
                if (epHave(files, folder, e.getString("n"), a.length())) { e.put("s", "ok"); continue; }
                out.add(new String[]{u, e.getString("t"), e.getString("n")});
            }
            epPut(j);
        } catch (Exception ignored) {}
        return out;
    }

    int epLeft(String folder) {
        org.json.JSONObject j = epJob();
        if (j == null || !folder.equals(j.optString("f"))) return 0;
        return epRemaining(j).size();
    }

    /** Grab round finished or a download ended: retry what's missing (3 rounds), or say it's all done. */
    void epAfter() {
        final org.json.JSONObject j = epJob();
        if (j == null || epQueue != null) return;
        boolean busy = false;
        try { JSONArray a = j.getJSONArray("eps"); for (int k = 0; k < a.length(); k++) {
            org.json.JSONObject e = a.getJSONObject(k);
            if (EP_RUNNING.contains(e.getString("u"))) busy = true;
            String st = e.optString("s", "");
            if (st.startsWith("dm:") && dmState(st).equals("run")) busy = true;
        } } catch (Exception ignored) {}
        if (busy) return;
        final List<String[]> left = epRemaining(j);
        final File sdir = new File(vaultDir(), j.optString("f"));
        if (left.isEmpty() && !j.optBoolean("chk") && sdir.isDirectory()) {   // 14.3 ⏱️ one look at what came before saying "all done"
            try { j.put("chk", true); } catch (Exception ignored) {}
            epPut(j);
            final Set<Integer> mine = jobNums(j.optString("f"));
            new Thread(new Runnable() { public void run() {
                final Health hh = scanSeries(sdir, null);
                runOnUiThread(new Runnable() { public void run() {
                    org.json.JSONObject jj = epJob();
                    if (jj == null || epQueue != null) return;
                    Set<Integer> redo = new TreeSet<>();
                    for (File f : hh.extra) if (mine != null && mine.contains(epNo(f.getName()))) binFile(f);
                    for (File f : hh.bad()) if (mine != null && mine.contains(epNo(f.getName()))) { redo.add(epNo(f.getName())); binFile(f); }
                    if (redo.isEmpty() || jj.optInt("tries", 0) >= 5) { epAfter(); return; }
                    try {
                        JSONArray a = jj.getJSONArray("eps");
                        for (int k = 0; k < a.length(); k++) { org.json.JSONObject e = a.getJSONObject(k); String x = e.optString("n").replaceAll("[^0-9]", "");
                            if (!x.isEmpty() && redo.contains(Integer.parseInt(x))) e.put("s", ""); }
                        jj.put("tries", jj.optInt("tries", 0) + 1);
                    } catch (Exception ignored) {}
                    epPut(jj);
                    Why.notifyDone(BrowserActivity.this, "⏱️ أعيد الحلقة " + android.text.TextUtils.join("، ", redo) + " من " + jj.optString("f"),
                        "طلعت أقصر بوايد من الباقي أو ما تشتغل (ودّيتها ♻️ المحذوفة)، بنزّلها من جديد.");
                    final org.json.JSONObject fj = jj;
                    h.postDelayed(new Runnable() { public void run() {
                        if (epQueue != null || isFinishing()) return;
                        List<String[]> l2 = epRemaining(fj);
                        if (!l2.isEmpty()) epRun(l2, fj.optString("f")); else epAfter();
                    }}, 5000);
                }});
            }}).start();
            return;
        }
        if (left.isEmpty()) {
            epPut(null);
            FastDownloader.lanes(1); HlsDownloader.lanes(1);
            String f = j.optString("f");
            boolean inVault = new File(vaultDir(), f).isDirectory(), inDl = false;
            for (Object[] x : savedFiles()) if (f.equals(x[6])) { inDl = true; break; }
            String where = inVault && !inDl ? "🔒 الخزنة ← 📚 " + f : inVault ? "📂 فيديوهاتي و 🔒 الخزنة ← 📚 " + f : "📂 فيديوهاتي ← 📚 " + f;
            Why.notifyDone(this, "✅ نزلت كل حلقات " + f, "تلقاها بالترتيب في " + where);
            return;
        }
        int tries = j.optInt("tries", 0);
        if (j.optBoolean("paused")) return;
        if (tries >= 5) {
            List<String> ns = new ArrayList<>(); for (String[] e : left) ns.add(e[2]);
            Why.notifyFail(this, j.optString("f"), "حاولت ٥ مرات وما نزلت الحلقة " + android.text.TextUtils.join("، ", ns) + ".\n👈 جرّب سيرفر ثاني (Mixdrop أو Streamtape)، أو ⋮ ← 🔁 كمّل الحلقات بعد شوي.");
            return;
        }
        try { j.put("tries", tries + 1); } catch (Exception ignored) {}
        epPut(j);
        List<String> ns = new ArrayList<>(); for (String[] e : left) ns.add(e[2]);
        Why.notifyDone(this, "🔁 أعيد الحلقة " + android.text.TextUtils.join("، ", ns) + " (محاولة " + (tries + 2) + ")",
            "التحميل انقطع، بعيدها من جديد بعد ٢٠ ثانية. خل المتصفح مفتوح.");
        h.postDelayed(new Runnable() { public void run() {
            if (epQueue != null || isFinishing()) return;
            toast("🔁 أعيد الحلقات اللي ما نزلت (" + left.size() + ")");
            epRun(left, j.optString("f"));
        }}, 20000);
    }

    /** Manual («كمّل الباقي») or on opening the browser after it was closed/killed mid-way. */
    void epResume(boolean manual) {
        org.json.JSONObject j = epJob();
        if (j == null || epQueue != null) return;
        if (!manual && j.optBoolean("paused")) return;
        try { j.put("paused", false); j.put("tries", 0); } catch (Exception ignored) {}
        epPut(j);
        List<String[]> left = epRemaining(j);
        if (left.isEmpty()) { epAfter(); return; }
        toast("📚 أكمّل الحلقات اللي ما نزلت (" + left.size() + ") من " + j.optString("f"));
        epRun(left, j.optString("f"));
    }

    void epBegin(List<String[]> l) {
        String folder = seriesName(web.getTitle());
        org.json.JSONObject j = new org.json.JSONObject();
        List<Object[]> files = savedFiles();
        List<String[]> todo = new ArrayList<>();
        try {
            JSONArray a = new JSONArray();
            for (String[] e : l) {
                boolean have = epHave(files, folder, e[2], l.size());
                a.put(new org.json.JSONObject().put("u", e[0]).put("t", e[1]).put("n", e[2]).put("s", have ? "ok" : ""));
                if (!have) todo.add(e);
            }
            j.put("f", folder).put("eps", a).put("tries", 0).put("paused", false);
        } catch (Exception ignored) {}
        epPut(j);
        if (todo.isEmpty()) { msg("📚 " + folder, "كل الحلقات اللي اخترتها موجودة عندك ✅\n\n📂 فيديوهاتي ← 📚 " + folder); return; }
        if (todo.size() < l.size()) toast("⏭️ " + (l.size() - todo.size()) + " حلقة موجودة عندك، أنزّل الباقي");
        epRun(todo, folder);
    }

    boolean epKeep;

    void epRun(List<String[]> l, String folder) {
        epNotifCheck();
        FastDownloader.lanes(epPar()); HlsDownloader.lanes(epPar());
        if (!epKeep) { DlService.on(this); epKeep = true; }   // keeps the phone awake for the "finding" part too
        try { org.json.JSONObject j = epJob(); if (j != null && web.getUrl() != null && web.getUrl().startsWith("http") && !getSharedPreferences("b", 0).contains("srcurl:" + folder))
            getSharedPreferences("b", 0).edit().putString("srcurl:" + folder, web.getUrl()).apply(); } catch (Exception ignored) {}
        epFolder = folder;
        epQueue = l; epIdx = -1; epOk = 0; epFailed.clear(); epPre = null;
        grabSite = site(Uri.parse(l.get(0)[0]).getHost());
        if (grab == null) {
            grab = new WebView(this);
            setupGrab(grab);
            rootView.addView(grab, 0, new FrameLayout.LayoutParams(-1, -1));   // behind everything: loads and plays, but you never see it
        }
        if (epChip == null) {
            epChip = new TextView(this);
            epChip.setTextColor(Color.WHITE); epChip.setTextSize(13);
            epChip.setPadding(px(14), px(7), px(14), px(7));
            GradientDrawable g = new GradientDrawable(); g.setColor(Color.parseColor("#E61E293B")); g.setCornerRadius(px(18)); g.setStroke(px(1), Color.parseColor("#334155"));
            epChip.setBackground(g);
            epChip.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { epStatusDialog(); } });
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.topMargin = px(62);
            rootView.addView(epChip, lp);
        }
        epChip.setVisibility(View.VISIBLE);
        epChip.bringToFront();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        toast("📚 بديت • حلقة حلقة • تقدر تطلع من المتصفح، يكمّل بروحه");
        epNext();
    }

    void epChipText(String s) {
        if (epChip != null) epChip.setText("📚 " + (epIdx + 1) + "/" + epQueue.size() + "  " + s + "  ✕");
        if (epQueue == null) return;
        // 14.10: each episode's state on its own line («الحلقة 2: 34% • 3.1 MB/ث», «الحلقة 3: ⏳ يتصل بالسيرفر…»); bar = episodes finished
        StringBuilder b = new StringBuilder(s);
        int ok = 0, all = 0;
        org.json.JSONObject j = epJob();
        try { JSONArray a = j.getJSONArray("eps"); all = a.length(); for (int k = 0; k < a.length(); k++) if ("ok".equals(a.getJSONObject(k).optString("s"))) ok++; } catch (Exception ignored) {}
        for (DlState.Item it : DlState.NOW.values()) {
            int n = epNo(it.name == null ? "" : it.name);
            String line = it.total > 0 && it.done > 0 ? (it.done * 100 / it.total) + "%" + (it.speed > 0 ? " • " + mb(it.speed) + "/ث" : "")
                : it.note != null && it.note.startsWith("⏳") ? it.note : "⏳ يبدأ…";
            b.append("\n").append(n >= 0 ? "الحلقة " + n : it.name).append(": ").append(line);
        }
        DlService.status(this, "📚 " + epFolder + " • خلص " + ok + " من " + (all > 0 ? all : epQueue.size()), b.toString(), ok, all > 0 ? all : epQueue.size());
    }

    /** 14.2 «ما استلم اشعارات»: the browser never asked for the notification permission (Android 13+) and never said they're off. */
    void epNotifCheck() {
        try {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9);
                return;
            }
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            boolean off = !nm.areNotificationsEnabled();
            if (!off && Build.VERSION.SDK_INT >= 26) for (String c : new String[]{"dl", "dlnow", "dlfail"}) {
                android.app.NotificationChannel ch = nm.getNotificationChannel(c);
                if (ch != null && ch.getImportance() == NotificationManager.IMPORTANCE_NONE) off = true;
            }
            if (!off) return;
            new AlertDialog.Builder(this).setTitle("🔕 إشعارات مانع طافية")
                .setMessage("التحميل بيكمّل، بس ما راح تشوف التقدّم ولا «خلص التحميل».\n\nشغّلها من الإعدادات.")
                .setPositiveButton("شغّلها", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                    try { startActivity(new Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", getPackageName())); }
                    catch (Exception e) { try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {} }
                }})
                .setNegativeButton("بعدين", null).show();
        } catch (Exception ignored) {}
    }

    // 14.3 ⚡ while one episode downloads, the hidden page already finds the next one's link (epPre), so the next starts at once
    int epFindIdx, epGen;
    String[] epPre;   // {index, link, page, title, time}

    void epNext() {
        h.removeCallbacks(epTick);
        if (epQueue == null) return;
        epIdx++;
        if (epIdx >= epQueue.size()) { epPre = null; epStop(false); epDone(); epAfter(); return; }
        String[] pre = epPre; epPre = null;
        if (pre != null && Integer.parseInt(pre[0]) == epIdx && System.currentTimeMillis() - Long.parseLong(pre[4]) < 30 * 60000L) {
            epChipText("⚡ لقيتها من قبل");
            epSave(pre[1], pre[2], pre[3]); epWaitFor(epQueue.get(epIdx));
            return;
        }
        epFind(epIdx);
    }

    void epFind(int idx) {
        h.removeCallbacks(epTick);
        epFindIdx = idx; epGen++;
        grabMedia.clear(); grabSrc = null; epWatched = false; epStep = 0; epFound = 0; epWrong = 0;
        epStart = System.currentTimeMillis();
        if (idx == epIdx) epChipText("أدوّر على " + epQueue.get(idx)[1]);
        grab.stopLoading();
        grab.loadUrl(epQueue.get(idx)[0]);
        h.postDelayed(epTick, 2500);
    }

    /** Pre-find gave up / done: the hidden page goes quiet (its player would eat the download's bandwidth). */
    void epPreQuiet() { epGen++; h.removeCallbacks(epTick); try { grab.stopLoading(); grab.loadUrl("about:blank"); } catch (Exception ignored) {} }

    final Runnable epTick = new Runnable() { public void run() {
        if (epQueue == null || grab == null) return;
        final boolean pre = epFindIdx != epIdx;
        if (pre && (epFindIdx >= epQueue.size() || epWaiting == null)) return;
        final String[] fe = epQueue.get(epFindIdx);
        final int gen = epGen;
        epStep++;
        inject(grab);
        String want = epSrvUsed != null ? epSrvUsed : srvFor(grabSite);
        JSONArray bad = new JSONArray(); for (String x : getSharedPreferences("b", 0).getStringSet("srvbad:" + grabSite, new HashSet<String>())) bad.put(x);
        if (grabSite != null && grabSite.contains("topcin")) bad.put("VideoTube");   // he found it: picture only
        grab.evaluateJavascript("window.__autonext=false;window.__found=" + (epFound > 0) + ";window.__badSrv=" + bad + ";window.__wantSrv=" + org.json.JSONObject.quote(want) + ";window.__cmd&&__cmd('grab'," + epStep + ");window.__grabinfo?__grabinfo():''", new ValueCallback<String>() { public void onReceiveValue(String v) {
            if (epQueue == null || gen != epGen) return;   // a newer search took over
            String watch = "";
            try {
                org.json.JSONObject o = new org.json.JSONObject(new JSONArray("[" + v + "]").getString(0));
                JSONArray f = o.optJSONArray("f");
                if (f != null) for (int k = 0; k < f.length(); k++) grabMedia.add(f.getString(k));
                watch = o.optString("w", "");
            } catch (Exception ignored) {}
            long now = System.currentTimeMillis(), t = now - epStart;
            // 14.0 «حلقة غلط»: the hidden page must still be THIS episode (a sidebar / watch link / site redirect can take it to another one)
            int seen = epNumOf(grab.getTitle());
            if (seen < 0) seen = epNumOf(Uri.decode(String.valueOf(grab.getUrl())).replaceAll("[-_/+.]", " "));
            int wantN = -1; try { wantN = Integer.parseInt(fe[2].replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
            if (seen > 0 && wantN > 0 && seen != wantN) {
                grabMedia.clear(); grabSrc = null; epFound = 0;
                if (++epWrong <= 2) {
                    epWatched = true; epStart = now;   // don't follow that watch link again
                    if (!pre) epChipText("↩️ فتح حلقة " + seen + " بدال " + wantN + "، أرجع");
                    grab.stopLoading(); grab.loadUrl(fe[0]);
                    h.postDelayed(epTick, 2500);
                } else if (pre) epPreQuiet();
                else {
                    epFailed.add(fe[1]); epMark(fe[0], false);
                    epNext();
                }
                return;
            }
            String src = grabSrc;
            String pick = src != null && !adLike(src) ? src : pickMain(new ArrayList<>(grabMedia), false);
            if (pick == null && t > 80000) pick = pickMain(new ArrayList<>(grabMedia), true);
            if (pick != null) {
                if (epFound == 0) { epFound = now; if (!pre) epChipText("لقيتها ✅"); }
                // give the player 3s more so the real stream (master playlist) shows up, not the first thing it touched
                if (now - epFound >= 3000 || src != null || t > 80000) {
                    if (pre) {
                        epPre = new String[]{String.valueOf(epFindIdx), pick, String.valueOf(grab.getUrl()), grab.getTitle() == null ? "" : grab.getTitle(), String.valueOf(now)};
                        epPreQuiet();
                    } else { epSave(pick, String.valueOf(grab.getUrl()), grab.getTitle()); epWaitFor(fe); }
                    return;
                }
            } else if (!epWatched && t > 12000 && !watch.isEmpty()) {
                epWatched = true; epStart = now - 4000;
                grab.loadUrl(watch);
            } else if (t > 80000) {   // room for trying 3 more servers
                if (pre) { epPreQuiet(); return; }   // look again normally when its turn comes
                epFailed.add(fe[1]); epMark(fe[0], false);
                epNext(); return;
            }
            h.postDelayed(epTick, 2000);
        }});
    }};

    void epSave(String u, String gUrl, String gTitle) {
        final String[] ep = epQueue.get(epIdx);
        int total = 0; org.json.JSONObject jj = epJob();
        try { total = jj.getJSONArray("eps").length(); } catch (Exception ignored) {}
        String fname = epFolder + "/" + pad(ep[2], total) + " - " + epFolder + " الحلقة " + ep[2].replaceAll("[^0-9]", "");
        EP_RUNNING.add(ep[0]);
        try { JSONArray a = jj.getJSONArray("eps"); for (int k = 0; k < a.length(); k++) if (ep[0].equals(a.getJSONObject(k).getString("u"))) a.getJSONObject(k).put("s", "q"); epPut(jj); } catch (Exception ignored) {}
        String t = gTitle;
        if (t != null) t = t.replaceAll("[\\\\/:*?\"<>|\\n\\r\\t]", " ").replaceAll("\\s+", " ").trim();
        if (t == null || t.length() < 2 || t.startsWith("http") || t.contains("about:")) t = ep[1];
        if (t.length() > 70) t = t.substring(0, 70).trim();
        if (!t.replaceAll("[٠-٩]", "").contains(ep[2])) t = t + " - الحلقة " + ep[2];
        String page = gUrl != null && gUrl.startsWith("http") ? gUrl : ep[0];
        String ua = grab.getSettings().getUserAgentString();
        epOk++;
        if (u.toLowerCase(Locale.ROOT).contains(".m3u8")) {
            Map<String, String> hd = new HashMap<>();
            hd.put("User-Agent", ua);
            hd.put("Referer", page);
            hd.put("Origin", Uri.parse(page).getScheme() + "://" + Uri.parse(page).getHost());
            String ck = CookieManager.getInstance().getCookie(u);
            if (ck != null) hd.put("Cookie", ck);
            HlsDownloader.queue(this, u, fname, hd, new HlsDownloader.Done() { public void on(final String m) {
                runOnUiThread(new Runnable() { public void run() { if (m.contains("بدون صوت")) srvBadNow(); epMark(ep[0], !m.startsWith("❌")); } });
            }});
        } else {
            String l = u.toLowerCase(Locale.ROOT);
            String ext = l.matches(".*\\.webm(\\?.*)?$") ? ".webm" : l.matches(".*\\.mkv(\\?.*)?$") ? ".mkv" : ".mp4";
            download(u, null, null, fname + ext, page, ep[0]);
        }
    }

    // One episode at a time (his idea): find it, download it to the end, only then look for the next one.
    // Less load on the server (no "busy"/cuts) and every link is fresh when its download starts.
    String epWaiting;
    long epWaitStart;
    String epSrvUsed;   // server the grab switched to (his one gave silent files)

    /** The server used for this site gave an episode without sound: never use it again for this site. */
    void srvBadNow() {
        String cur = epSrvUsed != null ? epSrvUsed : srvFor(grabSite);
        if (cur == null || cur.isEmpty()) cur = "VideoTube";
        Set<String> b = new HashSet<>(getSharedPreferences("b", 0).getStringSet("srvbad:" + grabSite, new HashSet<String>()));
        b.add(cur);
        getSharedPreferences("b", 0).edit().putStringSet("srvbad:" + grabSite, b).apply();
        epSrvUsed = null;
        toast("🔇 " + cur + " ينزّل بدون صوت • بجرب سيرفر ثاني");
    }

    void epWaitFor(String[] ep) {
        epWaiting = ep[0]; epWaitStart = System.currentTimeMillis();
        try { grab.stopLoading(); grab.loadUrl("about:blank"); } catch (Exception ignored) {}   // its player would eat bandwidth
        epChipText("⬇️ تتحمّل الحلقة " + ep[2] + "…");
        h.removeCallbacks(epWait);
        h.postDelayed(epWait, 3000);
        epPreAt = 0;
    }

    // 14.4 «تحمل بطيء»: the hidden page plays the next episode while it looks, which ate the download's bandwidth.
    // So look for the next one only near the end of this download (≥ 85% or under ~2 min left).
    long epPreAt;
    void epMaybePrefind() {
        if (epQueue == null || epWaiting == null || grab == null || epPre != null || epIdx + 1 >= epQueue.size()) return;
        if (epFindIdx == epIdx + 1 && epPreAt > 0) return;   // already looking
        boolean late = false;
        for (DlState.Item it : DlState.NOW.values()) {
            if (it.total <= 0) continue;
            long left = it.speed > 0 ? (it.total - it.done) / Math.max(1, it.speed) : Long.MAX_VALUE;
            if (it.done * 100 / it.total >= 85 || ("⚡".equals(it.kind) && left < 120)) late = true;
        }
        if (!late) return;
        epPreAt = System.currentTimeMillis();
        epFind(epIdx + 1);
    }

    /** 14.5 «كل الحلقات بطيء»: how many episodes download at the same time (pref b/eppar, 1–3, default 2). */
    int epPar() {
        if (grabSite != null && getSharedPreferences("b", 0).getBoolean("par1:" + grabSite, false)) return 1;   // this site refuses 2 at once
        return Math.max(1, Math.min(3, getSharedPreferences("b", 0).getInt("eppar", 2)));
    }

    /** Episodes of the job downloading right now. */
    int epRunningCount() {
        int c = 0;
        org.json.JSONObject j = epJob();
        try { JSONArray a = j.getJSONArray("eps"); for (int k = 0; k < a.length(); k++) {
            org.json.JSONObject e = a.getJSONObject(k); String st = e.optString("s", "");
            if ((st.equals("q") && EP_RUNNING.contains(e.getString("u"))) || (st.startsWith("dm:") && dmState(st).equals("run"))) c++;
        } } catch (Exception ignored) {}
        return c;
    }

    final Runnable epWait = new Runnable() { public void run() {
        if (epQueue == null || epWaiting == null) return;
        epMaybePrefind();
        String st = "";
        org.json.JSONObject j = epJob();
        try { JSONArray a = j.getJSONArray("eps"); for (int k = 0; k < a.length(); k++) if (epWaiting.equals(a.getJSONObject(k).getString("u"))) st = a.getJSONObject(k).optString("s", ""); } catch (Exception ignored) {}
        boolean done = st.equals("ok") || st.equals("x") || (st.startsWith("dm:") && !dmState(st).equals("run"))
            || (st.equals("q") && !EP_RUNNING.contains(epWaiting));
        int running = epRunningCount();
        // 14.6 «دقيقة وما يمشي ولا ١٪»: some servers give one file per phone; the 2nd one sits at 0%.
        // Stop it, go one by one for this site, and it comes back in the retry round.
        if (running >= 2) {
            long now = System.currentTimeMillis();
            for (DlState.Item it : DlState.NOW.values()) if (it.done == 0 && now - it.started > 60000) {
                getSharedPreferences("b", 0).edit().putBoolean("par1:" + grabSite, true).apply();
                FastDownloader.lanes(1); HlsDownloader.lanes(1);
                DlState.STOP.add(it.key);
                toast("🐢 هالسيرفر ما يقبل حلقتين مع بعض • رجعت حلقة حلقة، والواقفة أعيدها بعدين");
                break;
            }
        }
        if (!done && running < epPar() && epIdx + 1 < epQueue.size()) {   // a free lane: start finding the next one now
            epWaiting = null;
            h.postDelayed(new Runnable() { public void run() { epNext(); } }, 1500);
            return;
        }
        if (done) {
            epWaiting = null;
            if (st.equals("x")) epChipText("❌ ما نزلت • أعيدها بالأخير");
            h.postDelayed(new Runnable() { public void run() { epNext(); } }, 1500);
            return;
        }
        long m = (System.currentTimeMillis() - epWaitStart) / 60000;
        if (epQueue != null && epIdx < epQueue.size()) epChipText(running > 1 ? "⬇️ تتحمّل " + running + " حلقات مع بعض…" : "⬇️ تتحمّل الحلقة " + epQueue.get(epIdx)[2] + (m > 0 ? " (" + m + " د)" : "") + "…");
        h.postDelayed(this, 3000);
    }};

    void epDone() {
        String m = "✅ بديت تحميل " + epOk + " حلقة • التقدّم في الإشعارات.\n📂 تنحفظ بالترتيب في مجلد «" + epFolder + "» (فيديوهاتي ← 📚).\n🔁 اللي ما ينزل أعيده بروحي.";
        if (epFailed.isEmpty() && epOk > 0) { toast("📚 خلصت " + epOk + " حلقة • 📚 " + epFolder); return; }
        if (!epFailed.isEmpty()) m += "\n\n❌ ما لقيت الفيديو في (" + epFailed.size() + "):\n• " + android.text.TextUtils.join("\n• ", epFailed)
            + "\n\nافتحها وشغّلها، وبعدين 📥 «الفيديو اللي شغّال».";
        msg("📚 كل الحلقات", m);
    }

    /** 14.8 «ابي الغي اللي قاعد يحمل عشان احمل من جديد»: stop finding + every running download, drop half files and the job. */
    void epCancelAll() {
        new AlertDialog.Builder(this).setTitle("🗑️ ألغي كل التحميل؟")
            .setMessage("يوقف كل اللي يتحمّل الحين ويمسح الأجزاء اللي نزلت منه، وينسى قائمة الحلقات.\n\nالحلقات اللي خلصت تظل عندك.\nبعدها افتح صفحة المسلسل ← 📥 ← «كل الحلقات» وتبدأ من جديد.")
            .setPositiveButton("ألغِ الكل", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                int n = epCancelNow();
                toast("🗑️ لغيت " + (n > 0 ? n + " تحميل" : "التحميل") + " • تقدر تبدأ من جديد");
            }})
            .setNegativeButton("لا", null).show();
    }

    /** Stops the series job and every running download, drops their half files. Returns how many downloads it stopped. */
    int epCancelNow() {
                org.json.JSONObject j = epJob();
                epPut(null);   // first, so nothing comes back by itself
                if (epQueue != null) epStop(true);
                int n = 0;
                for (String k : new ArrayList<>(DlState.NOW.keySet())) { DlState.STOP.add(k); n++; }   // they delete their own half files
                if (j != null) try {
                    JSONArray a = j.getJSONArray("eps");
                    DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                    for (int k = 0; k < a.length(); k++) { String st = a.getJSONObject(k).optString("s", "");
                        if (st.startsWith("dm:") && dmState(st).equals("run")) { dm.remove(Long.parseLong(st.substring(3))); n++; } }
                } catch (Exception ignored) {}
                EP_RUNNING.clear(); epPre = null;
                FastDownloader.lanes(1); HlsDownloader.lanes(1);
                // half files kept for "continue" (14.3) go too
                File[] ds = vaultDir().listFiles();
                if (ds != null) for (File x : ds) { File[] in = x.isDirectory() ? x.listFiles() : new File[]{x}; if (in != null) for (File f : in) if (f.getName().startsWith(".part-")) f.delete(); }
                File tmp = getExternalCacheDir() != null ? getExternalCacheDir() : getCacheDir();
                File[] ts = tmp.listFiles(); if (ts != null) for (File f : ts) if (f.getName().startsWith("hls-")) f.delete();
                return n;
    }

    void epStatusDialog() {
        if (epQueue == null) return;
        new AlertDialog.Builder(this).setTitle("📚 تحميل الحلقات")
            .setMessage("وصلت " + (epIdx + 1) + " من " + epQueue.size() + "\nبديت تحميل: " + epOk + (epFailed.isEmpty() ? "" : "\nما لقيتها: " + epFailed.size())
                + "\n\nأنزّلها وحدة وحدة عشان السيرفر ما يزحم. تقدر تطلع من المتصفح، يكمّل بروحه.")
            .setPositiveButton("كمّل", null)
            .setNegativeButton("⏹️ وقّف", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface x, int y) { epStop(true); } })
            .setNeutralButton("🗑️ ألغِ الكل", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface x, int y) { epCancelAll(); } })
            .show();
    }

    void epStop(boolean user) {
        DlService.status(this, null, null, 0, 0);
        if (epKeep) { epKeep = false; DlService.off(this); }
        h.removeCallbacks(epTick);
        h.removeCallbacks(epWait); epWaiting = null;
        boolean was = epQueue != null;
        epQueue = null;
        if (grab != null) {
            try { grab.stopLoading(); grab.loadUrl("about:blank"); rootView.removeView(grab); grab.destroy(); } catch (Exception ignored) {}
            grab = null;
        }
        grabMedia.clear();
        if (epChip != null) epChip.setVisibility(View.GONE);
        if (customView == null && zoomMode == 0) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (user && was) {
            org.json.JSONObject j = epJob();
            if (j != null) try { j.put("paused", true); epPut(j); } catch (Exception ignored) {}
            toast("⏹️ وقّفت • اللي بدا تحميله يكمّل • تكمّل الباقي من ⋮");
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    void setupGrab(final WebView g) {
        WebSettings s = g.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(true);                 // popups go to onCreateWindow → dropped
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setAllowFileAccess(false);
        s.setBlockNetworkImage(true);                      // no pictures needed to find the video
        s.setUserAgentString(web.getSettings().getUserAgentString());
        CookieManager.getInstance().setAcceptThirdPartyCookies(g, true);
        g.addJavascriptInterface(new Object() {
            @JavascriptInterface public void media(String json, String title) {
                if ("__reset".equals(title)) { grabSrc = null; grabMedia.clear(); return; }
                if ("__srvused".equals(title)) { try { String x = new JSONArray(json).getString(0).substring(4); epSrvUsed = x.isEmpty() ? null : x; } catch (Exception ignored) {} return; }   // switched to his server: forget the default one's video
                try {
                    JSONArray a = new JSONArray(json);
                    for (int k = 0; k < a.length(); k++) {
                        String u = a.getString(k);
                        if (u == null || !u.startsWith("http")) continue;
                        if ("__src".equals(title)) { if (!adLike(u)) grabSrc = u; } else grabMedia.add(u);
                    }
                } catch (Exception ignored) {}
            }
            @JavascriptInterface public void frame(String u) { if (u != null && u.startsWith("http")) frameSet.add(noFrag(u)); }
            @JavascriptInterface public void video(boolean has) {}
            @JavascriptInterface public void wall() {}
            @JavascriptInterface public void skipped() {}
            @JavascriptInterface public void orient(boolean big) {}
            @JavascriptInterface public void sb(String id) {}
            @JavascriptInterface public String bright(float d) { return ""; }
            @JavascriptInterface public String vol(float d) { return ""; }
            @JavascriptInterface public String home() { return "{}"; }
            @JavascriptInterface public void homeAct(String what, String arg) {}
            @JavascriptInterface public void zapped(String host, String sel) {}
        }, "MB");
        g.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String u, Bitmap f) { inject(v); }
            @Override public void onPageFinished(WebView v, String u) { inject(v); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (!r.isForMainFrame()) return false;
                if (!u.startsWith("http")) return true;
                String hst = r.getUrl().getHost();
                return hst == null || blockedHost(hst) || (!r.isRedirect() && !site(hst).equals(grabSite));   // stay on the series' site
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String host = u.getHost();
                String p = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
                if (host != null && !r.isForMainFrame()) {
                    int c = Rules.check(host);
                    if (c == Rules.BLOCK_LIST || c == Rules.BLOCK_CUSTOM) return stub(u, r);
                    if (Filters.shouldBlock(u.toString(), host, grabSite, reqType(r, p))) return stub(u, r);
                    if ("GET".equals(r.getMethod())) {
                        Map<String, String> rh = r.getRequestHeaders();
                        FastDownloader.note(u.toString(), rh);
                        String acc = rh == null ? null : rh.get("Accept");
                        if (acc == null && rh != null) acc = rh.get("accept");
                        if (acc != null && acc.startsWith("text/html")) FastDownloader.noteFrame(u.toString());
                        if (((acc != null && acc.startsWith("text/html")) || frameSet.contains(noFrag(u.toString()))) && !skipFrame(u.toString())) {
                            WebResourceResponse fr = frame(u.toString(), rh);
                            if (fr != null) return fr;
                        }
                    }
                }
                if (p.endsWith(".mp4") || p.endsWith(".webm") || p.endsWith(".m3u8") || p.endsWith(".mkv") || p.endsWith(".mov")) grabMedia.add(u.toString());
                return null;
            }
        });
        g.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, android.os.Message msg) { return false; }
            @Override public void onPermissionRequest(PermissionRequest req) { req.deny(); }
            @Override public boolean onJsAlert(WebView v, String u, String m, JsResult r) { r.confirm(); return true; }
            @Override public boolean onJsConfirm(WebView v, String u, String m, JsResult r) { r.cancel(); return true; }
            @Override public boolean onJsPrompt(WebView v, String u, String m, String d, JsPromptResult r) { r.cancel(); return true; }
            @Override public void onProgressChanged(WebView v, int pr) { if (pr > 30) inject(v); }
        });
        g.setDownloadListener(new DownloadListener() {
            public void onDownloadStart(String u, String ua, String cd, String mime, long len) {
                String l = (u + " " + mime + " " + cd).toLowerCase(Locale.ROOT);
                if (l.contains("video/") || l.matches(".*\\.(mp4|mkv|webm)([?\\s\"].*)?$")) grabMedia.add(u);
            }
        });
    }

    // ---------- cast ----------
    void castDialog() {
        final List<String[]> l = mediaList();
        List<String> items = new ArrayList<>();
        items.add("📺 اعرض شاشة التلفون على التلفزيون (Smart View / Cast)");
        if (!l.isEmpty()) items.add("▶️ أرسل الفيديو لبرنامج يدعم Chromecast");
        items.add("❓ طريقة العرض");
        final String[] arr = items.toArray(new String[0]);
        new AlertDialog.Builder(BrowserActivity.this).setTitle("📺 التلفزيون").setItems(arr, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
            String it = arr[w];
            if (it.startsWith("📺")) screenCast();
            else if (it.startsWith("▶️")) openExternal(l.get(0)[0]);
            else msg("📺 طريقة العرض",
                    "1. خل التلفون والتلفزيون على نفس الواي فاي.\n" +
                    "2. اضغط «اعرض شاشة التلفون» واختار التلفزيون.\n" +
                    "   (في سامسونج: نزّل لوحة الإشعارات واضغط Smart View)\n" +
                    "3. شغّل الفيديو واضغط ⛶ ← وضع السينما عشان يملا شاشة التلفزيون.\n\n" +
                    "إذا التلفزيون Chromecast أو Google TV: اختار «أرسل الفيديو» وافتحه ببرنامج مثل Web Video Caster.");
        }}).show();
    }

    void screenCast() {
        String[] actions = {"android.settings.CAST_SETTINGS", "android.settings.WIFI_DISPLAY_SETTINGS"};
        for (String a : actions) {
            try { startActivity(new Intent(a)); toast("اختار التلفزيون من القائمة"); return; } catch (Exception ignored) {}
        }
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage("com.samsung.android.smartmirroring");
            if (i != null) { startActivity(i); return; }
        } catch (Exception ignored) {}
        msg("📺", "نزّل لوحة الإشعارات من فوق، واضغط Smart View أو «بث الشاشة» واختار التلفزيون.");
    }

    // ---------- menu ----------
    void menuDialog() {
        final String cur = web.getUrl() == null ? "" : web.getUrl();
        final boolean bm = cur.startsWith("http") && bmIndex(cur) >= 0;
        final List<String> items = new ArrayList<>(Arrays.asList(
            bm ? "☆ شيل من المفضلة" : "⭐ أضف للمفضلة",
            "⭐ المفضلة",
            "🕘 السجل",
            "⧉ التبويبات",
            "🕶️ تبويب خفي",
            "available".equals(Updater.state) ? "⬆️ حدّث مانع لـ " + Updater.latestName : "",
            "📂 فيديوهاتي (التحميلات)",
            "📥 التحميلات الحين",
            lastWatching() != null ? "⏯️ كمّل المشاهدة" : "",
            "⚡ سرعة الفيديو",
            "⛶ تكبير الفيديو",
            "📺 على التلفزيون",
            vlcHere() ? "🎬 شغّل فيديوهاتي بـVLC: " + (getSharedPreferences("b", 0).getBoolean("vlcall", false) ? "شغّال ✅" : "طافي (مشغّل مانع)") : "",
            "🔒 الخزنة (فيديوهات مخفية)",
            "⚡ التحميل السريع (8 اتصالات): " + (getSharedPreferences("b", 0).getBoolean("fast", true) ? "شغّال ✅" : "طافي"),
            "📚 كل الحلقات: " + epPar() + (epPar() == 1 ? " حلقة بالمرة" : " حلقات مع بعض"),
            "🔍 ابحث في الصفحة",
            "🌐 ترجم الصفحة للعربي",
            "🌙 الوضع الليلي للمواقع: " + (darkOn() ? "شغّال ✅" : "طافي"),
            "⏲️ مؤقت النوم" + (sleepAtEnd || sleepAt > 0 ? " ✅" : ""),
            "⏭️ تخطّي المقدمة لهالموقع" + (introFor(pageHost) > 0 ? " (" + tfmt(introFor(pageHost)) + ")" : ""),
            "👆👆 ضغطتين على الفيديو (⏪10 / ⏯ / ⏩10): " + (getSharedPreferences("b", 0).getBoolean("dtap", true) ? "شغّال ✅" : "طافي"),
            "👉 التقديم بالسحب يمين ويسار: " + (getSharedPreferences("b", 0).getBoolean("gest", false) ? "شغّال ✅" : "طافي"),
            "⏭️ الحلقة الجاية",
            epQueue != null ? "📚 تحميل الحلقات شغّال (" + (epIdx + 1) + "/" + epQueue.size() + ") — وقّفه" : "📚 نزّل كل الحلقات دفعة وحدة",
            epJob() != null && epQueue == null ? "🔁 كمّل الحلقات اللي ما نزلت (" + epJob().optString("f") + ")" : "",
            "▶️ الحلقة الجاية تبدا بروحها: " + (getSharedPreferences("b", 0).getBoolean("autonext", true) ? "شغّال ✅" : "طافي"),
"🚫 اخفي Shorts و Reels (يوتيوب وانستقرام): " + (getSharedPreferences("b", 0).getBoolean("nosh", false) ? "مخفية ✅" : "طافي"),
            "🎬 قفز إعلانات اليوتيوبرز داخل الفيديو: " + (getSharedPreferences("b", 0).getBoolean("sb", true) ? "شغّال ✅" : "طافي"),
            "🧹 امسح السجل لما أسكّر المتصفح: " + (wipeOn() ? "شغّال ✅" : "طافي"),
            "📥 احفظ الصفحة تقراها بدون نت",
            "📚 الصفحات المحفوظة",
            "🧩 كود خاص لهالموقع (CSS / JS)" + (hasSiteCode(pageHost) ? " ✅" : ""),
            "🖨️ احفظ الصفحة PDF",
            "📌 حط الموقع على شاشة التلفون",
            "📖 وضع القراءة",
            speaking ? "⏹️ وقّف القراءة بصوت" : "🔊 اقرا الصفحة بصوت",
            "🔎 محرك البحث",
            "🖼️ توفير البيانات (بدون صور): " + (noImg() ? "شغّال ✅" : "طافي"),
            "🖼️ نافذة صغيرة (الفيديو فوق البرامج)",
            "🎧 الصوت بالخلفية: " + (bgOn() ? "شغّال ✅" : "طافي"),
            "🖼️ نافذة صغيرة تلقائية لما تطلع: " + (pipOn() ? "شغّالة ✅" : "طافية"),
            isStealth() ? "🛡️ رجّع المنع العادي لهالموقع" : "🥷 الوضع الخفي لهالموقع (إذا قال طفّ المانع)",
            "🔞 اسمح بأفلام ومحتوى +18: " + (Adult.on(this) ? "شغّال ✅" : "طافي"),
            "🔐 اطلب البصمة لما أفتح المتصفح: " + (getSharedPreferences("b", 0).getBoolean("lock", false) ? "شغّال ✅" : "طافي"),
            "🙈 فلتر المحتوى (الرقص وغيره)",
            "🔄 تحديث", "📤 شارك الرابط", "🔗 انسخ الرابط",
            desktop ? "📱 وضع الجوال" : "🖥️ وضع الكمبيوتر",
            "🔠 حجم الخط", "🌍 افتح في متصفح ثاني", "🛡️ المانع والإعدادات", "📤 شارك مانع مع غيرك", "🐞 بلّغ عن مشكلة", "🧹 امسح الكوكيز والكاش"));
        items.removeAll(Collections.singleton(""));
        menuSheet(items, menuSettingsNext);
        menuSettingsNext = false;
    }

    boolean menuSettingsNext;

    void menuDo(String it) {
            final String cur = web.getUrl() == null ? "" : web.getUrl();
            android.content.SharedPreferences bp = getSharedPreferences("b", 0);
            if (it.startsWith("🔐")) {
                final boolean on = !getSharedPreferences("b", 0).getBoolean("lock", false);
                Runnable go = new Runnable() { public void run() {
                    getSharedPreferences("b", 0).edit().putBoolean("lock", on).apply();
                    toast(on ? "🔐 المتصفح يطلب البصمة لما تفتحه" : "🔓 المتصفح ينفتح على طول • الخزنة تظل مقفولة");
                }};
                if (on && !PinLock.has(this)) vaultGate(go);           // make a PIN first
                else if (!on && PinLock.has(this)) PinLock.ask(this, "شيل قفل المتصفح", go, true);   // only he can switch it off
                else go.run();
                return;
            }
            if (it.startsWith("🔞")) {
                boolean on = !Adult.on(this);
                Adult.set(this, on);
                toast(on ? "🔞 انسمح • البحث الآمن والفلاتر طافية" : "🛡️ رجعت الحماية مثل ما كانت");
                h.postDelayed(new Runnable() { public void run() { try { web.reload(); } catch (Exception ignored) {} } }, 2500);
                return;
            }
            if (it.startsWith("🐞")) { report(); return; }
            if (it.startsWith("⬆️ حدّث")) { updateNow(); return; }
            if (it.startsWith("📥 التحميلات")) { downloadsNow(); return; }
            if (it.startsWith("⏯️ كمّل")) { continueWatching(true); return; }
            if (it.startsWith("⚡ سرعة")) { speedDialog(); return; }
            if (it.startsWith("⛶")) { zoomDialog(); return; }
            if (it.startsWith("📺")) { castDialog(); return; }
            if (it.startsWith("⭐ أضف") || it.startsWith("☆")) toggleBookmark();
            else if (it.startsWith("⭐ المفضلة")) bookmarksDialog(false);
            else if (it.startsWith("🕘")) historyDialog();
            else if (it.startsWith("⧉")) tabsDialog();
            else if (it.startsWith("🕶️")) newIncognito();
            else if (it.startsWith("🔍")) openFind();
            else if (it.startsWith("🌐 ترجم")) { if (cur.startsWith("http")) web.loadUrl("https://translate.google.com/translate?sl=auto&tl=ar&u=" + Uri.encode(cur)); else toast("افتح موقع أول"); }
            else if (it.startsWith("🌙")) { bp.edit().putBoolean("dark", !darkOn()).apply(); toast(darkOn() ? "🌙 الوضع الليلي شغّال" : "انطفى الوضع الليلي"); for (Tab t : tabs) if (t.view != null) t.view.reload(); }
            else if (it.startsWith("⏲️")) sleepDialog();
            else if (it.startsWith("⏭️ تخطّي")) introDialog();
            else if (it.startsWith("🚫 اخفي")) { boolean on = !bp.getBoolean("nosh", false); bp.edit().putBoolean("nosh", on).apply(); toast(on ? "🚫 انخفت الشورتس والريلز" : "رجعت الشورتس والريلز"); for (Tab t : tabs) if (t.view != null) t.view.reload(); }
            else if (it.startsWith("🎬 قفز")) { boolean on = !bp.getBoolean("sb", true); bp.edit().putBoolean("sb", on).apply(); toast(on ? "🎬 بيقفز فقرات الإعلان اللي يقولها اليوتيوبر" : "انطفى قفز إعلانات اليوتيوبرز");
                for (Tab t : tabs) if (t.view != null) t.view.evaluateJavascript("window.__sb=" + on, null); }
            else if (it.startsWith("👆👆")) { boolean on = !bp.getBoolean("dtap", true); bp.edit().putBoolean("dtap", on).apply(); toast(on ? "👆👆 الضغطتين شغّالة" : "انطفت الضغطتين");
                for (Tab t : tabs) if (t.view != null) t.view.evaluateJavascript("window.__dtap=" + on + ";window.__cmd&&__cmd('dtap'," + on + ")", null); }
            else if (it.startsWith("👉")) { boolean on = !bp.getBoolean("gest", false); bp.edit().putBoolean("gest", on).apply(); toast(on ? "👉 التقديم بالسحب شغّال" : "انطفى التقديم بالسحب"); for (Tab t : tabs) if (t.view != null) t.view.evaluateJavascript("window.__gest=" + on + ";window.__cmd&&__cmd('gest'," + on + ")", null); }
            else if (it.startsWith("📚 تحميل الحلقات")) epStop(true);
            else if (it.startsWith("📚 نزّل كل")) allEpisodes();
            else if (it.startsWith("🔁 كمّل الحلقات")) epResume(true);
            else if (it.startsWith("⏭️ الحلقة")) web.evaluateJavascript("window.__cmd?__cmd('nextep',0):0", new ValueCallback<String>() { public void onReceiveValue(String v) { if (!"1".equals(v)) toast("ما لقيت الحلقة الجاية في هالصفحة"); } });
            else if (it.startsWith("▶️ الحلقة")) { boolean on = !bp.getBoolean("autonext", true); bp.edit().putBoolean("autonext", on).apply(); toast(on ? "▶️ لما تخلص الحلقة تبدا اللي بعدها" : "انطفى التشغيل التلقائي"); }
            else if (it.startsWith("🧹 امسح السجل")) { bp.edit().putBoolean("wipe", !wipeOn()).apply(); toast(wipeOn() ? "🧹 بيمسح السجل والكوكيز كل ما تسكّر المتصفح" : "انطفى المسح التلقائي"); }
            else if (it.startsWith("📌")) pinSite();
            else if (it.startsWith("📥 احفظ")) savePage();
            else if (it.startsWith("📚")) savedDialog();
            else if (it.startsWith("🧩")) siteCodeDialog();
            else if (it.startsWith("📖")) web.evaluateJavascript("window.__cmd?__cmd('reader',1):0", new ValueCallback<String>() { public void onReceiveValue(String v) { if (!"1".equals(v)) toast("ما لقيت مقال في هالصفحة"); } });
            else if (it.startsWith("🔊") || it.startsWith("⏹️")) readAloud();
            else if (it.startsWith("🔎")) engineDialog();
            else if (it.startsWith("🖼️ توفير")) {
                bp.edit().putBoolean("noimg", !noImg()).apply();
                for (Tab t : tabs) if (t.view != null) { t.view.getSettings().setBlockNetworkImage(noImg()); t.view.reload(); }
                toast(noImg() ? "🖼️ الصور طافية • توفر بيانات" : "رجعت الصور");
            }
            else if (it.startsWith("🖨️")) {
                try {
                    android.print.PrintManager pm = (android.print.PrintManager) getSystemService(Context.PRINT_SERVICE);
                    String jn = web.getTitle() == null ? "Mane3" : web.getTitle();
                    pm.print(jn, web.createPrintDocumentAdapter(jn), null);
                    toast("اختار «حفظ كـ PDF» فوق");
                } catch (Exception e) { toast("ما قدرت"); }
            }
            else if (it.startsWith("🖼️ نافذة صغيرة (")) { if (playing || customView != null || zoomMode > 0) enterPip(); else toast("شغّل الفيديو أول"); }
            else if (it.startsWith("🎧")) { bp.edit().putBoolean("bg", !bgOn()).apply(); toast(bgOn() ? "🎧 الصوت يكمّل لما تطلع" : "الصوت يوقف لما تطلع"); web.reload(); }
            else if (it.startsWith("🖼️ نافذة صغيرة تلقائية")) { bp.edit().putBoolean("pip", !pipOn()).apply(); toast(pipOn() ? "🖼️ إذا طلعت والفيديو شغّال يصير نافذة صغيرة" : "انطفت النافذة التلقائية"); }
            else if (it.startsWith("🥷") || it.startsWith("🛡️ رجّع")) toggleStealth();
            else if (it.startsWith("🙈")) wordFilterDialog();
            else if (it.startsWith("🔄")) web.reload();
            else if (it.startsWith("📤 شارك الرابط")) share(Clean.url(cur));
            else if (it.startsWith("🔗")) copy(Clean.url(cur));
            else if (it.startsWith("📱") || it.startsWith("🖥️")) {
                desktop = !desktop;
                if (!pageHost.isEmpty()) bp.edit().putBoolean("desk:" + pageHost, desktop).apply();
                web.getSettings().setUserAgentString(desktop ? DESKTOP_UA : defaultUA); web.reload();
                toast(desktop ? "🖥️ وضع الكمبيوتر لـ " + pageHost + " (ينحفظ)" : "📱 وضع الجوال");
            }
            else if (it.startsWith("🔠")) textSizeDialog();
            else if (it.startsWith("📂")) openDownloads();
            else if (it.startsWith("🎬 شغّل فيديوهاتي بـVLC")) { boolean v = !getSharedPreferences("b", 0).getBoolean("vlcall", false); getSharedPreferences("b", 0).edit().putBoolean("vlcall", v).apply(); toast(v ? "🎬 فيديوهاتي تنفتح بـVLC" : "▶️ فيديوهاتي تنفتح بمشغّل مانع"); }
            else if (it.startsWith("🔒 الخزنة")) openVault();
            else if (it.startsWith("📚 كل الحلقات: ")) {
                final String[] ch = {"1 — حلقة حلقة (أخف على السيرفر)", "2 — حلقتين مع بعض (أسرع) ⭐", "3 — ثلاث مع بعض (إذا النت قوي)"};
                new AlertDialog.Builder(this).setTitle("📚 كم حلقة تنزل مع بعض؟").setSingleChoiceItems(ch, epPar() - 1, new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                    getSharedPreferences("b", 0).edit().putInt("eppar", w + 1).apply();
                    if (epQueue != null) { FastDownloader.lanes(w + 1); HlsDownloader.lanes(w + 1); }
                    toast("📚 " + (w + 1) + (w == 0 ? " حلقة بالمرة" : " حلقات مع بعض")); d.dismiss();
                }}).show();
            }
            else if (it.startsWith("⚡ التحميل السريع")) { boolean f = !getSharedPreferences("b", 0).getBoolean("fast", true); getSharedPreferences("b", 0).edit().putBoolean("fast", f).apply(); toast(f ? "⚡ التحميل السريع شغّال" : "التحميل العادي"); }
            else if (it.startsWith("🌍")) { try { startActivity(Intent.createChooser(new Intent(Intent.ACTION_VIEW, Uri.parse(cur)), "افتح في…")); } catch (Exception ignored) {} }
            else if (it.startsWith("📤 شارك مانع")) startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                "🛡️ جرّب «مانع»: يمنع الدعايات من الألعاب والبرامج والمواقع، وفيه متصفح بدون دعايات.\n\n📥 حمّله من هني:\nhttps://github.com/ahmadq814111998-stack/adblock/raw/main/updates/Mane3.apk"), "شارك مانع"));
            else if (it.startsWith("🛡️ المانع")) startActivity(new Intent(BrowserActivity.this, MainActivity.class));
            else if (it.startsWith("🧹")) {
                web.clearCache(true);
                CookieManager.getInstance().removeAllCookies(null);
                WebStorage.getInstance().deleteAllData();
                toast("انمسح");
            }
    }

    // ---------- ⋮ as a tidy bottom sheet: quick buttons + page actions; switches live in ⚙️ إعدادات المتصفح ----------
    static final String[][] QUICK = {
        {"⭐ أضف", "⭐", "أضف للمفضلة"}, {"☆", "☆", "شيل مفضلة"}, {"⭐ المفضلة", "📑", "المفضلة"}, {"🕘", "🕘", "السجل"},
        {"⧉", "⧉", "التبويبات"}, {"🕶️", "🕶️", "تبويب خفي"}, {"📂", "📂", "فيديوهاتي"}, {"🔒 الخزنة", "🔒", "الخزنة"},
        {"📚 نزّل كل", "📚", "كل الحلقات"}, {"📚 تحميل الحلقات", "⏹️", "وقّف الحلقات"}, {"🔁 كمّل الحلقات", "🔁", "كمّل الحلقات"},
        {"⏭️ الحلقة الجاية", "⏭️", "الحلقة الجاية"}, {"🔍", "🔍", "ابحث"}, {"🔄", "🔄", "تحديث"}, {"📤 شارك الرابط", "📤", "شارك"},
        {"🔗", "🔗", "انسخ الرابط"}, {"🌐 ترجم", "🌐", "ترجم"}, {"📖", "📖", "قراءة"}, {"🖼️ نافذة صغيرة (", "🖼️", "نافذة صغيرة"},
        {"🔊", "🔊", "اقرا بصوت"}, {"⏹️ وقّف القراءة", "⏹️", "وقّف القراءة"},
        {"⬆️ حدّث", "⬆️", "حدّث مانع"}, {"⏯️ كمّل", "⏯️", "كمّل المشاهدة"}, {"📥 التحميلات", "📥", "التحميلات"}, {"⚡ سرعة", "⚡", "سرعة الفيديو"}, {"⛶", "⛶", "تكبير الفيديو"}, {"📺", "📺", "على التلفزيون"}};

    static final String[][] SETTINGS = {
        {"🎬 الفيديو", "👆👆", "👉", "▶️ الحلقة", "🎬 قفز", "⏭️ تخطّي", "⏲️", "🎧", "🖼️ نافذة صغيرة تلقائية", "🚫 اخفي", "🎬 شغّل فيديوهاتي"},
        {"📥 التحميل", "⚡"},
        {"🎨 الشكل", "🌙", "🖼️ توفير", "🔠", "📱", "🖥️"},
        {"🛡️ الخصوصية والمواقع", "🔐", "🔞", "🧹 امسح السجل", "🥷", "🛡️ رجّع", "🙈", "🧩", "🔎"}};

    static String quickKey(String it) { for (String[] q : QUICK) if (it.startsWith(q[0])) return q[0]; return null; }

    static int settingsGroup(String it) {
        for (int g = 0; g < SETTINGS.length; g++) for (int k = 1; k < SETTINGS[g].length; k++) if (it.startsWith(SETTINGS[g][k])) return g;
        return -1;
    }

    android.graphics.drawable.GradientDrawable round(int color, int r) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color); g.setCornerRadius(px(r)); return g;
    }

    TextView sheetHead(LinearLayout box, String t) {
        TextView h = new TextView(this);
        h.setText(t); h.setTextColor(Color.parseColor("#7DD3FC")); h.setTextSize(13); h.setTypeface(null, android.graphics.Typeface.BOLD);
        h.setPadding(px(14), px(14), px(14), px(6));
        box.addView(h);
        return h;
    }

    /** One row: title + (for switches) a شغّال/طافي pill. */
    void sheetRow(LinearLayout box, final String it, final android.app.Dialog dg, final boolean reopenSettings) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(14), px(12), px(14), px(12));
        r.setBackground(round(Color.parseColor("#162236"), 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(px(10), px(3), px(10), px(3));
        String title = it, state = null;
        int i = it.lastIndexOf(": ");
        if (i > 0 && (it.endsWith("✅") || it.contains("طافي") || it.contains("طافية"))) { title = it.substring(0, i); state = it.substring(i + 2); }
        TextView t = new TextView(this);
        t.setText(title); t.setTextColor(Color.WHITE); t.setTextSize(15);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (state != null) {
            boolean on = state.contains("✅");
            TextView pill = new TextView(this);
            pill.setText(on ? "شغّال" : "طافي"); pill.setTextSize(12); pill.setTypeface(null, android.graphics.Typeface.BOLD);
            pill.setTextColor(on ? Color.WHITE : Color.parseColor("#94A3B8"));
            pill.setPadding(px(12), px(4), px(12), px(4));
            pill.setBackground(round(Color.parseColor(on ? "#16A34A" : "#334155"), 20));
            r.addView(pill);
        }
        final boolean toggle = state != null;
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            dg.dismiss();
            menuDo(it);
            if (toggle && reopenSettings) { menuSettingsNext = true; h.postDelayed(new Runnable() { public void run() { menuDialog(); } }, 250); }
        }});
        box.addView(r, lp);
    }

    android.app.Dialog sheetDialog(View content) {
        final android.app.Dialog dg = new android.app.Dialog(this);
        dg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.parseColor("#0E1729"));
        float r = px(22); bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sv.setBackground(bg);
        dg.setContentView(sv);
        android.view.Window w = dg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(-1, -2);
            w.getAttributes().windowAnimations = android.R.style.Animation_InputMethod;
        }
        return dg;
    }

    void menuSheet(final List<String> items, boolean settings) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, px(8), 0, px(18));
        final android.app.Dialog dg = sheetDialog(box);
        TextView grip = new TextView(this);
        grip.setBackground(round(Color.parseColor("#334155"), 3));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(px(42), px(5)); gl.gravity = Gravity.CENTER_HORIZONTAL; gl.setMargins(0, px(4), 0, px(8));
        box.addView(grip, gl);
        if (settings) {
            TextView back = sheetHead(box, "→ رجوع");
            back.setTextColor(Color.parseColor("#94A3B8"));
            back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dg.dismiss(); menuDialog(); } });
            TextView ttl = new TextView(this);
            ttl.setText("⚙️ إعدادات المتصفح"); ttl.setTextColor(Color.WHITE); ttl.setTextSize(19); ttl.setTypeface(null, android.graphics.Typeface.BOLD);
            ttl.setPadding(px(14), 0, px(14), px(4));
            box.addView(ttl);
            for (int g = 0; g < SETTINGS.length; g++) {
                boolean head = false;
                for (String it : items) if (settingsGroup(it) == g) {
                    if (!head) { sheetHead(box, SETTINGS[g][0]); head = true; }
                    sheetRow(box, it, dg, true);
                }
            }
            dg.show();
            return;
        }
        // title: the site
        TextView site = new TextView(this);
        site.setText(pageHost.isEmpty() ? "🛡️ متصفح مانع" : "🌐 " + pageHost);
        site.setTextColor(Color.parseColor("#CBD5E1")); site.setTextSize(14); site.setGravity(Gravity.CENTER);
        site.setPadding(px(14), 0, px(14), px(6));
        box.addView(site);
        // quick grid, 4 a row
        List<String> quick = new ArrayList<>();
        for (String it : items) if (quickKey(it) != null) quick.add(it);
        LinearLayout row = null;
        for (int k = 0; k < quick.size(); k++) {
            if (k % 4 == 0) { row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setPadding(px(6), 0, px(6), 0); box.addView(row); }
            final String it = quick.get(k);
            String[] q = null; for (String[] x : QUICK) if (it.startsWith(x[0])) { q = x; break; }
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER);
            cell.setPadding(px(4), px(10), px(4), px(10));
            cell.setBackground(round(Color.parseColor("#162236"), 14));
            TextView ic = new TextView(this); ic.setText(q[1]); ic.setTextSize(22); ic.setGravity(Gravity.CENTER);
            TextView lb = new TextView(this); lb.setText(q[2]); lb.setTextSize(11.5f); lb.setTextColor(Color.parseColor("#CBD5E1")); lb.setGravity(Gravity.CENTER); lb.setMaxLines(1);
            cell.addView(ic); cell.addView(lb);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1); cl.setMargins(px(4), px(4), px(4), px(4));
            row.addView(cell, cl);
            cell.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dg.dismiss(); menuDo(it); } });
        }
        if (row != null) for (int k = quick.size() % 4; k > 0 && k < 4; k++) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        // settings entry
        sheetHead(box, "⚙️ الإعدادات");
        LinearLayout set = new LinearLayout(this);
        set.setOrientation(LinearLayout.HORIZONTAL); set.setGravity(Gravity.CENTER_VERTICAL);
        set.setPadding(px(14), px(14), px(14), px(14));
        set.setBackground(round(Color.parseColor("#0C4A6E"), 12));
        TextView st = new TextView(this); st.setText("⚙️ إعدادات المتصفح  (الفيديو، التحميل، الشكل، الخصوصية)"); st.setTextColor(Color.WHITE); st.setTextSize(15);
        set.addView(st, new LinearLayout.LayoutParams(0, -2, 1));
        TextView ar = new TextView(this); ar.setText("‹"); ar.setTextColor(Color.parseColor("#7DD3FC")); ar.setTextSize(20); set.addView(ar);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2); sl.setMargins(px(10), px(3), px(10), px(3));
        box.addView(set, sl);
        set.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dg.dismiss(); menuSettingsNext = true; menuDialog(); } });
        boolean head = false;
        for (String it : items) if (quickKey(it) == null && settingsGroup(it) < 0 && !it.startsWith("🛡️ المانع") && !it.startsWith("📤 شارك مانع") && !it.startsWith("🧹 امسح الكوكيز") && !it.startsWith("🐞")) {
            if (!head) { sheetHead(box, "📄 هالصفحة"); head = true; }
            sheetRow(box, it, dg, false);
        }
        sheetHead(box, "🛡️ مانع");
        for (String it : items) if (it.startsWith("🛡️ المانع") || it.startsWith("📤 شارك مانع") || it.startsWith("🐞") || it.startsWith("🧹 امسح الكوكيز")) sheetRow(box, it, dg, false);
        dg.show();
    }

    // ---------- 🎣 look-alike sites (fake KNET / bank / gov pages) ----------
    final Set<String> phishShown = new HashSet<>();
    void phishGuard(final WebView v, final String u) {
        try {
            final String h = Phish.host(u);
            if (h.isEmpty() || phishShown.contains(h) || getSharedPreferences("b", 0).getStringSet("phishOk", new HashSet<String>()).contains(h)) return;
            Phish.Result r = Phish.check(u, false);
            if (r.level != Phish.BAD || r.brand == null) return;
            phishShown.add(h);
            v.stopLoading();
            new AlertDialog.Builder(this).setTitle("⛔ انتبه: موقع نصب على الأغلب").setMessage(Phish.summary(r)).setCancelable(false)
                .setPositiveButton("↩️ ارجع", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                    if (v.canGoBack()) v.goBack(); else v.loadUrl("about:blank");
                }})
                .setNeutralButton("🚫 امنعه", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                    String dm = Rules.clean(h);
                    if (dm != null) { Set<String> s2 = Rules.getSet(BrowserActivity.this, "block"); s2.add(dm); Rules.putSet(BrowserActivity.this, "block", s2); }
                    if (v.canGoBack()) v.goBack(); else v.loadUrl("about:blank");
                    toast("🚫 انمنع " + h);
                }})
                .setNegativeButton("كمّل على مسؤوليتي", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                    android.content.SharedPreferences bp = getSharedPreferences("b", 0);
                    Set<String> ok = new HashSet<>(bp.getStringSet("phishOk", new HashSet<String>())); ok.add(h);
                    bp.edit().putStringSet("phishOk", ok).apply();
                    v.loadUrl(u);
                }}).show();
        } catch (Exception ignored) {}
    }

    // ---------- 📥 pages saved for reading offline ----------
    java.io.File savedDir() { java.io.File d = new java.io.File(getFilesDir(), "saved"); d.mkdirs(); return d; }

    void savePage() {
        final String u = web.getUrl();
        if (u == null || !u.startsWith("http")) { toast("افتح موقع أول"); return; }
        final String t = web.getTitle() == null || web.getTitle().isEmpty() ? u : web.getTitle();
        final java.io.File f = new java.io.File(savedDir(), System.currentTimeMillis() + ".mht");
        web.saveWebArchive(f.getAbsolutePath(), false, new ValueCallback<String>() { public void onReceiveValue(String path) {
            if (path == null || !f.exists() || f.length() < 100) { toast("ما قدرت أحفظها"); return; }
            try {
                JSONArray a = jarr("saved"), out = new JSONArray();
                out.put(new org.json.JSONObject().put("f", f.getName()).put("t", t).put("u", u).put("ts", System.currentTimeMillis()).put("kb", f.length() / 1024));
                for (int i = 0; i < a.length() && out.length() < 100; i++) out.put(a.get(i));
                getSharedPreferences("b", 0).edit().putString("saved", out.toString()).apply();
                toast("📥 انحفظت • تلقاها في «📚 الصفحات المحفوظة»");
            } catch (Exception e) { toast("ما قدرت أحفظها"); }
        }});
    }

    void savedDialog() {
        final JSONArray a = jarr("saved");
        if (a.length() == 0) { msg("📚 الصفحات المحفوظة", "ما في شي محفوظ.\n\nافتح أي صفحة ومن ⋮ اختار «📥 احفظ الصفحة تقراها بدون نت». تفتحها بعدين حتى لو ما عندك نت."); return; }
        String[] items = new String[a.length()];
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.optJSONObject(i);
            items[i] = o.optString("t") + "\n" + baseHost(Uri.parse(o.optString("u")).getHost()) + " • " + android.text.format.DateFormat.format("d/M", o.optLong("ts")) + " • " + o.optLong("kb") + " KB";
        }
        new AlertDialog.Builder(this).setTitle("📚 الصفحات المحفوظة (" + a.length() + ")").setItems(items, new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, final int w) {
            final org.json.JSONObject o = a.optJSONObject(w);
            new AlertDialog.Builder(BrowserActivity.this).setTitle(o.optString("t")).setItems(new String[]{"📖 افتحها (بدون نت)", "🌐 افتح النسخة الأونلاين", "🗑️ امسحها"}, new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d2, int k) {
                java.io.File f = new java.io.File(savedDir(), o.optString("f"));
                if (k == 0) {
                    if (!f.exists()) { toast("الملف مو موجود"); return; }
                    web.getSettings().setAllowFileAccess(true);
                    web.loadUrl(Uri.fromFile(f).toString());
                } else if (k == 1) web.loadUrl(o.optString("u"));
                else {
                    f.delete();
                    JSONArray out = new JSONArray();
                    for (int i = 0; i < a.length(); i++) if (i != w) try { out.put(a.get(i)); } catch (Exception ignored) {}
                    getSharedPreferences("b", 0).edit().putString("saved", out.toString()).apply();
                    toast("انمسحت");
                }
            }}).show();
        }}).show();
    }

    // ---------- 🧩 your own CSS / JS per site ----------
    boolean hasSiteCode(String h) {
        if (h == null || h.isEmpty()) return false;
        android.content.SharedPreferences sp = getSharedPreferences("site", 0);
        return !sp.getString("css:" + h, "").isEmpty() || !sp.getString("js:" + h, "").isEmpty();
    }

    String siteCode(String h) {
        if (h == null || h.isEmpty()) return "";
        android.content.SharedPreferences sp = getSharedPreferences("site", 0);
        String css = sp.getString("css:" + h, ""), js = sp.getString("js:" + h, "");
        StringBuilder b = new StringBuilder();
        if (!css.isEmpty()) b.append(";(function(){try{var s=document.createElement('style');s.id='__mcss';s.textContent=").append(org.json.JSONObject.quote(css))
            .append(";(document.head||document.documentElement).appendChild(s)}catch(e){}})();");
        if (!js.isEmpty()) b.append(";(function(){var r=function(){try{(0,eval)(").append(org.json.JSONObject.quote(js))
            .append(")}catch(e){console.log('mane3 site js: '+e)}};if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',r);else r()})();");
        return b.toString();
    }

    void siteCodeDialog() {
        final String h = pageHost;
        if (h == null || h.isEmpty()) { toast("افتح موقع أول"); return; }
        final android.content.SharedPreferences sp = getSharedPreferences("site", 0);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pd = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(pd, pd / 2, pd, 0);
        TextView n1 = new TextView(this);
        n1.setText("🎨 CSS (شكل الموقع). مثال يخفي البنر:\n.banner, #ads { display:none !important }");
        final EditText css = new EditText(this);
        css.setHint("CSS"); css.setText(sp.getString("css:" + h, "")); css.setMinLines(3); css.setTextDirection(View.TEXT_DIRECTION_LTR);
        css.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        TextView n2 = new TextView(this);
        n2.setText("⚙️ JavaScript (يشتغل كل ما تفتح الموقع). حط بس كود تعرفه:");
        final EditText js = new EditText(this);
        js.setHint("JavaScript"); js.setText(sp.getString("js:" + h, "")); js.setMinLines(3); js.setTextDirection(View.TEXT_DIRECTION_LTR);
        js.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(n1); box.addView(css); box.addView(n2); box.addView(js);
        Set<String> z = getSharedPreferences("zap", 0).getStringSet("z:" + h, null);
        if (z != null && !z.isEmpty()) { TextView n3 = new TextView(this); n3.setText("\n🎯 اللي مسحته بإصبعك هني: " + z.size() + " (ترجّعهم من 🛡️)"); box.addView(n3); }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("🧩 كود خاص لـ " + h).setView(sv)
            .setPositiveButton("احفظ", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                sp.edit().putString("css:" + h, css.getText().toString().trim()).putString("js:" + h, js.getText().toString().trim()).apply();
                toast("🧩 انحفظ لـ " + h); web.reload();
            }})
            .setNeutralButton("امسحه", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                sp.edit().remove("css:" + h).remove("js:" + h).apply(); toast("انمسح"); web.reload();
            }})
            .setNegativeButton("إلغاء", null).show();
    }

    // ---------- inject our script into player iframes (they're on other sites) ----------
    static final String FRAME_PRE = "window.__frame=1;(function(){var f=function(){return{closed:false,close:function(){},focus:function(){},blur:function(){},postMessage:function(){},"
        + "document:{write:function(){},writeln:function(){},close:function(){},open:function(){}},location:{href:'',replace:function(){},assign:function(){}}}};"
        + "try{window.open=f}catch(e){}})();";

    static boolean skipFrame(String u) {
        String l = u.toLowerCase(Locale.ROOT);
        return l.contains("recaptcha") || l.contains("hcaptcha") || l.contains("challenges.cloudflare") || l.contains("turnstile")
            || l.contains("accounts.google") || l.contains("paypal") || l.contains("stripe") || l.contains("checkout")
            || l.contains("knet") || l.contains("myfatoorah") || l.contains("tap.company") || l.contains("login") || l.contains("signin")
            || l.contains("facebook.com/plugins") || l.contains("disqus");
    }

    WebResourceResponse frame(String url, Map<String, String> reqHeaders) {
        java.net.HttpURLConnection c = null;
        try {
            String cur = url;
            int code = 0;
            Map<String, List<String>> hf = null;
            for (int hop = 0; hop < 6; hop++) {
                c = (java.net.HttpURLConnection) new java.net.URL(cur).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(10000);
                c.setReadTimeout(20000);
                if (reqHeaders != null) for (Map.Entry<String, String> e : reqHeaders.entrySet()) {
                    String k = e.getKey();
                    if (k == null || k.equalsIgnoreCase("Accept-Encoding") || k.equalsIgnoreCase("Cookie")) continue;
                    c.setRequestProperty(k, e.getValue());
                }
                if (reqHeaders == null || (!reqHeaders.containsKey("Accept") && !reqHeaders.containsKey("accept")))
                    c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
                String ck = CookieManager.getInstance().getCookie(cur);
                if (ck != null) c.setRequestProperty("Cookie", ck);
                code = c.getResponseCode();
                hf = c.getHeaderFields();
                for (Map.Entry<String, List<String>> e : hf.entrySet())
                    if (e.getKey() != null && e.getKey().equalsIgnoreCase("Set-Cookie"))
                        for (String v : e.getValue()) CookieManager.getInstance().setCookie(cur, v);
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                    String loc = new java.net.URL(new java.net.URL(cur), c.getHeaderField("Location")).toString();
                    c.disconnect();
                    String lh = Uri.parse(loc).getHost();
                    if (lh != null && blockedHost(lh)) return stubHtml();
                    cur = loc;
                    continue;
                }
                break;
            }
            if (code < 200 || code >= 300) { c.disconnect(); return null; }
            String ct = c.getContentType();
            if (ct == null || !ct.toLowerCase(Locale.ROOT).contains("html")) { c.disconnect(); return null; }
            String cs = "UTF-8";
            int ci = ct.toLowerCase(Locale.ROOT).indexOf("charset=");
            if (ci >= 0) cs = ct.substring(ci + 8).replace("\"", "").split(";")[0].trim();
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            String html = bo.toString(cs);
            String tag = "<script>" + FRAME_PRE + pre(Uri.parse(cur).getHost()) + INJ + "</script>";
            if (!cur.equals(url) && !html.toLowerCase(Locale.ROOT).contains("<base")) tag = "<base href=\"" + cur.replace("\"", "%22") + "\">" + tag;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("<head[^>]*>", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(html);
            if (m.find()) html = html.substring(0, m.end()) + tag + html.substring(m.end());
            else {
                m = java.util.regex.Pattern.compile("<html[^>]*>", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(html);
                html = m.find() ? html.substring(0, m.end()) + tag + html.substring(m.end()) : tag + html;
            }
            Map<String, String> out = new HashMap<>();
            for (Map.Entry<String, List<String>> e : hf.entrySet()) {
                String k = e.getKey();
                if (k == null) continue;
                String kl = k.toLowerCase(Locale.ROOT);
                if (kl.equals("content-length") || kl.equals("content-encoding") || kl.equals("transfer-encoding") || kl.equals("set-cookie")
                    || kl.startsWith("content-security-policy") || kl.equals("content-type")) continue;
                out.put(k, android.text.TextUtils.join(", ", e.getValue()));
            }
            String reason = c.getResponseMessage();
            if (reason == null || reason.trim().isEmpty()) reason = "OK";
            return new WebResourceResponse("text/html", cs, code, reason, out, new ByteArrayInputStream(html.getBytes(cs)));
        } catch (Throwable t) {
            if (c != null) try { c.disconnect(); } catch (Throwable ignored) {}
            return null;
        }
    }

    WebResourceResponse stubHtml() {
        return new WebResourceResponse("text/html", "utf-8", new ByteArrayInputStream("<html><body></body></html>".getBytes()));
    }

    // ---------- popups & hijack redirects ----------
    static String site(String h) {
        h = baseHost(h);
        String[] p = h.split("\\.");
        if (p.length <= 2) return h;
        String sl = p[p.length - 2];
        boolean cc = p[p.length - 1].length() == 2 && (sl.equals("com") || sl.equals("net") || sl.equals("org") || sl.equals("co") || sl.equals("gov") || sl.equals("edu"));
        int keep = cc ? 3 : 2;
        StringBuilder b = new StringBuilder();
        for (int i = p.length - keep; i < p.length; i++) { if (b.length() > 0) b.append('.'); b.append(p[i]); }
        return b.toString();
    }

    boolean blockedHost(String h) {
        int c = Rules.check(h);
        return c == Rules.BLOCK_LIST || c == Rules.BLOCK_CUSTOM;
    }

    /** True if the tap the user just made was on a link to this url (or same site). */
    boolean tappedLink(String u) {
        try {
            WebView.HitTestResult h = web.getHitTestResult();
            String ex = h.getExtra();
            int t = h.getType();
            if (ex == null) return false;
            if (ex.equals(u)) return true;
            if (t == WebView.HitTestResult.SRC_ANCHOR_TYPE || t == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)
                return site(Uri.parse(ex).getHost()).equals(site(Uri.parse(u).getHost()));
        } catch (Exception ignored) {}
        return false;
    }

    static final String[] SAFE_NAV = {"accounts.google.com", "google.com", "appleid.apple.com", "apple.com", "facebook.com", "instagram.com",
        "x.com", "twitter.com", "microsoft.com", "live.com", "microsoftonline.com", "paypal.com", "stripe.com", "checkout.com", "tap.company",
        "myfatoorah.com", "kpay.com.kw", "knet.com.kw", "gov.kw", "edu.kw", "nbk.com", "abk.com.kw", "cbk.com", "kfh.com", "boubyan.com",
        "warba.com", "gulfbank.com", "burgan.com", "translate.goog", "youtube.com", "wikipedia.org"};

    /** Logins, payments, banks and government pages are never treated as hijack redirects. */
    static boolean safeNav(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        for (String d : SAFE_NAV) if (h.equals(d) || h.endsWith("." + d)) return true;
        return false;
    }

    boolean guardNav(WebResourceRequest r, String u) {
        if (!r.isForMainFrame()) return false;
        if (u.equals(allowOnce)) { allowOnce = null; return false; }
        String host = Uri.parse(u).getHost();
        if (host == null) return false;
        if (blockedHost(host)) { blockPop("🚫 منعت تحويل لدعاية: " + baseHost(host), u); return true; }
        if (r.isRedirect() || pageHost.isEmpty()) return false;
        if (!site(host).equals(site(pageHost)) && !tappedLink(u) && !safeNav(host)) {
            blockPop("🚫 الموقع حاول يحوّلك لـ " + baseHost(host), u);
            return true;
        }
        return false;
    }

    void onPopup(String u) {
        String host = Uri.parse(u).getHost();
        if (host != null && !blockedHost(host) && tappedLink(u) && !u.equals(web.getUrl())) {
            allowOnce = u;
            web.loadUrl(u);
            return;
        }
        blockPop("🚫 منعت نافذة دعاية" + (host == null ? "" : ": " + baseHost(host)), u);
    }

    void blockPop(final String text, final String u) {
        popsBlocked++;
        synchronized (recentBlocked) {
            recentBlocked.add(0, new String[]{text.replace("🚫 ", ""), u});
            while (recentBlocked.size() > 15) recentBlocked.remove(recentBlocked.size() - 1);
        }
        runOnUiThread(new Runnable() { public void run() { updateShield(); } });
    }

    void updateShield() {
        int n = popsBlocked + blockedHere + skippedHere;
        bShield.setText((isOff() ? "⏸" : isStealth() ? "🥷" : "🛡️") + (n > 0 && !isOff() ? String.valueOf(n) : ""));
    }

    void hls(String u) {
        if (isProtected(web.getUrl() == null ? "" : web.getUrl())) { toast("هالموقع ما يسمح بالتحميل"); return; }
        if (Why.blockedHost(u) != null) { showWhy(web.getTitle(), Why.explain("", u), u); return; }
        Map<String, String> h = new HashMap<>();
        h.put("User-Agent", web.getSettings().getUserAgentString());
        String ref = web.getUrl();
        if (ref != null && ref.startsWith("http")) { h.put("Referer", ref); h.put("Origin", Uri.parse(ref).getScheme() + "://" + Uri.parse(ref).getHost()); }
        String ck = CookieManager.getInstance().getCookie(u);
        if (ck != null) h.put("Cookie", ck);
        toast("📥 بدا التحميل • شوف الإشعارات");
        final String hu = u, ht = web.getTitle();
        HlsDownloader.start(this, u, web.getTitle(), h, new HlsDownloader.Done() { public void on(final String m) {
            runOnUiThread(new Runnable() { public void run() { if (m.startsWith("❌")) showWhy(ht, m.substring(1), hu); else toast(m); } });
        }});
    }

    // ---------- video controls ----------
    void seek(int s) {
        web.evaluateJavascript("window.__cmd?__cmd('seek'," + s + "):0", new ValueCallback<String>() {
            public void onReceiveValue(String v) { if ("0".equals(v)) toast("ما في فيديو"); }
        });
    }

    void skipAd() {
        web.evaluateJavascript("window.__cmd?__cmd('skip',0):0", new ValueCallback<String>() {
            public void onReceiveValue(String v) { toast("1".equals(v) ? "⏭️ تخطّيت" : "2".equals(v) ? "⏭️ حاولت أتخطّى" : "ما في دعاية الحين"); }
        });
    }

    // ---------- anti-adblock ----------
    WebResourceResponse stub(Uri u, WebResourceRequest r) {
        String path = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
        String acc = r.getRequestHeaders() == null ? "" : String.valueOf(r.getRequestHeaders().get("Accept"));
        Map<String, String> h = new HashMap<>();
        h.put("Access-Control-Allow-Origin", "*");
        h.put("Cache-Control", "no-cache");
        String body = null, mime = "text/plain";
        if (path.endsWith("adsbygoogle.js") || path.contains("show_ads")) { body = STUB_ADSBYGOOGLE; mime = "application/javascript"; }
        else if (path.contains("gpt.js") || path.contains("pubads_impl") || path.contains("gpt/")) { body = STUB_GPT; mime = "application/javascript"; }
        else if (path.endsWith(".js") || acc.contains("javascript")) { body = "(function(){})();"; mime = "application/javascript"; }
        else if (path.matches(".*\\.(gif|png|jpe?g|webp)$") || acc.startsWith("image/")) {
            return new WebResourceResponse("image/gif", null, 200, "OK", h, new ByteArrayInputStream(GIF));
        }
        else if (path.endsWith(".css")) { body = ""; mime = "text/css"; }
        else if (acc.contains("json")) { body = "{}"; mime = "application/json"; }
        else body = "";
        try {
            return new WebResourceResponse(mime, "utf-8", 200, "OK", h, new ByteArrayInputStream(body.getBytes("UTF-8")));
        } catch (Exception e) { return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0])); }
    }

    long lastWall = 0;
    void onWall() {
        if (isStealth() || pageHost.isEmpty() || System.currentTimeMillis() - lastWall < 5000) return;
        lastWall = System.currentTimeMillis();
        setStealth(pageHost, true);
        updateShield();
        toast("🥷 الموقع كشف المانع • حوّلت للوضع الخفي");
        web.reload();
    }

    void toggleStealth() {
        if (pageHost.isEmpty()) return;
        boolean on = !isStealth();
        setStealth(pageHost, on);
        updateShield();
        toast(on ? "🥷 الوضع الخفي لـ " + pageHost : "🛡️ المنع العادي لـ " + pageHost);
        web.reload();
    }

    void shieldDialog() {
        final boolean st = isStealth();
        final List<String[]> rb;
        synchronized (recentBlocked) { rb = new ArrayList<>(recentBlocked); }
        final android.content.SharedPreferences sp = getSharedPreferences("zap", 0);
        final Set<String> zh = sp.getStringSet("p:" + pageHost, new HashSet<String>());
        final List<String> items = new ArrayList<>();
        items.add("🎯 امسح دعاية بإصبعك");
        items.add("🧹 شيل رسالة «انتباه» الحين");
        if (!rb.isEmpty()) items.add("📋 اللي انمنع (" + rb.size() + ")");
        if (!isOff()) items.add(stealth.contains(pageHost) ? "🛡️ رجّع المنع العادي" : "🥷 الوضع الخفي (إذا قال طفّ المانع)");
        items.add(isOff() ? "▶ رجّع المانع لهالموقع" : "⏸ وقّف المانع لهالموقع (إذا المشغّل ما اشتغل)");
        if (!zh.isEmpty()) items.add("↩️ رجّع اللي مسحته في هالموقع");
        String title = (pageHost.isEmpty() ? "المانع" : pageHost) + "\n🚫 " + (blockedHere + popsBlocked) + " انمنع  •  ⏭️ " + skippedHere + " دعاية فيديو";
        new AlertDialog.Builder(this).setTitle(title).setItems(items.toArray(new String[0]), new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) {
                String it = items.get(w);
                if (it.startsWith("🎯")) startZap();
                else if (it.startsWith("🧹")) web.evaluateJavascript("window.__unwall?(__unwall()+(window.__lures?__lures():0)):0", new ValueCallback<String>() {
                        public void onReceiveValue(String v) { toast("0".equals(v) ? "ما لقيتها • جرّب 🎯 امسح دعاية بإصبعك" : "✅ انشالت"); } });
                else if (it.startsWith("📋")) blockedList(rb);
                else if (it.startsWith("↩️")) {
                    android.content.SharedPreferences.Editor e = sp.edit();
                    for (String hh : zh) e.remove("z:" + hh);
                    e.remove("p:" + pageHost).apply();
                    toast("رجّعت كل شي"); web.reload();
                }
                else if (it.startsWith("⏸") || it.startsWith("▶ رجّع")) toggleOff();
                else toggleStealth();
            }
        }).show();
    }

    void startZap() {
        web.evaluateJavascript("window.__cmd?__cmd('zap',1):0", new ValueCallback<String>() {
            public void onReceiveValue(String v) {
                if ("0".equals(v) || "null".equals(v)) { toast("انتظر الصفحة تخلص تحميل"); return; }
                toast("🎯 اضغط على الدعاية اللي تبي تمسحها");
            }
        });
    }

    void blockedList(final List<String[]> rb) {
        String[] items = new String[rb.size()];
        for (int k = 0; k < rb.size(); k++) items[k] = rb.get(k)[0];
        new AlertDialog.Builder(this).setTitle("اضغط على اللي تبي تفتحه").setItems(items, new android.content.DialogInterface.OnClickListener() {
            public void onClick(android.content.DialogInterface d, int w) { allowOnce = rb.get(w)[1]; web.loadUrl(rb.get(w)[1]); } })
            .setNegativeButton("إلغاء", null).show();
    }

    TextView addPanel(String t, View.OnClickListener l) {
        TextView v = btn(t, l);
        v.setTextSize(14);
        v.setSingleLine(true);
        v.setPadding(px(2), 0, px(2), 0);
        vbtns.addView(v, new LinearLayout.LayoutParams(0, px(42), 1));
        return v;
    }

    // ---------- helpers ----------
    void share(String u) {
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u), "شارك"));
    }

    void copy(String u) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("url", u));
        toast("انسخ");
    }

    void msg(String t, String m) { new AlertDialog.Builder(this).setTitle(t).setMessage(m).setPositiveButton("تمام", null).show(); }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    int px(int d) { return (int) (d * dp); }

    TextView btn(String t, View.OnClickListener l) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(20); v.setTextColor(Color.parseColor("#E6EDF7"));
        v.setGravity(Gravity.CENTER); v.setPadding(px(10), 0, px(10), 0);
        v.setMinWidth(px(44)); v.setMinHeight(px(44));
        v.setOnClickListener(l);
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        v.setBackgroundResource(tv.resourceId);
        return v;
    }

    TextView addBottom(String t, View.OnClickListener l) {
        TextView v = btn(t, l);
        v.setTextSize(17);
        v.setSingleLine(true);
        bottom.addView(v, new LinearLayout.LayoutParams(0, px(48), 1));
        return v;
    }

    TextView obtn(String t, View.OnClickListener l) {
        TextView v = btn(t, l);
        v.setTextSize(18);
        v.setTextColor(Color.WHITE);
        return v;
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (whyIntent(i)) return;
        if (i != null && i.getData() != null) newTab(i.getData().toString());
    }

    boolean whyIntent(Intent i) {
        if (i == null || i.getStringExtra("why") == null) return false;
        final String n = i.getStringExtra("why_name"), w = i.getStringExtra("why");
        i.removeExtra("why");
        h.post(new Runnable() { public void run() { showWhy(n, w, null); } });
        return true;
    }

    @Override
    public void onBackPressed() {
        if (findBar != null && findBar.getVisibility() == View.VISIBLE) { closeFind(); return; }
        if (customView != null || zoomMode > 0) { exitFull(); return; }
        if (web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); web.saveState(o); }
    @Override protected void onPause() {
        super.onPause();
        resumedNow = false;
        if (playing && bgOn()) web.evaluateJavascript("window.__cmd&&__cmd('bgstate',1)", null);
        persistTabs();
        boolean keep = (playing && bgOn()) || (Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode());
        if (!keep) web.onPause();
    }
    volatile boolean resumedNow = false;
    final Sync.Watched syncWatched = new Sync.Watched() { public void on(final List<String> names) {
        runOnUiThread(new Runnable() { public void run() {   // finished on the other phone → leaves this vault too
            int n = 0;
            for (File f : vaultFiles()) if (names.contains(f.getName())) { toBin(f, false); n++; }
            if (n > 0) toast("🔄 " + n + " حلقة خلصتها بتلفونك الثاني • انشالت من الخزنة");
        } });
    }};

    void syncNow(final boolean quiet) {
        Sync.serve(this, syncWatched);
        Sync.now(this, new Sync.Done() { public void on(int got, int peers) {
            if (got < 0) { if (!quiet) syncSetup(); return; }
            if (peers > 0) toast("🔄 تزامن مع تلفونك الثاني ✅");
            else if (!quiet) toast("ما لقيت تلفونك الثاني • لازم يكون على نفس الواي فاي ومانع مفتوح فيه");
        }});
    }

    /** Same code on both phones = they trust each other. */
    void syncSetup() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        String cur = Sync.code(this);
        e.setText(cur.isEmpty() ? String.valueOf(100000 + new Random().nextInt(900000)) : cur);
        new AlertDialog.Builder(this).setTitle("🔗 اربط مع تلفونك الثاني")
            .setMessage("حط نفس هالرمز بمانع بالتلفون الثاني (الخزنة ← 🔗).\nبعدها التلفونين يعرفون وين وصلت بكل حلقة لما يكونون على نفس الواي فاي ومانع مفتوح.")
            .setView(e)
            .setPositiveButton("تمام", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                String c = e.getText().toString().trim();
                if (c.length() < 4) { toast("الرمز لازم ٤ أرقام أو أكثر"); return; }
                getSharedPreferences("b", 0).edit().putString("synccode", c).apply();
                Sync.stop(BrowserActivity.this);
                toast("🔗 انحفظ • حط نفس الرمز بالتلفون الثاني");
                syncNow(false);
            }})
            .setNeutralButton(cur.isEmpty() ? "إلغاء" : "فك الربط", new android.content.DialogInterface.OnClickListener(){public void onClick(android.content.DialogInterface d,int w){
                if (!Sync.code(BrowserActivity.this).isEmpty()) { getSharedPreferences("b", 0).edit().remove("synccode").apply(); Sync.stop(BrowserActivity.this); toast("انفك الربط"); }
            }}).show();
    }

    @Override protected void onResume() { super.onResume(); if (!Sync.code(this).isEmpty()) Sync.serve(this, syncWatched); resumedNow = true; web.onResume(); web.evaluateJavascript("window.__cmd&&__cmd('bgstate',0)", null); checkLock(); try { updateCheck(); } catch (Throwable ignored) {} }

    @Override protected void onStop() {
        super.onStop();
        if (nativePip) {   // small window closed with ✕
            int pos = 0;
            try { pos = nv.getCurrentPosition(); } catch (Exception ignored) {}
            stopNative(false);
            if (pos > 0) web.evaluateJavascript("window.__cmd&&__cmd('seekto'," + (pos / 1000) + ")", null);
            top.setVisibility(View.VISIBLE); bottom.setVisibility(View.VISIBLE);
        }
        boolean pip = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
        if (!pip && !(playing && bgOn())) unlocked = false;
        if (isFinishing() && wipeOn()) wipeAll();
    }
    @Override protected void onDestroy() {
        Sync.stop(this);
        if (wipeOn()) wipeAll();
        if (tts != null) try { tts.shutdown(); } catch (Exception ignored) {}
        if (epQueue != null) epStop(false);
        for (Tab t : tabs) if (t.view != null) try { t.view.destroy(); } catch (Exception ignored) {}
        super.onDestroy();
    }
}
