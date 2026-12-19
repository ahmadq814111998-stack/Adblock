package com.mane3.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Locale;

/**
 * Lets one other app (VLC) read one saved video we hand it: vault files live in our private folder,
 * so a plain file:// link doesn't work. Read-only, only inside the vault or Download/Mane3, and only with
 * the permission we grant on the intent (not exported).
 */
public class VaultProvider extends ContentProvider {
    public static final String AUTH = "com.mane3.app.vault";

    public static Uri uriFor(File f) {
        return new Uri.Builder().scheme("content").authority(AUTH).appendPath("f").appendPath(f.getAbsolutePath()).build();
    }

    File file(Uri u) throws FileNotFoundException {
        String p = u.getLastPathSegment();
        if (p == null) throw new FileNotFoundException();
        try {
            File f = new File(p).getCanonicalFile();
            Context c = getContext();
            File vault = c.getExternalFilesDir("vault"), pub = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Mane3");
            boolean ok = (vault != null && f.getPath().startsWith(vault.getCanonicalPath() + File.separator))
                || f.getPath().startsWith(pub.getCanonicalPath() + File.separator);
            if (!ok || !f.isFile()) throw new FileNotFoundException();
            return f;
        } catch (java.io.IOException e) { throw new FileNotFoundException(); }
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri u) {
        String n = u.getLastPathSegment() == null ? "" : u.getLastPathSegment().toLowerCase(Locale.ROOT);
        if (n.endsWith(".ts")) return "video/mp2t";
        String e = MimeTypeMap.getSingleton().getMimeTypeFromExtension(n.substring(n.lastIndexOf('.') + 1));
        return e != null ? e : "video/*";
    }

    @Override public Cursor query(Uri u, String[] proj, String sel, String[] args, String sort) {
        try {
            File f = file(u);
            MatrixCursor c = new MatrixCursor(new String[]{"_display_name", "_size"});
            c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        } catch (Exception e) { return null; }
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
