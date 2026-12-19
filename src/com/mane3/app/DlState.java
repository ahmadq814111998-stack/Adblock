package com.mane3.app;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** What our own downloads are doing right now, for the 📥 screen (and a way to stop one). */
public class DlState {
    public static class Item {
        public String key, name, kind;   // kind: ⚡ fast / 📡 stream
        public volatile long done, total, speed, started = System.currentTimeMillis();
        public volatile String note = "";
    }
    public static final Map<String, Item> NOW = new ConcurrentHashMap<>();
    /** urls he asked to stop */
    public static final Set<String> STOP = Collections.synchronizedSet(new HashSet<String>());

    public static Item start(String key, String name, String kind) {
        Item i = new Item(); i.key = key; i.name = name; i.kind = kind;
        NOW.put(key, i); STOP.remove(key);
        return i;
    }
    public static void end(String key) { NOW.remove(key); }
    public static boolean stopped(String key) { return key != null && STOP.contains(key); }
}
