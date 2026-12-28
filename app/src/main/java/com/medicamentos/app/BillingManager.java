package com.medicamentos.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

/**
 * Gestor de licencia Pro (pago único).
 * SKU sugerido en Google Play Console: "pro_lifetime".
 * Actualmente opera con estado local y modo prueba; listo para conectar
 * com.android.billingclient.api.BillingClient en la compilación .aab de producción.
 */
public class BillingManager {
    public static final String PRO_PRODUCT_ID = "pro_lifetime";
    private static final String KEY_IS_PRO = "pro_unlocked";

    public static boolean isPro(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_IS_PRO, false);
    }

    public static void setPro(Context context, boolean unlocked) {
        SharedPreferences prefs = context.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_IS_PRO, unlocked).apply();
    }

    public static void launchPurchaseFlow(Activity activity, Runnable onUpdated) {
        // En producción (.aab), aquí se invoca billingClient.launchBillingFlow(...) para PRO_PRODUCT_ID.
        setPro(activity, true);
        if (onUpdated != null) onUpdated.run();
    }

    public static void restorePurchases(Context context, Runnable onUpdated) {
        // En producción (.aab), aquí se consulta billingClient.queryPurchasesAsync(...)
        if (onUpdated != null) onUpdated.run();
    }
}
