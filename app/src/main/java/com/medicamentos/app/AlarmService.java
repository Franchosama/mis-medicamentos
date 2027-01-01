package com.medicamentos.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

public class AlarmService extends Service {

    public static final String CHANNEL_ID = "meds_alarm_channel_v1";
    public static final int NOTIFICATION_ID = 1001;
    public static final String EXTRA_TITLE = "extra_title";
    public static final String EXTRA_BODY = "extra_body";
    public static final String EXTRA_DOSE_KEYS = "extra_dose_keys";

    public static volatile boolean isRinging = false;
    public static volatile String currentTitle = "";
    public static volatile String currentBody = "";
    public static volatile String currentDoseKeysJson = "[]";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ToneGenerator toneGenerator;
    private ToneGenerator gentleToneGenerator;
    private Ringtone systemRingtone;
    private Vibrator vibrator;
    private String soundMode = "beep";

    private final Runnable beepRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isRinging) return;
            playBeepAndVibrate();
            handler.postDelayed(this, 2200L);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            vibrator = vm.getDefaultVibrator();
        } else {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }
        try {
            toneGenerator = new ToneGenerator(AudioManager.STREAM_ALARM, 95);
            gentleToneGenerator = new ToneGenerator(AudioManager.STREAM_ALARM, 50);
        } catch (Exception ignored) {
            toneGenerator = null;
            gentleToneGenerator = null;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String title = intent != null ? intent.getStringExtra(EXTRA_TITLE) : null;
        String body = intent != null ? intent.getStringExtra(EXTRA_BODY) : null;
        String doseKeys = intent != null ? intent.getStringExtra(EXTRA_DOSE_KEYS) : null;

        if (title == null) title = "Recordatorio de medicación";
        if (body == null) body = "Es hora de tomar tu medicamento";
        if (doseKeys == null) doseKeys = "[]";

        currentTitle = title;
        currentBody = body;
        currentDoseKeysJson = doseKeys;
        soundMode = getConfiguredAlarmSound();
        isRinging = true;

        startForeground(NOTIFICATION_ID, buildNotification(title, body, doseKeys));

        stopSystemRingtone();
        handler.removeCallbacks(beepRunnable);

        if ("alarm".equals(soundMode)) {
            startSystemRingtone();
        }
        handler.post(beepRunnable);

        return START_STICKY;
    }

    private void startSystemRingtone() {
        try {
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (uri != null) {
                systemRingtone = RingtoneManager.getRingtone(getApplicationContext(), uri);
                if (systemRingtone != null) {
                    systemRingtone.setAudioAttributes(
                        new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    );
                    systemRingtone.play();
                }
            }
        } catch (Exception ignored) { }
    }

    private void stopSystemRingtone() {
        try {
            if (systemRingtone != null && systemRingtone.isPlaying()) {
                systemRingtone.stop();
            }
        } catch (Exception ignored) { }
        systemRingtone = null;
    }

    private void playBeepAndVibrate() {
        try {
            if ("gentle".equals(soundMode)) {
                if (gentleToneGenerator != null) gentleToneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 220);
            } else if ("beep".equals(soundMode)) {
                if (toneGenerator != null) toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP2, 350);
            } else if ("alarm".equals(soundMode)) {
                if (systemRingtone != null && !systemRingtone.isPlaying()) {
                    systemRingtone.play();
                }
            }
        } catch (Exception ignored) { }

        try {
            if (vibrator != null) {
                vibrator.vibrate(VibrationEffect.createOneShot(320, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Exception ignored) { }
    }

    private Notification buildNotification(String title, String body, String doseKeys) {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent takeIntent = new Intent(this, AlarmReceiver.class);
        takeIntent.setAction(AlarmReceiver.ACTION_MARK_TAKEN);
        takeIntent.putExtra(EXTRA_DOSE_KEYS, doseKeys);
        PendingIntent takePi = PendingIntent.getBroadcast(
            this, 10, takeIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        int snoozeMin = getConfiguredSnoozeMinutes();
        String snoozeLabel = snoozeMin >= 60 && snoozeMin % 60 == 0
            ? "Posponer " + (snoozeMin / 60) + " h"
            : "Posponer " + snoozeMin + " min";

        Intent snoozeIntent = new Intent(this, AlarmReceiver.class);
        snoozeIntent.setAction(AlarmReceiver.ACTION_SNOOZE);
        snoozeIntent.putExtra(EXTRA_TITLE, title);
        snoozeIntent.putExtra(EXTRA_BODY, body);
        snoozeIntent.putExtra(EXTRA_DOSE_KEYS, doseKeys);
        PendingIntent snoozePi = PendingIntent.getBroadcast(
            this, 11, snoozeIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent laterIntent = new Intent(this, AlarmReceiver.class);
        laterIntent.setAction(AlarmReceiver.ACTION_SILENCE_LATER);
        PendingIntent laterPi = PendingIntent.getBroadcast(
            this, 12, laterIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pill)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openPi)
            .addAction(new Notification.Action.Builder(null, "Registrar", takePi).build())
            .addAction(new Notification.Action.Builder(null, "Tomar después", laterPi).build())
            .addAction(new Notification.Action.Builder(null, snoozeLabel, snoozePi).build())
            .build();
    }

    private int getConfiguredSnoozeMinutes() {
        try {
            String raw = getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(AlarmScheduler.KEY_STATE_JSON, null);
            if (raw != null) {
                org.json.JSONObject state = new org.json.JSONObject(raw);
                org.json.JSONObject settings = state.optJSONObject("settings");
                if (settings != null) {
                    return Math.max(1, settings.optInt("snoozeMinutes", 5));
                }
            }
        } catch (Exception ignored) { }
        return 5;
    }

    private String getConfiguredAlarmSound() {
        try {
            String raw = getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(AlarmScheduler.KEY_STATE_JSON, null);
            if (raw != null) {
                org.json.JSONObject state = new org.json.JSONObject(raw);
                org.json.JSONObject settings = state.optJSONObject("settings");
                if (settings != null) {
                    return settings.optString("alarmSound", "beep");
                }
            }
        } catch (Exception ignored) { }
        return "beep";
    }

    private void createNotificationChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID,
            "Recordatorios de Medicación",
            NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("Alarma sonora persistente hasta registrar la toma");
        channel.enableVibration(true);
        channel.setSound(null, null);
        nm.createNotificationChannel(channel);
    }

    @Override
    public void onDestroy() {
        isRinging = false;
        handler.removeCallbacks(beepRunnable);
        stopSystemRingtone();
        try {
            if (toneGenerator != null) toneGenerator.release();
            if (gentleToneGenerator != null) gentleToneGenerator.release();
        } catch (Exception ignored) { }
        toneGenerator = null;
        gentleToneGenerator = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
