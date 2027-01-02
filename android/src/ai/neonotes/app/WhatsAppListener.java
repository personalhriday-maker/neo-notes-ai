package ai.neonotes.app;

import android.app.Notification;
import android.content.SharedPreferences;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

/** Collects WhatsApp message notifications so the web app can turn them into tasks. */
public class WhatsAppListener extends NotificationListenerService {
    static final String PREFS = "neonotes_wa";
    static final String KEY = "queue";

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            String pkg = sbn.getPackageName();
            if (!"com.whatsapp".equals(pkg) && !"com.whatsapp.w4b".equals(pkg)) return;
            if (sbn.isOngoing()) return;
            Notification n = sbn.getNotification();
            if (n == null || n.extras == null) return;
            if (n.extras.getBoolean("android.isGroupSummary")) return;
            CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            if (text == null) text = n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
            if (text == null || text.length() == 0) return;

            SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
            JSONArray arr;
            try {
                arr = new JSONArray(sp.getString(KEY, "[]"));
            } catch (Exception e) {
                arr = new JSONArray();
            }
            while (arr.length() >= 80) arr.remove(0);
            JSONObject o = new JSONObject();
            o.put("from", title == null ? "WhatsApp" : title.toString());
            o.put("text", text.toString());
            o.put("time", System.currentTimeMillis());
            arr.put(o);
            sp.edit().putString(KEY, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }
}
