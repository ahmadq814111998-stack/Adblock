package com.mane3.app;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 🧹 Removes tracking parameters (utm_*, fbclid, si, igsh…) from links. Pure Java, unit-tested. */
public class Clean {
    static final Pattern URL = Pattern.compile("https?://[^\\s<>\"']+");
    static final Pattern ANY = Pattern.compile("(utm_[a-z_]+|fbclid|gclid|gclsrc|dclid|gbraid|wbraid|msclkid|yclid|twclid|ttclid|li_fat_id|igshid|igsh|mc_cid|mc_eid|_hsenc|_hsmi|mkt_tok"
        + "|oly_anon_id|oly_enc_id|vero_id|rb_clickid|__twitter_impression|wt_mc|wt_zmc|spm|scm|ga_[a-z_]+|_ga|_gl|epik|s_cid|cmpid|ncid|ocid|sr_share|share_id|sharer|xmt|pd_rd_[a-z_]+|pf_rd_[a-z_]+|ref_|_encoding|psc|content-id|smid|dicbo)",
        Pattern.CASE_INSENSITIVE);

    /** Extra parameters that are tracking only on these sites. */
    static boolean siteParam(String host, String k) {
        if (host.endsWith("youtube.com") || host.equals("youtu.be")) return k.equals("si") || k.equals("feature") || k.equals("pp") || k.equals("embeds_referring_euri");
        if (host.endsWith("spotify.com")) return k.equals("si") || k.equals("context") || k.equals("nd");
        if (host.endsWith("twitter.com") || host.equals("x.com") || host.endsWith(".x.com")) return k.equals("s") || k.equals("t") || k.equals("ref_src") || k.equals("ref_url");
        if (host.endsWith("tiktok.com")) return k.equals("is_from_webapp") || k.equals("sender_device") || k.equals("_r") || k.equals("_t") || k.equals("is_copy_url") || k.equals("web_id") || k.equals("share_app_id") || k.equals("u_code") || k.equals("timestamp") || k.equals("user_id") || k.equals("tt_from") || k.equals("share_link_id") || k.equals("source");
        if (host.endsWith("instagram.com") || host.endsWith("threads.net") || host.endsWith("facebook.com")) return k.equals("mibextid") || k.equals("rdid") || k.equals("sfnsn") || k.equals("ref");
        if (host.contains("amazon.")) return k.equals("ref") || k.equals("tag") || k.equals("linkcode") || k.equals("crid") || k.equals("sprefix") || k.equals("qid") || k.equals("sr");
        if (host.endsWith("snapchat.com")) return k.equals("share_id") || k.equals("locale");
        if (host.endsWith("linkedin.com")) return k.equals("trk") || k.equals("trackingid") || k.equals("lipi") || k.equals("rcm");
        return false;
    }

    /** One link. */
    public static String url(String u) {
        if (u == null) return null;
        int q = u.indexOf('?');
        if (q < 0) return u;
        int h = u.indexOf('#', q);
        String base = u.substring(0, q), query = h >= 0 ? u.substring(q + 1, h) : u.substring(q + 1), frag = h >= 0 ? u.substring(h) : "";
        String host = "";
        int s = base.indexOf("://");
        if (s >= 0) { int e = base.indexOf('/', s + 3); host = (e >= 0 ? base.substring(s + 3, e) : base.substring(s + 3)).toLowerCase(Locale.ROOT); int at = host.lastIndexOf('@'); if (at >= 0) host = host.substring(at + 1); int c = host.indexOf(':'); if (c >= 0) host = host.substring(0, c); }
        StringBuilder out = new StringBuilder();
        for (String part : query.split("&")) {
            if (part.isEmpty()) continue;
            int eq = part.indexOf('=');
            String k = (eq >= 0 ? part.substring(0, eq) : part).toLowerCase(Locale.ROOT);
            if (ANY.matcher(k).matches() || siteParam(host, k)) continue;
            if (out.length() > 0) out.append('&');
            out.append(part);
        }
        return base + (out.length() > 0 ? "?" + out : "") + frag;
    }

    /** Every link inside a text (a shared message). */
    public static String text(String t) {
        if (t == null) return null;
        Matcher m = URL.matcher(t);
        StringBuffer sb = new StringBuffer();
        while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(url(m.group())));
        m.appendTail(sb);
        return sb.toString();
    }
}
