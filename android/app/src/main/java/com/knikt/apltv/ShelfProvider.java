package com.knikt.apltv;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/* APL Launcher's Top Shelf on Android: what you were watching and your last channel.
   On Samsung and LG, APL TV writes this list in /tmp/apltv-shelf.json for APL Launcher. Android apps share no
   such folder: APL TV keeps it in its own files (js/app.js pushShelf, through MainActivity's Bridge.shelf) and
   hands it over here, to APL Launcher only (its package name AND its signing certificate). Titles, pictures,
   progress and the ids to open them in APL TV: no address, no account, as on Samsung.
   content://com.knikt.apltv.shelf/shelf (com.aplsuite.apltv.shelf for a store's app), one row, one column "json".
   docs/launcher-link.md: /link, what plays, the alerts and the shared profiles, the same way; /find?q=<words>, the
   lines of the names' file that have these words, for the launcher's Search; and call("do", "playpause" | "pause" |
   "sleep:<ms>"), a word to the page when it is there. */
public class ShelfProvider extends ContentProvider {
    static final String FILE = "apltv-shelf.json";
    static final int MAX = 60000;
    static final String OUT = "apltv-shelf-out.json";        // the same lists for the launcher, without a provider's address in a picture (js/launcherlink.js clean)
    static final String LINK = "apltv-link.json", FIND = "apltv-find.txt";
    static final int LINK_MAX = 24000, FIND_MAX = 3000000, FOUND = 120;
    private static final String LAUNCHER = "com.knikt.apllauncher", LAUNCHER_STORE = "com.aplsuite.apllauncher";
    // APL Launcher's own key (docs/android.md of APL Launcher): CN=APL Launcher, O=Gero Corp., C=FR
    private static final String LAUNCHER_CERT = "d93ce36b3cd7011e01817ff319c1ae386a8c48489de006ef0f6153876bd686a6";
    /* (3.9) APL Launcher from Google Play, signed again by Google with keys of its own (Play Console, App signing, read on December 30, 2026): the
       one in use, its post-quantum one, and the first one (an Android that does not know a changed key shows that one). For the store's package only */
    private static final String[] STORE_CERTS = {
        "3486cfe06e463a33a3636fb8a0d6969d342dd523cc722a3a3bb1a5e0ba035698",
        "5fc016bf9c579eeb03e7abe65a204088861a2a2a90379deaf399d97650308dfb",
        "8e3a4ad1df170f74bd81b9bf9f68a678ca316f4c294084b52dc845c0fa76f3cb" };

    @Override public boolean onCreate() { return true; }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        if (!fromLauncher()) return null;
        MatrixCursor c = new MatrixCursor(new String[] { "json" });
        String part = uri.getLastPathSegment();
        if ("find".equals(part)) {
            for (String l : find(getContext(), uri.getQueryParameter("q"))) c.addRow(new Object[] { l });
            return c;
        }
        String json = "link".equals(part) ? read(getContext(), LINK, LINK_MAX * 3) : read(getContext(), OUT, MAX * 3);
        if (json == null && !"link".equals(part) && !new File(getContext().getFilesDir(), OUT).exists()) json = read(getContext());           // written by the APL TV before this one
        if (json != null) c.addRow(new Object[] { json });
        return c;
    }

    @Override public String getType(Uri uri) { return "application/json"; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!"do".equals(method) || arg == null || !arg.matches("playpause|pause|play|sleep:\\d{1,15}") || !fromLauncher()) return null;
        Bundle b = new Bundle();
        b.putBoolean("ok", MainActivity.launcherSays(arg));
        return b;
    }

    /* The names of the lists, sent by the page in parts: written beside the file, put in its place once whole */
    static synchronized boolean findPart(Context ctx, String text, boolean first, boolean end) {
        if (text == null) return false;
        File f = new File(ctx.getFilesDir(), FIND), tmp = new File(ctx.getFilesDir(), FIND + ".tmp");
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        if ((first ? 0 : tmp.length()) + b.length > FIND_MAX) { tmp.delete(); return false; }
        try (FileOutputStream out = new FileOutputStream(tmp, !first)) { out.write(b); }
        catch (Exception e) { Log.w("APLTV", "find: " + e); return false; }
        return !end || tmp.renameTo(f);
    }
    /* The first line (whose lists, how many), then those where every word asked begins a word */
    static List<String> find(Context ctx, String q) {
        List<String> out = new ArrayList<>();
        File f = new File(ctx.getFilesDir(), FIND);
        String[] w = q == null ? new String[0] : q.trim().split("\\s+");
        if (!f.isFile() || w.length == 0 || w[0].isEmpty() || q.length() > 80) return out;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 65536)) {
            String l = in.readLine();
            if (l == null || !l.startsWith("#|")) return out;
            out.add(l);
            while (out.size() <= FOUND && (l = in.readLine()) != null) {
                int bar = l.indexOf('|');
                boolean all = bar > 0;
                for (int i = 0; all && i < w.length; i++) {
                    int at = l.startsWith(w[i]) ? 0 : l.indexOf(" " + w[i]);
                    all = at >= 0 && at < bar;
                }
                if (all) out.add(l);
            }
        } catch (Exception e) { Log.w("APLTV", "find: " + e); }
        return out;
    }

    /* Written by APL TV's page; read only here */
    static void write(Context ctx, String json) { write(ctx, json, FILE, MAX); }
    static void writeOut(Context ctx, String json) { write(ctx, json, OUT, MAX); }
    static void writeLink(Context ctx, String json) { write(ctx, json, LINK, LINK_MAX); }
    private static synchronized void write(Context ctx, String json, String name, int max) {
        if (json == null || json.length() > max || !json.startsWith("{")) return;
        File f = new File(ctx.getFilesDir(), name), tmp = new File(ctx.getFilesDir(), name + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { Log.w("APLTV", "shelf: " + e); return; }
        if (!tmp.renameTo(f)) Log.w("APLTV", "shelf: not saved");
    }

    static String read(Context ctx) { return read(ctx, FILE, MAX); }
    private static String read(Context ctx, String name, int max) {
        File f = new File(ctx.getFilesDir(), name);
        if (!f.isFile() || f.length() > max) return null;
        byte[] b = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return new String(b, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }

    private boolean fromLauncher() {
        Context ctx = getContext();
        String pkg = Build.VERSION.SDK_INT >= 19 ? getCallingPackage() : null;
        if (ctx == null || !(LAUNCHER.equals(pkg) || LAUNCHER_STORE.equals(pkg))) return false;
        try {
            PackageManager pm = ctx.getPackageManager();
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo == null || pi.signingInfo.hasMultipleSigners()) return false;
                sigs = pi.signingInfo.getSigningCertificateHistory();
            } else {
                @SuppressWarnings("deprecation")
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
                sigs = pi.signatures;
            }
            if (sigs == null) return false;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Signature s : sigs) {
                StringBuilder hex = new StringBuilder();
                for (byte x : md.digest(s.toByteArray())) hex.append(String.format("%02x", x));
                if (LAUNCHER_CERT.equals(hex.toString())) return true;
                if (LAUNCHER_STORE.equals(pkg)) for (String k : STORE_CERTS) if (k.equals(hex.toString())) return true;
            }
        } catch (Exception e) { Log.w("APLTV", "shelf: " + e); }
        Log.w("APLTV", "shelf: refused to " + pkg);
        return false;
    }
}
