package com.medicamentos.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class LowStockNotifier {

    private static final String CHANNEL_ID = "meds_low_stock_channel_v1";
    private static final int NOTIFICATION_ID = 2002;
    private static final String KEY_LAST_ALERT_DATE = "low_stock_last_alert_date";

    public static void checkAndNotify(Context context, boolean forceIfLow) {
        SharedPreferences prefs = context.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(AlarmScheduler.KEY_STATE_JSON, null);
        if (raw == null || raw.isEmpty()) return;

        try {
            JSONObject state = new JSONObject(raw);
            JSONArray meds = state.optJSONArray("medications");
            if (meds == null) return;

            List<String> lowNames = new ArrayList<>();
            for (int i = 0; i < meds.length(); i++) {
                JSONObject med = meds.optJSONObject(i);
                if (med == null || !med.optBoolean("active", true)) continue;
                double stock = med.optDouble("stockCount", 30.0);
                double thr = med.optDouble("lowStockThreshold", 7.0);
                if (stock <= thr) {
                    String name = med.optString("name", "");
                    String qtyStr = (stock % 1.0 == 0.0) ? String.valueOf((int) stock) : String.valueOf(stock);
                    lowNames.add(name + " (" + qtyStr + ")");
                }
            }

            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (lowNames.isEmpty()) {
                nm.cancel(NOTIFICATION_ID);
                return;
            }

            String todayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            String lastDate = prefs.getString(KEY_LAST_ALERT_DATE, "");
            if (!forceIfLow && todayKey.equals(lastDate)) {
                return;
            }
            prefs.edit().putString(KEY_LAST_ALERT_DATE, todayKey).apply();

            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Alertas de stock bajo",
                NotificationManager.IMPORTANCE_DEFAULT
            );
            channel.setDescription("Avisa cuando quedan pocos comprimidos de un medicamento");
            nm.createNotificationChannel(channel);

            PendingIntent openPi = PendingIntent.getActivity(
                context, 1, new Intent(context, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );

            String title = lowNames.size() == 1
                ? "Stock bajo de medicación"
                : lowNames.size() + " medicamentos con stock bajo";
            String body = "Quedan pocos: " + String.join(", ", lowNames);

            Notification notif = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_pill)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .build();

            nm.notify(NOTIFICATION_ID, notif);
        } catch (Exception ignored) { }
    }
}
