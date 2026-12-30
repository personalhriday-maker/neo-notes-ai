package ai.neonotes.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "NeoNotes";
    private static final String PREFS = "neo_notifications";
    private static final String KEY = "alarms";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY, "[]");
        long now = System.currentTimeMillis();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                long when = o.getLong("when");
                if (when <= now) continue;
                String id = o.getString("id");
                String title = o.optString("title", "Neo Notes");
                String body = o.optString("body", "");
                Intent ii = new Intent(context, NotificationReceiver.class);
                ii.putExtra("title", title);
                ii.putExtra("body", body);
                int code = id.hashCode();
                ii.putExtra("id", code);
                PendingIntent pi = PendingIntent.getBroadcast(context, code, ii,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, when, pi);
                }
            }
            Log.i(TAG, "re-armed alarms after boot");
        } catch (Exception e) {
            Log.e(TAG, "boot re-arm failed: " + e);
        }
    }

    public static void saveAlarm(Context ctx, String id, String title, String body, long when) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            // remove existing with same id
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (id.equals(o.optString("id"))) continue;
                next.put(o);
            }
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("title", title);
            o.put("body", body);
            o.put("when", when);
            next.put(o);
            sp.edit().putString(KEY, next.toString()).apply();
        } catch (Exception e) {
            Log.e(TAG, "save alarm failed: " + e);
        }
    }

    public static void removeAlarm(Context ctx, String id) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (id.equals(o.optString("id"))) continue;
                next.put(o);
            }
            sp.edit().putString(KEY, next.toString()).apply();
        } catch (Exception e) {
            Log.e(TAG, "remove alarm failed: " + e);
        }
    }
}
