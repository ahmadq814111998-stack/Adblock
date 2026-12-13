package com.mane3.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** «🧹 نظّف الرابط» in the share sheet: removes tracking from the shared link, copies it, and offers to share it again. */
public class CleanActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent in = getIntent();
        String t = in == null ? null : in.getStringExtra(Intent.EXTRA_TEXT);
        if (t == null || t.trim().isEmpty()) { finish(); return; }
        String c = Clean.text(t);
        try { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("link", c)); } catch (Exception ignored) {}
        int removed = t.length() - c.length();
        Toast.makeText(this, removed > 0 ? "🧹 نظّفت الرابط ونسخته" : "✅ الرابط نظيف ونسخته", Toast.LENGTH_SHORT).show();
        try {
            Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, c);
            Intent ch = Intent.createChooser(s, "شارك الرابط النظيف");
            ch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(ch);
        } catch (Exception ignored) {}
        finish();
    }
}
