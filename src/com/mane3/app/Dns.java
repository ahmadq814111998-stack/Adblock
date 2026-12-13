package com.mane3.app;

/** Pure-Java IPv4/UDP/DNS helpers (no Android deps, unit-testable). */
public class Dns {
    public static class Query {
        public byte[] src = new byte[4], dst = new byte[4];
        public int sport, dport;
        public byte[] dns;
        public String name;
        public int qtype;
    }

    public static Query parse(byte[] p) {
        if (p.length < 28 || (p[0] >> 4 & 0xF) != 4) return null;
        int ihl = (p[0] & 0xF) * 4;
        if (p[9] != 17 || p.length < ihl + 8 + 12) return null;
        Query q = new Query();
        System.arraycopy(p, 12, q.src, 0, 4);
        System.arraycopy(p, 16, q.dst, 0, 4);
        q.sport = u16(p, ihl);
        q.dport = u16(p, ihl + 2);
        if (q.dport != 53) return null;
        int ulen = u16(p, ihl + 4);
        int dlen = Math.min(ulen - 8, p.length - ihl - 8);
        if (dlen < 12) return null;
        q.dns = new byte[dlen];
        System.arraycopy(p, ihl + 8, q.dns, 0, dlen);
        StringBuilder sb = new StringBuilder();
        int i = 12;
        while (i < dlen) {
            int l = q.dns[i] & 0xFF;
            if (l == 0) { i++; break; }
            if (l > 63 || i + 1 + l > dlen) return null;
            if (sb.length() > 0) sb.append('.');
            sb.append(new String(q.dns, i + 1, l, java.nio.charset.StandardCharsets.US_ASCII));
            i += 1 + l;
        }
        q.name = sb.toString();
        q.qtype = (i + 2 <= dlen) ? u16(q.dns, i) : 0;
        return q;
    }

    /** Answer with 0.0.0.0 for A, :: for AAAA, empty NOERROR otherwise. */
    public static byte[] blockedAnswer(byte[] dns) {
        int qend = 12;
        while (qend < dns.length && (dns[qend] & 0xFF) != 0) qend += 1 + (dns[qend] & 0xFF);
        qend += 5; // zero byte + qtype + qclass
        if (qend > dns.length) qend = dns.length;
        int qtype = qend >= 4 ? u16(dns, qend - 4) : 0;
        int alen = qtype == 1 ? 4 : qtype == 28 ? 16 : -1;
        byte[] r = new byte[qend + (alen > 0 ? 12 + alen : 0)];
        System.arraycopy(dns, 0, r, 0, qend);
        r[2] = (byte) (0x81 | (dns[2] & 0x01)); // QR=1, RD copied
        r[3] = (byte) 0x80;                     // RA=1, NOERROR
        r[4] = 0; r[5] = 1;
        r[6] = 0; r[7] = (byte) (alen > 0 ? 1 : 0);
        r[8] = r[9] = r[10] = r[11] = 0;
        if (alen > 0) {
            int o = qend;
            r[o] = (byte) 0xC0; r[o + 1] = 12;          // name pointer
            r[o + 2] = 0; r[o + 3] = (byte) qtype;     // type
            r[o + 4] = 0; r[o + 5] = 1;                // class IN
            r[o + 6] = 0; r[o + 7] = 0; r[o + 8] = 0; r[o + 9] = 10; // TTL: short, so 🥷 stealth / allow-list changes apply fast
            r[o + 10] = 0; r[o + 11] = (byte) alen;    // rdlength, rdata = zeros
        }
        return r;
    }

    /** AdGuard answers blocked names with 0.0.0.0 / ::. */
    public static boolean looksBlocked(byte[] r) {
        if (r.length < 12 || u16(r, 6) == 0) return false;
        int i = 12;
        while (i < r.length && (r[i] & 0xFF) != 0) i += 1 + (r[i] & 0xFF);
        i += 5;
        if (i + 12 > r.length) return false;
        if ((r[i] & 0xC0) == 0xC0) i += 2; else return false;
        int type = u16(r, i), rdlen = u16(r, i + 8);
        int d = i + 10;
        if ((type != 1 && type != 28) || d + rdlen > r.length) return false;
        for (int k = 0; k < rdlen; k++) if (r[d + k] != 0) return false;
        return true;
    }

    /** Reads a (possibly compressed) name at o; returns name, end offset in out[0]. */
    static String readName(byte[] r, int o, int[] out) {
        StringBuilder sb = new StringBuilder();
        int end = -1, jumps = 0;
        while (o < r.length) {
            int l = r[o] & 0xFF;
            if (l == 0) { o++; break; }
            if ((l & 0xC0) == 0xC0) {
                if (o + 1 >= r.length || ++jumps > 20) return null;
                if (end < 0) end = o + 2;
                o = ((l & 0x3F) << 8) | (r[o + 1] & 0xFF);
                continue;
            }
            if (o + 1 + l > r.length) return null;
            if (sb.length() > 0) sb.append('.');
            sb.append(new String(r, o + 1, l, java.nio.charset.StandardCharsets.US_ASCII));
            o += 1 + l;
        }
        out[0] = end >= 0 ? end : o;
        return sb.toString();
    }

    /** All CNAME targets in a DNS answer (to catch trackers hiding behind a site's own subdomain). */
    public static java.util.List<String> cnames(byte[] r) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        try {
            if (r.length < 12) return out;
            int qd = u16(r, 4), an = u16(r, 6), o = 12;
            int[] e = new int[1];
            for (int i = 0; i < qd; i++) { if (readName(r, o, e) == null) return out; o = e[0] + 4; }
            for (int i = 0; i < an && o < r.length; i++) {
                if (readName(r, o, e) == null) return out;
                o = e[0];
                if (o + 10 > r.length) return out;
                int type = u16(r, o), rdlen = u16(r, o + 8);
                int rd = o + 10;
                if (type == 5) { String n = readName(r, rd, e); if (n != null) out.add(n.toLowerCase(java.util.Locale.ROOT)); }
                o = rd + rdlen;
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** Reset for a TCP SYN (so apps trying encrypted DNS on 1.1.1.1:443 etc. fail fast and fall back to normal DNS). */
    public static byte[] tcpReset(byte[] p) {
        if (p.length < 40 || (p[0] >> 4 & 0xF) != 4 || p[9] != 6) return null;
        int ihl = (p[0] & 0xF) * 4;
        if (p.length < ihl + 20) return null;
        int flags = p[ihl + 13] & 0xFF;
        if ((flags & 0x02) == 0 || (flags & 0x10) != 0) return null;   // only plain SYN
        long seq = ((long) (p[ihl + 4] & 0xFF) << 24) | ((p[ihl + 5] & 0xFF) << 16) | ((p[ihl + 6] & 0xFF) << 8) | (p[ihl + 7] & 0xFF);
        byte[] o = new byte[40];
        o[0] = 0x45; o[3] = 40; o[6] = 0x40; o[8] = 64; o[9] = 6;
        System.arraycopy(p, 16, o, 12, 4); System.arraycopy(p, 12, o, 16, 4);
        int sum = 0; for (int i = 0; i < 20; i += 2) sum += u16(o, i);
        while ((sum >> 16) != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        sum = ~sum & 0xFFFF; o[10] = (byte) (sum >> 8); o[11] = (byte) sum;
        o[20] = p[ihl + 2]; o[21] = p[ihl + 3]; o[22] = p[ihl]; o[23] = p[ihl + 1];   // ports swapped
        long ack = (seq + 1) & 0xFFFFFFFFL;
        o[28] = (byte) (ack >> 24); o[29] = (byte) (ack >> 16); o[30] = (byte) (ack >> 8); o[31] = (byte) ack;
        o[32] = 0x50; o[33] = 0x14;   // header 20 bytes, RST+ACK
        int ts = 0;
        for (int i = 12; i < 20; i += 2) ts += u16(o, i);
        ts += 6 + 20;
        for (int i = 20; i < 40; i += 2) ts += u16(o, i);
        while ((ts >> 16) != 0) ts = (ts & 0xFFFF) + (ts >> 16);
        ts = ~ts & 0xFFFF; o[36] = (byte) (ts >> 8); o[37] = (byte) ts;
        return o;
    }

    /** Build IPv4/UDP packet back to the asking app. */
    public static byte[] wrap(Query q, byte[] dns) {
        int total = 28 + dns.length;
        byte[] p = new byte[total];
        p[0] = 0x45; p[2] = (byte) (total >> 8); p[3] = (byte) total;
        p[6] = 0x40; p[8] = 64; p[9] = 17;
        System.arraycopy(q.dst, 0, p, 12, 4);
        System.arraycopy(q.src, 0, p, 16, 4);
        int sum = 0;
        for (int i = 0; i < 20; i += 2) sum += u16(p, i);
        while ((sum >> 16) != 0) sum = (sum & 0xFFFF) + (sum >> 16);
        sum = ~sum & 0xFFFF;
        p[10] = (byte) (sum >> 8); p[11] = (byte) sum;
        p[20] = (byte) (q.dport >> 8); p[21] = (byte) q.dport;
        p[22] = (byte) (q.sport >> 8); p[23] = (byte) q.sport;
        int ul = 8 + dns.length;
        p[24] = (byte) (ul >> 8); p[25] = (byte) ul;
        System.arraycopy(dns, 0, p, 28, dns.length);
        return p;
    }

    /** A fresh query (id 0x4d33, RD) for name/qtype. */
    public static byte[] makeQuery(String name, int qtype) {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        b.write(0x4d); b.write(0x33); b.write(1); b.write(0); b.write(0); b.write(1);
        for (int i = 0; i < 6; i++) b.write(0);
        for (String l : name.split("\\.")) {
            if (l.isEmpty()) continue;
            byte[] x = l.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            b.write(x.length); b.write(x, 0, x.length);
        }
        b.write(0); b.write(qtype >> 8); b.write(qtype); b.write(0); b.write(1);
        return b.toByteArray();
    }

    /** rdata of every answer record of this type (4 bytes for A, 16 for AAAA). */
    public static java.util.List<byte[]> addrs(byte[] r, int qtype) {
        java.util.ArrayList<byte[]> out = new java.util.ArrayList<>();
        try {
            if (r.length < 12) return out;
            int qd = u16(r, 4), an = u16(r, 6), o = 12;
            int[] e = new int[1];
            for (int i = 0; i < qd; i++) { if (readName(r, o, e) == null) return out; o = e[0] + 4; }
            for (int i = 0; i < an && o < r.length; i++) {
                if (readName(r, o, e) == null) return out;
                o = e[0];
                if (o + 10 > r.length) return out;
                int type = u16(r, o), rdlen = u16(r, o + 8), rd = o + 10;
                if (rd + rdlen > r.length) return out;
                if (type == qtype && (rdlen == 4 || rdlen == 16)) { byte[] a = new byte[rdlen]; System.arraycopy(r, rd, a, 0, rdlen); out.add(a); }
                o = rd + rdlen;
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** Answer to the asker's question with these addresses (A or AAAA), TTL in seconds. */
    public static byte[] answerWith(byte[] dns, java.util.List<byte[]> ips, int ttl) {
        byte[] head = blockedAnswer(dns);
        int qend = 12;
        while (qend < dns.length && (dns[qend] & 0xFF) != 0) qend += 1 + (dns[qend] & 0xFF);
        qend += 5;
        if (qend > dns.length) return head;
        int qtype = u16(dns, qend - 4);
        int alen = qtype == 1 ? 4 : qtype == 28 ? 16 : -1;
        java.util.ArrayList<byte[]> use = new java.util.ArrayList<>();
        for (byte[] a : ips) if (a.length == alen) use.add(a);
        byte[] r = new byte[qend + use.size() * (12 + Math.max(alen, 0))];
        System.arraycopy(head, 0, r, 0, qend);
        r[6] = (byte) (use.size() >> 8); r[7] = (byte) use.size();
        int o = qend;
        for (byte[] a : use) {
            r[o] = (byte) 0xC0; r[o + 1] = 12; r[o + 2] = 0; r[o + 3] = (byte) qtype; r[o + 4] = 0; r[o + 5] = 1;
            r[o + 6] = (byte) (ttl >> 24); r[o + 7] = (byte) (ttl >> 16); r[o + 8] = (byte) (ttl >> 8); r[o + 9] = (byte) ttl;
            r[o + 10] = 0; r[o + 11] = (byte) alen;
            System.arraycopy(a, 0, r, o + 12, alen);
            o += 12 + alen;
        }
        return r;
    }

    static int u16(byte[] b, int o) { return ((b[o] & 0xFF) << 8) | (b[o + 1] & 0xFF); }
}
