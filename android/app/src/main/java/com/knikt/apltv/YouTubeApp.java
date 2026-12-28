package com.knikt.apltv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/**
 * (3.8.7, Reddit 28/12) The app that opens a YouTube video's link. Since Android 12 a link goes to the browser unless the app
 * that takes it is approved for the site or allowed by hand in Android's settings: on a projector the "browser" was Downloader. So: the app
 * chosen on the device when it is not a browser, else YouTube or SmartTube when one is installed, else the link as it is.
 */
final class YouTubeApp {
    private YouTubeApp() {}

    // SmartTube's names of now, then its older ones; the YouTube apps of Android TV, Fire TV and phones
    private static final String[] TV = {
        "org.smarttube.stable", "org.smarttube.beta", "app.smarttube", "app.smarttube.fdroid",
        "com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta", "com.liskovsoft.smarttubetv",
        "com.google.android.youtube.tv", "com.amazon.firetv.youtube", "com.google.android.youtube"
    };

    /** The link given to the right app; the same link when there is none. */
    static Intent pick(Context c, Intent link) {
        PackageManager pm = c.getPackageManager();
        List<String> can = takers(pm, link), web = takers(pm, new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.org/")).addCategory(Intent.CATEGORY_BROWSABLE));
        can.removeAll(web);
        can.remove(c.getPackageName());
        ResolveInfo now = pm.resolveActivity(link, PackageManager.MATCH_DEFAULT_ONLY);
        if (now != null && now.activityInfo != null && can.contains(now.activityInfo.packageName)) return link;
        List<String> order = new ArrayList<>();
        // a phone or a tablet: its own YouTube first
        if (pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) && !pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) order.add("com.google.android.youtube");
        for (String p : TV) if (!order.contains(p)) order.add(p);
        for (String p : can) if (!order.contains(p)) order.add(p);
        for (String p : order) {
            Intent i = new Intent(link).setPackage(p);
            if (i.resolveActivity(pm) != null) return i;
        }
        return link;
    }

    private static List<String> takers(PackageManager pm, Intent i) {
        List<String> out = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(i, PackageManager.MATCH_ALL)) if (r.activityInfo != null && !out.contains(r.activityInfo.packageName)) out.add(r.activityInfo.packageName);
        return out;
    }
}
