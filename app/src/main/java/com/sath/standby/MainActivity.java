package com.sath.standby;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class MainActivity extends Activity implements StandbyView.Host {
    private static final int REQ_CAL = 7;
    private StandbyView view;
    private Updater updater;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        updater = new Updater(this);
        view = new StandbyView(this, this);
        setContentView(view);

        SharedPreferences sp = Prefs.sp(this);
        if (!sp.getBoolean("welcomed", false)) {
            sp.edit().putBoolean("welcomed", true).apply();
            showWelcome();
        } else {
            handleIntent(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        if (updater.handle(i)) return;
        if (i.getBooleanExtra("calendar", false)) requestCalendar();
        else if (i.getBooleanExtra("settings", false)) openSettings();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideBars();
        view.start();
        updater.maybeCheck();
    }

    @Override
    protected void onPause() {
        view.stop();
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }

    @SuppressWarnings("deprecation")
    private void hideBars() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController ic = w.getInsetsController();
            if (ic != null) {
                ic.hide(WindowInsets.Type.systemBars());
                ic.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    private void showWelcome() {
        dialog().setTitle("Welcome to StandBy")
                .setMessage("• Swipe left or right: widgets ↔ full-screen clocks\n"
                        + "• Swipe up or down on a widget or clock to change it\n"
                        + "• Long-press anywhere for settings\n\n"
                        + "Next, allow calendar access so your Google Calendar events show up.")
                .setPositiveButton("Continue", (d, i) -> requestCalendar())
                .setCancelable(false)
                .show();
    }

    // ---------- Host ----------

    @Override
    public void requestCalendar() {
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            CalRepo.refresh(this);
            return;
        }
        SharedPreferences sp = Prefs.sp(this);
        boolean asked = sp.getBoolean("askedCal", false);
        if (!asked || shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR)) {
            sp.edit().putBoolean("askedCal", true).apply();
            requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_CAL);
        } else {
            // Android won't ask again; send the user to the app's permission page.
            Toast.makeText(this, "Turn on Calendar under Permissions", Toast.LENGTH_LONG).show();
            launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_CAL) {
            CalRepo.refresh(this);
            view.invalidateCards();
        }
    }

    @Override
    public void launch(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app found to open this", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onNight(boolean night) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = night ? 0.02f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
    }

    @Override
    public void openSettings() {
        final SharedPreferences sp = Prefs.sp(this);
        final String night = Prefs.night(this);
        String nightLabel = night.equals("auto") ? "Auto (room light)" : night.equals("on") ? "Always on" : "Off";
        boolean cal = checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
        String[] items = {
                "Night mode (red): " + nightLabel,
                "Clock: " + (Prefs.h24(this) ? "24-hour" : "12-hour"),
                "Second hand: " + (Prefs.secs(this) ? "On" : "Off"),
                "Accent colour: " + Prefs.ACC_N[Prefs.accentIndex(this)],
                "World clock cities…",
                "Google Calendar access: " + (cal ? "Allowed" : "Not allowed"),
                "Start automatically while charging…",
                "Check for updates (you have build " + updater.installedBuild() + ")",
                "Close"};
        dialog().setTitle("StandBy settings").setItems(items, (d, which) -> {
            switch (which) {
                case 0:
                    sp.edit().putString("night", night.equals("auto") ? "on" : night.equals("on") ? "off" : "auto").apply();
                    break;
                case 1:
                    sp.edit().putBoolean("h24", !Prefs.h24(this)).apply();
                    break;
                case 2:
                    sp.edit().putBoolean("secs", !Prefs.secs(this)).apply();
                    break;
                case 3:
                    sp.edit().putInt("acc", (Prefs.accentIndex(this) + 1) % Prefs.ACC.length).apply();
                    break;
                case 4:
                    pickZones();
                    return;
                case 5:
                    requestCalendar();
                    return;
                case 6:
                    screenSaverHelp();
                    return;
                case 7:
                    updater.check(true);
                    return;
                default:
                    return;
            }
            view.refreshAll();
            openSettings();
        }).show();
    }

    private void pickZones() {
        final String[][] z = Prefs.ZONES;
        final List<String> current = Arrays.asList(Prefs.zones(this));
        String[] names = new String[z.length];
        final boolean[] checked = new boolean[z.length];
        for (int i = 0; i < z.length; i++) {
            names[i] = z[i][1];
            checked[i] = current.contains(z[i][0]);
        }
        dialog().setTitle("Pick up to 3 cities")
                .setMultiChoiceItems(names, checked, (d, i, on) -> checked[i] = on)
                .setPositiveButton("Save", (d, i) -> {
                    ArrayList<String> out = new ArrayList<>();
                    for (int k = 0; k < z.length && out.size() < 3; k++) if (checked[k]) out.add(z[k][0]);
                    if (!out.isEmpty()) Prefs.sp(this).edit().putString("zones", String.join(",", out)).apply();
                    view.refreshAll();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void screenSaverHelp() {
        dialog().setTitle("Start automatically while charging")
                .setMessage("1. Tap Open settings below (Screen saver).\n"
                        + "2. Choose StandBy as the screen saver.\n"
                        + "3. Set \"When to start\" to \"While charging\" and turn it on.\n\n"
                        + "Now StandBy appears by itself whenever you plug in. "
                        + "Turn the phone sideways on a stand for the best view.")
                .setPositiveButton("Open settings", (d, i) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS));
                    } catch (ActivityNotFoundException e) {
                        launch(new Intent(Settings.ACTION_DISPLAY_SETTINGS));
                    }
                })
                .setNegativeButton("Later", null)
                .show();
    }
}
