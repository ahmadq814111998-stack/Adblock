package com.mane3.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.telecom.Call;
import android.telecom.CallScreeningService;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/** 📵 Cuts scam calls: hidden numbers, unknown international numbers, numbers/prefixes he blocked. Contacts always ring. */
public class CallBlocker extends CallScreeningService {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("m", 0); }

    /** Digits with a leading + (00 → +, local Kuwaiti 8 digits → +965). Pure. */
    public static String norm(String n) {
        if (n == null) return "";
        StringBuilder b = new StringBuilder();
        for (char ch : n.toCharArray()) if (Character.isDigit(ch) || (ch == '+' && b.length() == 0)) b.append(ch);
        String s = b.toString();
        if (s.startsWith("00")) s = "+" + s.substring(2);
        if (!s.startsWith("+") && s.length() == 8) s = "+965" + s;
        if (!s.startsWith("+") && s.startsWith("965") && s.length() == 11) s = "+" + s;
        return s;
    }

    public static boolean international(String n) { String s = norm(n); return s.startsWith("+") && !s.startsWith("+965"); }

    /** list entries: full numbers or prefixes ending with * (e.g. +234*). */
    public static boolean inList(String num, Set<String> list) {
        String s = norm(num);
        if (s.isEmpty()) return false;
        for (String e : list) {
            if (e.endsWith("*")) { String pre = norm(e.substring(0, e.length() - 1)); if (!pre.isEmpty() && s.startsWith(pre)) return true; }
            else if (norm(e).equals(s)) return true;
        }
        return false;
    }

    /** Why to block, or null. contact = number is in his contacts. Pure. */
    public static String decide(String num, boolean contact, boolean hidden, boolean intl, boolean unknown, Set<String> block, Set<String> allow) {
        if (num == null || num.isEmpty()) return hidden ? "رقم مخفي" : null;
        if (inList(num, allow)) return null;
        if (inList(num, block)) return "رقم أو بداية منعتها";
        if (contact) return null;
        if (intl && international(num)) return "رقم دولي مو بجهات الاتصال";
        if (unknown) return "مو بجهات الاتصال";
        return null;
    }

    static boolean inContacts(Context c, String num) {
        if (c.checkSelfPermission("android.permission.READ_CONTACTS") != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        android.database.Cursor cur = null;
        try {
            Uri u = Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num));
            cur = c.getContentResolver().query(u, new String[]{android.provider.ContactsContract.PhoneLookup._ID}, null, null, null);
            return cur != null && cur.moveToFirst();
        } catch (Exception e) { return false; }
        finally { if (cur != null) cur.close(); }
    }

    public static boolean roleHeld(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 29) return false;
        try {
            Object rm = c.getSystemService("role");
            return (Boolean) rm.getClass().getMethod("isRoleHeld", String.class).invoke(rm, "android.app.role.CALL_SCREENING");
        } catch (Throwable t) { return false; }
    }

    public static android.content.Intent roleIntent(Context c) {
        try {
            Object rm = c.getSystemService("role");
            return (android.content.Intent) rm.getClass().getMethod("createRequestRoleIntent", String.class).invoke(rm, "android.app.role.CALL_SCREENING");
        } catch (Throwable t) { return null; }
    }

    @Override public void onScreenCall(Call.Details d) {
        String why = null, num = "";
        try {
            int dir = 0;
            try { dir = (Integer) d.getClass().getMethod("getCallDirection").invoke(d); } catch (Throwable ignored) {}
            SharedPreferences sp = p(this);
            if (dir == 0 && sp.getBoolean("cs", false)) {   // 0 = incoming
                Uri h = d.getHandle();
                num = h == null ? "" : h.getSchemeSpecificPart();
                boolean contact = !num.isEmpty() && inContacts(this, num);
                why = decide(num, contact, sp.getBoolean("csHidden", true), sp.getBoolean("csIntl", true), sp.getBoolean("csUnknown", false),
                    sp.getStringSet("csBlock", new HashSet<String>()), sp.getStringSet("csAllow", new HashSet<String>()));
            }
        } catch (Exception ignored) {}
        CallResponse.Builder r = new CallResponse.Builder();
        if (why != null) r.setDisallowCall(true).setRejectCall(true).setSkipCallLog(false).setSkipNotification(true);
        try { respondToCall(d, r.build()); } catch (Exception ignored) {}
        if (why != null) try {
            SharedPreferences sp = p(this);
            JSONArray a = new JSONArray(sp.getString("csLog", "[]")), o = new JSONArray();
            o.put(new JSONObject().put("t", System.currentTimeMillis()).put("n", num.isEmpty() ? "مخفي" : norm(num)).put("w", why));
            for (int i = 0; i < a.length() && o.length() < 80; i++) o.put(a.get(i));
            sp.edit().putString("csLog", o.toString()).putLong("csCount", sp.getLong("csCount", 0) + 1).apply();
        } catch (Exception ignored) {}
    }
}
