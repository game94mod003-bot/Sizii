package com.abulix.creds;

import android.content.Context;

import com.psiphon3.psiphonlibrary.EmbeddedValues;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;

/**
 * Psiphon connection credentials that can be pasted inside the app (no rebuild needed).
 * Stored as one JSON file; applied on top of whatever was compiled in. Accepted keys (any spelling style):
 * PropagationChannelId, SponsorId, RemoteServerListSignaturePublicKey, RemoteServerListURLs,
 * ObfuscatedServerListRootURLs, ServerEntrySignaturePublicKey, ExchangeObfuscationKey, EmbeddedServerEntries.
 */
public final class Creds {
    private Creds() {}

    private static final String FILE = "abulix_creds.json";

    private static File file(Context c) { return new File(c.getFilesDir(), FILE); }

    private static String norm(String k) { return k.replaceAll("[^A-Za-z]", "").toLowerCase(); }

    public static String read(Context c) {
        try {
            File f = file(c);
            if (!f.exists()) return "";
            FileInputStream in = new FileInputStream(f);
            byte[] b = new byte[(int) f.length()];
            int n = in.read(b);
            in.close();
            return new String(b, 0, Math.max(n, 0), "UTF-8");
        } catch (Throwable t) { return ""; }
    }

    /** Validates + saves. Returns null on success or a Persian error message. */
    public static String save(Context c, String text) {
        try {
            JSONObject o = new JSONObject(text.trim());
            if (o.length() == 0) return "JSON خالی است";
            FileOutputStream out = new FileOutputStream(file(c));
            out.write(o.toString().getBytes("UTF-8"));
            out.close();
            apply(c);
            return null;
        } catch (Throwable t) {
            return "JSON معتبر نیست: " + t.getMessage();
        }
    }

    private static String str(JSONObject o, String... names) {
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            String nk = norm(k);
            for (String n : names) {
                if (nk.equals(norm(n))) {
                    Object v = o.opt(k);
                    if (v instanceof JSONArray) return v.toString();
                    return v == null ? "" : String.valueOf(v).trim();
                }
            }
        }
        return "";
    }

    /** Copies saved values over the compiled-in ones. Safe to call repeatedly / in any process. */
    public static void apply(Context c) {
        try {
            String raw = read(c);
            if (raw.isEmpty()) return;
            JSONObject o = new JSONObject(raw);
            String v;
            if (!(v = str(o, "PropagationChannelId", "PSIPHON_PROPAGATION_CHANNEL_ID")).isEmpty()) EmbeddedValues.PROPAGATION_CHANNEL_ID = v;
            if (!(v = str(o, "SponsorId", "PSIPHON_SPONSOR_ID")).isEmpty()) EmbeddedValues.SPONSOR_ID = v;
            if (!(v = str(o, "RemoteServerListSignaturePublicKey", "PSIPHON_REMOTE_SERVER_LIST_SIGNATURE_PUBLIC_KEY")).isEmpty()) EmbeddedValues.REMOTE_SERVER_LIST_SIGNATURE_PUBLIC_KEY = v;
            if (!(v = str(o, "RemoteServerListURLs", "PSIPHON_REMOTE_SERVER_LIST_URLS_JSON")).isEmpty()) EmbeddedValues.REMOTE_SERVER_LIST_URLS_JSON = asJsonArray(v);
            if (!(v = str(o, "ObfuscatedServerListRootURLs", "PSIPHON_OBFUSCATED_SERVER_LIST_ROOT_URLS_JSON")).isEmpty()) EmbeddedValues.OBFUSCATED_SERVER_LIST_ROOT_URLS_JSON = asJsonArray(v);
            if (!(v = str(o, "ServerEntrySignaturePublicKey", "PSIPHON_SERVER_ENTRY_SIGNATURE_PUBLIC_KEY")).isEmpty()) EmbeddedValues.SERVER_ENTRY_SIGNATURE_PUBLIC_KEY = v;
            if (!(v = str(o, "ExchangeObfuscationKey", "PSIPHON_SERVER_ENTRY_EXCHANGE_OBFUSCATION_KEY")).isEmpty()) EmbeddedValues.SERVER_ENTRY_EXCHANGE_OBFUSCATION_KEY = v;
            if (!(v = str(o, "EmbeddedServerEntries", "PSIPHON_EMBEDDED_SERVER_LIST")).isEmpty()) {
                ArrayList<String> l = new ArrayList<>();
                if (v.startsWith("[")) {
                    JSONArray a = new JSONArray(v);
                    for (int i = 0; i < a.length(); i++) l.add(a.getString(i).trim());
                } else {
                    for (String s : v.split("\\s+")) if (!s.isEmpty()) l.add(s);
                }
                EmbeddedValues.EMBEDDED_SERVER_LIST = l.toArray(new String[0]);
            }
        } catch (Throwable ignored) {
        }
    }

    private static String asJsonArray(String v) {
        v = v.trim();
        if (v.startsWith("[")) return v;
        return new JSONArray().put(v).toString();
    }

    private static boolean zero(String s) { return s == null || s.isEmpty() || s.matches("0+"); }

    /** What is still missing for the core to start; empty list = ready. */
    public static java.util.List<String> missing(Context c) {
        apply(c);
        java.util.List<String> m = new ArrayList<>();
        if (zero(EmbeddedValues.PROPAGATION_CHANNEL_ID)) m.add("PropagationChannelId");
        if (zero(EmbeddedValues.SPONSOR_ID)) m.add("SponsorId");
        if (EmbeddedValues.REMOTE_SERVER_LIST_SIGNATURE_PUBLIC_KEY == null || EmbeddedValues.REMOTE_SERVER_LIST_SIGNATURE_PUBLIC_KEY.isEmpty())
            m.add("RemoteServerListSignaturePublicKey");
        return m;
    }
}
