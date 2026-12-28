package com.medicamentos.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import java.util.Collections;
import java.util.List;

/**
 * Implementación real de Google Play Billing v7 para compra única ("pro_lifetime").
 */
public class BillingManager {
    public static final String PRO_PRODUCT_ID = "pro_lifetime";
    private static final String KEY_IS_PRO = "pro_unlocked";
    private static BillingClient billingClient;

    public static boolean isPro(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_IS_PRO, false);
    }

    public static void setPro(Context context, boolean unlocked) {
        SharedPreferences prefs = context.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_IS_PRO, unlocked).apply();
    }

    private static BillingClient getClient(Context context, Runnable onUpdated) {
        if (billingClient == null) {
            PurchasesUpdatedListener listener = (billingResult, purchases) -> {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK && purchases != null) {
                    handlePurchases(context, purchases, onUpdated);
                }
            };
            billingClient = BillingClient.newBuilder(context.getApplicationContext())
                .setListener(listener)
                .enablePendingPurchases()
                .build();
        }
        return billingClient;
    }

    public static void launchPurchaseFlow(Activity activity, Runnable onUpdated) {
        BillingClient client = getClient(activity, onUpdated);
        Runnable startQuery = () -> {
            QueryProductDetailsParams.Product product = QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRO_PRODUCT_ID)
                .setProductType(BillingClient.ProductType.INAPP)
                .build();
            QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                .setProductList(Collections.singletonList(product))
                .build();
            client.queryProductDetailsAsync(params, (result, list) -> {
                if (result.getResponseCode() == BillingClient.BillingResponseCode.OK && list != null && !list.isEmpty()) {
                    ProductDetails details = list.get(0);
                    BillingFlowParams.ProductDetailsParams pdParams = BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build();
                    BillingFlowParams flowParams = BillingFlowParams.newBuilder()
                        .setProductDetailsParamsList(Collections.singletonList(pdParams))
                        .build();
                    activity.runOnUiThread(() -> client.launchBillingFlow(activity, flowParams));
                }
            });
        };

        if (client.isReady()) {
            startQuery.run();
        } else {
            client.startConnection(new BillingClientStateListener() {
                @Override
                public void onBillingSetupFinished(BillingResult result) {
                    if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                        startQuery.run();
                    }
                }
                @Override
                public void onBillingServiceDisconnected() { }
            });
        }
    }

    public static void restorePurchases(Context context, Runnable onUpdated) {
        BillingClient client = getClient(context, onUpdated);
        Runnable query = () -> {
            QueryPurchasesParams params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build();
            client.queryPurchasesAsync(params, (result, purchases) -> {
                if (result.getResponseCode() == BillingClient.BillingResponseCode.OK && purchases != null) {
                    handlePurchases(context, purchases, onUpdated);
                } else if (onUpdated != null) {
                    onUpdated.run();
                }
            });
        };

        if (client.isReady()) {
            query.run();
        } else {
            client.startConnection(new BillingClientStateListener() {
                @Override
                public void onBillingSetupFinished(BillingResult result) {
                    if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                        query.run();
                    }
                }
                @Override
                public void onBillingServiceDisconnected() { }
            });
        }
    }

    private static void handlePurchases(Context context, List<Purchase> purchases, Runnable onUpdated) {
        boolean unlocked = false;
        for (Purchase p : purchases) {
            if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED && p.getProducts().contains(PRO_PRODUCT_ID)) {
                unlocked = true;
                if (!p.isAcknowledged() && billingClient != null) {
                    AcknowledgePurchaseParams ack = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(p.getPurchaseToken())
                        .build();
                    billingClient.acknowledgePurchase(ack, r -> { });
                }
            }
        }
        if (unlocked) {
            setPro(context, true);
        }
        if (onUpdated != null) onUpdated.run();
    }
}
