package io.github.saschaheusner89.haushalt;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Morgen-Erinnerung: weckt die App jeden Tag zur eingestellten Uhrzeit, holt den aktuellen Stand
 * von GitHub (sonst den zuletzt bekannten) und zeigt die heute fälligen und überfälligen Aufgaben.
 * Plant sich danach für den nächsten Morgen neu, ebenso nach Neustart oder App-Update.
 */
public class Reminder extends BroadcastReceiver {
    static final String ACTION = "io.github.saschaheusner89.haushalt.MORGEN";
    static final String CHANNEL = "morgen";
    static final int NOTIF_ID = 1;
    private static final long DAY = 86400000L;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("haushalt", Context.MODE_PRIVATE);
    }

    @Override
    public void onReceive(final Context ctx, Intent intent) {
        final Context c = ctx.getApplicationContext();
        String a = intent.getAction();
        if (!ACTION.equals(a)) {   // Neustart, App-Update, Uhrzeit geändert → nur neu planen
            schedule(c);
            return;
        }
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    show(c, fetch(c), false);
                } catch (Throwable ignored) {
                } finally {
                    schedule(c);
                    pending.finish();
                }
            }
        }).start();
    }

    // ── Planen ───────────────────────────────────────────────────────

    static void schedule(Context c) {
        SharedPreferences p = prefs(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(c, Reminder.class).setAction(ACTION);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        if (!p.getBoolean("on", false)) return;
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, p.getInt("h", 8));
        next.set(Calendar.MINUTE, p.getInt("m", 0));
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis() + 1000) next.add(Calendar.DAY_OF_MONTH, 1);
        long t = next.getTimeInMillis();
        if (Build.VERSION.SDK_INT >= 31 && !Api31.canExact(am)) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
    }

    // ── Daten ────────────────────────────────────────────────────────

    /** Zuletzt bekannter Stand aus der App, ergänzt um den aktuellen Stand von GitHub (falls erreichbar). */
    static JSONArray fetch(Context c) {
        JSONArray local = new JSONArray();
        String token = "", repo = "", branch = "", file = "";
        try {
            JSONObject d = new JSONObject(prefs(c).getString("data", "{}"));
            local = d.optJSONArray("tasks") != null ? d.optJSONArray("tasks") : new JSONArray();
            token = d.optString("token");
            repo = d.optString("repo");
            branch = d.optString("branch");
            file = d.optString("file");
        } catch (Exception ignored) {
        }
        if (token.length() == 0 || repo.length() == 0) return local;
        try {
            URL u = new URL("https://api.github.com/repos/" + repo + "/contents/" + file + "?ref=" + branch);
            HttpURLConnection h = (HttpURLConnection) u.openConnection();
            h.setConnectTimeout(10000);
            h.setReadTimeout(10000);
            h.setUseCaches(false);
            h.setRequestProperty("Authorization", "Bearer " + token);
            h.setRequestProperty("Accept", "application/vnd.github.raw+json");
            h.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            if (h.getResponseCode() != 200) return local;
            InputStream in = h.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            JSONArray remote = new JSONObject(out.toString("UTF-8")).optJSONArray("tasks");
            return remote == null ? local : merge(remote, local);
        } catch (Exception e) {
            return local;
        }
    }

    /** Wie in der App: Erledigungen beider Stände vereinigen (noch nicht hochgeladene gehen nicht verloren). */
    static JSONArray merge(JSONArray remote, JSONArray local) throws Exception {
        Map<String, JSONObject> byId = new HashMap<String, JSONObject>();
        List<String> ids = new ArrayList<String>();
        for (int i = 0; i < remote.length(); i++) {
            JSONObject t = remote.getJSONObject(i);
            byId.put(t.optString("id"), t);
            ids.add(t.optString("id"));
        }
        for (int i = 0; i < local.length(); i++) {
            JSONObject l = local.getJSONObject(i);
            JSONObject r = byId.get(l.optString("id"));
            if (r == null) {
                byId.put(l.optString("id"), l);
                ids.add(l.optString("id"));
                continue;
            }
            if (l.optLong("edited") > r.optLong("edited")) {
                r.put("days", l.optInt("days"));
                r.put("del", l.optBoolean("del"));
                r.put("name", l.optString("name"));
                r.put("icon", l.optString("icon"));
            }
            JSONArray rh = r.optJSONArray("hist");
            if (rh == null) { rh = new JSONArray(); r.put("hist", rh); }
            JSONArray lh = l.optJSONArray("hist");
            if (lh == null) continue;
            for (int k = 0; k < lh.length(); k++) {
                JSONObject e = lh.getJSONObject(k);
                boolean found = false;
                for (int j = 0; j < rh.length(); j++) {
                    JSONObject f = rh.getJSONObject(j);
                    if (f.optLong("t") == e.optLong("t") && f.optString("by").equals(e.optString("by"))) {
                        if (e.optInt("u") == 1) f.put("u", 1);
                        found = true;
                    }
                }
                if (!found) rh.put(e);
            }
        }
        JSONArray out = new JSONArray();
        for (String id : ids) out.put(byId.get(id));
        return out;
    }

    // ── Anzeigen ─────────────────────────────────────────────────────

    static long dayStart(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static final class Due {
        String icon, name;
        int left;          // 0 = heute, <0 = so viele Tage drüber, MIN_VALUE = noch nie erledigt
    }

    /** Heute fällige und überfällige Aufgaben, die dringendsten zuerst. */
    static List<Due> dueToday(JSONArray tasks) {
        List<Due> list = new ArrayList<Due>();
        long today = dayStart(System.currentTimeMillis());
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null || t.optBoolean("del")) continue;
            long last = -1;
            JSONArray h = t.optJSONArray("hist");
            if (h != null) for (int k = 0; k < h.length(); k++) {
                JSONObject e = h.optJSONObject(k);
                if (e != null && e.optInt("u") == 0 && e.optLong("t") > last) last = e.optLong("t");
            }
            Due d = new Due();
            d.icon = t.optString("icon", "✨");
            d.name = t.optString("name", "?");
            if (last < 0) d.left = Integer.MIN_VALUE;
            else {
                Calendar due = Calendar.getInstance();
                due.setTimeInMillis(dayStart(last));
                due.add(Calendar.DAY_OF_MONTH, Math.max(1, t.optInt("days", 7)));
                d.left = (int) Math.round((due.getTimeInMillis() - today) / (double) DAY);
                if (d.left > 0) continue;
            }
            list.add(d);
        }
        Collections.sort(list, new Comparator<Due>() {
            @Override
            public int compare(Due a, Due b) {
                return a.left < b.left ? -1 : a.left > b.left ? 1 : a.name.compareToIgnoreCase(b.name);
            }
        });
        return list;
    }

    static String when(Due d) {
        if (d.left == Integer.MIN_VALUE) return "noch nie erledigt";
        if (d.left == 0) return "heute dran";
        return (-d.left) + (d.left == -1 ? " Tag drüber" : " Tage drüber");
    }

    /** Zeigt die Benachrichtigung. test = auch zeigen, wenn nichts fällig ist (Knopf „Testen“). */
    static void show(Context c, JSONArray tasks, boolean test) {
        List<Due> due = dueToday(tasks);
        if (due.isEmpty() && !test) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) Api26.channel(nm);

        int over = 0;
        for (Due d : due) if (d.left < 0) over++;
        String title;
        if (due.isEmpty()) title = "Heute ist nichts fällig 🎉";
        else if (due.size() == 1) title = due.get(0).icon + " " + due.get(0).name + " ist dran";
        else title = due.size() + " Aufgaben für heute";
        StringBuilder shortText = new StringBuilder();
        Notification.InboxStyle inbox = new Notification.InboxStyle();
        for (int i = 0; i < due.size(); i++) {
            Due d = due.get(i);
            if (i < 6) inbox.addLine(d.icon + "  " + d.name + "  ·  " + when(d));
            if (shortText.length() > 0) shortText.append(", ");
            shortText.append(d.icon).append(" ").append(d.name);
        }
        if (due.size() > 6) inbox.addLine("… und " + (due.size() - 6) + " weitere");
        String summary = over > 0 ? over + " überfällig" : "Guten Morgen ☀";
        inbox.setBigContentTitle(title).setSummaryText(summary);

        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 2, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? Api26.builder(c) : new Notification.Builder(c);
        int icon = c.getResources().getIdentifier("ic_notif", "drawable", c.getPackageName());
        b.setSmallIcon(icon != 0 ? icon : c.getApplicationInfo().icon)
                .setColor(over > 0 ? 0xFFFF6B6B : 0xFFFF6B35)
                .setContentTitle(title)
                .setContentText(due.isEmpty() ? "Alles im Plan – schönen Tag!" : shortText.toString())
                .setSubText(summary)
                .setStyle(due.isEmpty() ? null : inbox)
                .setNumber(due.size())
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis())
                .setCategory(Notification.CATEGORY_REMINDER);
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_DEFAULT).setDefaults(Notification.DEFAULT_ALL);
        try {
            nm.notify(NOTIF_ID, b.build());
        } catch (SecurityException ignored) {   // Benachrichtigungen nicht erlaubt
        }
    }

    static final class Api26 {
        static void channel(NotificationManager nm) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Morgen-Erinnerung", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Jeden Morgen die heute anstehenden Aufgaben");
            ch.enableLights(true);
            ch.setLightColor(0xFFFF6B35);
            ch.setShowBadge(true);
            nm.createNotificationChannel(ch);
        }

        static Notification.Builder builder(Context c) {
            return new Notification.Builder(c, CHANNEL);
        }
    }

    static final class Api31 {
        static boolean canExact(AlarmManager am) {
            return am.canScheduleExactAlarms();
        }
    }
}
