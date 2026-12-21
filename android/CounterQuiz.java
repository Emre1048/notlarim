package com.emre.notlarim;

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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Sayaç ezber sorusu: önemli günleri kart gibi ara ara sorar. Bilemedim → daha sık, Bildim → daha seyrek. */
public class CounterQuiz extends BroadcastReceiver {
    static final String FIRE = "com.emre.notlarim.SAYAC_SOR", ANS = "com.emre.notlarim.SAYAC_CEVAP", GR = "com.emre.notlarim.SAYAC_NOT";
    static final int NID = 7301;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("n", Context.MODE_PRIVATE); }
    static boolean on(Context c) { return sp(c).getBoolean("sq_on", false); }
    /** dakika: 120 = 2 saatte bir, 720 = günde 2, 1440 = günde 1 */
    static int every(Context c) { return sp(c).getInt("sq_min", 720); }
    /** 0 = tarih → hangi gün?, 1 = ad → tarihi?, 2 = karışık */
    static int mode(Context c) { return sp(c).getInt("sq_mode", 1); }

    static PendingIntent firePi(Context c) {
        return PendingIntent.getBroadcast(c, 89, new Intent(c, CounterQuiz.class).setAction(FIRE), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void reset(Context c) {
        sp(c).edit().putLong("sq_next", on(c) ? CardNotify.fit(c, System.currentTimeMillis() + every(c) * 60000L) : 0).apply();
        schedule(c);
    }

    static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            PendingIntent p = firePi(c);
            am.cancel(p);
            if (!on(c)) return;
            long now = System.currentTimeMillis(), nx = sp(c).getLong("sq_next", 0);
            if (nx <= now) { nx = CardNotify.fit(c, now + every(c) * 60000L); sp(c).edit().putLong("sq_next", nx).apply(); }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nx, p);
        } catch (Throwable e) { }
    }

    static String key(Store.Counter k) { return (k.title + "|" + k.date).toLowerCase(Store.TR); }

    static double weight(Context c, String key) {
        try { return new org.json.JSONObject(sp(c).getString("sq_w", "{}")).optDouble(key, 2); } catch (Exception e) { return 2; }
    }

    static void setWeight(Context c, String key, double w) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(sp(c).getString("sq_w", "{}"));
            o.put(key, w);
            sp(c).edit().putString("sq_w", o.toString()).apply();
        } catch (Exception e) { }
    }

    static String dateText(Store.Counter k) {
        try {
            Calendar d = Calendar.getInstance();
            d.setTime(new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(k.date));
            boolean year = "countdown".equals(k.kind) || "since".equals(k.kind) || d.get(Calendar.YEAR) < Calendar.getInstance().get(Calendar.YEAR);
            return Store.trDate(d, year);
        } catch (Exception e) { return k.date; }
    }

    static String status(Store.Counter k) {
        String s = k.big == null ? "" : k.big;
        if (k.what != null && !k.what.isEmpty()) s += (s.isEmpty() ? "" : " · ") + k.what;
        return s;
    }

    static Store.Counter pick(Context c, List<Store.Counter> all, String avoid) {
        List<Store.Counter> ls = new ArrayList<>();
        for (Store.Counter k : all) if (k.date != null && k.title != null && !k.title.isEmpty() && !"Sayaç".equals(k.title)) ls.add(k);
        if (ls.isEmpty()) return null;
        if (ls.size() > 1 && avoid != null) { List<Store.Counter> f = new ArrayList<>(); for (Store.Counter k : ls) if (!key(k).equals(avoid)) f.add(k); if (!f.isEmpty()) ls = f; }
        double tot = 0; double[] w = new double[ls.size()];
        for (int i = 0; i < ls.size(); i++) { w[i] = weight(c, key(ls.get(i))); tot += w[i]; }
        double r = new Random().nextDouble() * tot;
        for (int i = 0; i < ls.size(); i++) { r -= w[i]; if (r <= 0) return ls.get(i); }
        return ls.get(ls.size() - 1);
    }

    static void channel(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel("sayac_soru") == null)
                nm.createNotificationChannel(new NotificationChannel("sayac_soru", "Önemli gün soruları", NotificationManager.IMPORTANCE_DEFAULT));
        }
    }

    static PendingIntent bc(Context c, String act, int code, String key, String q, String a, int g) {
        Intent i = new Intent(c, CounterQuiz.class).setAction(act).putExtra("key", key).putExtra("q", q).putExtra("a", a).putExtra("g", g);
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void post(Context c, String key, String q, String a, boolean answer) {
        channel(c);
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, "sayac_soru") : new Notification.Builder(c);
        String body = answer ? "💡 " + a : "Cevabı görmek için dokun";
        nb.setSmallIcon(android.R.drawable.ic_menu_my_calendar).setContentTitle("🧠 " + q).setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(answer ? q + "\n\n💡 " + a : body)).setOnlyAlertOnce(true).setAutoCancel(true).setSubText("Önemli günler");
        if (!answer) {
            nb.setContentIntent(bc(c, ANS, 7310, key, q, a, 0));
            nb.addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_view, "Cevabı göster", bc(c, ANS, 7311, key, q, a, 0)).build());
        } else {
            nb.addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Bilemedim", bc(c, GR, 7312, key, q, a, 0)).build());
            nb.addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_agenda, "Bildim", bc(c, GR, 7313, key, q, a, 1)).build());
        }
        try { c.getSystemService(NotificationManager.class).notify(NID, nb.build()); } catch (Throwable e) { }
    }

    /** Bir soru gönderir; gönderecek önemli gün yoksa false. */
    static boolean fireNow(Context c) {
        Store.Counter k = pick(c, Store.counters(c), sp(c).getString("sq_last", null));
        if (k == null) return false;
        int m = mode(c);
        if (m == 2) m = new Random().nextBoolean() ? 0 : 1;
        String q, a;
        if (m == 0) {
            q = dateText(k) + " — hangi gün?";
            a = k.title + (status(k).isEmpty() ? "" : " · " + status(k));
        } else {
            q = k.title + " ne zaman?";
            a = dateText(k) + (status(k).isEmpty() ? "" : " · " + status(k));
        }
        sp(c).edit().putString("sq_last", key(k)).apply();
        post(c, key(k), q, a, false);
        return true;
    }

    @Override
    public void onReceive(Context c, Intent in) {
        String act = in.getAction();
        if (FIRE.equals(act)) {
            final PendingResult pr = goAsync();
            final Context ac = c.getApplicationContext();
            new Thread(() -> {
                try {
                    if (on(ac)) fireNow(ac);
                    sp(ac).edit().putLong("sq_next", CardNotify.fit(ac, System.currentTimeMillis() + every(ac) * 60000L)).apply();
                    schedule(ac);
                } catch (Throwable e) { } finally { pr.finish(); }
            }).start();
        } else if (ANS.equals(act)) {
            post(c, in.getStringExtra("key"), in.getStringExtra("q"), in.getStringExtra("a"), true);
        } else if (GR.equals(act)) {
            String key = in.getStringExtra("key");
            double w = weight(c, key);
            setWeight(c, key, in.getIntExtra("g", 0) == 1 ? Math.max(0.5, w / 2) : Math.min(16, w * 2));
            try { c.getSystemService(NotificationManager.class).cancel(NID); } catch (Throwable e) { }
        }
    }
}
