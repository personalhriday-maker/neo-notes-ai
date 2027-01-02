package ai.neonotes.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MainActivity extends Activity {
    private static final String URL = "https://personalhriday-maker.github.io/neo-notes-ai/";
    private static final String TAG = "NeoNotes";
    private static final int AUDIO_REQ = 1;
    private static final int NOTIFY_REQ = 2;
    private WebView web;
    private PermissionRequest pending;
    private String pendingGmailToken;
    private String pendingGmailError;
    private long pendingGmailExp = 3600;

    public class Bridge {
        @JavascriptInterface
        public void scheduleNotification(String id, String title, String body, long triggerAt) {
            try {
                AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
                Intent i = new Intent(MainActivity.this, NotificationReceiver.class);
                i.putExtra("title", title);
                i.putExtra("body", body);
                int code = id.hashCode();
                i.putExtra("id", code);
                PendingIntent pi = PendingIntent.getBroadcast(MainActivity.this, code, i,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
                }
                BootReceiver.saveAlarm(MainActivity.this, id, title, body, triggerAt);
                Log.i(TAG, "scheduled notification " + id + " at " + triggerAt);
            } catch (Exception e) {
                Log.e(TAG, "schedule failed: " + e);
            }
        }

        @JavascriptInterface
        public void cancelNotification(String id) {
            try {
                AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
                Intent i = new Intent(MainActivity.this, NotificationReceiver.class);
                int code = id.hashCode();
                PendingIntent pi = PendingIntent.getBroadcast(MainActivity.this, code, i,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                am.cancel(pi);
                BootReceiver.removeAlarm(MainActivity.this, id);
            } catch (Exception e) {
                Log.e(TAG, "cancel failed: " + e);
            }
        }

        @JavascriptInterface
        public void openNotificationSettings() {
            try {
                Intent i;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                    i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                } else {
                    i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    i.setData(Uri.parse("package:" + getPackageName()));
                }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception e) {
                Log.e(TAG, "open settings failed: " + e);
            }
        }

        @JavascriptInterface
        public boolean hasNotificationPermission() {
            if (Build.VERSION.SDK_INT >= 33) {
                return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
            }
            return true;
        }

        @JavascriptInterface
        public String getWhatsAppMessages() {
            try {
                SharedPreferences sp = getSharedPreferences(WhatsAppListener.PREFS, MODE_PRIVATE);
                String s = sp.getString(WhatsAppListener.KEY, "[]");
                sp.edit().putString(WhatsAppListener.KEY, "[]").apply();
                return s;
            } catch (Exception e) {
                return "[]";
            }
        }

        @JavascriptInterface
        public boolean hasWhatsAppNotificationAccess() {
            try {
                String flat = android.provider.Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
                if (flat == null) return false;
                return flat.contains(getPackageName() + "/" + WhatsAppListener.class.getName()) || flat.contains(getPackageName());
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public void startGmailAuth(String url) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception e) {
                Log.e(TAG, "gmail auth failed: " + e);
            }
        }

        @JavascriptInterface
        public void openWhatsAppNotificationAccess() {
            try {
                Intent i = new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception e) {
                Log.e(TAG, "open notification access failed: " + e);
            }
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setBackgroundColor(0xFF0B0A1A);
        WebView.setWebContentsDebuggingEnabled(true);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                super.onPageFinished(v, url);
                deliverPendingGmail();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String host = u.getHost();
                if (host != null && host.endsWith("personalhriday-maker.github.io")) return false;
                if (u.toString().startsWith("https://generativelanguage.googleapis.com")) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (Exception e) {
                    // no browser to open the link
                }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                Log.i(TAG, "console " + m.messageLevel() + ": " + m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                return true;
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                Log.i(TAG, "permission request: " + java.util.Arrays.toString(request.getResources())
                        + " origin=" + request.getOrigin());
                runOnUiThread(() -> {
                    boolean audio = false;
                    for (String r : request.getResources()) {
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) audio = true;
                    }
                    if (!audio) {
                        request.deny();
                        return;
                    }
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        Log.i(TAG, "grant audio capture");
                        request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                    } else {
                        Log.i(TAG, "ask runtime RECORD_AUDIO");
                        pending = request;
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_REQ);
                    }
                });
            }
        });

        web.addJavascriptInterface(new Bridge(), "Android");

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_REQ);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY_REQ);
        }

        setContentView(web);
        if (b != null) web.restoreState(b);
        if (web.getUrl() == null) web.loadUrl(URL);
        handleOAuthIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOAuthIntent(intent);
    }

    private void handleOAuthIntent(Intent intent) {
        try {
            if (intent == null || intent.getData() == null) return;
            Uri u = intent.getData();
            if (!"neonotes".equals(u.getScheme()) || !"oauth".equals(u.getHost())) return;
            String err = u.getQueryParameter("error");
            if (err != null && err.length() > 0) {
                pendingGmailToken = null;
                pendingGmailError = err;
                deliverPendingGmail();
                return;
            }
            String token = u.getQueryParameter("access_token");
            String exp = u.getQueryParameter("expires_in");
            if (token == null || token.length() == 0) return;
            pendingGmailError = null;
            pendingGmailToken = token;
            try {
                pendingGmailExp = Long.parseLong(exp == null ? "3600" : exp);
            } catch (Exception e) {
                pendingGmailExp = 3600;
            }
            deliverPendingGmail();
        } catch (Exception e) {
            Log.e(TAG, "oauth intent failed: " + e);
        }
    }

    private void deliverPendingGmail() {
        try {
            if (web == null) return;
            if (pendingGmailError != null) {
                String err = pendingGmailError;
                pendingGmailError = null;
                web.evaluateJavascript("window.__onNativeGmailError && window.__onNativeGmailError("
                        + org.json.JSONObject.quote(err) + ")", null);
                return;
            }
            if (pendingGmailToken == null) return;
            String token = pendingGmailToken;
            pendingGmailToken = null;
            String js = "window.__onNativeGmailToken && window.__onNativeGmailToken("
                    + org.json.JSONObject.quote(token) + "," + pendingGmailExp + ")";
            web.evaluateJavascript(js, null);
        } catch (Exception e) {
            Log.e(TAG, "deliver token failed: " + e);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == NOTIFY_REQ) {
            Log.i(TAG, "notification permission result: " + (results.length > 0 ? results[0] : "none"));
            return;
        }
        if (code == AUDIO_REQ && pending != null) {
            Log.i(TAG, "runtime permission result: " + (results.length > 0 ? results[0] : "none"));
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                pending.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
            } else {
                pending.deny();
            }
            pending = null;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        web.saveState(b);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
