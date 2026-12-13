package com.mane3.app;

import android.app.Notification;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/** 🔕 Silences promo notifications (offers, discounts, coupons) from apps. Chats, calls and codes are never touched. */
public class NotifFilter extends NotificationListenerService {
    public static final String DEF_WORDS = "عرض,عروض,خصم,خصومات,تخفيض,تخفيضات,كوبون,كود الخصم,لفترة محدودة,لا تفوّت,لا تفوت,توصيل مجاني,توصيل ببلاش,اطلب الحين,اطلب الآن,تسوّق الحين,تسوق الآن,هدية مجانية,اربح,سحب على,ببلاش"
        + ",% off,sale,discount,coupon,promo,deal,deals,limited time,free delivery,offer,offers,shop now,order now,don't miss,dont miss,flash sale,cashback,% خصم";
    /** Never touched: chats, phone, SMS (codes), email, banks' codes. */
    static final String[] SKIP_PKG = {"com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.google.android.apps.messaging",
        "com.samsung.android.messaging", "com.android.mms", "com.google.android.dialer", "com.samsung.android.dialer", "com.android.phone", "com.android.server.telecom",
        "com.google.android.gm", "com.microsoft.office.outlook", "com.samsung.android.email.provider", "com.facebook.orca", "com.discord", "com.skype.raider",
        "com.android.systemui", "android", "com.google.android.apps.authenticator2", "com.azure.authenticator"};
    static final String[] SAFE_WORDS = {"رمز", "كود التحقق", "رقم سري", "otp", "code", "verification", "password", "كلمة المرور", "تحويل", "سحب نقدي", "عملية شراء", "transaction", "debited", "credited", "مكالمة", "call"};

    static SharedPreferences p(android.content.Context c) { return c.getSharedPreferences("m", 0); }

    public static boolean granted(android.content.Context c) {
        String s = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(c.getPackageName() + "/");
    }

    public static List<String> words(android.content.Context c) {
        List<String> out = new ArrayList<>();
        for (String w : (c == null ? DEF_WORDS : p(c).getString("nfWords", DEF_WORDS)).split(",")) { w = w.trim().toLowerCase(Locale.ROOT); if (!w.isEmpty()) out.add(w); }
        return out;
    }

    /** null = keep. Otherwise the word that matched. Pure logic (tested). */
    public static String match(String pkg, String text, List<String> words, Set<String> skip, Set<String> all) {
        if (pkg == null || text == null) return null;
        for (String s : SKIP_PKG) if (s.equals(pkg)) return null;
        if (skip.contains(pkg)) return null;
        String t = text.toLowerCase(Locale.ROOT);
        for (String s : SAFE_WORDS) if (t.contains(s)) return null;
        if (all.contains(pkg)) return "📵";
        for (String w : words) {
            if (w.length() <= 3 && !w.contains("%")) {   // short words: whole word only (e.g. "ربح" not inside "مربحة"? still fine; "sale" not in "salem")
                if (java.util.regex.Pattern.compile("(^|[^\\p{L}])" + java.util.regex.Pattern.quote(w) + "($|[^\\p{L}])").matcher(t).find()) return w;
            } else if (w.length() <= 5 && w.matches("[a-z' ]+")) {
                if (java.util.regex.Pattern.compile("\\b" + java.util.regex.Pattern.quote(w) + "\\b").matcher(t).find()) return w;
            } else if (t.contains(w)) return w;
        }
        return null;
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            SharedPreferences sp = p(this);
            if (!sp.getBoolean("nf", false) || sbn == null) return;
            String pkg = sbn.getPackageName();
            if (pkg == null || pkg.equals(getPackageName())) return;
            Notification n = sbn.getNotification();
            if (n == null || (n.flags & Notification.FLAG_ONGOING_EVENT) != 0 || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0) return;
            String cat = n.category;
            if (cat != null && (cat.equals(Notification.CATEGORY_CALL) || cat.equals(Notification.CATEGORY_MESSAGE) || cat.equals(Notification.CATEGORY_ALARM)
                || cat.equals(Notification.CATEGORY_EMAIL) || cat.equals(Notification.CATEGORY_NAVIGATION) || cat.equals(Notification.CATEGORY_TRANSPORT))) return;
            Bundle x = n.extras;
            String title = x == null ? "" : String.valueOf(x.getCharSequence(Notification.EXTRA_TITLE, ""));
            String text = x == null ? "" : String.valueOf(x.getCharSequence(Notification.EXTRA_TEXT, ""));
            String big = x == null ? "" : String.valueOf(x.getCharSequence(Notification.EXTRA_BIG_TEXT, ""));
            String w = match(pkg, title + "\n" + text + "\n" + big, words(this), sp.getStringSet("nfSkip", new HashSet<String>()), sp.getStringSet("nfAll", new HashSet<String>()));
            if (w == null) return;
            cancelNotification(sbn.getKey());
            JSONArray a = new JSONArray(sp.getString("nfLog", "[]")), o = new JSONArray();
            o.put(new JSONObject().put("t", System.currentTimeMillis()).put("p", pkg).put("ti", cut(title, 80)).put("tx", cut(text, 160)).put("w", w));
            for (int i = 0; i < a.length() && o.length() < 80; i++) o.put(a.get(i));
            sp.edit().putString("nfLog", o.toString()).putLong("nfCount", sp.getLong("nfCount", 0) + 1).apply();
        } catch (Exception ignored) {}
    }

    static String cut(String s, int n) { return s == null ? "" : s.length() > n ? s.substring(0, n) + "…" : s; }
}
