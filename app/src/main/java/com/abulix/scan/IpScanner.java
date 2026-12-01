package com.abulix.scan;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Real CDN-edge scanner. It mirrors what the tunnel core does when it dials a fronted edge:
 *   stage 1  TCP connect to ip:443 (cheap, ~100 bytes per IP, so 100k IPs is only a few MB)
 *   stage 2  full TLS handshake with the chosen SNI, certificate chain validated by the system
 *            trust store AND the certificate must carry one of the CDN's expected names, then a
 *            real HTTP request must be answered by the edge
 *   stage 3  stability (3 more probes -> median + failures) and a small download speed test
 * The result is ranked by median latency, failures and measured throughput.
 */
public class IpScanner {

    public static final class Result {
        public String ip;
        public int tcpMs, tlsMs, ttfbMs;   // first probe
        public int medianMs;               // median of full probes (tcp+tls+ttfb)
        public int fails;                  // failed stability probes
        public boolean verified;
        public double kbps = -1;           // measured download, -1 = not measured
        public int score;
    }

    public interface Listener {
        void onStage(int stage, String label);
        void onProgress(int stage, int done, int total, int alive);
        void onBlip(String ip, boolean good);
        void onDone(List<Result> ranked, String note);
    }

    public static final class Config {
        public String[] ips = new String[0];
        public int threads = 150;
        public int tcpTimeoutMs = 2500;
        public int tlsTimeoutMs = 4000;
        public String family = "fastly";   // fastly | akamai | any
        public String sni = "";            // empty = family default
        public int stage2Max = 500;
    }

    private final Config cfg;
    private final Listener cb;
    private volatile boolean cancelled;
    private Thread master;

    public IpScanner(Config c, Listener l) {
        cfg = c;
        cb = l;
    }

    public void start() {
        master = new Thread(this::run, "abulix-scan");
        master.setPriority(Thread.NORM_PRIORITY - 1);
        master.start();
    }

    public void cancel() {
        cancelled = true;
    }

    // ------------------------------------------------------------------ names

    static String defaultSni(String family) {
        return "fastly".equals(family) ? "pypi.org" : "";
    }

    static String[] verifyNames(String family, String sni, String ip) {
        ArrayList<String> n = new ArrayList<>();
        if (sni != null && !sni.isEmpty()) n.add(sni);
        if ("fastly".equals(family)) {
            Collections.addAll(n, "pypi.org", "www.python.org", "python.org", "fastly.com", "www.fastly.com",
                    "developer.fastly.com", "githubassets.com", "github.com", "github.io", "githubusercontent.com");
        } else if ("akamai".equals(family)) {
            n.add(ip);
            Collections.addAll(n, "a248.e.akamai.net", "a.akamaized.net", "a.akamaized-staging.net",
                    "a.akamaihd.net", "a.akamaihd-staging.net", "www.akamai.com");
        } else {
            return null; // "any": a valid chain is enough
        }
        return n.toArray(new String[0]);
    }

    static boolean nameMatches(String pattern, String host) {
        pattern = pattern.toLowerCase(Locale.US);
        host = host.toLowerCase(Locale.US);
        if (pattern.equals(host)) return true;
        if (pattern.startsWith("*.")) {
            String suffix = pattern.substring(1); // ".example.com"
            if (host.endsWith(suffix)) {
                String left = host.substring(0, host.length() - suffix.length());
                return !left.isEmpty() && left.indexOf('.') < 0;
            }
        }
        return false;
    }

    static boolean certHasAny(X509Certificate cert, String[] names) {
        try {
            Collection<List<?>> sans = cert.getSubjectAlternativeNames();
            if (sans == null) return false;
            for (List<?> san : sans) {
                if (san.size() < 2 || !(san.get(0) instanceof Integer)) continue;
                int type = (Integer) san.get(0);
                if (type != 2 && type != 7) continue; // dNSName, iPAddress
                String val = String.valueOf(san.get(1));
                for (String want : names) {
                    if (want == null || want.isEmpty()) continue;
                    if (nameMatches(val, want)) return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    // ------------------------------------------------------------------ probes

    private static final class Probe {
        boolean ok, verified;
        int tcp, tls, ttfb, status;
        long bytes;
        double kbps = -1;
        int total() { return tcp + tls + ttfb; }
    }

    private SSLSocketFactory factory;

    private synchronized SSLSocketFactory factory() throws Exception {
        if (factory == null) {
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, null, null); // system trust store
            factory = ctx.getSocketFactory();
        }
        return factory;
    }

    private Probe probe(String ip, boolean download) {
        Probe p = new Probe();
        Socket raw = null;
        SSLSocket ss = null;
        try {
            String sni = cfg.sni != null && !cfg.sni.isEmpty() ? cfg.sni.trim() : defaultSni(cfg.family);
            long t0 = System.nanoTime();
            raw = new Socket();
            raw.connect(new InetSocketAddress(ip, 443), cfg.tcpTimeoutMs);
            raw.setTcpNoDelay(true);
            raw.setSoTimeout(cfg.tlsTimeoutMs);
            long t1 = System.nanoTime();
            p.tcp = (int) ((t1 - t0) / 1000000L);

            // an IP literal as "host" means: no SNI is sent
            ss = (SSLSocket) factory().createSocket(raw, sni.isEmpty() ? ip : sni, 443, true);
            ss.startHandshake();
            long t2 = System.nanoTime();
            p.tls = (int) ((t2 - t1) / 1000000L);

            String[] names = verifyNames(cfg.family, sni, ip);
            if (names == null) {
                p.verified = true;
            } else {
                Certificate[] chain = ss.getSession().getPeerCertificates();
                p.verified = chain.length > 0 && chain[0] instanceof X509Certificate
                        && certHasAny((X509Certificate) chain[0], names);
            }
            if (!p.verified) return p;

            String host = sni.isEmpty() ? ip : sni;
            String req = "GET / HTTP/1.1\r\nHost: " + host + "\r\nUser-Agent: Mozilla/5.0\r\n"
                    + "Accept: */*\r\nAccept-Encoding: identity\r\nConnection: close\r\n\r\n";
            OutputStream out = ss.getOutputStream();
            out.write(req.getBytes("US-ASCII"));
            out.flush();
            InputStream in = ss.getInputStream();
            byte[] buf = new byte[8192];
            int n = in.read(buf);
            long t3 = System.nanoTime();
            if (n < 12) return p;
            p.ttfb = (int) ((t3 - t2) / 1000000L);
            String head = new String(buf, 0, Math.min(n, 16), "US-ASCII");
            if (!head.startsWith("HTTP/")) return p;
            try {
                p.status = Integer.parseInt(head.substring(9, 12));
            } catch (Exception e) {
                return p;
            }
            p.ok = p.status >= 100 && p.status < 600;
            p.bytes = n;
            if (p.ok && download) {
                ss.setSoTimeout(2500);
                long dl0 = t3;
                try {
                    int r;
                    while (p.bytes < 120000 && (System.nanoTime() - dl0) < 2500000000L && (r = in.read(buf)) > 0) {
                        p.bytes += r;
                    }
                } catch (Exception ignored) {
                }
                double secs = Math.max(0.05, (System.nanoTime() - dl0) / 1e9);
                if (p.bytes > 6000) p.kbps = p.bytes / 1024.0 / secs;
            }
        } catch (Throwable e) {
            p.ok = false;
        } finally {
            try { if (ss != null) ss.close(); } catch (Throwable ignored) {}
            try { if (raw != null) raw.close(); } catch (Throwable ignored) {}
        }
        return p;
    }

    // ------------------------------------------------------------------ pipeline

    private interface Job { void run(int index); }

    /** Runs {@code count} jobs over a pool of worker threads and waits for completion. */
    private void parallel(int count, int threads, Job job) {
        final AtomicInteger next = new AtomicInteger();
        int n = Math.max(1, Math.min(threads, count));
        Thread[] ws = new Thread[n];
        for (int i = 0; i < n; i++) {
            ws[i] = new Thread(() -> {
                int idx;
                while (!cancelled && (idx = next.getAndIncrement()) < count) {
                    try {
                        job.run(idx);
                    } catch (Throwable ignored) {
                    }
                }
            }, "abulix-scan-w");
            ws[i].start();
        }
        for (Thread t : ws) {
            try {
                t.join();
            } catch (InterruptedException ignored) {
            }
        }
    }

    private void run() {
        final String[] ips = cfg.ips;
        final int total = ips.length;
        String note = "";
        List<Result> ranked = new ArrayList<>();
        try {
            // ---------------- stage 1: TCP sweep
            cb.onStage(1, "بررسی اتصال TCP");
            final ConcurrentLinkedQueue<Result> alive = new ConcurrentLinkedQueue<>();
            final AtomicInteger done = new AtomicInteger(), ok = new AtomicInteger();
            parallel(total, cfg.threads, i -> {
                String ip = ips[i];
                Socket s = new Socket();
                try {
                    long t0 = System.nanoTime();
                    s.connect(new InetSocketAddress(ip, 443), cfg.tcpTimeoutMs);
                    Result r = new Result();
                    r.ip = ip;
                    r.tcpMs = Math.max(1, (int) ((System.nanoTime() - t0) / 1000000L));
                    alive.add(r);
                    ok.incrementAndGet();
                    cb.onBlip(ip, false);
                } catch (Throwable ignored) {
                } finally {
                    try { s.close(); } catch (Throwable ignored) {}
                }
                int d = done.incrementAndGet();
                if (d % 20 == 0 || d == total) cb.onProgress(1, d, total, ok.get());
                if (d >= 400 && ok.get() == 0) cancelled = true; // nothing answers: stop wasting data
            });
            if (cancelled && ok.get() == 0 && done.get() >= 400) {
                cb.onDone(ranked, "هیچ IP زنده‌ای پیدا نشد. اینترنت/فیلتر را بررسی کنید (VPN باید خاموش باشد).");
                return;
            }
            if (cancelled) {
                cb.onDone(ranked, "اسکن متوقف شد.");
                return;
            }

            ArrayList<Result> cand = new ArrayList<>(alive);
            Collections.sort(cand, new Comparator<Result>() {
                @Override public int compare(Result a, Result b) { return a.tcpMs - b.tcpMs; }
            });
            final List<Result> s2 = cand.subList(0, Math.min(cand.size(), cfg.stage2Max));

            // ---------------- stage 2: TLS + certificate names + HTTP answer
            cb.onStage(2, "تأیید TLS و گواهی");
            final ConcurrentLinkedQueue<Result> good = new ConcurrentLinkedQueue<>();
            final AtomicInteger d2 = new AtomicInteger(), g2 = new AtomicInteger();
            parallel(s2.size(), Math.min(cfg.threads, 80), i -> {
                Result r = s2.get(i);
                Probe p = probe(r.ip, false);
                if (p.ok && p.verified) {
                    r.tcpMs = p.tcp;
                    r.tlsMs = p.tls;
                    r.ttfbMs = p.ttfb;
                    r.verified = true;
                    r.medianMs = p.total();
                    good.add(r);
                    g2.incrementAndGet();
                    cb.onBlip(r.ip, true);
                }
                int d = d2.incrementAndGet();
                if (d % 5 == 0 || d == s2.size()) cb.onProgress(2, d, s2.size(), g2.get());
            });
            if (cancelled) {
                cb.onDone(ranked, "اسکن متوقف شد.");
                return;
            }
            if (good.isEmpty()) {
                cb.onDone(ranked, "IPهای زنده پیدا شد ولی هیچ‌کدام گواهی/پاسخ درست CDN نداشتند. SNI یا نوع CDN را عوض کنید.");
                return;
            }

            ArrayList<Result> g = new ArrayList<>(good);
            Collections.sort(g, new Comparator<Result>() {
                @Override public int compare(Result a, Result b) { return a.medianMs - b.medianMs; }
            });
            final List<Result> s3 = g.subList(0, Math.min(g.size(), 60));

            // ---------------- stage 3: stability + speed
            cb.onStage(3, "پایداری و سرعت");
            final AtomicInteger d3 = new AtomicInteger();
            parallel(s3.size(), 20, i -> {
                Result r = s3.get(i);
                ArrayList<Integer> times = new ArrayList<>();
                times.add(r.medianMs);
                int fails = 0;
                for (int k = 0; k < 3 && !cancelled; k++) {
                    Probe p = probe(r.ip, k == 2 && i < 20);
                    if (p.ok && p.verified) {
                        times.add(p.total());
                        if (p.kbps > 0) r.kbps = p.kbps;
                    } else {
                        fails++;
                    }
                }
                Collections.sort(times);
                r.medianMs = times.get(times.size() / 2);
                r.fails = fails;
                double bonus = r.kbps > 0 ? Math.min(r.kbps, 2000) / 20.0 : 0;
                r.score = (int) (r.medianMs + fails * 600 - bonus);
                cb.onProgress(3, d3.incrementAndGet(), s3.size(), s3.size());
            });
            ranked = new ArrayList<>(s3);
            Collections.sort(ranked, new Comparator<Result>() {
                @Override public int compare(Result a, Result b) { return a.score - b.score; }
            });
            if (cancelled) note = "اسکن زودتر متوقف شد؛ نتایج ناقص است.";
        } catch (Throwable e) {
            note = "خطا در اسکن: " + e.getClass().getSimpleName();
        }
        cb.onDone(ranked, note);
    }
}
