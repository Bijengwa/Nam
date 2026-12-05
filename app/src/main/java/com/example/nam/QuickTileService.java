package com.example.nam;

import android.service.quicksettings.TileService;

/** Quick Settings tile "Quick add": same as the shortcut. Works on the lock screen without showing anything. */
public class QuickTileService extends TileService {
    @Override
    public void onClick() {
        super.onClick();
        QuickLog.addQuietly(this);
    }
}
