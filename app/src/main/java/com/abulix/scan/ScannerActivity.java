package com.abulix.scan;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.abulix.ui.AuroraDrawable;
import com.abulix.ui.Fx;
import com.abulix.ui.RadarView;
import com.psiphon3.MainActivity;
import com.psiphon3.R;

import net.grandcentrix.tray.AppPreferences;
import net.grandcentrix.tray.core.SharedPreferencesImport;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Animated IP scanner screen: scan -> rank -> copy / apply top 5 or 10 -> connect. */
public class ScannerActivity extends AppCompatActivity {

    private static final int[] COUNTS = {1000, 3000, 5000, 10000, 25000, 50000, 100000};
    private static final int[] THREADS = {50, 100, 150, 250, 400};
    private static final String PREF = "abulix_scan";

    private AuroraDrawable aurora;
    private RadarView radar;
    private TextView stScanned, stAlive, stVerified, stBest, stageLabel, countLabel, threadLabel, costLabel, vpnWarn, note;
    private TextView[] chips = new TextView[3];
    private EditText sniEdit, rangesEdit;
    private TextView startBtn;
    private LinearLayout resultsCard, resultsList;
    private View rangesBox;
    private SeekBar countBar, threadBar;
    private ObjectAnimator pulse;

    private int preset = 0;                // 0 fastly, 1 akamai, 2 custom
    private IpScanner scanner;
    private boolean running;
    private List<IpScanner.Result> lastResults = new ArrayList<>();
    private String lastSni = "";
    private String[] fastlyRanges = IpPool.FASTLY;
    private int verifiedCount;

    // ------------------------------------------------------------ UI helpers

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Fx.card(this, 0xCC14193A, Fx.CARD_STROKE, 18));
        int p = Fx.dpi(this, 14);
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams l = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        l.topMargin = Fx.dpi(this, 12);
        c.setLayoutParams(l);
        return c;
    }

    private TextView button(String label, int c1, int c2) {
        TextView b = text(label, 14, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Fx.gradientButton(this, c1, c2, 14));
        int p = Fx.dpi(this, 12);
        b.setPadding(p, p, p, p);
        b.setClickable(true);
        b.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start();
            else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            return false;
        });
        return b;
    }

    private void styleChip(TextView t, boolean sel) {
        t.setTextColor(sel ? Color.WHITE : Fx.MUTED);
        t.setBackground(sel ? Fx.gradientButton(this, Fx.VIOLET, Fx.CYAN, 12) : Fx.card(this, 0x33FFFFFF, 0, 12));
    }

    private EditText edit(String hint, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Fx.MUTED);
        e.setTextColor(Fx.TEXT);
        e.setTextSize(13);
        e.setBackground(Fx.card(this, 0x33000000, Fx.CARD_STROKE, 10));
        int p = Fx.dpi(this, 10);
        e.setPadding(p, p, p, p);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        e.setGravity(Gravity.START);
        if (multi) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(3);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            e.setSingleLine(true);
        }
        return e;
    }

    private LinearLayout stat(TextView[] holder, int idx, String label, int color) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackground(Fx.card(this, 0x9914193A, Fx.CARD_STROKE, 14));
        int p = Fx.dpi(this, 8);
        box.setPadding(p, p, p, p);
        TextView v = text("0", 18, color, true);
        v.setGravity(Gravity.CENTER);
        TextView l = text(label, 10.5f, Fx.MUTED, false);
        l.setGravity(Gravity.CENTER);
        box.addView(v);
        box.addView(l);
        holder[idx] = v;
        LinearLayout.LayoutParams lp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(Fx.dpi(this, 3), 0, Fx.dpi(this, 3), 0);
        box.setLayoutParams(lp);
        return box;
    }

    // ------------------------------------------------------------ build

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 17) getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        getWindow().setStatusBarColor(Fx.BG0);
        getWindow().setNavigationBarColor(Fx.BG0);

        aurora = new AuroraDrawable(Fx.lowPower(this));
        FrameLayout root = new FrameLayout(this);
        root.setBackground(aurora);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Fx.dpi(this, 16);
        col.setPadding(pad, pad + Fx.dpi(this, 8), pad, pad * 2);
        sv.addView(col);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        // header
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("›", 30, Fx.TEXT, true);
        back.setOnClickListener(v -> finish());
        back.setPadding(Fx.dpi(this, 6), 0, Fx.dpi(this, 14), 0);
        TextView title = text("اسکنر هوشمند IP", 21, Fx.TEXT, true);
        head.addView(back);
        head.addView(title);
        col.addView(head);
        TextView sub = text("پیدا کردن سریع‌ترین IPهای لبه‌ی CDN برای فرانتینگ", 12, Fx.MUTED, false);
        col.addView(sub);

        vpnWarn = text("⚠ VPN روشن است. برای نتیجه‌ی درست، اول اتصال را قطع کن.", 12, Fx.AMBER, true);
        vpnWarn.setVisibility(View.GONE);
        col.addView(vpnWarn);

        // radar
        radar = new RadarView(this);
        col.addView(radar, lp(-1, Fx.dpi(this, 270), 0));
        stageLabel = text("آماده", 13, Fx.CYAN, true);
        stageLabel.setGravity(Gravity.CENTER);
        col.addView(stageLabel, lp(-1, -2, 0));

        // stats row
        LinearLayout stats = new LinearLayout(this);
        stats.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        TextView[] h = new TextView[4];
        stats.addView(stat(h, 0, "بررسی‌شده", Fx.TEXT));
        stats.addView(stat(h, 1, "زنده", Fx.CYAN));
        stats.addView(stat(h, 2, "تأییدشده", Fx.GREEN));
        stats.addView(stat(h, 3, "بهترین", Fx.AMBER));
        stScanned = h[0]; stAlive = h[1]; stVerified = h[2]; stBest = h[3];
        LinearLayout.LayoutParams sl = lp(-1, -2, 0);
        sl.topMargin = Fx.dpi(this, 10);
        col.addView(stats, sl);

        // config card
        LinearLayout cfg = card();
        cfg.addView(text("نوع CDN", 13, Fx.TEXT, true));
        LinearLayout chipRow = new LinearLayout(this);
        String[] names = {"Fastly", "Akamai", "سفارشی"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView c = text(names[i], 13, Fx.MUTED, true);
            c.setGravity(Gravity.CENTER);
            int p = Fx.dpi(this, 10);
            c.setPadding(p, p, p, p);
            LinearLayout.LayoutParams l = lp(0, -2, 1);
            l.setMargins(Fx.dpi(this, 3), Fx.dpi(this, 8), Fx.dpi(this, 3), 0);
            c.setLayoutParams(l);
            c.setOnClickListener(v -> selectPreset(idx));
            chips[i] = c;
            chipRow.addView(c);
        }
        cfg.addView(chipRow);

        countLabel = text("", 13, Fx.TEXT, true);
        LinearLayout.LayoutParams cl = lp(-1, -2, 0);
        cl.topMargin = Fx.dpi(this, 14);
        cfg.addView(countLabel, cl);
        countBar = new SeekBar(this);
        countBar.setMax(COUNTS.length - 1);
        countBar.setProgress(3);
        cfg.addView(countBar);
        costLabel = text("", 11, Fx.MUTED, false);
        cfg.addView(costLabel);

        threadLabel = text("", 13, Fx.TEXT, true);
        LinearLayout.LayoutParams tl = lp(-1, -2, 0);
        tl.topMargin = Fx.dpi(this, 10);
        cfg.addView(threadLabel, tl);
        threadBar = new SeekBar(this);
        threadBar.setMax(THREADS.length - 1);
        threadBar.setProgress(2);
        cfg.addView(threadBar);

        TextView sniT = text("SNI (اختیاری؛ خالی = پیش‌فرض نوع CDN)", 12, Fx.MUTED, false);
        LinearLayout.LayoutParams sl2 = lp(-1, -2, 0);
        sl2.topMargin = Fx.dpi(this, 10);
        cfg.addView(sniT, sl2);
        sniEdit = edit("pypi.org", false);
        cfg.addView(sniEdit);

        LinearLayout rb = new LinearLayout(this);
        rb.setOrientation(LinearLayout.VERTICAL);
        TextView rt = text("رنج‌ها / IPها (CIDR یا تکی، با فاصله یا خط جدید)", 12, Fx.MUTED, false);
        LinearLayout.LayoutParams rtl = lp(-1, -2, 0);
        rtl.topMargin = Fx.dpi(this, 10);
        rb.addView(rt, rtl);
        rangesEdit = edit("104.16.0.0/20\n172.67.0.0/22", true);
        rb.addView(rangesEdit);
        rangesBox = rb;
        rb.setVisibility(View.GONE);
        cfg.addView(rb);

        TextView upd = button("⟳ بروزرسانی رنج‌های Fastly از اینترنت", Color.TRANSPARENT, Color.TRANSPARENT);
        upd.setBackground(Fx.card(this, 0x22FFFFFF, Fx.CARD_STROKE, 12));
        upd.setTextColor(Fx.CYAN);
        upd.setTextSize(12);
        LinearLayout.LayoutParams ul = lp(-1, -2, 0);
        ul.topMargin = Fx.dpi(this, 12);
        upd.setLayoutParams(ul);
        upd.setOnClickListener(v -> refreshFastly(upd));
        cfg.addView(upd);
        col.addView(cfg);

        startBtn = button("شروع اسکن", Fx.VIOLET, Fx.CYAN);
        startBtn.setTextSize(17);
        LinearLayout.LayoutParams stl = lp(-1, -2, 0);
        stl.topMargin = Fx.dpi(this, 16);
        startBtn.setLayoutParams(stl);
        startBtn.setOnClickListener(v -> toggleScan());
        col.addView(startBtn);

        note = text("", 12, Fx.AMBER, false);
        note.setGravity(Gravity.CENTER);
        col.addView(note);

        // results
        resultsCard = card();
        resultsCard.addView(text("🏆 برترین‌ها", 15, Fx.TEXT, true));
        resultsList = new LinearLayout(this);
        resultsList.setOrientation(LinearLayout.VERTICAL);
        resultsCard.addView(resultsList);

        LinearLayout r1 = new LinearLayout(this);
        TextView c5 = button("کپی ۵ تا", 0xFF2B3478, 0xFF3B47A8);
        TextView c10 = button("کپی ۱۰ تا", 0xFF2B3478, 0xFF3B47A8);
        c5.setOnClickListener(v -> copyTop(5));
        c10.setOnClickListener(v -> copyTop(10));
        r1.addView(c5, rowLp());
        r1.addView(c10, rowLp());
        resultsCard.addView(r1, topGap(12));
        LinearLayout r2 = new LinearLayout(this);
        TextView a5 = button("اعمال ۵ تا در تنظیمات", Fx.VIOLET, Fx.PINK);
        TextView a10 = button("اعمال ۱۰ تا در تنظیمات", Fx.VIOLET, Fx.PINK);
        a5.setOnClickListener(v -> apply(5, false));
        a10.setOnClickListener(v -> apply(10, false));
        r2.addView(a5, rowLp());
        r2.addView(a10, rowLp());
        resultsCard.addView(r2, topGap(6));
        TextView go = button("⚡ اعمال ۵ برتر و اتصال", Fx.GREEN, Fx.CYAN);
        go.setTextColor(Fx.BG0);
        go.setOnClickListener(v -> apply(5, true));
        resultsCard.addView(go, topGap(10));
        resultsCard.setVisibility(View.GONE);
        col.addView(resultsCard);

        // listeners
        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { updateLabels(); }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        };
        countBar.setOnSeekBarChangeListener(l);
        threadBar.setOnSeekBarChangeListener(l);
        selectPreset(0);
        updateLabels();
        loadLast();

        // staggered entrance
        for (int i = 0; i < col.getChildCount(); i++) Fx.fadeIn(col.getChildAt(i), 60L * i);
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams l = lp(0, -2, 1);
        l.setMargins(Fx.dpi(this, 3), 0, Fx.dpi(this, 3), 0);
        return l;
    }

    private LinearLayout.LayoutParams topGap(int dp) {
        LinearLayout.LayoutParams l = lp(-1, -2, 0);
        l.topMargin = Fx.dpi(this, dp);
        return l;
    }

    // ------------------------------------------------------------ lifecycle

    @Override protected void onResume() {
        super.onResume();
        aurora.start();
        vpnWarn.setVisibility(vpnActive() ? View.VISIBLE : View.GONE);
        if (!running) startPulse();
    }

    @Override protected void onPause() {
        super.onPause();
        aurora.stop();
        stopPulse();
    }

    @Override protected void onDestroy() {
        if (scanner != null) scanner.cancel();
        super.onDestroy();
    }

    private void startPulse() {
        if (pulse != null || Fx.lowPower(this)) return;
        pulse = ObjectAnimator.ofPropertyValuesHolder(startBtn,
                android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.035f),
                android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 1.035f));
        pulse.setDuration(900);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.start();
    }

    private void stopPulse() {
        if (pulse != null) {
            pulse.cancel();
            pulse = null;
            startBtn.setScaleX(1f);
            startBtn.setScaleY(1f);
        }
    }

    private boolean vpnActive() {
        try {
            if (Build.VERSION.SDK_INT >= 21) {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                for (Network n : cm.getAllNetworks()) {
                    NetworkCapabilities c = cm.getNetworkCapabilities(n);
                    if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    // ------------------------------------------------------------ config

    private void selectPreset(int i) {
        preset = i;
        for (int k = 0; k < 3; k++) styleChip(chips[k], k == i);
        rangesBox.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        sniEdit.setHint(i == 0 ? "pypi.org" : i == 1 ? "(بدون SNI)" : "example.com");
        updateLabels();
    }

    private void updateLabels() {
        int count = COUNTS[countBar.getProgress()];
        int th = THREADS[threadBar.getProgress()];
        countLabel.setText(String.format(Locale.US, "تعداد IP برای اسکن: %,d", count));
        threadLabel.setText("سرعت اسکن (هم‌زمانی): " + th);
        double mb = (count * 250.0 + 500 * 7000.0 + 180 * 7000.0) / 1048576.0;
        costLabel.setText(String.format(Locale.US, "مصرف تقریبی اینترنت: %.0f MB  •  فقط TCP سبک، TLS فقط برای بهترین‌ها", mb));
    }

    private void refreshFastly(final TextView btn) {
        btn.setText("در حال دریافت…");
        new Thread(() -> {
            final String[] r = IpPool.fetchFastly();
            runOnUiThread(() -> {
                if (r != null) {
                    fastlyRanges = r;
                    btn.setText("✓ " + r.length + " رنج Fastly بروز شد");
                } else {
                    btn.setText("دریافت نشد؛ لیست داخلی استفاده می‌شود");
                }
            });
        }).start();
    }

    // ------------------------------------------------------------ scanning

    private void toggleScan() {
        if (running) {
            if (scanner != null) scanner.cancel();
            stageLabel.setText("در حال توقف…");
            return;
        }
        List<long[]> ranges;
        IpScanner.Config cfg = new IpScanner.Config();
        String sni = sniEdit.getText().toString().trim();
        if (preset == 0) {
            ranges = IpPool.parse(fastlyRanges);
            cfg.family = "fastly";
        } else if (preset == 1) {
            ranges = IpPool.parse(IpPool.AKAMAI);
            cfg.family = "akamai";
        } else {
            ranges = IpPool.parse(rangesEdit.getText().toString());
            cfg.family = "any";
            if (ranges.isEmpty()) {
                Toast.makeText(this, "حداقل یک IP یا CIDR معتبر وارد کن", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        cfg.sni = sni;
        cfg.threads = THREADS[threadBar.getProgress()];
        cfg.ips = IpPool.sample(ranges, COUNTS[countBar.getProgress()]);
        if (cfg.ips.length == 0) {
            Toast.makeText(this, "رنج معتبر پیدا نشد", Toast.LENGTH_SHORT).show();
            return;
        }
        lastSni = sni.isEmpty() && preset == 0 ? "pypi.org" : sni;
        if (cfg.family.equals("akamai")) lastSni = sni;

        running = true;
        verifiedCount = 0;
        stopPulse();
        note.setText(cfg.ips.length < COUNTS[countBar.getProgress()]
                ? "رنج انتخابی فقط " + cfg.ips.length + " آدرس دارد؛ همه‌ی آن‌ها اسکن می‌شود." : "");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        startBtn.setText("توقف اسکن");
        startBtn.setBackground(Fx.gradientButton(this, Fx.PINK, Fx.AMBER, 14));
        resultsCard.setVisibility(View.GONE);
        radar.clearBlips();
        radar.setRunning(true);
        radar.setProgress(0f, "0%", "شروع");
        stScanned.setText("0");
        stAlive.setText("0");
        stVerified.setText("0");
        stBest.setText("-");

        final int total = cfg.ips.length;
        scanner = new IpScanner(cfg, new IpScanner.Listener() {
            @Override public void onStage(final int stage, final String label) {
                runOnUiThread(() -> stageLabel.setText("مرحله " + stage + "/3 • " + label));
            }

            @Override public void onProgress(final int stage, final int done, final int tot, final int alive) {
                runOnUiThread(() -> {
                    float f = tot == 0 ? 0 : done / (float) tot;
                    if (stage == 1) {
                        stScanned.setText(String.valueOf(done));
                        stAlive.setText(String.valueOf(alive));
                    } else if (stage == 2) {
                        stVerified.setText(String.valueOf(alive));
                    }
                    radar.setProgress(f, (int) (f * 100) + "%", "مرحله " + stage + " از 3");
                });
            }

            @Override public void onBlip(final String ip, final boolean good) {
                final int seed = ip.hashCode();
                runOnUiThread(() -> radar.addBlip(seed, good));
            }

            @Override public void onDone(final List<IpScanner.Result> ranked, final String msg) {
                runOnUiThread(() -> finishScan(ranked, msg));
            }
        });
        scanner.start();
    }

    private void finishScan(List<IpScanner.Result> ranked, String msg) {
        running = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        radar.setRunning(false);
        startBtn.setText("اسکن دوباره");
        startBtn.setBackground(Fx.gradientButton(this, Fx.VIOLET, Fx.CYAN, 14));
        startPulse();
        note.setText(msg == null ? "" : msg);
        if (ranked.isEmpty()) {
            stageLabel.setText("پایان");
            radar.setProgress(0f, "—", "نتیجه‌ای نبود");
            return;
        }
        lastResults = ranked;
        stageLabel.setText("✓ اسکن کامل شد");
        radar.setProgress(1f, "100%", ranked.size() + " IP سالم");
        stVerified.setText(String.valueOf(ranked.size()));
        stBest.setText(ranked.get(0).medianMs + "ms");
        saveLast(ranked);
        renderResults(ranked);
    }

    private void renderResults(List<IpScanner.Result> ranked) {
        resultsList.removeAllViews();
        resultsCard.setVisibility(View.VISIBLE);
        int n = Math.min(ranked.size(), 20);
        for (int i = 0; i < n; i++) {
            IpScanner.Result r = ranked.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            int p = Fx.dpi(this, 8);
            row.setPadding(p, p, p, p);
            row.setBackground(Fx.card(this, i < 5 ? 0x3322E4FF : i < 10 ? 0x228B5CF6 : 0x11FFFFFF, 0, 10));
            TextView rank = text(String.valueOf(i + 1), 13, i < 5 ? Fx.GREEN : Fx.MUTED, true);
            rank.setMinWidth(Fx.dpi(this, 26));
            TextView ip = text(r.ip, 14, Fx.TEXT, true);
            ip.setTextDirection(View.TEXT_DIRECTION_LTR);
            TextView ms = text(r.medianMs + " ms", 12, Fx.AMBER, true);
            String sp = r.kbps > 0 ? String.format(Locale.US, "  %.0f KB/s", r.kbps) : "";
            TextView s2 = text(sp + (r.fails > 0 ? "  ⚠" + r.fails : ""), 11, Fx.MUTED, false);
            row.addView(rank);
            row.addView(ip, lp(0, -2, 1));
            row.addView(ms);
            row.addView(s2);
            LinearLayout.LayoutParams l = topGap(6);
            row.setLayoutParams(l);
            resultsList.addView(row);
            Fx.fadeIn(row, 40L * i);
        }
    }

    // ------------------------------------------------------------ results actions

    private String topIps(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(n, lastResults.size()); i++) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(lastResults.get(i).ip);
        }
        return sb.toString();
    }

    private void copyTop(int n) {
        if (lastResults.isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("abulix-ips", topIps(n)));
        Toast.makeText(this, Math.min(n, lastResults.size()) + " IP کپی شد", Toast.LENGTH_SHORT).show();
    }

    /** Writes the IP list (and SNI) exactly where the CDN-fronting settings read them from. */
    private void apply(int n, boolean connect) {
        if (lastResults.isEmpty()) return;
        String list = topIps(n);
        try {
            String prefName = getString(R.string.moreOptionsPreferencesName);
            String ipKey = getString(R.string.cdnFrontingCustomIpListPreference);
            String sniKey = getString(R.string.cdnFrontingCustomSniPreference);
            SharedPreferences sp = getSharedPreferences(prefName, MODE_PRIVATE);
            SharedPreferences.Editor ed = sp.edit().putString(ipKey, list);
            if (lastSni != null && !lastSni.isEmpty()) ed.putString(sniKey, lastSni);
            ed.commit();
            AppPreferences tray = new AppPreferences(this);
            tray.migrate(
                    new SharedPreferencesImport(this, prefName, ipKey, ipKey),
                    new SharedPreferencesImport(this, prefName, sniKey, sniKey));
        } catch (Throwable t) {
            Toast.makeText(this, "ذخیره نشد: " + t.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
            return;
        }
        int cnt = Math.min(n, lastResults.size());
        if (connect) {
            Intent i = new Intent(this, MainActivity.class);
            i.putExtra("abulix_reconnect", true);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
            finish();
        } else {
            Toast.makeText(this, cnt + " IP در تنظیمات (آی‌پی‌های لبه CDN) ذخیره شد. برای اثر، دوباره وصل شو.",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------ persistence

    private void saveLast(List<IpScanner.Result> r) {
        try {
            JSONArray a = new JSONArray();
            for (int i = 0; i < Math.min(r.size(), 20); i++) {
                JSONObject o = new JSONObject();
                o.put("ip", r.get(i).ip);
                o.put("ms", r.get(i).medianMs);
                o.put("kbps", r.get(i).kbps);
                o.put("f", r.get(i).fails);
                a.put(o);
            }
            getSharedPreferences(PREF, MODE_PRIVATE).edit().putString("last", a.toString())
                    .putString("sni", lastSni).apply();
        } catch (Throwable ignored) {
        }
    }

    private void loadLast() {
        try {
            SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
            String s = sp.getString("last", null);
            if (s == null) return;
            JSONArray a = new JSONArray(s);
            List<IpScanner.Result> list = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                IpScanner.Result r = new IpScanner.Result();
                r.ip = o.getString("ip");
                r.medianMs = o.optInt("ms");
                r.kbps = o.optDouble("kbps", -1);
                r.fails = o.optInt("f");
                r.verified = true;
                list.add(r);
            }
            if (!list.isEmpty()) {
                lastResults = list;
                lastSni = sp.getString("sni", "");
                renderResults(list);
                stageLabel.setText("آخرین نتیجه‌ی ذخیره‌شده");
            }
        } catch (Throwable ignored) {
        }
    }
}
