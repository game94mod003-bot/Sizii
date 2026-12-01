package com.abulix.creds;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.abulix.ui.AuroraDrawable;
import com.abulix.ui.Fx;

import java.util.List;

/** Paste-your-Psiphon-credentials screen. Without them the core refuses to start. */
public class CredsActivity extends AppCompatActivity {
    private EditText edit;
    private TextView status;
    private AuroraDrawable aurora;

    private TextView tv(String s, float sp, int c, boolean b) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(c);
        if (b) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView btn(String s, int c1, int c2) {
        TextView t = tv(s, 15, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        int p = Fx.dpi(this, 14);
        t.setPadding(p, p, p, p);
        t.setBackground(Fx.gradientButton(this, c1, c2, 14));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = Fx.dpi(this, 10);
        t.setLayoutParams(l);
        return t;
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

        col.addView(tv("🔑 اطلاعات اتصال سایفون", 22, Fx.TEXT, true));
        TextView info = tv("هسته‌ی سایفون بدون این اطلاعات روشن نمی‌شود (ارور «missing RemoteServerListSignaturePublicKey»).\n"
                + "این مقادیر را فقط سازنده‌ی نسخه‌ی اصلی شیر و خورشید یا سایفون می‌دهد؛ برنامه نمی‌تواند آن‌ها را بسازد.\n"
                + "اگر داری، به‌صورت JSON اینجا بچسبان:", 13, Fx.MUTED, false);
        info.setPadding(0, Fx.dpi(this, 8), 0, Fx.dpi(this, 10));
        col.addView(info);

        edit = new EditText(this);
        edit.setText(Creds.read(this));
        edit.setHint("{\n \"PropagationChannelId\": \"...\",\n \"SponsorId\": \"...\",\n \"RemoteServerListSignaturePublicKey\": \"...\",\n \"RemoteServerListURLs\": [\"https://...\"],\n \"ServerEntrySignaturePublicKey\": \"...\",\n \"ExchangeObfuscationKey\": \"...\",\n \"EmbeddedServerEntries\": [\"...\"]\n}");
        edit.setHintTextColor(0x66FFFFFF);
        edit.setTextColor(Fx.TEXT);
        edit.setTextSize(12);
        edit.setTextDirection(View.TEXT_DIRECTION_LTR);
        edit.setGravity(Gravity.START | Gravity.TOP);
        edit.setMinLines(10);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        edit.setBackground(Fx.card(this, 0x66000000, Fx.CARD_STROKE, 12));
        edit.setPadding(pad, pad, pad, pad);
        col.addView(edit);

        TextView paste = btn("📋 چسباندن از کلیپ‌بورد", 0xFF2B3478, 0xFF3B47A8);
        paste.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData d = cm.getPrimaryClip();
            if (d != null && d.getItemCount() > 0) edit.setText(d.getItemAt(0).coerceToText(this));
        });
        col.addView(paste);
        TextView save = btn("ذخیره", Fx.VIOLET, Fx.CYAN);
        save.setOnClickListener(v -> {
            String err = Creds.save(this, edit.getText().toString());
            if (err != null) show(err, Fx.PINK);
            else refresh();
        });
        col.addView(save);
        status = tv("", 13, Fx.AMBER, true);
        status.setPadding(0, Fx.dpi(this, 12), 0, 0);
        col.addView(status);
        refresh();
    }

    private void show(String s, int color) {
        status.setText(s);
        status.setTextColor(color);
    }

    private void refresh() {
        List<String> m = Creds.missing(this);
        if (m.isEmpty()) show("✓ اطلاعات کافی است. برگرد و وصل شو.", Fx.GREEN);
        else show("هنوز کم است: " + android.text.TextUtils.join("، ", m), Fx.AMBER);
    }

    @Override protected void onResume() { super.onResume(); aurora.start(); }
    @Override protected void onPause() { super.onPause(); aurora.stop(); }
}
