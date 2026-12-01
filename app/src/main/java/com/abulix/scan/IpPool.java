package com.abulix.scan;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/** IPv4 ranges the scanner draws from, plus CIDR parsing and unbiased random sampling. */
public final class IpPool {
    private IpPool() {}

    /** Fastly public edge ranges (verify/refresh with https://api.fastly.com/public-ip-list). */
    public static final String[] FASTLY = {
            "23.235.32.0/20", "43.249.72.0/22", "103.244.50.0/24", "103.245.222.0/23", "103.245.224.0/24",
            "104.156.80.0/20", "140.248.64.0/18", "140.248.128.0/17", "146.75.0.0/17", "151.101.0.0/16",
            "157.52.64.0/18", "167.82.0.0/17", "167.82.128.0/20", "167.82.160.0/20", "167.82.224.0/20",
            "172.111.64.0/18", "185.31.16.0/22", "199.27.72.0/21", "199.232.0.0/16"
    };

    /** /24 neighbourhoods of the Akamai edge addresses that the app itself ships with. */
    public static final String[] AKAMAI = {
            "23.215.0.0/24", "23.212.250.0/24", "23.12.147.0/24", "23.73.207.0/24", "92.123.102.0/24"
    };

    /** Parses IPs and CIDRs separated by whitespace/commas/semicolons. Invalid tokens are skipped. */
    public static List<long[]> parse(String text) {
        List<long[]> out = new ArrayList<>();
        if (text == null) return out;
        for (String tok : text.split("[\\s,;]+")) {
            long[] r = parseOne(tok.trim());
            if (r != null) out.add(r);
        }
        return out;
    }

    public static List<long[]> parse(String[] list) {
        List<long[]> out = new ArrayList<>();
        for (String s : list) {
            long[] r = parseOne(s);
            if (r != null) out.add(r);
        }
        return out;
    }

    private static long[] parseOne(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            int slash = s.indexOf('/');
            String ip = slash < 0 ? s : s.substring(0, slash);
            int bits = slash < 0 ? 32 : Integer.parseInt(s.substring(slash + 1));
            if (bits < 8 || bits > 32) return null;
            String[] p = ip.split("\\.", -1);
            if (p.length != 4) return null;
            long v = 0;
            for (String q : p) {
                if (q.isEmpty() || q.length() > 3) return null;
                int n = Integer.parseInt(q);
                if (n < 0 || n > 255) return null;
                v = (v << 8) | n;
            }
            long size = 1L << (32 - bits);
            long start = v & ~(size - 1);
            return new long[]{start, start + size - 1};
        } catch (Exception e) {
            return null;
        }
    }

    public static long total(List<long[]> ranges) {
        long t = 0;
        for (long[] r : ranges) t += r[1] - r[0] + 1;
        return t;
    }

    public static String toString(long v) {
        return ((v >> 24) & 255) + "." + ((v >> 16) & 255) + "." + ((v >> 8) & 255) + "." + (v & 255);
    }

    /**
     * Returns up to {@code count} distinct addresses spread proportionally over all ranges.
     * Network (.0) and broadcast (.255) style last octets are skipped.
     */
    public static String[] sample(List<long[]> ranges, int count) {
        long total = total(ranges);
        if (total <= 0 || count <= 0) return new String[0];
        Random rnd = new Random();
        HashSet<Long> seen = new HashSet<>();
        ArrayList<String> out = new ArrayList<>();
        long want = Math.min(count, total);

        if (want * 2 >= total) { // dense request: enumerate then shuffle
            ArrayList<Long> all = new ArrayList<>();
            for (long[] r : ranges) {
                for (long v = r[0]; v <= r[1]; v++) {
                    long last = v & 255;
                    if (last != 0 && last != 255) all.add(v);
                }
            }
            java.util.Collections.shuffle(all, rnd);
            for (int i = 0; i < all.size() && out.size() < want; i++) out.add(toString(all.get(i)));
            return out.toArray(new String[0]);
        }

        int guard = 0;
        while (out.size() < want && guard++ < want * 40) {
            long pick = (long) (rnd.nextDouble() * total);
            long v = 0;
            for (long[] r : ranges) {
                long len = r[1] - r[0] + 1;
                if (pick < len) {
                    v = r[0] + pick;
                    break;
                }
                pick -= len;
            }
            long last = v & 255;
            if (last == 0 || last == 255) continue;
            if (seen.add(v)) out.add(toString(v));
        }
        return out.toArray(new String[0]);
    }

    /** Downloads Fastly's current public IPv4 list. Returns null if offline/blocked. */
    public static String[] fetchFastly() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://api.fastly.com/public-ip-list").openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null && sb.length() < 200000) sb.append(line);
            br.close();
            org.json.JSONArray a = new org.json.JSONObject(sb.toString()).getJSONArray("addresses");
            String[] out = new String[a.length()];
            for (int i = 0; i < out.length; i++) out[i] = a.getString(i);
            return out.length > 0 ? out : null;
        } catch (Throwable e) {
            return null;
        }
    }
}
