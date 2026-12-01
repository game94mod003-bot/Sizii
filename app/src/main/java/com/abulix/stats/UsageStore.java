package com.abulix.stats;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Per-day traffic ledger kept for the last ~35 days.
 * The VPN service process calls {@link #add}; the UI process calls {@link #last30}.
 * Data lives in one small JSON file written atomically (no SharedPreferences multi-process issues).
 * Writes are batched (at most one every {@link #FLUSH_MS}) to stay light on battery and storage.
 */
public final class UsageStore {
    private UsageStore() {}

    private static final String FILE = "abulix_usage.json";
    private static final long FLUSH_MS = 15000;
    private static final Object LOCK = new Object();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private static long pendingSent, pendingRecv;
    private static long lastFlush;

    public static final class Day {
        public long down, up, secs;
    }

    private static String key(long ms) {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(ms));
    }

    /** Called from the tunnel service for every bytes-transferred callback. */
    public static void add(final Context ctx, long sent, long recv) {
        final long now = System.currentTimeMillis();
        final long s, r, elapsed;
        synchronized (LOCK) {
            pendingSent += sent;
            pendingRecv += recv;
            if (lastFlush == 0) lastFlush = now;
            if (now - lastFlush < FLUSH_MS) return;
            s = pendingSent;
            r = pendingRecv;
            elapsed = Math.min(now - lastFlush, 120000L);
            pendingSent = 0;
            pendingRecv = 0;
            lastFlush = now;
        }
        final Context app = ctx.getApplicationContext();
        IO.execute(() -> write(app, now, s, r, elapsed / 1000L));
    }

    private static void write(Context ctx, long now, long sent, long recv, long secs) {
        try {
            synchronized (UsageStore.class) {
                JSONObject root = readRoot(ctx);
                String k = key(now);
                JSONArray a = root.optJSONArray(k);
                long d = 0, u = 0, t = 0;
                if (a != null) {
                    d = a.optLong(0);
                    u = a.optLong(1);
                    t = a.optLong(2);
                }
                JSONArray n = new JSONArray();
                n.put(d + recv).put(u + sent).put(t + secs);
                root.put(k, n);

                // drop anything older than 40 days
                String oldest = key(now - 40L * 86400000L);
                Iterator<String> it = root.keys();
                java.util.ArrayList<String> dead = new java.util.ArrayList<>();
                while (it.hasNext()) {
                    String kk = it.next();
                    if (kk.compareTo(oldest) < 0) dead.add(kk);
                }
                for (String kk : dead) root.remove(kk);

                File f = new File(ctx.getFilesDir(), FILE);
                File tmp = new File(ctx.getFilesDir(), FILE + ".tmp");
                FileOutputStream o = new FileOutputStream(tmp);
                o.write(root.toString().getBytes("UTF-8"));
                o.getFD().sync();
                o.close();
                if (!tmp.renameTo(f)) {
                    f.delete();
                    tmp.renameTo(f);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static JSONObject readRoot(Context ctx) {
        try {
            File f = new File(ctx.getFilesDir(), FILE);
            if (!f.exists()) return new JSONObject();
            FileInputStream in = new FileInputStream(f);
            byte[] b = new byte[(int) f.length()];
            int off = 0;
            while (off < b.length) {
                int r = in.read(b, off, b.length - off);
                if (r < 0) break;
                off += r;
            }
            in.close();
            return new JSONObject(new String(b, 0, off, "UTF-8"));
        } catch (Throwable e) {
            return new JSONObject();
        }
    }

    /** Index 29 = today, index 0 = 29 days ago. */
    public static Day[] last30(Context ctx) {
        Day[] out = new Day[30];
        JSONObject root;
        synchronized (UsageStore.class) {
            root = readRoot(ctx);
        }
        Calendar cal = Calendar.getInstance();
        for (int i = 29; i >= 0; i--) {
            Day d = new Day();
            JSONArray a = root.optJSONArray(key(cal.getTimeInMillis()));
            if (a != null) {
                d.down = a.optLong(0);
                d.up = a.optLong(1);
                d.secs = a.optLong(2);
            }
            out[i] = d;
            cal.add(Calendar.DAY_OF_YEAR, -1);
        }
        return out;
    }
}
