package com.mane3.app;

import java.util.Locale;

/** Forced safe search for the whole phone: search engines' own "safe" addresses (the method Google/YouTube/Bing publish for schools and families). */
public class Safe {
    /** The name whose address should answer this question, or null. */
    public static String target(String name) {
        if (name == null) return null;
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".")) n = n.substring(0, n.length() - 1);
        if (n.matches("(www\\.)?google\\.(com|[a-z]{2}|com?\\.[a-z]{2})")) return "forcesafesearch.google.com";
        if (n.equals("youtube.com") || n.equals("www.youtube.com") || n.equals("m.youtube.com") || n.equals("youtubei.googleapis.com")
            || n.equals("youtube.googleapis.com") || n.equals("www.youtube-nocookie.com") || n.equals("music.youtube.com"))
            return "restrictmoderate.youtube.com";
        if (n.equals("bing.com") || n.equals("www.bing.com")) return "strict.bing.com";
        if (n.equals("duckduckgo.com") || n.equals("www.duckduckgo.com")) return "safe.duckduckgo.com";
        return null;
    }

    public static boolean on(android.content.Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("m", 0);
        return p.getBoolean("safe", false) || p.getBoolean("clean", false);
    }
}
