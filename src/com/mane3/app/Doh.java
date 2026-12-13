package com.mane3.app;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Encrypted DNS (DNS-over-HTTPS, RFC 8484) to the chosen server, so the network can't read or change the questions.
 * Raw protect()ed sockets (our own app goes through the tunnel, and the DoH IPs are routed into it in strict mode),
 * HTTP/1.1 keep-alive, a few connections reused. Any trouble → the caller falls back to plain UDP.
 */
public class Doh {
    /** server id → DoH URL (host + path). Servers without one use plain DNS. */
    static final HashMap<String, String> URLS = new HashMap<>();
    static {
        String[][] u = {
            {"adguard", "dns.adguard-dns.com/dns-query"}, {"adguard_family", "family.adguard-dns.com/dns-query"},
            {"adguard_plain", "unfiltered.adguard-dns.com/dns-query"},
            {"controld", "freedns.controld.com/p2"}, {"controld_sec", "freedns.controld.com/p1"}, {"controld_plain", "freedns.controld.com/p0"},
            {"alternate", "dns.alternate-dns.com/dns-query"},
            {"quad9", "dns.quad9.net/dns-query"}, {"quad9_plain", "dns10.quad9.net/dns-query"},
            {"cf_security", "security.cloudflare-dns.com/dns-query"}, {"cf_family", "family.cloudflare-dns.com/dns-query"},
            {"cloudflare", "cloudflare-dns.com/dns-query"}, {"google", "dns.google/dns-query"},
            {"opendns", "doh.opendns.com/dns-query"}, {"opendns_family", "doh.familyshield.opendns.com/dns-query"},
            {"cleanbrowsing_family", "doh.cleanbrowsing.org/doh/family-filter/"}, {"cleanbrowsing_adult", "doh.cleanbrowsing.org/doh/adult-filter/"},
            {"cleanbrowsing_sec", "doh.cleanbrowsing.org/doh/security-filter/"},
            {"dnssb", "doh.dns.sb/dns-query"},
            {"dns4eu_noads", "noads.joindns4.eu/dns-query"}, {"dns4eu_child_noads", "child-noads.joindns4.eu/dns-query"},
            {"dns4eu_child", "child.joindns4.eu/dns-query"}, {"dns4eu", "protective.joindns4.eu/dns-query"}, {"dns4eu_plain", "unfiltered.joindns4.eu/dns-query"},
            {"cira_family", "family.canadianshield.cira.ca/dns-query"}, {"cira", "protected.canadianshield.cira.ca/dns-query"},
            {"cira_plain", "private.canadianshield.cira.ca/dns-query"},
        };
        for (String[] e : u) URLS.put(e[0], e[1]);
    }

    public static boolean supports(String id) { return URLS.containsKey(id); }

    /** Stats for the settings page. */
    public static volatile long okAt = 0, failAt = 0;
    static volatile int fails = 0;
    static volatile long pauseUntil = 0;

    final String host, path;
    final AdVpn vpn;
    volatile String ip;          // resolved once (plain UDP, protected), refreshed on errors
    volatile long ipAt = 0;
    final ArrayDeque<Conn> idle = new ArrayDeque<>();

    Doh(AdVpn vpn, String url) {
        this.vpn = vpn;
        int s = url.indexOf('/');
        host = url.substring(0, s);
        path = url.substring(s);
    }

    static class Conn { Socket raw; SSLSocket ssl; InputStream in; OutputStream out; long used; }

    /** Returns the DNS answer, or null (caller uses plain DNS). */
    byte[] query(byte[] dns) {
        long now = System.currentTimeMillis();
        if (now < pauseUntil) return null;
        byte[] body = dns.clone();
        body[0] = 0; body[1] = 0;                    // RFC 8484: id 0 (better caching on the server)
        for (int attempt = 0; attempt < 2; attempt++) {
            Conn c = null;
            try {
                c = take(attempt > 0);
                byte[] r = exchange(c, body);
                if (r == null || r.length < 12) throw new Exception("bad");
                r[0] = dns[0]; r[1] = dns[1];
                give(c);
                fails = 0; okAt = System.currentTimeMillis();
                return r;
            } catch (Exception e) {
                if (c != null) close(c);
            }
        }
        failAt = System.currentTimeMillis();
        if (++fails >= 3) { pauseUntil = System.currentTimeMillis() + 60_000; fails = 0; ip = null; }
        return null;
    }

    Conn take(boolean fresh) throws Exception {
        if (!fresh) {
            synchronized (idle) {
                while (!idle.isEmpty()) {
                    Conn c = idle.pollFirst();
                    if (System.currentTimeMillis() - c.used < 25_000 && !c.ssl.isClosed()) return c;
                    close(c);
                }
            }
        }
        String addr = ip;
        if (addr == null || System.currentTimeMillis() - ipAt > 3600_000L) {
            addr = vpn.lookupA(host);
            if (addr == null) throw new Exception("no ip");
            ip = addr; ipAt = System.currentTimeMillis();
        }
        Conn c = new Conn();
        c.raw = new Socket();
        if (!vpn.protect(c.raw)) throw new Exception("protect");
        c.raw.connect(new InetSocketAddress(addr, 443), 2500);
        c.raw.setSoTimeout(2500);
        c.raw.setTcpNoDelay(true);
        c.ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(c.raw, host, 443, true);
        c.ssl.startHandshake();
        if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, c.ssl.getSession())) { close(c); throw new Exception("cert"); }
        c.in = new java.io.BufferedInputStream(c.ssl.getInputStream(), 4096);
        c.out = c.ssl.getOutputStream();
        return c;
    }

    void give(Conn c) {
        c.used = System.currentTimeMillis();
        synchronized (idle) { if (idle.size() < 4) { idle.addFirst(c); return; } }
        close(c);
    }

    static void close(Conn c) { try { c.ssl.close(); } catch (Exception ignored) {} try { c.raw.close(); } catch (Exception ignored) {} }

    void shutdown() { synchronized (idle) { for (Conn c : idle) close(c); idle.clear(); } }

    byte[] exchange(Conn c, byte[] body) throws Exception {
        String req = "POST " + path + " HTTP/1.1\r\nHost: " + host + "\r\nContent-Type: application/dns-message\r\nAccept: application/dns-message\r\n"
            + "Content-Length: " + body.length + "\r\nConnection: keep-alive\r\nUser-Agent: Mane3\r\n\r\n";
        byte[] h = req.getBytes(StandardCharsets.US_ASCII);
        byte[] all = new byte[h.length + body.length];
        System.arraycopy(h, 0, all, 0, h.length);
        System.arraycopy(body, 0, all, h.length, body.length);
        c.out.write(all);
        c.out.flush();
        return readResponse(c.in);
    }

    /** Minimal HTTP/1.1 response reader (Content-Length or chunked). Public for tests. */
    public static byte[] readResponse(InputStream in) throws Exception {
        String status = line(in);
        if (status == null || !status.startsWith("HTTP/1.")) throw new Exception("status");
        int code = Integer.parseInt(status.split(" ")[1]);
        int len = -1; boolean chunked = false;
        String l;
        while ((l = line(in)) != null && !l.isEmpty()) {
            String k = l.toLowerCase(Locale.ROOT);
            if (k.startsWith("content-length:")) len = Integer.parseInt(k.substring(15).trim());
            else if (k.startsWith("transfer-encoding:") && k.contains("chunked")) chunked = true;
        }
        if (l == null) throw new Exception("eof");
        byte[] body;
        if (chunked) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            while (true) {
                String sz = line(in);
                if (sz == null) throw new Exception("eof");
                int semi = sz.indexOf(';');
                int n = Integer.parseInt((semi >= 0 ? sz.substring(0, semi) : sz).trim(), 16);
                if (n == 0) { while ((l = line(in)) != null && !l.isEmpty()) {} break; }
                bo.write(readN(in, n));
                line(in);
            }
            body = bo.toByteArray();
        } else {
            if (len < 0 || len > 65535) throw new Exception("len");
            body = readN(in, len);
        }
        if (code != 200) throw new Exception("http " + code);
        return body;
    }

    static byte[] readN(InputStream in, int n) throws Exception {
        byte[] b = new byte[n];
        int o = 0;
        while (o < n) { int r = in.read(b, o, n - o); if (r < 0) throw new Exception("eof"); o += r; }
        return b;
    }

    static String line(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') { int n = sb.length(); if (n > 0 && sb.charAt(n - 1) == '\r') sb.setLength(n - 1); return sb.toString(); }
            sb.append((char) c);
            if (sb.length() > 8192) throw new Exception("line");
        }
        return sb.length() == 0 ? null : sb.toString();
    }
}
