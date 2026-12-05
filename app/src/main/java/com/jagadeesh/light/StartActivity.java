package com.jagadeesh.light;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

public final class StartActivity extends Activity {
    private static final int REQUEST_PERMISSIONS = 41;
    private TextView status;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildHomeScreen();
        requestMissingPermissionsOrStart();
    }

    private void buildHomeScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(28), dp(32), dp(28), dp(32));
        root.setBackgroundColor(Color.rgb(13, 18, 30));

        TextView title = new TextView(this);
        title.setText("LIGHT");
        title.setTextColor(Color.WHITE);
        title.setTextSize(32);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(0.12f);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(this);
        subtitle.setText("Shake-free double-chop torch control");
        subtitle.setTextColor(Color.LTGRAY);
        subtitle.setTextSize(14);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = dp(10);
        root.addView(subtitle, subParams);

        status = new TextView(this);
        status.setText("Checking permissions…");
        status.setTextColor(Color.rgb(120, 220, 170));
        status.setTextSize(17);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(12), dp(28), dp(12), dp(28));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        Button start = new Button(this);
        start.setText("START BACKGROUND DETECTION");
        start.setOnClickListener(v -> requestMissingPermissionsOrStart());
        root.addView(start, buttonParams());

        Button stop = new Button(this);
        stop.setText("STOP BACKGROUND SERVICE");
        stop.setOnClickListener(v -> stopDetection());
        LinearLayout.LayoutParams stopParams = buttonParams();
        stopParams.topMargin = dp(12);
        root.addView(stop, stopParams);

        TextView help = new TextView(this);
        help.setText("When active, Light keeps motion detection running in the background. You can leave this screen or lock the phone. Android shows an ongoing notification while the service is active.");
        help.setTextColor(Color.LTGRAY);
        help.setTextSize(13);
        help.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(-1, -2);
        helpParams.topMargin = dp(28);
        root.addView(help, helpParams);

        setContentView(root);
    }

    private LinearLayout.LayoutParams buttonParams() {
        return new LinearLayout.LayoutParams(-1, dp(52));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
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
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startTorchService();
        } else {
            status.setText("Camera permission is required to control the flashlight.");
            Toast.makeText(this, "Allow Camera permission to use Light", Toast.LENGTH_LONG).show();
        }
    }

    private void startTorchService() {
        try {
            getSharedPreferences("light_settings", MODE_PRIVATE).edit()
                    .putBoolean("always_active", true)
                    .putBoolean("chop_enabled", true).apply();
            Intent intent = new Intent(this, TorchService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent);
            else startService(intent);
            status.setText("● Background detection is ON\nDouble-chop to toggle the torch.");
        } catch (Exception e) {
            status.setText("Could not start background service. Check battery restrictions and permissions.");
            Toast.makeText(this, "Unable to start Light service: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void stopDetection() {
        Intent intent = new Intent(this, TorchService.class).setAction("STOP");
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent);
            else startService(intent);
            status.setText("Background detection is OFF");
        } catch (Exception e) {
            status.setText("Unable to stop the service.");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (status != null && TorchService.isRunning()) {
            status.setText("● Background detection is ON\nDouble-chop to toggle the torch.");
        }
    }
}