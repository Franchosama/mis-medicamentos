package com.medicamentos.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private static final int REQ_CREATE_BACKUP = 201;
    private static final int REQ_OPEN_BACKUP = 202;

    private WebView webView;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }

        boolean isDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int bgColor = isDark ? Color.parseColor("#111318") : Color.parseColor("#EEF1F6");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(bgColor);

        webView = new WebView(this);
        webView.setBackgroundColor(bgColor);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new AndroidBridge(this), "AndroidBridge");
        webView.loadUrl("file:///android_asset/index.html");

        root.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int left, top, right, bottom;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                left = sys.left;
                top = sys.top;
                right = sys.right;
                bottom = sys.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(left, top, right, bottom);
            return insets;
        });

        setContentView(root);
        applySystemBarAppearance(isDark);
    }

    @SuppressWarnings("deprecation")
    private void applySystemBarAppearance(boolean isDark) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                         | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(isDark ? 0 : mask, mask);
            }
        } else {
            View decor = getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (isDark) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.evaluateJavascript("if(window.onAndroidResume){window.onAndroidResume();}", null);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        if (requestCode == REQ_CREATE_BACKUP) {
            try {
                SharedPreferences prefs = getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE);
                String json = prefs.getString(AlarmScheduler.KEY_STATE_JSON, "{}");
                if (json == null) json = "{}";
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os != null) {
                        os.write(json.getBytes(StandardCharsets.UTF_8));
                        os.flush();
                    }
                }
                if (webView != null) {
                    webView.evaluateJavascript("if(window.onBackupSaved){window.onBackupSaved(true);}", null);
                }
            } catch (Exception e) {
                if (webView != null) {
                    webView.evaluateJavascript("if(window.onBackupSaved){window.onBackupSaved(false);}", null);
                }
            }
        } else if (requestCode == REQ_OPEN_BACKUP) {
            try {
                StringBuilder sb = new StringBuilder();
                try (InputStream is = getContentResolver().openInputStream(uri);
                     BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                }
                String quoted = JSONObject.quote(sb.toString());
                if (webView != null) {
                    webView.evaluateJavascript("if(window.onBackupLoaded){window.onBackupLoaded(" + quoted + ");}", null);
                }
            } catch (Exception e) {
                if (webView != null) {
                    webView.evaluateJavascript("if(window.onBackupLoaded){window.onBackupLoaded(null);}", null);
                }
            }
        }
    }

    public static class AndroidBridge {
        private final Activity activity;
        private final Context ctx;

        public AndroidBridge(Activity activity) {
            this.activity = activity;
            this.ctx = activity;
        }

        @JavascriptInterface
        public String loadState() {
            SharedPreferences prefs = ctx.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE);
            String s = prefs.getString(AlarmScheduler.KEY_STATE_JSON, "");
            return s != null ? s : "";
        }

        @JavascriptInterface
        public void saveState(String json) {
            SharedPreferences prefs = ctx.getSharedPreferences(AlarmScheduler.PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putString(AlarmScheduler.KEY_STATE_JSON, json).apply();
            AlarmScheduler.rescheduleAll(ctx);
            LowStockNotifier.checkAndNotify(ctx, false);
        }

        @JavascriptInterface
        public void stopAlarm() {
            ctx.stopService(new Intent(ctx, AlarmService.class));
        }

        @JavascriptInterface
        public void triggerTestAlarm(String title, String body, String doseKeysJson) {
            Intent svc = new Intent(ctx, AlarmService.class);
            svc.putExtra(AlarmService.EXTRA_TITLE, title);
            svc.putExtra(AlarmService.EXTRA_BODY, body);
            svc.putExtra(AlarmService.EXTRA_DOSE_KEYS, doseKeysJson);
            ctx.startForegroundService(svc);
        }

        @JavascriptInterface
        public void snoozeAlarm(String title, String body, String doseKeysJson, int minutes) {
            ctx.stopService(new Intent(ctx, AlarmService.class));
            AlarmScheduler.scheduleSnooze(ctx, title, body, doseKeysJson, minutes);
        }

        @JavascriptInterface
        public String getActiveAlarmInfo() {
            try {
                JSONObject obj = new JSONObject();
                obj.put("isRinging", AlarmService.isRinging);
                obj.put("title", AlarmService.currentTitle);
                obj.put("body", AlarmService.currentBody);
                obj.put("doseKeysJson", AlarmService.currentDoseKeysJson);
                return obj.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void saveBackupToDrive() {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "mis-medicamentos-respaldo.json");
            activity.startActivityForResult(intent, REQ_CREATE_BACKUP);
        }

        @JavascriptInterface
        public void openBackupFromDrive() {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            activity.startActivityForResult(intent, REQ_OPEN_BACKUP);
        }

        @JavascriptInterface
        public void shareBackup(String json) {
            try {
                Intent sendIntent = new Intent(Intent.ACTION_SEND);
                sendIntent.setType("text/plain");
                sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Respaldo Mis Medicamentos");
                sendIntent.putExtra(Intent.EXTRA_TEXT, json);
                Intent chooser = Intent.createChooser(sendIntent, "Guardar respaldo en...");
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(chooser);
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public boolean isPro() {
            return BillingManager.isPro(ctx);
        }

        @JavascriptInterface
        public void buyPro() {
            BillingManager.launchPurchaseFlow(activity, () -> activity.runOnUiThread(() -> {
                // Reload state in WebView
                if (ctx instanceof MainActivity) {
                    MainActivity ma = (MainActivity) ctx;
                    if (ma.webView != null) {
                        ma.webView.evaluateJavascript("if(window.onProStatusChanged){window.onProStatusChanged(true);}", null);
                    }
                }
            }));
        }

        @JavascriptInterface
        public void setTestPro(boolean enabled) {
            BillingManager.setPro(ctx, enabled);
            activity.runOnUiThread(() -> {
                if (ctx instanceof MainActivity) {
                    MainActivity ma = (MainActivity) ctx;
                    if (ma.webView != null) {
                        ma.webView.evaluateJavascript("if(window.onProStatusChanged){window.onProStatusChanged(" + enabled + ");}", null);
                    }
                }
            });
        }

        @JavascriptInterface
        public void restorePro() {
            BillingManager.restorePurchases(ctx, () -> activity.runOnUiThread(() -> {
                boolean pro = BillingManager.isPro(ctx);
                if (ctx instanceof MainActivity) {
                    MainActivity ma = (MainActivity) ctx;
                    if (ma.webView != null) {
                        ma.webView.evaluateJavascript("if(window.onProStatusChanged){window.onProStatusChanged(" + pro + ");}", null);
                    }
                }
            }));
        }

        @JavascriptInterface
        public void openBatterySettings() {
            try {
                Intent intent = new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(intent);
            } catch (Exception e) {
                try {
                    Intent fallback = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    fallback.setData(Uri.parse("package:" + ctx.getPackageName()));
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(fallback);
                } catch (Exception ignored) { }
            }
        }
    }
}
