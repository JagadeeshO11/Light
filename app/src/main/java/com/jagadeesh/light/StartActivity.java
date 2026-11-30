package com.jagadeesh.light;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import java.util.ArrayList;

public final class StartActivity extends Activity {
    private static final int REQUEST_PERMISSIONS = 41;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestMissingPermissionsOrStart();
    }

    private void requestMissingPermissionsOrStart() {
        ArrayList<String> missing = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.CAMERA);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), REQUEST_PERMISSIONS);
        } else {
            startTorchService();
        }
    }

    @Override public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQUEST_PERMISSIONS) return;

        boolean cameraGranted = checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
        if (cameraGranted) {
            // Notification permission is optional for starting the foreground service.
            startTorchService();
        } else {
            finish();
        }
    }

    private void startTorchService() {
        getSharedPreferences("light_settings", MODE_PRIVATE).edit()
                .putBoolean("always_active", true).apply();
        Intent intent = new Intent(this, TorchService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent);
        else startService(intent);
        finish();
    }
}