package com.abulix.scan;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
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

import java.util.List;
import java.util.Locale;

/**
 * Scanner screen that uses Shir-o-Khorshid's OWN method: the tunnel core scans the candidate IPs
 * itself (FrontedMeekCDNScanSpec) while connecting and keeps the best edge. This screen builds
 * the candidate list (IPs sampled from the CDN ranges, up to 100,000 via CIDR) and the SNI,
 * stores them in the app's CDN-fronting settings and (re)connects.
 */
public class ScannerActivity extends AppCompatActivity {
    private static final int[] COUNTS = {50, 100, 300, 1000, 3000, 5000, 100000};
    private AuroraDrawable aurora;
    private RadarView radar;
    private int preset = 0;
    private final TextView[] chips = new TextView[3];
    private EditText sni, ranges;
    private TextView countLabel, info;
    private SeekBar bar;
    private View rangesBox;

    private TextView tv(String s, float sp, int c, boolean b) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(c);
        if (b) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView btn(String s, int c1, int c2) {
        TextView t = tv(s, 16, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        int p = Fx.dpi(this, 15);
        t.setPadding(p, p, p, p);
        t.setBackground(Fx.gradientButton(this, c1, c2, 16));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = Fx.dpi(this, 12);
        t.setLayoutParams(l);
        t.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).start();
            else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(1f).scaleY(1f).setDuration(150).start();
            return false;
        });
        return t;
    }

    private EditText edit(String hint, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0x66FFFFFF);
        e.setTextColor(Fx.TEXT);
        e.setTextSize(14);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        e.setGravity(Gravity.START);
        e.setBackground(Fx.card(this, 0x66000000, Fx.CARD_STROKE, 12));
        int p = Fx.dpi(this, 12);
        e.setPadding(p, p, p, p);
        e.setInputType(multi ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (multi) e.setMinLines(3);
        return e;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        aurora = new AuroraDrawable(Fx.lowPower(this));
        ScrollView sv = new ScrollView(this);
        sv.setBackground(aurora);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Fx.dpi(this, 18);
        col.setPadding(pad, pad * 2, pad, pad * 2);
        sv.addView(col);
        setContentView(sv);

        col.addView(tv("🛰 اسکنر IP", 24, Fx.TEXT, true));
        col.addView(tv("با روش خود شیر و خورشید: هسته هنگام اتصال، IPهای لیست را اسکن می‌کند و بهترین را نگه می‌دارد.", 12.5f, Fx.MUTED, false));

        radar = new RadarView(this);
        radar.setRunning(true);
        radar.setProgress(0.0f, "◎", "آماده");
        col.addView(radar, new LinearLayout.LayoutParams(-1, Fx.dpi(this, 230)));

        LinearLayout chipRow = new LinearLayout(this);
        String[] names = {"Fastly", "Akamai", "سفارشی"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView c = tv(names[i], 15, Fx.MUTED, true);
            c.setGravity(Gravity.CENTER);
            int p = Fx.dpi(this, 13);
            c.setPadding(p, p, p, p);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
            l.setMargins(Fx.dpi(this, 4), 0, Fx.dpi(this, 4), 0);
            c.setLayoutParams(l);
            c.setOnClickListener(v -> select(idx));
            chips[i] = c;
            chipRow.addView(c);
        }
        col.addView(chipRow);

        countLabel = tv("", 14, Fx.TEXT, true);
        countLabel.setPadding(0, Fx.dpi(this, 16), 0, 0);
        col.addView(countLabel);
        bar = new SeekBar(this);
        bar.setMax(COUNTS.length - 1);
        bar.setProgress(3);
        bar.setPadding(Fx.dpi(this, 6), Fx.dpi(this, 10), Fx.dpi(this, 6), Fx.dpi(this, 10));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { upd(); }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        col.addView(bar);
        info = tv("", 11.5f, Fx.MUTED, false);
        col.addView(info);

        TextView st = tv("SNI (اختیاری)", 13, Fx.MUTED, false);
        st.setPadding(0, Fx.dpi(this, 12), 0, Fx.dpi(this, 4));
        col.addView(st);
        sni = edit("خالی = پیش‌فرض خود برنامه", false);
        col.addView(sni);

        LinearLayout rb = new LinearLayout(this);
        rb.setOrientation(LinearLayout.VERTICAL);
        TextView rt = tv("رنج‌ها (CIDR یا IP، با فاصله/خط جدید)", 13, Fx.MUTED, false);
        rt.setPadding(0, Fx.dpi(this, 12), 0, Fx.dpi(this, 4));
        rb.addView(rt);
        ranges = edit("104.16.0.0/20", true);
        rb.addView(ranges);
        rb.setVisibility(View.GONE);
        rangesBox = rb;
        col.addView(rb);

        TextView go = btn("⚡ ساخت لیست، ذخیره و اتصال", Fx.GREEN, Fx.CYAN);
        go.setTextColor(Fx.BG0);
        go.setOnClickListener(v -> apply(true));
        col.addView(go);
        TextView save = btn("فقط ذخیره در تنظیمات", Fx.VIOLET, Fx.PINK);
        save.setOnClickListener(v -> apply(false));
        col.addView(save);
        select(0);
        for (int i = 0; i < col.getChildCount(); i++) Fx.fadeIn(col.getChildAt(i), 50L * i);
    }

    private void select(int i) {
        preset = i;
        for (int k = 0; k < 3; k++) {
            chips[k].setTextColor(k == i ? Color.WHITE : Fx.MUTED);
            chips[k].setBackground(k == i ? Fx.gradientButton(this, Fx.VIOLET, Fx.CYAN, 14) : Fx.card(this, 0x33FFFFFF, 0, 14));
        }
        rangesBox.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        upd();
    }

    private void upd() {
        int n = COUNTS[bar.getProgress()];
        countLabel.setText(n >= 100000 ? "همه‌ی رنج‌ها (تا ۱۰۰٬۰۰۰ IP، به‌صورت CIDR)"
                : String.format(Locale.US, "تعداد IP کاندید: %,d", n));
        info.setText(n >= 100000 ? "هسته خودش از داخل رنج‌ها نمونه می‌گیرد و اسکن می‌کند."
                : "این تعداد IP تصادفی از رنج انتخابی ساخته و به هسته داده می‌شود.");
    }

    private List<long[]> chosen() {
        if (preset == 0) return IpPool.parse(IpPool.FASTLY);
        if (preset == 1) return IpPool.parse(IpPool.AKAMAI);
        return IpPool.parse(ranges.getText().toString());
    }

    private void apply(boolean connect) {
        List<long[]> r = chosen();
        if (r.isEmpty()) {
            Toast.makeText(this, "رنج معتبر وارد کن", Toast.LENGTH_SHORT).show();
            return;
        }
        int n = COUNTS[bar.getProgress()];
        String list;
        if (n >= 100000) {
            StringBuilder sb = new StringBuilder();
            String[] src = preset == 0 ? IpPool.FASTLY : preset == 1 ? IpPool.AKAMAI : ranges.getText().toString().trim().split("[\\s,;]+");
            for (String s : src) if (!s.isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append(s);
            list = sb.toString();
        } else {
            list = android.text.TextUtils.join("\n", IpPool.sample(r, n));
        }
        try {
            String prefName = getString(R.string.moreOptionsPreferencesName);
            String ipKey = getString(R.string.cdnFrontingCustomIpListPreference);
            String sniKey = getString(R.string.cdnFrontingCustomSniPreference);
            SharedPreferences sp = getSharedPreferences(prefName, MODE_PRIVATE);
            SharedPreferences.Editor ed = sp.edit().putString(ipKey, list);
            String s = sni.getText().toString().trim();
            if (!s.isEmpty()) ed.putString(sniKey, s);
            ed.commit();
            new AppPreferences(this).migrate(
                    new SharedPreferencesImport(this, prefName, ipKey, ipKey),
                    new SharedPreferencesImport(this, prefName, sniKey, sniKey));
        } catch (Throwable t) {
            Toast.makeText(this, "ذخیره نشد: " + t.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
            return;
        }
        radar.setProgress(1f, "✓", "ذخیره شد");
        if (connect) {
            Intent i = new Intent(this, MainActivity.class);
            i.putExtra("abulix_reconnect", true);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
            finish();
        } else {
            Toast.makeText(this, "در تنظیمات ذخیره شد", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onResume() { super.onResume(); aurora.start(); }
    @Override protected void onPause() { super.onPause(); aurora.stop(); }
}
