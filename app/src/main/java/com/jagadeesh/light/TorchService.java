package com.jagadeesh.light;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

public final class TorchService extends Service implements SensorEventListener {
    private static final String TAG = "LightGesture";
    private static final String CHANNEL = "light_gesture";
    private static final int NOTIFICATION_ID = 7;
    private static final float PEAK_THRESHOLD = 4.2f;
    private static final float RELEASE_THRESHOLD = 1.8f;
    private static final float OPPOSITE_DOT_THRESHOLD = -0.10f;
    private static final long MIN_PEAK_GAP_MS = 60;
    private static final long MAX_PEAK_GAP_MS = 1500;
    private static final long COOLDOWN_MS = 400;

    private static volatile boolean running;
    private SensorManager sensors;
    private Sensor motionSensor;
    private boolean linearAcceleration;
    private CameraManager camera;
    private String cameraId;
    private boolean torchOn;
    private boolean armed = true;
    private boolean pocketed;
    private long firstPeakAt;
    private long lastTriggerAt;
    private long belowReleaseSince;
    private float firstX, firstY, firstZ;
    private float gravityX, gravityY, gravityZ;
    private boolean gravityReady;
    private PowerManager.WakeLock sensorWakeLock;

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean enabled) {
            if (cameraId == null || cameraId.equals(id)) {
                torchOn = enabled;
                getSharedPreferences("light_settings", MODE_PRIVATE).edit()
                        .putBoolean("quick_tile_torch_on", enabled).apply();
            }
        }
    };

    public static boolean isRunning() { return running; }

    @Override public void onCreate() {
        super.onCreate();
        running = true;
        getSharedPreferences("light_settings", MODE_PRIVATE).edit()
                .putBoolean("chop_enabled", true).apply();
        createChannel();
        startForeground(NOTIFICATION_ID, buildNotification());
        camera = (CameraManager) getSystemService(CAMERA_SERVICE);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (camera != null) {
            cameraId = findRearFlashCamera();
            camera.registerTorchCallback(torchCallback, null);
        }
        if (sensors != null) {
            motionSensor = sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION, true);
            if (motionSensor == null) motionSensor = sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
            if (motionSensor != null) {
                linearAcceleration = true;
            } else {
                motionSensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true);
                if (motionSensor == null) motionSensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            }
            Sensor proximity = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY);
            if (motionSensor != null) sensors.registerListener(this, motionSensor, SensorManager.SENSOR_DELAY_GAME);
            if (proximity != null) sensors.registerListener(this, proximity, SensorManager.SENSOR_DELAY_NORMAL);
            // Non-wakeup sensors stop delivering events while the CPU sleeps. Keep the
            // CPU awake only when Android cannot provide a wake-up motion sensor.
            if (motionSensor != null && !motionSensor.isWakeUpSensor()) {
                PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
                if (power != null) {
                    sensorWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Light:ShakeDetection");
                    sensorWakeLock.setReferenceCounted(false);
                    sensorWakeLock.acquire();
                    Log.i(TAG, "Using partial wake lock for non-wakeup motion sensor");
                }
            }
            if (motionSensor == null) Log.e(TAG, "No accelerometer or linear-acceleration sensor is available");
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            getSharedPreferences("light_settings", MODE_PRIVATE).edit()
                    .putBoolean("always_active", false)
                    .putBoolean("chop_enabled", false).apply();
            setTorch(false);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && "TOGGLE_TORCH".equals(intent.getAction())) {
            setTorch(!torchOn);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
            return START_STICKY;
        }
        if (intent != null && "UPDATE_NOTIFICATION".equals(intent.getAction())) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
        }
        return getSharedPreferences("light_settings", MODE_PRIVATE)
                .getBoolean("always_active", true) ? START_STICKY : START_NOT_STICKY;
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_PROXIMITY) {
            pocketed = event.values.length > 0 && event.values[0] < event.sensor.getMaximumRange();
            if (pocketed) resetGesture();
            return;
        }
        if (motionSensor == null || event.sensor.getType() != motionSensor.getType()
                || event.values.length < 3 || pocketed) return;

        float x, y, z;
        if (linearAcceleration) {
            x = event.values[0]; y = event.values[1]; z = event.values[2];
        } else {
            final float alpha = 0.82f;
            if (!gravityReady) {
                gravityX = event.values[0]; gravityY = event.values[1]; gravityZ = event.values[2];
                gravityReady = true;
                return;
            }
            gravityX = alpha * gravityX + (1f - alpha) * event.values[0];
            gravityY = alpha * gravityY + (1f - alpha) * event.values[1];
            gravityZ = alpha * gravityZ + (1f - alpha) * event.values[2];
            x = event.values[0] - gravityX;
            y = event.values[1] - gravityY;
            z = event.values[2] - gravityZ;
        }

        long now = SystemClock.elapsedRealtime();
        float magnitude = (float) Math.sqrt(x * x + y * y + z * z);
        if (magnitude < RELEASE_THRESHOLD) {
            if (!armed) {
                if (belowReleaseSince == 0) belowReleaseSince = now;
                if (now - belowReleaseSince >= 50) armed = true;
            }
            if (firstPeakAt != 0 && now - firstPeakAt > MAX_PEAK_GAP_MS) resetGesture();
            return;
        }
        belowReleaseSince = 0;
        if (magnitude < PEAK_THRESHOLD || !armed) return;

        armed = false;
        float nx = x / magnitude, ny = y / magnitude, nz = z / magnitude;
        if (firstPeakAt == 0 || now - firstPeakAt > MAX_PEAK_GAP_MS) {
            storeFirstPeak(now, nx, ny, nz);
            return;
        }

        long gap = now - firstPeakAt;
        float directionDot = nx * firstX + ny * firstY + nz * firstZ;
        if (gap >= MIN_PEAK_GAP_MS && gap <= MAX_PEAK_GAP_MS
                && directionDot <= OPPOSITE_DOT_THRESHOLD) {
            resetGesture();
            if (now - lastTriggerAt >= COOLDOWN_MS) {
                lastTriggerAt = now;
                toggleTorch();
            }
        } else if (gap > MAX_PEAK_GAP_MS || directionDot > OPPOSITE_DOT_THRESHOLD) {
            storeFirstPeak(now, nx, ny, nz);
        }
    }

    private String findRearFlashCamera() {
        try {
            for (String id : camera.getCameraIdList()) {
                CameraCharacteristics c = camera.getCameraCharacteristics(id);
                Boolean flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash)
                        && (facing == null || facing == CameraCharacteristics.LENS_FACING_BACK)) return id;
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to find a flash camera", e);
        }
        return null;
    }

    private void storeFirstPeak(long time, float x, float y, float z) {
        firstPeakAt = time; firstX = x; firstY = y; firstZ = z;
    }

    private void resetGesture() {
        firstPeakAt = 0; armed = true; belowReleaseSince = 0;
    }

    private void toggleTorch() { setTorch(!torchOn); }

    private void setTorch(boolean enabled) {
        if (camera == null || cameraId == null) {
            Log.w(TAG, "No rear camera with flash is available");
            return;
        }
        try {
            camera.setTorchMode(cameraId, enabled);
            torchOn = enabled;
            getSharedPreferences("light_settings", MODE_PRIVATE).edit()
                    .putBoolean("quick_tile_torch_on", enabled).apply();
        } catch (SecurityException e) {
            Log.e(TAG, "Camera permission is missing. Re-open Light and grant Camera permission.", e);
        } catch (Exception e) {
            Log.e(TAG, "Torch change failed for camera " + cameraId, e);
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL, "Chop detection", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Ongoing notification while chop detection is enabled");
            channel.setSound(null, null);
            channel.enableVibration(false);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent stop = new Intent(this, TorchService.class).setAction("STOP");
        Intent toggle = new Intent(this, TorchService.class).setAction("TOGGLE_TORCH");
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pending = PendingIntent.getService(this, 8, stop, flags);
        PendingIntent togglePending = PendingIntent.getService(this, 10, toggle, flags);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        boolean always = getSharedPreferences("light_settings", MODE_PRIVATE)
                .getBoolean("always_active", true);
        Intent mode = new Intent(this, AlwaysActiveReceiver.class).setAction("DISABLE_ALWAYS");
        PendingIntent modePending = PendingIntent.getBroadcast(this, 9, mode, flags);
        return builder.setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                .setContentTitle("Light chop mode active")
                .setContentText((torchOn ? "Torch ON" : "Double-chop ready")
                        + (always ? " • Auto-start ON" : " • Auto-start OFF"))
                .setOngoing(true).setOnlyAlertOnce(true)
                .addAction(android.R.drawable.ic_media_play, torchOn ? "Torch status" : "Test torch", togglePending)
                .addAction(android.R.drawable.ic_media_pause, "Stop", pending)
                .addAction(android.R.drawable.ic_lock_idle_alarm,
                        always ? "Disable auto-start" : "Auto-start off", modePending)
                .build();
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    @Override public void onDestroy() {
        running = false;
        getSharedPreferences("light_settings", MODE_PRIVATE).edit()
                .putBoolean("chop_enabled", false).apply();
        if (sensors != null) sensors.unregisterListener(this);
        if (sensorWakeLock != null && sensorWakeLock.isHeld()) sensorWakeLock.release();
        if (camera != null) {
            try { camera.unregisterTorchCallback(torchCallback); } catch (Exception ignored) { }
        }
        setTorch(false);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}