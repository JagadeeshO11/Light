package com.jagadeesh.light;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

public final class GestureTileService extends TileService {
    private static final String TAG = "LightQuickTile";
    private static final String PREFS = "light_settings";
    private static final String TORCH_STATE = "quick_tile_torch_on";

    @Override public void onStartListening() {
        super.onStartListening();
        refreshTile();
    }

    @Override public void onClick() {
        super.onClick();
        if (getPackageManager().checkPermission(android.Manifest.permission.CAMERA, getPackageName())
                != PackageManager.PERMISSION_GRANTED) {
            // Permission must be granted from the app UI before the tile can use CameraManager.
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

        boolean currentlyOn = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(TORCH_STATE, false);
        boolean nextState = !currentlyOn;

        if (TorchService.isRunning()) {
            Intent toggle = new Intent(this, TorchService.class).setAction("TOGGLE_TORCH");
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(toggle);
                else startService(toggle);
                // TorchService persists the actual state after CameraManager accepts the request.
            } catch (Exception e) {
                Log.e(TAG, "Unable to send torch toggle to running service", e);
            }
        } else {
            setTorchDirectly(nextState);
        }
        refreshTile();
    }

    private void setTorchDirectly(boolean enabled) {
        CameraManager camera = (CameraManager) getSystemService(CAMERA_SERVICE);
        if (camera == null) {
            setUnavailable();
            return;
        }
        try {
            String flashCameraId = null;
            for (String id : camera.getCameraIdList()) {
                CameraCharacteristics characteristics = camera.getCameraCharacteristics(id);
                Boolean hasFlash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = characteristics.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash)
                        && (facing == null || facing == CameraCharacteristics.LENS_FACING_BACK)) {
                    flashCameraId = id;
                    break;
                }
            }
            if (flashCameraId == null) {
                setUnavailable();
                return;
            }
            camera.setTorchMode(flashCameraId, enabled);
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean(TORCH_STATE, enabled).apply();
        } catch (SecurityException e) {
            Log.e(TAG, "Camera permission is unavailable", e);
            setUnavailable();
        } catch (Exception e) {
            Log.e(TAG, "Unable to change flashlight state", e);
            setUnavailable();
        }
    }

    private void refreshTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean on = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(TORCH_STATE, false);
        tile.setLabel("Flashlight");
        tile.setContentDescription(on ? "Flashlight on" : "Flashlight off");
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    private void setUnavailable() {
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setContentDescription("Flashlight unavailable");
            tile.updateTile();
        }
    }
}
