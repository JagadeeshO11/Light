package com.jagadeesh.light;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

public final class GestureTileService extends TileService {
    private static final String TAG = "LightChopTile";
    private static final String PREFS = "light_settings";

    @Override public void onStartListening() {
        super.onStartListening();
        refreshTile();
    }

    @Override public void onClick() {
        super.onClick();

        if (!TorchService.isRunning()
                && getPackageManager().checkPermission(
                        android.Manifest.permission.CAMERA, getPackageName())
                        != PackageManager.PERMISSION_GRANTED) {
            Intent launch = new Intent(this, StartActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (Build.VERSION.SDK_INT >= 34) {
                android.app.PendingIntent pending = android.app.PendingIntent.getActivity(
                        this, 41, launch, android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                | android.app.PendingIntent.FLAG_IMMUTABLE);
                startActivityAndCollapse(pending);
            } else {
                startActivityAndCollapse(launch);
            }
            return;
        }

        try {
            if (TorchService.isRunning()) {
                Intent stop = new Intent(this, TorchService.class).setAction("STOP");
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(stop);
                else startService(stop);
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putBoolean("chop_enabled", false)
                        .putBoolean("always_active", false).apply();
                setTileState(false);
            } else {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putBoolean("chop_enabled", true)
                        .putBoolean("always_active", true).apply();
                Intent start = new Intent(this, TorchService.class);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(start);
                else startService(start);
                setTileState(true);
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to toggle chop detection", e);
            refreshTile();
        }
    }

    private void refreshTile() {
        setTileState(TorchService.isRunning());
    }

    private void setTileState(boolean enabled) {
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setLabel("Chop mode");
        tile.setContentDescription(enabled
                ? "Chop detection enabled" : "Chop detection disabled");
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
