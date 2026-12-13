package com.mane3.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.*;

/** 🔐 Covers a locked app until fingerprint / PIN. */
public class LockActivity extends Activity {
    /** package unlocked until he leaves it */
    public static volatile String unlocked = null;
    public static volatile long shownAt = 0;
    String pkg;

    public static Set<String> locked(Context c) { return c.getSharedPreferences("m", 0).getStringSet("alock", new HashSet<String>()); }

    public static boolean canShow(Context c) {
        return android.os.Build.VERSION.SDK_INT < 29 || android.provider.Settings.canDrawOverlays(c);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        pkg = getIntent().getStringExtra("pkg");
        shownAt = System.currentTimeMillis();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Color.parseColor("#0B1220"));
        TextView ic = new TextView(this); ic.setText("🔐"); ic.setTextSize(64); ic.setGravity(Gravity.CENTER);
        TextView t = new TextView(this); t.setText(AdVpn.label(this, pkg) + " مقفول"); t.setTextSize(22); t.setTextColor(Color.WHITE); t.setGravity(Gravity.CENTER);
        Button open = new Button(this); open.setText("👆 افتح");
        open.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { ask(); } });
        box.addView(ic); box.addView(t); box.addView(open);
        setContentView(box);
        ask();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); pkg = i.getStringExtra("pkg"); shownAt = System.currentTimeMillis(); }

    void ok() { unlocked = pkg; finish(); overridePendingTransition(0, 0); }

    void ask() {
        if (!PinLock.has(this)) { ok(); return; }
        if (android.os.Build.VERSION.SDK_INT >= 28 && PinLock.bioAvailable(this)) {
            try {
                android.hardware.biometrics.BiometricPrompt bp = new android.hardware.biometrics.BiometricPrompt.Builder(this)
                    .setTitle("🔐 " + AdVpn.label(this, pkg))
                    .setNegativeButton("الرقم السري", getMainExecutor(), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { pin(); } })
                    .build();
                bp.authenticate(new android.os.CancellationSignal(), getMainExecutor(), new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) { ok(); }
                });
                return;
            } catch (Throwable ignored) {}
        }
        pin();
    }

    void pin() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint("الرقم السري");
        new AlertDialog.Builder(this).setTitle("🔐 " + AdVpn.label(this, pkg)).setView(e)
            .setPositiveButton("تمام", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                if (PinLock.check(LockActivity.this, e.getText().toString())) ok();
                else Toast.makeText(LockActivity.this, "❌ الرقم غلط", Toast.LENGTH_SHORT).show();
            }})
            .setNegativeButton("إلغاء", null).show();
    }

    void home() {
        try { startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
        finish();
    }

    @Override public void onBackPressed() { home(); }
}
