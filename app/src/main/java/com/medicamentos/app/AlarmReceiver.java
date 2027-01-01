package com.medicamentos.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class AlarmReceiver extends BroadcastReceiver {

    public static final String ACTION_FIRE_ALARM = "com.medicamentos.app.ACTION_FIRE_ALARM";
    public static final String ACTION_MARK_TAKEN = "com.medicamentos.app.ACTION_MARK_TAKEN";
    public static final String ACTION_SNOOZE = "com.medicamentos.app.ACTION_SNOOZE";
    public static final String ACTION_SILENCE_LATER = "com.medicamentos.app.ACTION_SILENCE_LATER";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            AlarmScheduler.rescheduleAll(context);
        } else if (ACTION_FIRE_ALARM.equals(action)) {
            String doseKeysStr = intent.getStringExtra(AlarmService.EXTRA_DOSE_KEYS);
            if (doseKeysStr != null && !doseKeysStr.isEmpty() && !"[]".equals(doseKeysStr)) {
                String pendingOnly = filterPendingDoseKeys(context, doseKeysStr);
                if (pendingOnly == null) {
                    return; // All doses already taken or skipped
                }
                doseKeysStr = pendingOnly;
            }
            Intent svc = new Intent(context, AlarmService.class);
            svc.putExtra(AlarmService.EXTRA_TITLE, intent.getStringExtra(AlarmService.EXTRA_TITLE));
            svc.putExtra(AlarmService.EXTRA_BODY, intent.getStringExtra(AlarmService.EXTRA_BODY));
            svc.putExtra(AlarmService.EXTRA_DOSE_KEYS, doseKeysStr);
            context.startForegroundService(svc);
        } else if (ACTION_MARK_TAKEN.equals(action)) {
            String doseKeysStr = intent.getStringExtra(AlarmService.EXTRA_DOSE_KEYS);
            if (doseKeysStr == null) doseKeysStr = "[]";
            markDosesTakenInPrefs(context, doseKeysStr);
            context.stopService(new Intent(context, AlarmService.class));
            AlarmScheduler.rescheduleAll(context);
            LowStockNotifier.checkAndNotify(context, true);
        } else if (ACTION_SILENCE_LATER.equals(action)) {
            context.stopService(new Intent(context, AlarmService.class));
            AlarmScheduler.cancelSnooze(context);
        } else if (ACTION_SNOOZE.equals(action)) {
            String title = intent.getStringExtra(AlarmService.EXTRA_TITLE);
            String body = intent.getStringExtra(AlarmService.EXTRA_BODY);
            String doseKeysStr = intent.getStringExtra(AlarmService.EXTRA_DOSE_KEYS);
            if (title == null) title = "Recordatorio de medicación";
            if (body == null) body = "Toma pospuesta";
            if (doseKeysStr == null) doseKeysStr = "[]";
            int snoozeMin = getConfiguredSnoozeMinutes(context);
            context.stopService(new Intent(context, AlarmService.class));
            AlarmScheduler.scheduleSnooze(context, title, body, doseKeysStr, snoozeMin);
        }
    }

    private int getConfiguredSnoozeMinutes(Context context) {
        try {
            String raw = context.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(AlarmScheduler.KEY_STATE_JSON, null);
            if (raw != null) {
                JSONObject state = new JSONObject(raw);
                JSONObject settings = state.optJSONObject("settings");
                if (settings != null) {
                    return Math.max(1, settings.optInt("snoozeMinutes", 5));
                }
            }
        } catch (Exception ignored) { }
        return 5;
    }

    private String filterPendingDoseKeys(Context context, String doseKeysJson) {
        try {
            String raw = context.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(AlarmScheduler.KEY_STATE_JSON, null);
            if (raw == null) return doseKeysJson;
            JSONObject state = new JSONObject(raw);
            JSONObject logs = state.optJSONObject("logs");
            if (logs == null) return doseKeysJson;

            JSONArray keys = new JSONArray(doseKeysJson);
            JSONArray pending = new JSONArray();
            for (int i = 0; i < keys.length(); i++) {
                String k = keys.optString(i);
                if (!k.isEmpty() && !logs.has(k)) {
                    pending.put(k);
                }
            }
            return pending.length() == 0 ? null : pending.toString();
        } catch (Exception e) {
            return doseKeysJson;
        }
    }

    private void markDosesTakenInPrefs(Context context, String doseKeysJson) {
        SharedPreferences prefs = context.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE);
        String stateStr = prefs.getString(AlarmScheduler.KEY_STATE_JSON, null);
        if (stateStr == null) return;
        try {
            JSONObject state = new JSONObject(stateStr);
            JSONObject logs = state.optJSONObject("logs");
            if (logs == null) {
                logs = new JSONObject();
                state.put("logs", logs);
            }
            JSONArray meds = state.optJSONArray("medications");
            JSONArray keys = new JSONArray(doseKeysJson);
            String timeStr = new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
            for (int i = 0; i < keys.length(); i++) {
                String key = keys.optString(i);
                if (!key.isEmpty()) {
                    JSONObject existing = logs.optJSONObject(key);
                    boolean alreadyTaken = existing != null && "taken".equals(existing.optString("status"));
                    JSONObject entry = new JSONObject();
                    entry.put("status", "taken");
                    entry.put("loggedAt", timeStr);
                    logs.put(key, entry);

                    if (!alreadyTaken && meds != null) {
                        String[] parts = key.split("\\|");
                        if (parts.length >= 2) {
                            String medId = parts[1];
                            for (int m = 0; m < meds.length(); m++) {
                                JSONObject med = meds.optJSONObject(m);
                                if (med != null && medId.equals(med.optString("id")) && med.has("stockCount")) {
                                    double stock = med.optDouble("stockCount", 0.0);
                                    double perTake = Math.max(0.25, med.optDouble("dosePerTake", 1.0));
                                    double updated = Math.max(0.0, Math.round((stock - perTake) * 100.0) / 100.0);
                                    med.put("stockCount", updated);
                                    break;
                                }
                            }
                        }
                    }
                }
            }
            prefs.edit().putString(AlarmScheduler.KEY_STATE_JSON, state.toString()).apply();
        } catch (Exception ignored) { }
    }
}
