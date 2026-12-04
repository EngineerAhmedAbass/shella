package com.shella.alwan;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.webkit.WebView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Downloads a new APK inside the app and opens Android's installer on it, so players never leave for the browser.
 * Progress goes back to the page as window.shellaUpdate(state, percent).
 */
final class Updater {
    static final String ALLOWED = "https://github.com/EngineerAhmedAbass/shella/";
    private static volatile boolean running;
    /** Set when we sent the player to allow installs from this app; the install resumes when they come back. */
    private static volatile boolean waitingForPermission;

    private Updater() {
    }

    /** Android 7+ hands the file to the installer through UpdateProvider; older versions read it from app storage. */
    static File apkFile(Activity a) {
        File dir = Build.VERSION.SDK_INT >= 24 ? new File(a.getCacheDir(), "updates") : a.getExternalFilesDir(null);
        if (dir == null) dir = new File(a.getCacheDir(), "updates");
        dir.mkdirs();
        return new File(dir, "update.apk");
    }

    static void start(final Activity a, final WebView web, final String url) {
        if (url == null || !url.startsWith(ALLOWED) || running) return;
        running = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File out = apkFile(a);
                    File part = new File(out.getPath() + ".part");
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setInstanceFollowRedirects(true);
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                    long total = c.getContentLength();
                    long got = 0;
                    int last = -1;
                    try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(part)) {
                        byte[] buf = new byte[32768];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            o.write(buf, 0, n);
                            got += n;
                            int pct = total > 0 ? (int) (got * 100 / total) : -1;
                            if (pct != last) {
                                last = pct;
                                report(web, "dl", pct);
                            }
                        }
                    }
                    if (total > 0 && got != total) throw new Exception("short download");
                    if (out.exists()) out.delete();
                    if (!part.renameTo(out)) throw new Exception("rename failed");
                    out.setReadable(true, false);
                    a.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            install(a, web);
                        }
                    });
                } catch (Exception e) {
                    report(web, "err", 0);
                } finally {
                    running = false;
                }
            }
        }).start();
    }

    static void install(Activity a, WebView web) {
        File f = apkFile(a);
        if (!f.exists()) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            // One time only: Android asks the player to let this app install updates.
            waitingForPermission = true;
            report(web, "perm", 100);
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            } catch (Exception e) {
                report(web, "err", 0);
            }
            return;
        }
        waitingForPermission = false;
        Intent i = new Intent(Intent.ACTION_VIEW);
        if (Build.VERSION.SDK_INT >= 24) {
            i.setDataAndType(Uri.parse("content://" + UpdateProvider.AUTHORITY + "/update.apk"), "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            i.setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive");
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            a.startActivity(i);
            report(web, "install", 100);
        } catch (Exception e) {
            report(web, "err", 0);
        }
    }

    /** Called from onResume: if the player just allowed installs, carry on with the install. */
    static void resume(Activity a, WebView web) {
        if (!waitingForPermission) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            report(web, "perm", 100);
            return;
        }
        install(a, web);
    }

    private static void report(final WebView web, final String state, final int pct) {
        web.post(new Runnable() {
            @Override
            public void run() {
                web.evaluateJavascript("window.shellaUpdate&&window.shellaUpdate('" + state + "'," + pct + ")", null);
            }
        });
    }
}
