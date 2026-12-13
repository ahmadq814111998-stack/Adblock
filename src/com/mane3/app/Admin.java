package com.mane3.app;

import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/** 🛡️ Uninstall protection: while Mane3 is a device admin, Android refuses to uninstall it until the admin is switched off. */
public class Admin extends DeviceAdminReceiver {
    public static ComponentName comp(Context c) { return new ComponentName(c, Admin.class); }

    public static boolean on(Context c) {
        try { return ((DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE)).isAdminActive(comp(c)); } catch (Exception e) { return false; }
    }

    public static Intent enableIntent(Context c) {
        return new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, comp(c))
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "عشان محد يقدر يحذف مانع أو يطفي الحماية بدون ما يمر على الرقم السري.");
    }

    public static void off(Context c) {
        try { ((DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE)).removeActiveAdmin(comp(c)); } catch (Exception ignored) {}
    }

    /** Someone is switching it off from Settings: lock the screen (if a PIN is set) and tell them the right way. */
    @Override public CharSequence onDisableRequested(Context c, Intent i) {
        if (PinLock.has(c)) {
            try { ((DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE)).lockNow(); } catch (Exception ignored) {}
            return "🔒 حماية مانع تحتاج الرقم السري. طفّها من داخل مانع ← الإعدادات ← حماية من الحذف.";
        }
        return "إذا طفيتها، أي أحد يقدر يحذف مانع.";
    }

    @Override public void onDisabled(Context c, Intent i) {
        c.getSharedPreferences("m", 0).edit().putLong("adminOffAt", System.currentTimeMillis()).apply();
    }
}
