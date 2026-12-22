package com.emre.notlarim;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Arka planda (saatten / kilit ekranından) asistana tek soru: notları okur, Claude / Gemini / telefondaki modele sorar. */
class AiCore {
    interface Status { void on(String s); }
    static final Locale TR = new Locale("tr", "TR");
    static SharedPreferences ai(Context c) { return c.getSharedPreferences("ai", Context.MODE_PRIVATE); }
    static boolean hasPhone(Context c) { String p = c.getSharedPreferences("n", Context.MODE_PRIVATE).getString("llm_path", ""); return !p.isEmpty() && new File(p).isFile(); }
    static boolean avail(Context c, String x) { SharedPreferences p = ai(c); return x.equals("phone") ? hasPhone(c) : x.equals("claude") ? !p.getString("key", "").isEmpty() : !p.getString("gkey", "").isEmpty(); }
    static String name(String x) { return x.equals("phone") ? "📱 Telefon" : x.equals("claude") ? "Claude" : "Gemini"; }
    static List<String> order(Context c) {
        SharedPreferences p = ai(c); List<String> o = new ArrayList<>();
        if ("always".equals(p.getString("mode", "")) && hasPhone(c)) o.add("phone");
        String pr = p.getString("prov", ""); if (pr.isEmpty()) pr = !p.getString("key", "").isEmpty() ? "claude" : "gemini";
        if (!o.contains(pr)) o.add(pr);
        for (String x : new String[]{"claude", "gemini", "phone"}) if (!o.contains(x)) o.add(x);
        List<String> ok = new ArrayList<>(); for (String x : o) if (avail(c, x)) ok.add(x); return ok;
    }
    /** Sonuç: {cevap, kimden} — hata olursa cevap null, kimden = hatalar */
    static String[] ask(Context c, String q, Status st) {
        List<String> eng = order(c);
        if (eng.isEmpty()) return new String[]{null, "Asistan anahtarı yok: Notlarım → Ayarlar → Asistan"};
        String ctx = notes(c); List<String> errs = new ArrayList<>();
        for (String e : eng) {
            if (st != null) st.on(name(e) + " düşünüyor…");
            try { String a = e.equals("claude") ? claude(c, q, ctx) : e.equals("gemini") ? gemini(c, q, ctx) : phone(c, q, ctx); if (a != null && !a.trim().isEmpty()) return new String[]{a.trim(), name(e)}; }
            catch (Throwable x) { errs.add(name(e) + ": " + (x.getMessage() == null ? x.toString() : x.getMessage())); }
        }
        return new String[]{null, String.join("\n", errs)};
    }
    /** Bildirimde / saatte okunsun diye Markdown işaretlerini sadeleştirir. */
    static String plain(String s) {
        return s.replaceAll("(?m)^#{1,6}\\s+", "").replace("**", "").replaceAll("(?m)^(\\s*)[-*+] \\[[xX]\\] ", "$1☑ ").replaceAll("(?m)^(\\s*)[-*+] \\[ \\] ", "$1☐ ").replaceAll("(?m)^(\\s*)[-*+] ", "$1• ").trim();
    }
    static String notes(Context c) {
        StringBuilder sb = new StringBuilder();
        try {
            File[] fs = new File(Store.root(c), "Pano").listFiles(); if (fs == null) return "";
            List<File> L = new ArrayList<>(Arrays.asList(fs)); java.util.Collections.sort(L, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
            for (File f : L) {
                if (!f.isFile() || !f.getName().endsWith(".md")) continue;
                String raw = Store.read(f);
                String head = raw.startsWith("---") && raw.indexOf("\n---", 4) > 0 ? raw.substring(0, raw.indexOf("\n---", 4)) : "";
                if (head.matches("(?s).*\\ntrashed:\\s*true.*")) continue;
                String ti = Store.fmTitle(raw); if (ti == null || ti.isEmpty()) ti = "(başlıksız)";
                String body = Store.stripFm(raw).replaceAll("(?m)^!\\[\\[[^\\]]*\\]\\].*$", "").replaceAll("(?m)^!\\[[^\\]]*\\]\\([^)]*\\).*$", "").trim();
                sb.append("### ").append(ti).append(head.matches("(?s).*\\narchived:\\s*true.*") ? " [arşiv]" : "").append('\n').append(body).append("\n\n");
                if (sb.length() > 60000) break;
            }
        } catch (Throwable e) { }
        return sb.length() > 60000 ? sb.substring(0, 60000) : sb.toString();
    }
    static String sys(String ctx) {
        return "Sen Emre'nin not uygulaması Pano'daki yardımcısısın. Cevabın saatin küçük ekranında okunacak: Türkçe, çok kısa (en çok 3-4 satır), sade yaz. "
                + "Notlarla ilgili sorularda aşağıdaki notlara, uygulamanın kullanımı sorulursa kılavuza dayan; olmayan bir şeyi uydurma, yoksa öyle söyle. Notları buradan değiştiremezsin. Bugün: "
                + new java.text.SimpleDateFormat("d.MM.yyyy EEEE", TR).format(new java.util.Date()) + ".\n\n" + AiAct.GUIDE + "\nNOTLAR:\n" + (ctx.isEmpty() ? "(henüz not yok)" : ctx);
    }
    static String claude(Context c, String q, String ctx) throws Exception {
        SharedPreferences p = ai(c); String m = p.getString("model", ""); if (m.isEmpty()) m = "claude-sonnet-5-5";
        JSONObject body = new JSONObject().put("model", m).put("max_tokens", 700).put("system", sys(ctx)).put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", q)));
        JSONObject j = new JSONObject(AskActivity.http("https://api.anthropic.com/v1/messages", new String[][]{{"x-api-key", p.getString("key", "")}, {"anthropic-version", "2023-06-01"}}, body.toString()));
        StringBuilder sb = new StringBuilder(); JSONArray ct = j.optJSONArray("content");
        if (ct != null) for (int i = 0; i < ct.length(); i++) { JSONObject b = ct.getJSONObject(i); if ("text".equals(b.optString("type"))) sb.append(b.optString("text")); }
        return sb.toString();
    }
    static String gemini(Context c, String q, String ctx) throws Exception {
        SharedPreferences p = ai(c); String m = p.getString("gmodel", ""); if (m.isEmpty()) m = "gemini-3.5-flash-lite";
        JSONObject body = new JSONObject().put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys(ctx)))))
                .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray().put(new JSONObject().put("text", q))))).put("generationConfig", new JSONObject().put("maxOutputTokens", 700));
        JSONObject j = new JSONObject(AskActivity.http("https://generativelanguage.googleapis.com/v1beta/models/" + java.net.URLEncoder.encode(m, "UTF-8") + ":generateContent", new String[][]{{"x-goog-api-key", p.getString("gkey", "")}}, body.toString()));
        StringBuilder sb = new StringBuilder(); JSONArray cand = j.optJSONArray("candidates");
        if (cand != null && cand.length() > 0 && cand.getJSONObject(0).optJSONObject("content") != null) { JSONArray parts = cand.getJSONObject(0).getJSONObject("content").optJSONArray("parts"); if (parts != null) for (int i = 0; i < parts.length(); i++) sb.append(parts.getJSONObject(i).optString("text")); }
        return sb.toString();
    }
    static String phone(Context c, String q, String ctx) throws Exception {
        String path = c.getSharedPreferences("n", Context.MODE_PRIVATE).getString("llm_path", "");
        if (path.isEmpty() || !new File(path).isFile()) throw new Exception("telefonda model yok");
        String[] parts = ctx.split("\n(?=### )"); List<String[]> sc = new ArrayList<>(); String[] ws = q.toLowerCase(TR).split("[^\\p{L}\\p{N}]+");
        for (String pa : parts) { int s = 0; String lo = pa.toLowerCase(TR); for (String w : ws) if (w.length() > 2 && lo.contains(w)) s++; sc.add(new String[]{String.valueOf(s), pa}); }
        java.util.Collections.sort(sc, (a, b) -> Integer.parseInt(b[0]) - Integer.parseInt(a[0]));
        StringBuilder nb = new StringBuilder(); for (String[] x : sc) { if (nb.length() + x[1].length() > 2400) continue; nb.append(x[1]).append('\n'); }
        final String id = "s" + System.currentTimeMillis(); final String[] res = new String[2]; final boolean[] done = {false}; final Object lock = new Object();
        android.content.BroadcastReceiver r = new android.content.BroadcastReceiver() { @Override public void onReceive(Context cc, Intent i) {
            if (!id.equals(i.getStringExtra("id")) || !i.getBooleanExtra("done", false)) return;
            res[0] = i.getStringExtra("text"); res[1] = i.getStringExtra("err"); synchronized (lock) { done[0] = true; lock.notifyAll(); } } };
        android.content.IntentFilter f = new android.content.IntentFilter("com.emre.notlarim.LLM");
        if (android.os.Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED); else c.registerReceiver(r, f);
        try {
            c.startService(new Intent(c, LlmService.class).putExtra("id", id).putExtra("sys", sys(nb.toString())).putExtra("prompt", q).putExtra("path", path));
            long end = System.currentTimeMillis() + 180000; synchronized (lock) { while (!done[0] && System.currentTimeMillis() < end) lock.wait(1000); }
        } finally { try { c.unregisterReceiver(r); } catch (Exception e) { } }
        if (!done[0]) throw new Exception("telefondaki model cevap vermedi");
        if (res[1] != null && !res[1].isEmpty()) throw new Exception(res[1]);
        return res[0];
    }
    /** "asistan, yarın ne var" → "yarın ne var"; asistana değilse null */
    static String askText(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?iu)^\\s*(asistan|asistana sor|soru|sor)\\b[\\s,:;.!?-]*(.+)$").matcher(t.trim());
        return m.find() ? m.group(2).trim() : null;
    }
}
