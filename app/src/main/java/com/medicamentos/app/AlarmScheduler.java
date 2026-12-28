package com.medicamentos.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class AlarmScheduler {
    public static final String PREFS_NAME = "medicamentos_prefs";
    public static final String KEY_STATE_JSON = "app_state_json";
    private static final String KEY_SCHEDULED_CODES = "scheduled_request_codes";

    public static void rescheduleAll(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);

        Set<String> oldCodes = prefs.getStringSet(KEY_SCHEDULED_CODES, new HashSet<String>());
        if (oldCodes != null) {
            for (String codeStr : oldCodes) {
                try {
                    int code = Integer.parseInt(codeStr);
                    Intent cancelIntent = new Intent(context, AlarmReceiver.class);
                    cancelIntent.setAction(AlarmReceiver.ACTION_FIRE_ALARM);
                    PendingIntent pi = PendingIntent.getBroadcast(
                        context, code, cancelIntent,
                        PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
                    );
                    if (pi != null) {
                        alarmManager.cancel(pi);
                        pi.cancel();
                    }
                } catch (Exception ignored) { }
            }
        }

        String stateStr = prefs.getString(KEY_STATE_JSON, null);
        if (stateStr == null || stateStr.isEmpty()) return;

        JSONObject state;
        try {
            state = new JSONObject(stateStr);
        } catch (Exception e) {
            return;
        }

        JSONArray meds = state.optJSONArray("medications");
        if (meds == null) return;
        JSONObject logs = state.optJSONObject("logs");
        if (logs == null) logs = new JSONObject();

        long nowMs = System.currentTimeMillis();
        SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        Map<Long, List<JSONObject>> grouped = new HashMap<>();

        for (int dayOffset = 0; dayOffset <= 2; dayOffset++) {
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_YEAR, dayOffset);
            String dateKey = dateFmt.format(cal.getTime());
            int jsDayOfWeek = cal.get(Calendar.DAY_OF_WEEK) - 1;

            for (int i = 0; i < meds.length(); i++) {
                JSONObject med = meds.optJSONObject(i);
                if (med == null || !med.optBoolean("active", true)) continue;
                if (!isMedScheduled(med, dateKey, jsDayOfWeek, cal, dateFmt)) continue;

                JSONArray times = med.optJSONArray("times");
                if (times == null) continue;
                String medId = med.optString("id");

                for (int t = 0; t < times.length(); t++) {
                    String timeStr = times.optString(t);
                    String[] parts = timeStr.split(":");
                    if (parts.length != 2) continue;
                    int hour, min;
                    try {
                        hour = Integer.parseInt(parts[0]);
                        min = Integer.parseInt(parts[1]);
                    } catch (Exception e) {
                        continue;
                    }

                    String doseKey = dateKey + "|" + medId + "|" + timeStr;
                    if (logs.has(doseKey)) continue;

                    Calendar triggerCal = (Calendar) cal.clone();
                    triggerCal.set(Calendar.HOUR_OF_DAY, hour);
                    triggerCal.set(Calendar.MINUTE, min);
                    triggerCal.set(Calendar.SECOND, 0);
                    triggerCal.set(Calendar.MILLISECOND, 0);

                    long triggerMs = triggerCal.getTimeInMillis();
                    if (triggerMs <= nowMs - 30000L) continue;

                    try {
                        JSONObject item = new JSONObject();
                        item.put("doseKey", doseKey);
                        item.put("time", timeStr);
                        item.put("name", med.optString("name"));
                        item.put("dose", med.optString("dose"));
                        List<JSONObject> list = grouped.get(triggerMs);
                        if (list == null) {
                            list = new ArrayList<>();
                            grouped.put(triggerMs, list);
                        }
                        list.add(item);
                    } catch (Exception ignored) { }
                }
            }
        }

        Set<String> newCodes = new HashSet<>();
        for (Map.Entry<Long, List<JSONObject>> entry : grouped.entrySet()) {
            long triggerMs = entry.getKey();
            List<JSONObject> items = entry.getValue();
            int code = (int) (triggerMs / 60000L);
            newCodes.add(String.valueOf(code));

            JSONArray doseKeysArr = new JSONArray();
            StringBuilder namesSb = new StringBuilder();
            for (int i = 0; i < items.size(); i++) {
                JSONObject item = items.get(i);
                doseKeysArr.put(item.optString("doseKey"));
                if (i > 0) namesSb.append(", ");
                String n = item.optString("name");
                String d = item.optString("dose");
                namesSb.append(d.isEmpty() ? n : (n + " (" + d + ")"));
            }

            String timeLabel = items.get(0).optString("time");
            Intent intent = new Intent(context, AlarmReceiver.class);
            intent.setAction(AlarmReceiver.ACTION_FIRE_ALARM);
            intent.putExtra(AlarmService.EXTRA_TITLE, "Medicación de las " + timeLabel);
            intent.putExtra(AlarmService.EXTRA_BODY, namesSb.toString());
            intent.putExtra(AlarmService.EXTRA_DOSE_KEYS, doseKeysArr.toString());

            PendingIntent pi = PendingIntent.getBroadcast(
                context, code, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            PendingIntent showPi = PendingIntent.getActivity(
                context, 0, new Intent(context, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            alarmManager.setAlarmClock(new AlarmManager.AlarmClockInfo(triggerMs, showPi), pi);
        }

        prefs.edit().putStringSet(KEY_SCHEDULED_CODES, newCodes).apply();

        // Cancel snooze alarm if all snoozed doses have already been logged
        String snoozedKeysStr = prefs.getString("snoozed_dose_keys", null);
        if (snoozedKeysStr != null && !snoozedKeysStr.isEmpty()) {
            try {
                JSONArray sArr = new JSONArray(snoozedKeysStr);
                boolean anyPending = false;
                for (int i = 0; i < sArr.length(); i++) {
                    String dk = sArr.optString(i);
                    if (!dk.isEmpty() && !logs.has(dk)) {
                        anyPending = true;
                        break;
                    }
                }
                if (!anyPending) {
                    cancelSnooze(context);
                }
            } catch (Exception ignored) { }
        }
    }

    public static void cancelSnooze(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        Intent intent = new Intent(context, AlarmReceiver.class);
        intent.setAction(AlarmReceiver.ACTION_FIRE_ALARM);
        PendingIntent pi = PendingIntent.getBroadcast(
            context, 999001, intent,
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
        );
        if (pi != null) {
            alarmManager.cancel(pi);
            pi.cancel();
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove("snoozed_dose_keys").apply();
    }

    public static void scheduleSnooze(Context context, String title, String body, String doseKeysJson, int minutes) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        long triggerMs = System.currentTimeMillis() + minutes * 60000L;
        int code = 999001;

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("snoozed_dose_keys", doseKeysJson).apply();

        Intent intent = new Intent(context, AlarmReceiver.class);
        intent.setAction(AlarmReceiver.ACTION_FIRE_ALARM);
        intent.putExtra(AlarmService.EXTRA_TITLE, title);
        intent.putExtra(AlarmService.EXTRA_BODY, body);
        intent.putExtra(AlarmService.EXTRA_DOSE_KEYS, doseKeysJson);

        PendingIntent pi = PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        PendingIntent showPi = PendingIntent.getActivity(
            context, 0, new Intent(context, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        alarmManager.setAlarmClock(new AlarmManager.AlarmClockInfo(triggerMs, showPi), pi);
    }

    private static boolean isMedScheduled(JSONObject med, String dateKey, int jsDayOfWeek, Calendar cal, SimpleDateFormat dateFmt) {
        String startDate = med.optString("startDate", "");
        if (!startDate.isEmpty() && dateKey.compareTo(startDate) < 0) return false;

        String freq = med.optString("freqType", "daily");
        if ("daily".equals(freq)) return true;
        if ("weekdays".equals(freq)) {
            JSONArray arr = med.optJSONArray("weekdays");
            if (arr == null) return false;
            for (int i = 0; i < arr.length(); i++) {
                if (arr.optInt(i) == jsDayOfWeek) return true;
            }
            return false;
        }
        if ("interval".equals(freq)) {
            int interval = Math.max(2, med.optInt("intervalDays", 2));
            if (startDate.isEmpty()) return true;
            try {
                long startTime = dateFmt.parse(startDate).getTime();
                long curTime = cal.getTimeInMillis();
                int diffDays = (int) ((curTime - startTime) / 86400000L);
                return diffDays >= 0 && diffDays % interval == 0;
            } catch (Exception e) {
                return true;
            }
        }
        return true;
    }
}
