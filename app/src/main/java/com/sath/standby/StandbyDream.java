package com.sath.standby;

import android.content.Intent;
import android.service.dreams.DreamService;

/** Android screen saver: set "When to start" to "While charging" and StandBy appears by itself. */
public class StandbyDream extends DreamService implements StandbyView.Host {
    private StandbyView view;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true);
        setFullscreen(true);
        setScreenBright(true);
        view = new StandbyView(this, this);
        setContentView(view);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (view != null) view.start();
    }

    @Override
    public void onDreamingStopped() {
        if (view != null) view.stop();
        super.onDreamingStopped();
    }

    @Override
    public void openSettings() {
        launch(new Intent(this, MainActivity.class).putExtra("settings", true));
    }

    @Override
    public void requestCalendar() {
        launch(new Intent(this, MainActivity.class).putExtra("calendar", true));
    }

    @Override
    public void launch(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ignored) {
        }
        finish();
    }

    @Override
    public void onNight(boolean night) {
        setScreenBright(!night);
    }
}
