package com.mane3.app;

import java.util.*;

/** 🎣 Is this link a scam? Pure Java (unit-tested): lists say + look-alike names (KNET, banks, gov, delivery…) + warning signs. */
public class Phish {
    public static final int OK = 0, WARN = 1, BAD = 2;

    public static class Result {
        public int level = OK;
        public String host = "", brand = null;
        public final List<String> why = new ArrayList<>();
        void bad(String s) { level = BAD; why.add(s); }
        void warn(String s) { if (level < WARN) level = WARN; why.add(s); }
    }

    /** brand → its real domains (registrable part). Token = how it shows up in fake addresses. */
    static final String[][] BRANDS = {
        {"knet", "كي نت", "knet.com.kw"},
        {"kfh", "بيت التمويل الكويتي", "kfh.com,kfh.com.kw"},
        {"nbk", "بنك الكويت الوطني", "nbk.com"},
        {"boubyan", "بنك بوبيان", "bankboubyan.com,boubyan.com"},
        {"gulfbank", "بنك الخليج", "e-gulfbank.com,gulfbank.com.kw"},
        {"burgan", "بنك برقان", "burgan.com,burgan.com.kw"},
        {"warba", "بنك وربة", "warbabank.com"},
        {"kib", "بنك الكويت الدولي", "kib.com.kw"},
        {"abk", "البنك الأهلي الكويتي", "abk.eahli.com,eahli.com"},
        {"cbk", "البنك التجاري", "cbk.com"},
        {"sahel", "تطبيق سهل", "gov.kw"},
        {"moi", "وزارة الداخلية", "gov.kw"},
        {"paci", "المعلومات المدنية", "gov.kw"},
        {"kuwaitpost", "البريد الكويتي", "gov.kw"},
        {"aramex", "أرامكس", "aramex.com"},
        {"dhl", "DHL", "dhl.com"},
        {"fedex", "FedEx", "fedex.com"},
        {"talabat", "طلبات", "talabat.com"},
        {"deliveroo", "ديليفرو", "deliveroo.com,deliveroo.com.kw"},
        {"paypal", "PayPal", "paypal.com,paypalobjects.com"},
        {"apple", "أبل", "apple.com,icloud.com,apple-dns.net,mzstatic.com,cdn-apple.com"},
        {"icloud", "iCloud", "icloud.com,apple.com,icloud-content.com"},
        {"netflix", "نتفلكس", "netflix.com,netflix.net"},
        {"whatsapp", "واتساب", "whatsapp.com,whatsapp.net,wa.me"},
        {"instagram", "إنستقرام", "instagram.com,cdninstagram.com"},
        {"facebook", "فيسبوك", "facebook.com,fb.com,facebookmail.com,fbcdn.net,facebook.net,fbsbx.com"},
        {"google", "جوجل", "google.com,google.com.kw,goo.gl,g.co,google.ae,google.co.uk"},
        {"microsoft", "مايكروسوفت", "microsoft.com,live.com,office.com,microsoftonline.com,microsoft365.com,windowsupdate.com,msn.com"},
        {"zain", "زين", "zain.com"},
        {"ooredoo", "أريدُ", "ooredoo.com.kw,ooredoo.com"},
        {"stc", "STC", "stc.com.kw,stc.com.sa"},
        {"amazon", "أمازون", "amazon.com,amazon.ae,amazon.sa,amazonaws.com,media-amazon.com,ssl-images-amazon.com"},
        {"binance", "Binance", "binance.com,binance.org,binance.info"},
    };
    /** Long enough to match inside other words (e.g. "kfh-update-pay"). Short ones only as a whole part (kib, abk, moi…). */
    static final Set<String> LOOSE = new HashSet<>(Arrays.asList("knet", "boubyan", "gulfbank", "burgan", "warba", "kuwaitpost", "aramex", "talabat",
        "deliveroo", "paypal", "icloud", "netflix", "whatsapp", "instagram", "facebook", "microsoft", "ooredoo", "binance"));

    static final Set<String> RISKY_TLD = new HashSet<>(Arrays.asList("top", "xyz", "shop", "icu", "cyou", "buzz", "click", "link", "rest", "sbs", "cfd",
        "online", "site", "vip", "support", "help", "pw", "tk", "ml", "ga", "cf", "gq", "monster", "bond", "lol", "quest", "cam", "mom", "zip", "mov",
        "live", "life", "cc", "ws", "su", "work", "fit", "run", "store", "win", "loan", "gdn", "men", "sh"));
    static final Set<String> SHORT = new HashSet<>(Arrays.asList("bit.ly", "tinyurl.com", "cutt.ly", "t.ly", "is.gd", "rb.gy", "shorturl.at", "s.id", "ow.ly",
        "goo.su", "tiny.cc", "v.gd", "shorturl.gg", "rebrand.ly", "bit.do", "t2m.io", "cli.re", "u.to", "linktr.ee", "qrco.de", "tinyurl.is", "urlz.fr", "lnkd.in", "t.co", "gg.gg"));
    static final String[] LURE = {"login", "signin", "verify", "verification", "update", "secure", "account", "payment", "refund", "otp", "wallet",
        "confirm", "unlock", "suspend", "reward", "gift", "prize", "bonus", "fine", "violation", "mukhalafa", "customs", "delivery", "track", "parcel"};
    static final String[] TWO_LEVEL = {"com", "net", "org", "gov", "edu", "co", "ac", "ltd", "plc", "me", "info", "sch", "mil"};

    public static String host(String url) {
        if (url == null) return "";
        String u = url.trim();
        int s = u.indexOf("://");
        if (s >= 0) u = u.substring(s + 3);
        int e = u.length();
        for (char ch : new char[]{'/', '?', '#'}) { int i = u.indexOf(ch); if (i >= 0 && i < e) e = i; }
        u = u.substring(0, e);
        int at = u.lastIndexOf('@'); if (at >= 0) u = u.substring(at + 1);
        int colon = u.lastIndexOf(':'); if (colon >= 0 && u.indexOf(']') < colon) u = u.substring(0, colon);
        while (u.endsWith(".")) u = u.substring(0, u.length() - 1);
        return u.toLowerCase(Locale.ROOT);
    }

    /** example.com / example.com.kw */
    public static String reg(String host) {
        String[] p = host.split("\\.");
        if (p.length <= 2) return host;
        int n = 2;
        String sl = p[p.length - 2];
        if (p[p.length - 1].length() == 2 && Arrays.asList(TWO_LEVEL).contains(sl)) n = 3;
        StringBuilder b = new StringBuilder();
        for (int i = p.length - n; i < p.length; i++) { if (b.length() > 0) b.append('.'); b.append(p[i]); }
        return b.toString();
    }

    public static boolean isShortener(String host) { return SHORT.contains(host) || SHORT.contains(reg(host)); }

    static boolean official(String host, String doms) {
        for (String d : doms.split(",")) if (host.equals(d) || host.endsWith("." + d)) return true;
        return false;
    }

    /** listed = the domain is on a block list (Rules said so). */
    public static Result check(String url, boolean listed) {
        Result r = new Result();
        String h = host(url);
        r.host = h;
        if (h.isEmpty()) { r.warn("ما لقيت رابط واضح"); return r; }
        if (listed) r.bad("موجود بقوائم المواقع الضارة والنصب");
        String low = url.toLowerCase(Locale.ROOT);
        boolean gov = h.endsWith(".gov.kw") || h.equals("gov.kw") || h.endsWith(".edu.kw");
        // look-alike: a brand name inside an address that isn't theirs
        String[] parts = h.split("[.\\-_0-9]+");
        Set<String> tokens = new HashSet<>(Arrays.asList(parts));
        String flat = h.replace("-", "").replace(".", "");
        if (!gov) for (String[] b : BRANDS) {
            boolean hit = tokens.contains(b[0]) || (LOOSE.contains(b[0]) && flat.contains(b[0]));
            if (hit && !official(h, b[2])) { r.brand = b[1]; r.bad("يتنكّر بإسم «" + b[1] + "» بس الموقع مو موقعهم الرسمي"); break; }
        }
        if (h.startsWith("xn--") || h.contains(".xn--")) r.warn("فيه حروف مزيّفة تشبه الإنجليزي");
        if (h.matches("[0-9.]+") || h.startsWith("[")) r.warn("الرابط رقم بدل اسم موقع");
        String tld = h.substring(h.lastIndexOf('.') + 1);
        if (RISKY_TLD.contains(tld)) r.warn("نهايته ." + tld + " (رخيصة ويستخدمونها النصابين كثير)");
        if (h.split("\\.").length >= 5) r.warn("اسمه طويل وفيه أجزاء واجد");
        if (url.contains("@") && url.indexOf('@') < url.indexOf(h)) r.warn("فيه @ تخفي الموقع الحقيقي");
        if (!gov && r.brand == null) {
            int lures = 0;
            for (String w : LURE) if (low.contains(w)) lures++;
            if (lures >= 2 && (RISKY_TLD.contains(tld) || h.contains("-"))) r.warn("كلماته مثل صفحات النصب (تحقق، دفع، تحديث…)");
            if ((low.contains("kw") || low.contains("kuwait")) && !h.endsWith(".kw") && (RISKY_TLD.contains(tld) || lures > 0)) r.warn("يقول إنه كويتي بس مو موقع ‎.kw");
        }
        if (low.startsWith("http://") && (low.contains("login") || low.contains("pay") || r.brand != null)) r.warn("مو مشفّر (http)");
        if (isShortener(h)) r.warn("رابط مختصر يخفي الموقع الحقيقي");
        return r;
    }

    public static String summary(Result r) {
        String head = r.level == BAD ? "⛔ نصب على الأغلب" : r.level == WARN ? "⚠️ مشبوه، انتبه" : "✅ ما لقيت شي مريب";
        StringBuilder b = new StringBuilder(head).append("\n\n🌐 ").append(r.host);
        for (String w : r.why) b.append("\n• ").append(w);
        if (r.level == OK) b.append("\n\nبس انتبه: لا تحط رقم بطاقتك أو الرمز السري إلا بموقع البنك الرسمي.");
        else b.append("\n\nلا تدخل معلومات البطاقة ولا الرمز اللي يوصلك بالمسج. البنوك والحكومة ما تطلبه برابط.");
        return b.toString();
    }
}
