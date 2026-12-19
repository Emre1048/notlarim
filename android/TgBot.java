package com.emre.notlarim;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.List;

/**
 * Saatten (ya da herhangi bir yerden) not: kişisel Telegram botuna yazılan mesajlar Notlarım'a eklenir.
 * - Düz mesaj → Otomatik hızlı ekle (görev / not / günlük / Defter; "@başlık" o nota ekler)
 * - "?kelime" ya da "/ara kelime" → tüm notlarda arar, sonuçları bot cevap olarak yazar
 * Bot sadece bağlanmış sohbetten (senin hesabın) gelen mesajları kabul eder.
 */
public class TgBot extends BroadcastReceiver {
    static final String ACT = "com.emre.notlarim.TG";

    static SharedPreferences P(Context c) { return c.getSharedPreferences("tg", Context.MODE_PRIVATE); }
    static boolean on(Context c) { return !P(c).getString("token", "").isEmpty() && P(c).getLong("chat", 0) != 0 && !P(c).getBoolean("off", false); }

    @Override public void onReceive(Context c, Intent i) {
        final PendingResult pr = goAsync();
        final Context a = c.getApplicationContext();
        new Thread(() -> { try { poll(a); } catch (Throwable t) { } try { pingIfDue(a); } catch (Throwable t) { } finally { schedule(a); pr.finish(); } }).start();
    }

    /** Birkaç dakikada bir bakar (Android uykudayken aralığı kendisi uzatabilir). */
    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent p = PendingIntent.getBroadcast(c, 7301, new Intent(c, TgBot.class).setAction(ACT), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (am == null) return;
        am.cancel(p);
        if (!on(c)) return;
        int min = Math.max(1, P(c).getInt("every", 2));
        long next = System.currentTimeMillis() + min * 60000L;
        long pd = pingDue(c); boolean exact = false;
        if (pd > 0 && pd <= next) { next = Math.max(pd, System.currentTimeMillis() + 30000L); exact = true; }
        // sessiz saatler: bu aralıkta Telegram'a bakılmaz, bitince ilk bakış yapılır
        SharedPreferences s = P(c);
        if (s.getBoolean("q_on", false)) {
            int qf = s.getInt("q_from", 23), qt = s.getInt("q_to", 7);
            java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(next);
            if (inQuiet(k.get(java.util.Calendar.HOUR_OF_DAY), qf, qt)) {
                k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 5); k.set(java.util.Calendar.MILLISECOND, 0);
                k.set(java.util.Calendar.HOUR_OF_DAY, qt);
                if (k.getTimeInMillis() <= System.currentTimeMillis()) k.add(java.util.Calendar.DAY_OF_MONTH, 1);
                next = k.getTimeInMillis();
            }
        }
        P(c).edit().putLong("next", next).apply();
        // hatırlatma saati: tam zamanında (Doze'da da) uyansın; düz bakışlar pil için esnek kalsın
        if (exact && (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p);
    }

    static boolean inQuiet(int h, int from, int to) { return from == to ? false : from < to ? (h >= from && h < to) : (h >= from || h < to); }

    static void pollAsync(Context c) { final Context a = c.getApplicationContext(); if (!on(a)) return; new Thread(() -> { try { poll(a); } catch (Throwable t) { } schedule(a); }).start(); }

    /* ---------- HTTP ---------- */
    static String http(String url, String post) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(12000); h.setReadTimeout(20000);
        if (post != null) {
            h.setDoOutput(true); h.setRequestMethod("POST"); h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream o = h.getOutputStream()) { o.write(post.getBytes("UTF-8")); }
        }
        InputStream in = h.getResponseCode() >= 400 ? h.getErrorStream() : h.getInputStream();
        ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
        if (in != null) while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }
    static String api(Context c, String m) { return "https://api.telegram.org/bot" + P(c).getString("token", "") + "/" + m; }

    static void send(Context c, long chat, String text, long replyTo) { sendId(c, chat, text, replyTo); }
    static long sendId(Context c, long chat, String text, long replyTo) {
        try {
            JSONObject o = new JSONObject().put("chat_id", chat).put("text", text).put("disable_web_page_preview", true);
            if (replyTo > 0) o.put("reply_to_message_id", replyTo).put("allow_sending_without_reply", true);
            JSONObject r = new JSONObject(http(api(c, "sendMessage"), o.toString()));
            long id = r.optBoolean("ok") ? r.getJSONObject("result").optLong("message_id") : 0;
            if (id > 0) P(c).edit().putLong("sent_last", System.currentTimeMillis()).apply();
            return id;
        } catch (Exception e) { return 0; }
    }

    /* ---------- belli aralıkla hatırlatma mesajı: bildirimde hep cevaplanabilir bir mesaj dursun ---------- */
    /** Sabit saat dilimleri (30 dk → :00 ve :30). Kaçırılan dilim hemen gönderilir. */
    static long pingDue(Context c) {
        SharedPreferences p = P(c); int every = p.getInt("ping", 0);
        if (every <= 0 || !on(c)) return 0;
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
        long mid = k.getTimeInMillis(), now = System.currentTimeMillis(), step = every * 60000L;
        long slot = mid + ((now - mid) / step) * step;
        long due = p.getLong("ping_last", 0) < slot ? slot : slot + step;
        if (due <= now) due = Math.max(due, p.getLong("ping_try", 0) + 5 * 60000L);   // gönderilemediyse 5 dk sonra yeniden dene
        return due;
    }
    static synchronized void pingIfDue(Context c) { pingIfDue(c, false); }
    static synchronized void pingIfDue(Context c, boolean force) {
        if (!on(c)) return;
        SharedPreferences p = P(c);
        if (!force) {
            long due = pingDue(c); if (due == 0 || System.currentTimeMillis() < due - 20000L) return;
            if (p.getBoolean("q_on", false)) {
                int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
                if (inQuiet(h, p.getInt("q_from", 23), p.getInt("q_to", 7))) return;
            }
        }
        p.edit().putLong("ping_try", System.currentTimeMillis()).apply();
        long chat = p.getLong("chat", 0), old = p.getLong("ping_mid", 0), oldH = p.getLong("ping_hmid", 0);
        Report r = report(c);
        long[] ids = sendReport(c, chat, 0, r, true, true);
        SharedPreferences.Editor e = p.edit();
        if (ids[0] > 0) e.putLong("ping_mid", ids[0]).putLong("ping_prev", old);
        if (ids[1] > 0) e.putLong("ping_hmid", ids[1]);
        if (ids[0] > 0 && ids[1] > 0) e.putLong("ping_last", System.currentTimeMillis());
        e.apply();
        if (p.getBoolean("ping_del", true)) {
            if (ids[0] > 0) deleteMessage(c, chat, old);
            if (ids[1] > 0) deleteMessage(c, chat, oldH);
        }
    }

    static void deleteMessage(Context c, long chat, long mid) {
        if (mid > 0) try { http(api(c, "deleteMessage"), new JSONObject().put("chat_id", chat).put("message_id", mid).toString()); } catch (Exception e) { }
    }

    /* ---------- kurulum (Ayarlar'dan) ---------- */
    /** Token'ı dener; {"ok":true,"bot":"@adı"} ya da {"ok":false,"err":"..."} */
    static String setup(Context c, String token) {
        try {
            token = token == null ? "" : token.trim();
            if (!token.matches("\\d{5,}:[\\w-]{20,}")) return new JSONObject().put("ok", false).put("err", "Bu bir bot anahtarına benzemiyor").toString();
            JSONObject r = new JSONObject(http("https://api.telegram.org/bot" + token + "/getMe", null));
            if (!r.optBoolean("ok")) return new JSONObject().put("ok", false).put("err", "Telegram anahtarı kabul etmedi").toString();
            String un = r.getJSONObject("result").optString("username");
            P(c).edit().putString("token", token).putString("bot", un).putLong("chat", 0).putLong("off_id", 0).putBoolean("off", false).apply();
            // eski bir webhook varsa mesajlar getUpdates'e gelmez → kaldır
            try { http("https://api.telegram.org/bot" + token + "/deleteWebhook", null); } catch (Exception e) { }
            return new JSONObject().put("ok", true).put("bot", "@" + un).toString();
        } catch (Exception e) { return "{\"ok\":false,\"err\":\"İnternete bağlanılamadı\"}"; }
    }

    /** Bota yazılan son mesajın sahibini bu cihaza bağlar. */
    static String bind(Context c) {
        try {
            String raw = http(api(c, "getUpdates?timeout=0"), null);
            JSONObject r = new JSONObject(raw);
            if (!r.optBoolean("ok")) {
                if (r.optInt("error_code") == 409) { try { http(api(c, "deleteWebhook"), null); } catch (Exception e) { } return "{\"ok\":false,\"err\":\"Botta eski bir ayar vardı, temizledim. Tekrar /start yaz.\"}"; }
                return new JSONObject().put("ok", false).put("err", "Telegram: " + r.optString("description", "hata")).toString();
            }
            JSONArray a = r.optJSONArray("result");
            long chat = 0, last = 0; String who = "";
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject u = a.getJSONObject(i); last = Math.max(last, u.optLong("update_id"));
                JSONObject m = u.optJSONObject("message");
                if (m != null && m.getJSONObject("chat").optString("type").equals("private")) { chat = m.getJSONObject("chat").getLong("id"); JSONObject f = m.optJSONObject("from"); who = f == null ? "" : f.optString("first_name"); }
            }
            if (chat == 0) return new JSONObject().put("ok", false).put("wait", true).put("err", "@" + P(c).getString("bot", "botun") + (a == null || a.length() == 0 ? " henüz hiç mesaj almadı. /start'ı BotFather'a değil, bu bota yazdığından emin ol." : " " + a.length() + " güncelleme aldı ama özel mesaj yok. Botu açıp BAŞLAT'a bas.")).toString();
            P(c).edit().putLong("chat", chat).putLong("off_id", last + 1).apply();
            send(c, chat, "✅ Bağlandı" + (who.isEmpty() ? "" : ", " + who) + "!\n\nBana yazdığın her mesaj Notlarım'a eklenir:\n• düz yazı → Otomatik (görev, not, günlük…)\n• @kitap Sefiller → “kitap” notuna\n• yarın 10:00 diş hekimi → Görevler\n• ?kelime → notlarında arar\n\nSaatte bu mesaja cevap yazarak başla.", 0);
            schedule(c);
            return new JSONObject().put("ok", true).put("who", who).toString();
        } catch (Exception e) { return "{\"ok\":false,\"err\":\"Bağlanılamadı: " + String.valueOf(e.getMessage()).replace("\"", "'") + "\"}"; }
    }

    static String status(Context c) {
        try {
            SharedPreferences p = P(c);
            return new JSONObject().put("bot", p.getString("bot", "")).put("token", !p.getString("token", "").isEmpty()).put("chat", p.getLong("chat", 0) != 0).put("off", p.getBoolean("off", false))
                    .put("every", p.getInt("every", 2)).put("q_on", p.getBoolean("q_on", false)).put("q_from", p.getInt("q_from", 23)).put("q_to", p.getInt("q_to", 7)).put("next", p.getLong("next", 0)).put("last", p.getLong("last", 0)).put("n", p.getInt("count", 0)).put("ping", p.getInt("ping", 0)).put("ping_del", p.getBoolean("ping_del", true)).put("ping_last", p.getLong("ping_last", 0)).put("ping_next", pingDue(c)).toString();
        } catch (Exception e) { return "{}"; }
    }

    /* ---------- iki ayrı kompakt Telegram listesi ---------- */
    static final int REPORT_LIMIT = 4000;
    static final class Report {
        final JSONArray map = new JSONArray();
        String tasks, habits;
        int habitCount;
    }
    static String cleanLabel(String x) {
        if (x == null) return "";
        x = x.replaceAll("\\s+", " ").trim();
        if (x.length() <= 100) return x;
        int end = 99;
        if (Character.isHighSurrogate(x.charAt(end - 1))) end--;
        return x.substring(0, end) + "…";
    }
    static boolean addCompact(StringBuilder b, String item, int count) {
        String sep = count == 0 ? "" : count % 2 == 0 ? "\n" : " | ";
        // Başlık ve sığmayan madde sayısı için yer ayır.
        if (b.length() + sep.length() + item.length() > REPORT_LIMIT - 80) return false;
        b.append(sep).append(item);
        return true;
    }
    static String reportText(String title, int total, int shown, StringBuilder body, String empty) {
        return title + " (" + shown + "/" + total + ")\n" +
            (shown == 0 ? empty : body.toString()) +
            (shown < total ? "\n… +" + (total - shown) + " sığmadı" : "");
    }
    static Report report(Context c) {
        Report r = new Report();
        StringBuilder g = new StringBuilder(), h = new StringBuilder();
        int gn = 0, hn = 0, gt = 0, ht = 0;
        try {
            List<String[]> zs = Store.zen9(c);
            for (String[] z : zs) if (!"1".equals(z[2])) ht++;
            for (String[] z : zs) {
                if ("1".equals(z[2])) continue;
                String item = (r.map.length() + 1) + ". " + cleanLabel(z[1]);
                JSONObject entry = new JSONObject().put("t", "h").put("id", z[0]).put("title", z[1]);
                if (!addCompact(h, item, hn)) break;
                r.map.put(entry); hn++;
            }
        } catch (Throwable e) { }
        r.habitCount = hn;
        try {
            List<Store.Task> ts = Store.tasks(c, "*");
            if (ts != null) {
                gt = ts.size();
                for (Store.Task k : ts) {
                    int n = r.map.length() + 1;
                    String item = n + ". " + (k.pri == 1 ? "🔴 " : k.pri == 2 ? "🟠 " : k.pri == 3 ? "🔵 " : "") +
                        (k.over ? "⚠️ " : "") + cleanLabel(k.title) +
                        (k.date != null && !k.date.equals("9999") ? " · " + dShort(k.date) : "") +
                        (k.time != null && !k.time.isEmpty() ? " " + k.time : "");
                    JSONObject entry = new JSONObject().put("t", "g").put("file", k.file).put("id", k.id == null ? "" : k.id).put("raw", k.raw).put("title", k.title);
                    if (!addCompact(g, item, gn)) break;
                    r.map.put(entry); gn++;
                }
            }
        } catch (Throwable e) { }
        r.tasks = reportText("📋 Görevler", gt, gn, g, "Açık görev yok 🎉");
        r.habits = reportText("🎯 Kalanlar", ht, hn, h, "Bugünün kalan alışkanlığı yok 🎉");
        return r;
    }

    // Mesaja verilen sayısal cevap her zaman o mesajdaki eşlemeyi kullanır.
    static JSONArray reportMap(Report r, boolean tasks, boolean habits) {
        JSONArray map = new JSONArray();
        for (int i = 0; i < r.map.length(); i++) {
            boolean show = i < r.habitCount ? habits : tasks;
            map.put(show ? r.map.opt(i) : JSONObject.NULL);
        }
        return map;
    }
    static long[] sendReport(Context c, long chat, long replyTo, Report r, boolean tasks, boolean habits) {
        long h = habits ? sendId(c, chat, r.habits, replyTo) : 0;
        long g = tasks ? sendId(c, chat, r.tasks, replyTo) : 0;
        SharedPreferences p = P(c);
        SharedPreferences.Editor e = p.edit();
        // Aynı rapor çiftindeki iki mesaj, aynı numara eşlemesini paylaşır.
        // Tek mesaj istendiyse yalnız gerçekten gönderilen maddeler işaretlenebilir.
        String sentMap = reportMap(r, g > 0, h > 0).toString();
        if (g > 0) e.putString("report_" + g, sentMap);
        if (h > 0) e.putString("report_" + h, sentMap);
        if (g > 0 || h > 0) e.putString("pmap", sentMap);
        java.util.ArrayList<Long> old = new java.util.ArrayList<>();
        for (String key : p.getAll().keySet()) if (key.startsWith("report_")) {
            try { old.add(Long.parseLong(key.substring(7))); } catch (Exception ignored) { }
        }
        java.util.Collections.sort(old);
        for (int i = 0; i < old.size() - 18; i++) e.remove("report_" + old.get(i));
        e.apply();
        return new long[]{g, h};
    }

    static String dShort(String d) {
        try {
            java.time.LocalDate x = java.time.LocalDate.parse(d), t = java.time.LocalDate.now();
            if (x.equals(t)) return "bugün"; if (x.equals(t.plusDays(1))) return "yarın"; if (x.equals(t.minusDays(1))) return "dün";
            return x.getDayOfMonth() + "." + String.format("%02d", x.getMonthValue());
        } catch (Throwable e) { return d; }
    }
    /** Sadece numara(lar)dan oluşan mesaj (ör. "2", "1 3", "yaptım 2") → son listedeki görev/alışkanlığı tikler. Değilse null. */
    static String numCmd(Context c, String raw, long replyId, boolean oldReport) {
        java.util.Locale TR = new java.util.Locale("tr");
        String t = raw.trim().toLowerCase(TR).replaceFirst("^(?:/yaptim|/m|yaptım|yaptim|yapıldı|yapildi|bitti|tamam|tamamladım|✓|✔|✅)\\s*[:\\-]?\\s*", "");
        for (int i = 0; i < NUMW.length; i++) t = t.replaceAll("(?<![\\p{L}])" + NUMW[i] + "(?![\\p{L}])", String.valueOf(i));
        t = t.replaceAll("\\bve\\b", " ");
        if (!t.matches("^[\\d\\s,;.+/&-]+$") || !t.matches(".*\\d.*")) return null;
        SharedPreferences p = P(c);
        String saved = replyId > 0 ? p.getString("report_" + replyId, null) : null;
        if (saved == null && oldReport) return "Bu liste artık güncel değil. Yeni liste için liste yaz.";
        JSONArray map;
        try { map = new JSONArray(saved != null ? saved : p.getString("pmap", "[]")); } catch (Exception e) { map = new JSONArray(); }
        if (map.length() == 0) return "Önce liste yazıp güncel numaraları al.";
        List<String> done = new java.util.ArrayList<>(), miss = new java.util.ArrayList<>(); boolean any = false;
        java.util.LinkedHashSet<Integer> nums = new java.util.LinkedHashSet<>();
        for (String d : t.split("[^\\d]+")) if (!d.isEmpty()) try { nums.add(Integer.parseInt(d)); } catch (Exception e) { miss.add(d); }
        for (int x : nums) {
            JSONObject o = map.optJSONObject(x - 1);
            if (o == null) { miss.add(String.valueOf(x)); continue; }
            String r = null;
            try {
                if (o.optString("t").equals("h")) r = Store.mtick(c, o.optString("id"));
                else r = Store.tick(c, o.optString("file"), o.optString("id").isEmpty() ? null : o.optString("id"), o.optString("raw"));
            } catch (Throwable e) { r = null; }
            if (r != null && (r.startsWith("✓") || r.startsWith("Tamamlandı") || r.contains("✓"))) { done.add(o.optString("title")); any = true; }
            else miss.add(x + " (" + (r == null ? "kaydedilemedi" : r) + ")");
        }
        if (any) Store.updateAll(c);
        StringBuilder sb = new StringBuilder();
        if (!done.isEmpty()) sb.append("✓ ").append(String.join(", ", done));
        if (!miss.isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append("Bulunamadı: ").append(String.join(", ", miss));
        return sb.toString();
    }

    /* ---------- Mandala alışkanlıkları: mesajla işaretle ---------- */
    static final String[] NUMW = {"sıfır", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz", "on"};
    /** "yaptım 2 5", "yaptım spor ve okuma", ya da hatırlatmaya cevap olarak sadece "1 3" → işaretler. Alışkanlık komutu değilse null. */
    static String habitCmd(Context c, String raw, boolean toPing) {
        java.util.Locale TR = new java.util.Locale("tr");
        String t = raw.trim().toLowerCase(TR);

        String rest = null;
        java.util.regex.Matcher pm = java.util.regex.Pattern.compile("^(?:/yaptim|/m|yaptım|yaptim|yapıldı|yapildi|bitti|tamamladım|✓|✔|✅)\\s*[:\\-]?\\s*(.*)$", java.util.regex.Pattern.DOTALL).matcher(t);
        if (pm.matches()) rest = pm.group(1).trim();
        String nw = t; for (int i = 0; i < NUMW.length; i++) nw = nw.replaceAll("(?<![\\p{L}])" + NUMW[i] + "(?![\\p{L}])", String.valueOf(i));
        if (rest == null && toPing && nw.matches("^[\\d\\s,;.+/&-]+(?:\\s*ve\\s*[\\d\\s,;.+/&-]+)*$") && nw.matches(".*\\d.*")) rest = t;
        if (rest == null) return null;
        List<String[]> flat = Store.zen9(c);
        if (flat.isEmpty()) return "Henüz alışkanlık yok. Pano'ya #alışkanlık Spor gibi yaz.";
        java.util.LinkedHashSet<String[]> pick = new java.util.LinkedHashSet<>(); List<String> miss = new java.util.ArrayList<>();
        String[] parts = rest.split("\\s*(?:,|;|\\+|&|/|\\bve\\b|\\n)\\s*");
        for (String part : parts) {
            part = part.trim().replaceAll("[.!]+$", ""); if (part.isEmpty()) continue;
            String pw = part; for (int i = 0; i < NUMW.length; i++) pw = pw.replaceAll("(?<![\\p{L}])" + NUMW[i] + "(?![\\p{L}])", String.valueOf(i));
            if (pw.matches("[\\d\\s.-]+")) part = pw;
            if (part.matches("[\\d\\s.-]+")) { for (String d : part.split("[\\s.-]+")) { if (d.isEmpty()) continue; int x = Integer.parseInt(d); if (x >= 1 && x <= flat.size()) pick.add(flat.get(x - 1)); else miss.add(d); } continue; }
            String[] best = null;
            for (String[] it : flat) { String nm = it[1].toLowerCase(TR); if (nm.equals(part)) { best = it; break; } if (best == null && part.length() >= 3 && (nm.contains(part) || part.contains(nm))) best = it; }
            if (best == null) for (String[] it : flat) { for (String w : part.split("\\s+")) if (w.length() >= 4 && it[1].toLowerCase(TR).contains(w.substring(0, Math.min(w.length(), 5)))) { best = it; break; } if (best != null) break; }
            if (best != null) pick.add(best); else miss.add(part);
        }
        if (pick.isEmpty()) return "🤔 Hangi alışkanlık olduğunu anlayamadım" + (miss.isEmpty() ? "" : " (" + String.join(", ", miss) + ")") + ". Güncel listeye numarasıyla cevap yaz.";
        List<String> done = new java.util.ArrayList<>(), already = new java.util.ArrayList<>();
        for (String[] it : pick) { if (it[2].equals("1")) { already.add(it[1]); continue; } String r = Store.mtick(c, it[0]); if (r != null && r.startsWith("✓")) done.add(it[1]); else miss.add(it[1] + " (kaydedilemedi)"); }
        StringBuilder sb = new StringBuilder();
        if (!done.isEmpty()) sb.append("✓ ").append(String.join(", ", done));
        if (!already.isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append("Zaten yapılmıştı: ").append(String.join(", ", already));
        if (!miss.isEmpty()) sb.append(sb.length() > 0 ? "\n" : "").append("Bulunamadı: ").append(String.join(", ", miss));

        if (!done.isEmpty()) Store.updateAll(c);
        return sb.toString();
    }

    /* ---------- mesajları al ---------- */
    static synchronized void poll(Context c) throws Exception {
        if (!on(c)) return;
        SharedPreferences p = P(c);
        long chat = p.getLong("chat", 0), off = p.getLong("off_id", 0);
        JSONObject r = new JSONObject(http(api(c, "getUpdates?timeout=0&offset=" + off), null));
        JSONArray a = r.optJSONArray("result");
        if (a == null || a.length() == 0) return;
        Store.Idx idx = null; int n = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject u = a.getJSONObject(i); off = Math.max(off, u.optLong("update_id") + 1);
            JSONObject m = u.optJSONObject("message"); if (m == null) m = u.optJSONObject("edited_message");
            if (m == null || m.getJSONObject("chat").getLong("id") != chat) continue;
            String t = m.optString("text", m.optString("caption", "")).trim();
            long mid = m.optLong("message_id");
            if (t.isEmpty()) { send(c, chat, "Şimdilik sadece yazı ekleyebiliyorum.", mid); continue; }
            if (t.equals("/start") || t.equals("/yardim") || t.equals("/help")) { send(c, chat, "Yazı → görev olarak eklerim (yarın 14:00 p2 gibi)\nNumara (ör. 2 ya da 1 3) → listedekini tiklerim\nliste → güncel numaralı liste\nnot: … → Otomatik hızlı ekle\n@başlık … → o nota\n?kelime → ara", mid); continue; }
            JSONObject rt = m.optJSONObject("reply_to_message"); long rto = rt == null ? 0 : rt.optLong("message_id");
            String replied = rt == null ? "" : rt.optString("text", "");
            boolean oldReport = replied.startsWith("📋 Görevler") || replied.startsWith("🎯 Kalanlar") ||
                replied.startsWith("✍️ ") || replied.startsWith("🎯 Kalan alışkanlıklar") || replied.startsWith("🎯 Alışkanlıklar");
            String nc = null; try { nc = numCmd(c, t, rto, oldReport); } catch (Throwable e) { nc = null; }
            if (nc != null) { send(c, chat, nc.length() > REPORT_LIMIT ? nc.substring(0, REPORT_LIMIT - 1) + "…" : nc, mid); sendReport(c, chat, mid, report(c), true, true); continue; }
            String cmd = t.trim().toLowerCase(new java.util.Locale("tr"));
            if (cmd.matches("^/?(liste|bugün|bugun)[.!?]*$")) { sendReport(c, chat, mid, report(c), true, true); continue; }
            if (cmd.matches("^/?(görevler|gorevler)[.!?]*$")) { sendReport(c, chat, mid, report(c), true, false); continue; }
            if (cmd.matches("^/?(kalan|kalanlar|alışkanlık|alışkanlıklar|aliskanlik|mandala)[.!?]*$")) { sendReport(c, chat, mid, report(c), false, true); continue; }
            String hb = null; try { hb = habitCmd(c, t, false); } catch (Throwable e) { hb = null; }
            if (hb != null) { send(c, chat, hb.length() > REPORT_LIMIT ? hb.substring(0, REPORT_LIMIT - 1) + "…" : hb, mid); sendReport(c, chat, mid, report(c), false, true); continue; }
            java.util.regex.Matcher q = java.util.regex.Pattern.compile("^(?:\\?|/ara\\s+|ara:\\s*)(.+)$", java.util.regex.Pattern.DOTALL).matcher(t);
            if (q.find()) { send(c, chat, search(c, q.group(1).trim()), mid); continue; }
            if (t.startsWith("/")) t = t.replaceFirst("^/(\\S+)\\s*", "$1: ");   // /gorev xxx → "gorev: xxx"
            if (idx == null) idx = Store.index(c);
            boolean ok, asTask = !t.startsWith("@") && !t.toLowerCase(new java.util.Locale("tr")).matches("(?s)^(not|günlük|gunluk|defter|kart|otomatik)\\s*:.*");
            if (t.toLowerCase(new java.util.Locale("tr")).startsWith("otomatik:")) t = t.substring(9).trim();
            try { ok = asTask ? Store.addTask(c, t) : Store.smartAdd(c, t, idx); } catch (Exception e) { ok = false; }
            String msg = Store.lastMsg != null ? Store.lastMsg : ok ? "Eklendi" : "Eklenemedi";
            send(c, chat, (ok ? "✓ " : "⚠️ ") + msg, mid);
            if (ok) n++;
        }
        p.edit().putLong("off_id", off).putLong("last", System.currentTimeMillis()).putInt("count", p.getInt("count", 0) + n).apply();
        // Telegram'a "bunları aldım" de
        try { http(api(c, "getUpdates?timeout=0&limit=1&offset=" + off), null); } catch (Exception e) { }
        if (n > 0) Store.updateAll(c);
    }

    static String search(Context c, String q) {
        List<Store.Hit> hs = Store.search(c, q, 8);
        if (hs.isEmpty()) return "🔍 “" + q + "” için sonuç yok.";
        StringBuilder sb = new StringBuilder("🔍 “" + q + "” · " + hs.size() + " sonuç\n");
        for (Store.Hit h : hs) {
            String s = h.snip == null ? "" : h.snip.replaceAll("\\s+", " ").trim();
            if (s.length() > 110) s = s.substring(0, 110) + "…";
            sb.append("\n• ").append(h.app == null ? "" : h.app + " › ").append(h.title == null ? "" : h.title);
            if (!s.isEmpty()) sb.append("\n   ").append(s);
        }
        return sb.toString();
    }

    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }
}
