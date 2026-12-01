package com.abulix;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.abulix.scan.ScannerActivity;
import com.abulix.stats.UsageStore;
import com.abulix.ui.AuroraDrawable;
import com.abulix.ui.BarsView;
import com.abulix.ui.Fx;
import com.abulix.ui.OrbView;
import com.abulix.ui.SpeedGraphView;
import com.psiphon3.R;
import com.psiphon3.psiphonlibrary.DataTransferStats;
import com.psiphon3.psiphonlibrary.Utils;

import java.util.Locale;

/**
 * Replaces the static Lion & Sun picture on the Home tab with the animated Abulix dashboard:
 * aurora background, live orb, real-time speed + graph, scanner button and 30-day usage.
 * Nothing here touches the tunnel itself; it only reads state the app already has.
 */
public final class HomeFx {
    private final Activity act;
    private final AuroraDrawable aurora;
    private final OrbView orb;
    private final SpeedGraphView graph;
    private final TextView downTv, upTv, statusTv, monthTv, todayTv, scanSub, peakTv;
    private final BarsView bars;
    private final Handler h = new Handler(Looper.getMainLooper());

    private boolean running, connected;
    private long lastT, lastSent, lastRecv;
    private double sd, su, peak;

    private final Runnable usageTick = new Runnable() {
        @Override public void run() {
            refreshUsage();
            h.postDelayed(this, connected ? 30000 : 120000);
        }
    };

    public static HomeFx install(Activity act, View statusLayout, View statusImage) {
        return new HomeFx(act, statusLayout, statusImage);
    }

    private TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private HomeFx(Activity a, View statusLayout, View statusImage) {
        act = a;
        aurora = new AuroraDrawable(Fx.lowPower(a));
        statusLayout.setBackground(aurora);

        ViewGroup parent = (ViewGroup) statusImage.getParent();
        int at = parent.indexOfChild(statusImage);
        statusImage.setVisibility(View.GONE); // kept (hidden) so the stock pulse code keeps working

        // ---- orb (tap = connect / disconnect, same as the bottom button)
        orb = new OrbView(a);
        orb.setCenterText("قطع", "برای اتصال بزن");
        orb.setOnClickListener(v -> {
            if (!com.abulix.creds.Creds.missing(act).isEmpty()) {
                act.startActivity(new Intent(act, com.abulix.creds.CredsActivity.class));
                return;
            }
            View toggle = act.findViewById(R.id.toggleButton);
            if (toggle != null && toggle.isEnabled()) toggle.performClick();
        });
        parent.addView(orb, at + 1, new LinearLayout.LayoutParams(-1, -2));

        statusTv = tv("آماده‌ی اتصال", 15, Fx.TEXT, true);
        statusTv.setGravity(Gravity.CENTER);
        parent.addView(statusTv, at + 2, new LinearLayout.LayoutParams(-1, -2));

        // ---- live speed
        LinearLayout row = new LinearLayout(a);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setBackground(Fx.card(a, 0xAA14193A, Fx.CARD_STROKE, 18));
        int p = Fx.dpi(a, 12);
        row.setPadding(p, p, p, p);
        downTv = tv("0 B/s", 17, Fx.CYAN, true);
        upTv = tv("0 B/s", 17, Fx.PINK, true);
        row.addView(speedBox("▼ دانلود", downTv), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(speedBox("▲ آپلود", upTv), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = Fx.dpi(a, 8);
        parent.addView(row, at + 3, rl);

        graph = new SpeedGraphView(a);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.topMargin = Fx.dpi(a, 8);
        parent.addView(graph, at + 4, gl);
        peakTv = tv("", 11, Fx.MUTED, false);
        peakTv.setGravity(Gravity.CENTER);
        parent.addView(peakTv, at + 5, new LinearLayout.LayoutParams(-1, -2));

        // ---- scanner button
        LinearLayout scan = new LinearLayout(a);
        scan.setOrientation(LinearLayout.VERTICAL);
        scan.setGravity(Gravity.CENTER);
        scan.setBackground(Fx.gradientButton(a, Fx.VIOLET, Fx.CYAN, 18));
        scan.setPadding(p, p + Fx.dpi(a, 2), p, p + Fx.dpi(a, 2));
        scan.setClickable(true);
        TextView st = tv("🛰  اسکنر هوشمند IP", 17, Color.WHITE, true);
        st.setGravity(Gravity.CENTER);
        scanSub = tv("", 11.5f, 0xDDFFFFFF, false);
        scanSub.setGravity(Gravity.CENTER);
        scan.addView(st);
        scan.addView(scanSub);
        scan.setOnClickListener(v -> act.startActivity(new Intent(act, ScannerActivity.class)));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = Fx.dpi(a, 12);
        parent.addView(scan, at + 6, sl);
        if (!Fx.lowPower(a)) {
            android.animation.ObjectAnimator pulse = android.animation.ObjectAnimator.ofPropertyValuesHolder(scan,
                    android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.02f),
                    android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 1.02f));
            pulse.setDuration(1100);
            pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            scan.setTag(pulse);
            scan.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { ((android.animation.ObjectAnimator) v.getTag()).start(); }
                @Override public void onViewDetachedFromWindow(View v) { ((android.animation.ObjectAnimator) v.getTag()).cancel(); }
            });
        }

        // ---- 30-day usage
        LinearLayout use = new LinearLayout(a);
        use.setOrientation(LinearLayout.VERTICAL);
        use.setBackground(Fx.card(a, 0xAA14193A, Fx.CARD_STROKE, 18));
        use.setPadding(p, p, p, p);
        use.addView(tv("📊 مصرف ۳۰ روز اخیر", 14, Fx.TEXT, true));
        monthTv = tv("—", 13, Fx.CYAN, true);
        use.addView(monthTv);
        todayTv = tv("—", 12, Fx.MUTED, false);
        use.addView(todayTv);
        bars = new BarsView(a);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = Fx.dpi(a, 10);
        use.addView(bars, bl);
        TextView cap = tv("هر ستون = یک روز • امروز = آخرین ستون • فقط روی همین گوشی ذخیره می‌شود", 10.5f, Fx.MUTED, false);
        cap.setGravity(Gravity.CENTER);
        use.addView(cap);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-1, -2);
        ul.topMargin = Fx.dpi(a, 12);
        parent.addView(use, at + 7, ul);

        // ---- restyle the stock bottom buttons to match
        styleButton(act.findViewById(R.id.toggleButton), Fx.VIOLET, Fx.CYAN);
        styleButton(act.findViewById(R.id.openBrowserButton), Fx.CYAN, Fx.GREEN);

        // entrance animation
        for (int i = at + 1; i <= at + 7; i++) Fx.fadeIn(parent.getChildAt(i), 70L * (i - at));
    }

    private LinearLayout speedBox(String label, TextView value) {
        LinearLayout b = new LinearLayout(act);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        TextView l = tv(label, 11, Fx.MUTED, false);
        l.setGravity(Gravity.CENTER);
        value.setGravity(Gravity.CENTER);
        b.addView(l);
        b.addView(value);
        return b;
    }

    private void styleButton(View v, int c1, int c2) {
        if (!(v instanceof Button)) return;
        Button b = (Button) v;
        b.setBackground(Fx.gradientButton(act, c1, c2, 0));
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
    }

    // ------------------------------------------------------------ events

    public void onTunnelState(boolean isRunning, boolean isConnected) {
        boolean was = connected;
        running = isRunning;
        connected = isConnected;
        if (isConnected) {
            orb.setState(OrbView.ON);
            statusTv.setText("✓ متصل و محافظت‌شده");
            statusTv.setTextColor(Fx.GREEN);
            orb.setCenterText("وصل", "برای قطع بزن");
            if (!was) {
                lastT = 0;
                peak = 0;
            }
        } else if (isRunning) {
            orb.setState(OrbView.CONNECTING);
            statusTv.setText("در حال اتصال… (IPها و پروتکل‌ها آزمایش می‌شوند)");
            statusTv.setTextColor(Fx.AMBER);
            orb.setCenterText("...", "صبر کن");
        } else {
            orb.setState(OrbView.OFF);
            statusTv.setText("آماده‌ی اتصال");
            statusTv.setTextColor(Fx.TEXT);
            orb.setCenterText("قطع", "برای اتصال بزن");
        }
        if (!isConnected) {
            sd = su = 0;
            lastT = 0;
            orb.setSpeeds(0, 0);
            aurora.setEnergy(0);
            downTv.setText("0 B/s");
            upTv.setText("0 B/s");
            graph.clear();
            if (was) refreshUsage();
        }
    }

    /** Called whenever the service pushes fresh transfer counters (about once per second). */
    public void onStats() {
        if (!connected) return;
        DataTransferStats.DataTransferStatsForUI s = DataTransferStats.getDataTransferStatsForUI();
        long now = SystemClock.elapsedRealtime();
        long sent = s.getTotalBytesSent(), recv = s.getTotalBytesReceived();
        if (lastT != 0 && now > lastT) {
            double dt = (now - lastT) / 1000.0;
            double d = Math.max(0, recv - lastRecv) / dt;
            double u = Math.max(0, sent - lastSent) / dt;
            sd = sd * 0.4 + d * 0.6;
            su = su * 0.4 + u * 0.6;
            peak = Math.max(peak, sd);
            downTv.setText(Fx.rate(sd));
            upTv.setText(Fx.rate(su));
            orb.setSpeeds(sd, su);
            aurora.setEnergy((float) Math.min(1.0, Math.log10(Math.max(1, sd + su)) / 7.0));
            graph.push(sd, su);
            peakTv.setText(String.format(Locale.US, "اوج: %s  •  این نشست: ▼%s ▲%s", Fx.rate(peak),
                    Fx.bytes(recv), Fx.bytes(sent)));
        }
        lastT = now;
        lastSent = sent;
        lastRecv = recv;
        orb.setCenterText("وصل", Utils.elapsedTimeToDisplay(s.getElapsedTime()));
    }

    public void onResume() {
        aurora.start();
        refreshScanSub();
        if (!connected && !running && !com.abulix.creds.Creds.missing(act).isEmpty()) {
            statusTv.setText("⚠ اطلاعات اتصال سایفون وارد نشده؛ لمس کن تا وارد کنی");
            statusTv.setTextColor(Fx.AMBER);
            statusTv.setOnClickListener(v -> act.startActivity(new Intent(act, com.abulix.creds.CredsActivity.class)));
        }
        h.removeCallbacks(usageTick);
        h.post(usageTick);
    }

    public void onPause() {
        aurora.stop();
        h.removeCallbacksAndMessages(null);
    }

    private void refreshScanSub() {
        try {
            SharedPreferences sp = act.getSharedPreferences(act.getString(R.string.moreOptionsPreferencesName),
                    Context.MODE_PRIVATE);
            String list = sp.getString(act.getString(R.string.cdnFrontingCustomIpListPreference), "");
            int n = 0;
            for (String t : list.split("[\\s,;]+")) if (!t.isEmpty()) n++;
            scanSub.setText(n > 0 ? n + " IP اسکن‌شده فعال است • برای پیدا کردن بهترها لمس کن"
                    : "تا ۱۰۰٬۰۰۰ IP • بهترین‌ها را پیدا و مستقیم در تنظیمات بگذار");
        } catch (Throwable t) {
            scanSub.setText("");
        }
    }

    private void refreshUsage() {
        try {
            UsageStore.Day[] d = UsageStore.last30(act);
            long[] dn = new long[30], up = new long[30];
            long td = 0, tu = 0, ts = 0;
            for (int i = 0; i < 30; i++) {
                dn[i] = d[i].down;
                up[i] = d[i].up;
                td += d[i].down;
                tu += d[i].up;
                ts += d[i].secs;
            }
            monthTv.setText(String.format(Locale.US, "ثبت شده: ▼ %s   ▲ %s   ⏱ %dh %02dm",
                    Fx.bytes(td), Fx.bytes(tu), ts / 3600, (ts % 3600) / 60));
            todayTv.setText(String.format(Locale.US, "امروز: ▼ %s   ▲ %s", Fx.bytes(d[29].down), Fx.bytes(d[29].up)));
            bars.setData(dn, up);
        } catch (Throwable ignored) {
        }
    }
}
