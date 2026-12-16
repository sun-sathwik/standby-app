package com.sath.standby;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Checks this repo's GitHub releases for a newer build and installs it.
 * Builds are tagged build-N, and N is also the app's versionCode.
 */
final class Updater {
    static final String ACTION_STATUS = "com.sath.standby.INSTALL_STATUS";
    private static final String LATEST = "https://api.github.com/repos/sun-sathwik/standby-app/releases/latest";
    private static final long EVERY = 6 * 3600000L;

    private final Activity a;
    private boolean busy;
    private String pendingUrl;
    private int pendingBuild;
    private AlertDialog progress;

    Updater(Activity a) {
        this.a = a;
    }

    long installedBuild() {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).getLongVersionCode();
        } catch (Exception e) {
            return 0;
        }
    }

    /** Called when the app comes to the front: checks at most every few hours, quietly. */
    void maybeCheck() {
        if (pendingUrl != null && a.getPackageManager().canRequestPackageInstalls()) {
            // back from the "Install unknown apps" screen with permission now on
            String u = pendingUrl;
            pendingUrl = null;
            download(u, pendingBuild);
            return;
        }
        long last = Prefs.sp(a).getLong("updCheck", 0);
        if (System.currentTimeMillis() - last < EVERY) return;
        check(false);
    }

    /** manual = from settings: also says when there's nothing new or the check failed. */
    void check(final boolean manual) {
        if (busy) return;
        busy = true;
        if (manual) Toast.makeText(a, "Checking for updates…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            int build = -1;
            String url = null;
            String err = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(LATEST).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                int code = c.getResponseCode();
                if (code == 200) {
                    JSONObject j = new JSONObject(readAll(c.getInputStream()));
                    String tag = j.optString("tag_name", "");
                    if (tag.startsWith("build-")) build = Integer.parseInt(tag.substring(6));
                    JSONArray as = j.optJSONArray("assets");
                    for (int i = 0; as != null && i < as.length(); i++) {
                        JSONObject o = as.getJSONObject(i);
                        if (o.optString("name").endsWith(".apk")) url = o.optString("browser_download_url");
                    }
                } else {
                    err = code == 404 ? "Can't see the builds (is the GitHub repo public?)" : "GitHub said " + code;
                }
                c.disconnect();
            } catch (Exception e) {
                err = "No connection";
            }
            final int b = build;
            final String u = url, er = err;
            a.runOnUiThread(() -> {
                busy = false;
                if (a.isFinishing()) return;
                if (er == null) Prefs.sp(a).edit().putLong("updCheck", System.currentTimeMillis()).apply();
                if (er != null) {
                    if (manual) Toast.makeText(a, "Couldn't check: " + er, Toast.LENGTH_LONG).show();
                } else if (b > installedBuild() && u != null) {
                    offer(u, b);
                } else if (manual) {
                    Toast.makeText(a, "You have the latest build (" + installedBuild() + ")", Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    private void offer(final String url, final int build) {
        dialog().setTitle("Update available")
                .setMessage("StandBy build " + build + " is ready (you have build " + installedBuild() + ").")
                .setPositiveButton("Update", (d, i) -> start(url, build))
                .setNegativeButton("Later", null)
                .show();
    }

    private void start(String url, int build) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            pendingUrl = url;
            pendingBuild = build;
            dialog().setTitle("One-time permission")
                    .setMessage("Android needs you to allow StandBy to install updates.\n\n"
                            + "On the next screen, turn on \"Allow from this source\", then come back.")
                    .setPositiveButton("Continue", (d, i) -> {
                        try {
                            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + a.getPackageName())));
                        } catch (Exception e) {
                            pendingUrl = null;
                            Toast.makeText(a, "Couldn't open the setting", Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton("Cancel", (d, i) -> pendingUrl = null)
                    .show();
            return;
        }
        download(url, build);
    }

    /** Streams the APK straight into an install session, then hands it to Android's installer. */
    private void download(final String url, final int build) {
        if (busy) return;
        busy = true;
        progress = dialog().setTitle("Downloading build " + build).setMessage("Starting…").setCancelable(false).show();
        new Thread(() -> {
            String err = null;
            PackageInstaller.Session s = null;
            try {
                PackageInstaller pi = a.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                sp.setAppPackageName(a.getPackageName());
                int id = pi.createSession(sp);
                s = pi.openSession(id);
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(true);
                if (c.getResponseCode() != 200) throw new Exception("GitHub said " + c.getResponseCode());
                long total = c.getContentLengthLong();
                try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("StandBy.apk", 0, total)) {
                    byte[] buf = new byte[64 * 1024];
                    long got = 0;
                    int n, lastPct = -1;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        got += n;
                        final int pct = total > 0 ? (int) (got * 100 / total) : -1;
                        final long mb10 = got / 100000;
                        if (pct != lastPct) {
                            lastPct = pct;
                            a.runOnUiThread(() -> {
                                if (progress != null) progress.setMessage(pct >= 0 ? pct + "%" : (mb10 / 10f) + " MB");
                            });
                        }
                    }
                    s.fsync(out);
                }
                c.disconnect();
                Intent back = new Intent(a, MainActivity.class).setAction(ACTION_STATUS);
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                PendingIntent pend = PendingIntent.getActivity(a, 1, back, fl);
                s.commit(pend.getIntentSender());
                s.close();
                s = null;
            } catch (Exception e) {
                err = e.getMessage() != null ? e.getMessage() : "Download failed";
                if (s != null) s.abandon();
            }
            final String er = err;
            a.runOnUiThread(() -> {
                busy = false;
                if (progress != null) {
                    progress.dismiss();
                    progress = null;
                }
                if (er != null) Toast.makeText(a, "Update failed: " + er, Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    /** Android's installer reports back here. Returns true if the intent was ours. */
    boolean handle(Intent i) {
        if (i == null || !ACTION_STATUS.equals(i.getAction())) return false;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = Build.VERSION.SDK_INT >= 33
                    ? i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                    : legacyIntent(i);
            if (confirm != null) {
                try {
                    a.startActivity(confirm); // Android's "Do you want to update this app?" screen
                } catch (Exception e) {
                    Toast.makeText(a, "Couldn't open the installer", Toast.LENGTH_LONG).show();
                }
            }
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            String m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            if (st != PackageInstaller.STATUS_FAILURE_ABORTED)
                Toast.makeText(a, "Update not installed" + (m != null ? ": " + m : ""), Toast.LENGTH_LONG).show();
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    private static Intent legacyIntent(Intent i) {
        return i.getParcelableExtra(Intent.EXTRA_INTENT);
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }
}
