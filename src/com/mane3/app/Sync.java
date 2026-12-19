package com.mane3.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;

import org.json.JSONObject;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.*;

/**
 * Watch progress between his two phones, over the home Wi-Fi (no internet, no account):
 * each open Mane3 browser offers a small service (Android NSD) and the other one finds it, swaps
 * {episode: position, length, watched, time} and keeps the newest per episode. Both phones need the same
 * pairing code; nothing is accepted without it.
 */
public class Sync {
    static final String TYPE = "_mane3sync._tcp.";
    static final int PORT = 47811;
    static ServerSocket server;
    static NsdManager.RegistrationListener reg;
    static String myName;

    public interface Done { void on(int got, int peers); }

    static SharedPreferences p(Context c) { return c.getSharedPreferences("b", 0); }
    public static String code(Context c) { return p(c).getString("synccode", ""); }

    /** Everything we know about episodes: name → {p, d, w, t}. */
    static JSONObject mine(Context c) {
        JSONObject o = new JSONObject();
        try {
            for (Map.Entry<String, ?> e : p(c).getAll().entrySet()) {
                String k = e.getKey();
                if (!k.startsWith("lt:")) continue;
                String n = k.substring(3);
                o.put(n, new JSONObject().put("p", p(c).getInt("lp:" + n, 0)).put("d", p(c).getInt("ld:" + n, 0))
                    .put("w", p(c).getBoolean("lw:" + n, false)).put("t", p(c).getLong(k, 0)));
            }
        } catch (Exception ignored) {}
        return o;
    }

    /** Newest wins. Returns the names that became "watched" here (so the vault can drop them too). */
    static List<String> merge(Context c, JSONObject theirs) {
        List<String> nowWatched = new ArrayList<>();
        SharedPreferences.Editor ed = p(c).edit();
        try {
            Iterator<String> it = theirs.keys();
            while (it.hasNext()) {
                String n = it.next();
                JSONObject r = theirs.getJSONObject(n);
                if (r.optLong("t") <= p(c).getLong("lt:" + n, 0)) continue;
                boolean wasW = p(c).getBoolean("lw:" + n, false);
                ed.putLong("lt:" + n, r.optLong("t"));
                if (r.optInt("p") > 0) ed.putInt("lp:" + n, r.optInt("p")); else ed.remove("lp:" + n);
                if (r.optInt("d") > 0) ed.putInt("ld:" + n, r.optInt("d"));
                ed.putBoolean("lw:" + n, r.optBoolean("w"));
                if (r.optBoolean("w") && !wasW) nowWatched.add(n);
            }
        } catch (Exception ignored) {}
        ed.apply();
        return nowWatched;
    }

    /** One exchange: send ours + code, merge theirs. */
    static void swap(Context c, InetSocketAddress to, int[] got, int[] peers) {
        try {
            Socket s = new Socket();
            s.connect(to, 3000);
            s.setSoTimeout(8000);
            Writer out = new OutputStreamWriter(s.getOutputStream(), "UTF-8");
            out.write(new JSONObject().put("code", code(c)).put("items", mine(c)).toString() + "\n"); out.flush();
            JSONObject r = new JSONObject(new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8")).readLine());
            s.close();
            if (r.has("items")) {
                synchronized (got) { peers[0]++; got[0] += r.getJSONObject("items").length(); }
                List<String> nw = merge(c, r.getJSONObject("items"));
                Watched cb = onWatched; if (cb != null && !nw.isEmpty()) cb.on(nw);
            }
        } catch (Exception ignored) {}
    }

    public interface Watched { void on(List<String> names); }
    static volatile Watched onWatched;

    /** While the browser is open: answer the other phone. */
    public static synchronized void serve(final Context c, Watched w) {
        onWatched = w;
        if (server != null || code(c).isEmpty()) return;
        try {
            try { server = new ServerSocket(PORT); } catch (IOException busy) { server = new ServerSocket(0); }   // fixed port: hotspot fallback
            final ServerSocket ss = server;
            new Thread(new Runnable() { public void run() {
                while (!ss.isClosed()) {
                    try {
                        final Socket s = ss.accept();
                        s.setSoTimeout(8000);
                        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
                        JSONObject req = new JSONObject(in.readLine());
                        Writer out = new OutputStreamWriter(s.getOutputStream(), "UTF-8");
                        if (code(c).equals(req.optString("code"))) {
                            List<String> nw = merge(c, req.getJSONObject("items"));
                            out.write(new JSONObject().put("items", mine(c)).toString() + "\n");
                            Watched cb = onWatched; if (cb != null && !nw.isEmpty()) cb.on(nw);
                        } else out.write("{}\n");
                        out.flush(); s.close();
                    } catch (Exception ignored) {}
                }
            }}, "sync-server").start();
            NsdServiceInfo si = new NsdServiceInfo();
            myName = "mane3-" + Integer.toHexString(new Random().nextInt(0xffffff));
            si.setServiceName(myName); si.setServiceType(TYPE); si.setPort(server.getLocalPort());
            reg = new NsdManager.RegistrationListener() {
                public void onRegistrationFailed(NsdServiceInfo i, int e) {}
                public void onUnregistrationFailed(NsdServiceInfo i, int e) {}
                public void onServiceRegistered(NsdServiceInfo i) { myName = i.getServiceName(); }
                public void onServiceUnregistered(NsdServiceInfo i) {}
            };
            ((NsdManager) c.getSystemService(Context.NSD_SERVICE)).registerService(si, NsdManager.PROTOCOL_DNS_SD, reg);
        } catch (Exception e) { stop(c); }
    }

    public static synchronized void stop(Context c) {
        try { if (reg != null) ((NsdManager) c.getSystemService(Context.NSD_SERVICE)).unregisterService(reg); } catch (Exception ignored) {}
        reg = null;
        try { if (server != null) server.close(); } catch (Exception ignored) {}
        server = null;
    }

    /** Look for the other phone for ~7s and swap with each one found. */
    public static void now(final Context c, final Done done) {
        if (code(c).isEmpty()) { done.on(-1, 0); return; }
        final NsdManager nm = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
        final int[] got = {0}, peers = {0};
        final Set<String> seen = Collections.synchronizedSet(new HashSet<String>());
        final NsdManager.DiscoveryListener dl = new NsdManager.DiscoveryListener() {
            public void onStartDiscoveryFailed(String t, int e) {}
            public void onStopDiscoveryFailed(String t, int e) {}
            public void onDiscoveryStarted(String t) {}
            public void onDiscoveryStopped(String t) {}
            public void onServiceLost(NsdServiceInfo i) {}
            public void onServiceFound(NsdServiceInfo i) {
                if (i.getServiceName().equals(myName) || !seen.add(i.getServiceName())) return;
                try {
                    nm.resolveService(i, new NsdManager.ResolveListener() {
                        public void onResolveFailed(NsdServiceInfo x, int e) {}
                        public void onServiceResolved(final NsdServiceInfo x) {
                            new Thread(new Runnable() { public void run() { swap(c, new InetSocketAddress(x.getHost(), x.getPort()), got, peers); } }).start();
                        }
                    });
                } catch (Exception ignored) {}
            }
        };
        // hotspot: the phone sharing the internet is our gateway; mDNS often doesn't cross that link, so ask it directly
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            final int gw = wm.getDhcpInfo().gateway;
            if (gw != 0) new Thread(new Runnable() { public void run() {
                try {
                    java.net.InetAddress a = java.net.InetAddress.getByAddress(new byte[]{(byte) gw, (byte) (gw >> 8), (byte) (gw >> 16), (byte) (gw >> 24)});
                    if (seen.add("gw:" + a.getHostAddress())) swap(c, new InetSocketAddress(a, PORT), got, peers);
                } catch (Exception ignored) {}
            }}).start();
        } catch (Exception ignored) {}
        try { nm.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, dl); } catch (Exception e) { }
        new android.os.Handler(c.getMainLooper()).postDelayed(new Runnable() { public void run() {
            try { nm.stopServiceDiscovery(dl); } catch (Exception ignored) {}
            done.on(got[0], peers[0]);
        }}, 7000);
    }
}
