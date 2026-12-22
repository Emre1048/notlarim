package com.emre.notlarim;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** ✦ Hızlı asistan: widget'tan açılan küçük pencere. Notları okur, Claude / Gemini / telefondaki modele sorar. */
public class AskActivity extends Activity {
    static final int BG = Color.parseColor("#1E1F24"), INK = Color.parseColor("#E3E3E3"), MUT = Color.parseColor("#9AA0A6"),
            ACC = Color.parseColor("#C2E7FF"), ACC_INK = Color.parseColor("#001D35"), USER = Color.parseColor("#2F4577"), FIELD = Color.parseColor("#2A2B30");
    static final Locale TR = new Locale("tr", "TR");
    float dp; EditText ed; TextView status, mic, send, eng; LinearLayout list; ScrollView sc;
    final Handler h = new Handler(Looper.getMainLooper());
    final List<String[]> chat = new ArrayList<>(); // {role, text}
    boolean busy;

    int px(float v) { return Math.round(v * dp); }
    /** widget 🎤, ya da notlarim://sor bağlantısı (Google Asistan / Bixby / kısayol) → hemen dinle */
    boolean wantVoice() { android.net.Uri u = getIntent().getData(); return getIntent().getBooleanExtra("voice", false) || (u != null && "sor".equals(u.getHost())); }
    GradientDrawable round(int color, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(px(r)); return g; }
    SharedPreferences ai() { return getSharedPreferences("ai", MODE_PRIVATE); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | (wantVoice() ? WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE));
        dp = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> finish());
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setClickable(true);
        card.setPadding(px(18), px(10), px(14), px(14));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(BG); bg.setCornerRadii(new float[]{px(28), px(28), px(28), px(28), 0, 0, 0, 0}); card.setBackground(bg);

        View handle = new View(this); handle.setBackground(round(Color.parseColor("#44464C"), 3));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(px(38), px(5)); hl.gravity = Gravity.CENTER_HORIZONTAL; hl.bottomMargin = px(6);
        card.addView(handle, hl);

        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this); t.setText("✦  Notlarına sor"); t.setTextColor(INK); t.setTextSize(18); t.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        eng = new TextView(this); eng.setTextSize(13); eng.setTextColor(Color.parseColor("#DAE3FF")); eng.setPadding(px(12), px(6), px(12), px(6)); eng.setBackground(round(USER, 999));
        eng.setOnClickListener(v -> cycleEngine());
        head.addView(eng);
        TextView open = new TextView(this); open.setText("↗"); open.setTextSize(20); open.setTextColor(MUT); open.setPadding(px(14), px(4), px(6), px(4));
        open.setContentDescription("Uygulamada aç");
        open.setOnClickListener(v -> { startActivity(new Intent(this, MainActivity.class).putExtra("tab", "pano").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); });
        head.addView(open);
        card.addView(head);

        sc = new ScrollView(this); sc.setFillViewport(false);
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(0, px(8), 0, px(4));
        sc.addView(list);
        card.addView(sc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        sc.setVisibility(View.GONE);

        status = new TextView(this); status.setTextSize(13); status.setTextColor(MUT); status.setPadding(px(2), px(6), px(2), px(4)); status.setVisibility(View.GONE);
        card.addView(status);

        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, px(8), 0, 0);
        ed = new EditText(this); ed.setHint("Sor ya da ekle…"); ed.setTextColor(INK); ed.setHintTextColor(MUT); ed.setTextSize(17);
        ed.setBackground(round(FIELD, 26)); ed.setPadding(px(18), px(12), px(18), px(12));
        ed.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE); ed.setMaxLines(4);
        ed.setImeOptions(EditorInfo.IME_ACTION_SEND); ed.setRawInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        ed.setOnEditorActionListener((v, id, e) -> { if (id == EditorInfo.IME_ACTION_SEND || id == EditorInfo.IME_ACTION_DONE) { go(); return true; } return false; });
        row.addView(ed, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        mic = new TextView(this); mic.setText("🎤"); mic.setTextSize(20); mic.setGravity(Gravity.CENTER); mic.setBackground(round(FIELD, 999)); mic.setContentDescription("Sesle sor");
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(px(50), px(50)); ml.leftMargin = px(8); row.addView(mic, ml);
        mic.setOnClickListener(v -> { if (vOn) vEnd(true); else vStart(); });
        send = new TextView(this); send.setText("➤"); send.setTextSize(19); send.setTextColor(ACC_INK); send.setGravity(Gravity.CENTER); send.setBackground(round(ACC, 999));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(50), px(50)); sl.leftMargin = px(8); row.addView(send, sl);
        send.setOnClickListener(v -> go());
        card.addView(row);

        root.addView(card, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        paintEngine();
        if (wantVoice()) h.postDelayed(this::vStart, 250); else ed.requestFocus();
    }

    @Override protected void onDestroy() { vOn = false; try { if (vSr != null) vSr.destroy(); } catch (Exception e) { } try { if (rcv != null) unregisterReceiver(rcv); } catch (Exception e) { } super.onDestroy(); }

    /* ---------- motor seçimi: Claude / Gemini / 📱 ---------- */
    boolean hasPhone() { String p = getSharedPreferences("n", MODE_PRIVATE).getString("llm_path", ""); return !p.isEmpty() && new File(p).isFile(); }
    String first() {
        SharedPreferences p = ai();
        if ("always".equals(p.getString("mode", "")) && hasPhone()) return "phone";
        String pr = p.getString("prov", "");
        if (pr.isEmpty()) pr = !p.getString("key", "").isEmpty() ? "claude" : !p.getString("gkey", "").isEmpty() ? "gemini" : "claude";
        return pr;
    }
    List<String> order() {
        List<String> o = new ArrayList<>(); String f = first(); o.add(f);
        for (String x : new String[]{"claude", "gemini", "phone"}) if (!o.contains(x)) o.add(x);
        if (!"phone".equals(f)) { o.remove("phone"); o.add("phone"); }
        List<String> ok = new ArrayList<>();
        for (String x : o) if (avail(x)) ok.add(x);
        return ok;
    }
    boolean avail(String x) { SharedPreferences p = ai(); return x.equals("phone") ? hasPhone() : x.equals("claude") ? !p.getString("key", "").isEmpty() : !p.getString("gkey", "").isEmpty(); }
    String name(String x) { return x.equals("phone") ? "📱 Telefon" : x.equals("claude") ? "Claude" : "Gemini"; }
    void paintEngine() { List<String> o = order(); eng.setText(o.isEmpty() ? "Anahtar yok" : name(o.get(0))); }
    void cycleEngine() {
        List<String> all = new ArrayList<>(); for (String x : new String[]{"claude", "gemini", "phone"}) if (avail(x)) all.add(x);
        if (all.isEmpty()) { toast("Önce uygulamada Ayarlar → Asistan'dan anahtar gir ya da modeli indir"); return; }
        String cur = order().isEmpty() ? "" : order().get(0); String nx = all.get((all.indexOf(cur) + 1) % all.size());
        SharedPreferences.Editor e = ai().edit();
        if (nx.equals("phone")) e.putString("mode", "always"); else { e.putString("mode", ""); e.putString("prov", nx); }
        e.putBoolean("dirty", true).apply(); paintEngine();
    }
    void toast(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show(); }

    /* ---------- sohbet ---------- */
    void bubble(String role, String text) {
        sc.setVisibility(View.VISIBLE);
        TextView v = new TextView(this); v.setTextColor(INK); v.setTextSize(role.equals("user") ? 16 : 16.5f); v.setLineSpacing(0, 1.18f); v.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(role.equals("user") ? LinearLayout.LayoutParams.WRAP_CONTENT : LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(8);
        if (role.equals("user")) { v.setText(text); v.setBackground(round(USER, 18)); v.setPadding(px(14), px(9), px(14), px(9)); lp.gravity = Gravity.END; lp.leftMargin = px(48); }
        else { v.setText(md(text)); v.setPadding(px(2), px(4), px(2), px(4)); }
        list.addView(v, lp);
        int max = Math.round(getResources().getDisplayMetrics().heightPixels * 0.5f);
        sc.post(() -> { if (sc.getHeight() > max) { sc.getLayoutParams().height = max; sc.requestLayout(); } sc.fullScroll(View.FOCUS_DOWN); });
    }
    /** Asistanın ekleme önerisi: satırlara dokununca o satır çıkar/girer; "Ekle" demeden hiçbir şey yazılmaz. */
    void proposal(List<AiAct.Cmd> cs, String[] turn) {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setBackground(round(FIELD, 16)); box.setPadding(px(14), px(10), px(14), px(10));
        final TextView add = new TextView(this);
        for (AiAct.Cmd k : cs) {
            TextView r = new TextView(this); r.setTextColor(INK); r.setTextSize(16); r.setLineSpacing(0, 1.15f); r.setText(AiAct.label(this, k)); r.setPadding(0, px(7), 0, px(7));
            if (cs.size() > 1) r.setOnClickListener(v -> { if (!add.isEnabled()) return; k.on = !k.on; r.setAlpha(k.on ? 1f : .35f); r.setPaintFlags(k.on ? r.getPaintFlags() & ~android.graphics.Paint.STRIKE_THRU_TEXT_FLAG : r.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG); });
            box.addView(r);
        }
        LinearLayout bt = new LinearLayout(this); bt.setGravity(Gravity.END | Gravity.CENTER_VERTICAL); bt.setPadding(0, px(6), 0, 0);
        TextView no = new TextView(this); no.setText("Vazgeç"); no.setTextColor(MUT); no.setTextSize(15); no.setPadding(px(16), px(9), px(16), px(9)); bt.addView(no);
        add.setText("Ekle"); add.setTextColor(ACC_INK); add.setTextSize(15); add.setTypeface(Typeface.DEFAULT_BOLD); add.setPadding(px(22), px(9), px(22), px(9)); add.setBackground(round(ACC, 999)); bt.addView(add);
        box.addView(bt);
        no.setOnClickListener(v -> { add.setEnabled(false); turn[1] = turn[1] + "\n(Emre vazgeçti, eklenmedi.)"; bt.removeAllViews(); box.setAlpha(.5f); });
        add.setOnClickListener(v -> {
            if (!add.isEnabled()) return; add.setEnabled(false);
            int ok = 0; List<String> bad = new ArrayList<>();
            for (AiAct.Cmd k : cs) if (k.on) { String e; try { e = AiAct.run(this, k); } catch (Throwable x) { e = String.valueOf(x.getMessage()); } if (e == null) ok++; else bad.add(e); }
            bt.removeAllViews(); TextView d = new TextView(this); d.setTextSize(15); d.setTextColor(bad.isEmpty() ? Color.parseColor("#8FD6A4") : Color.parseColor("#F2B8B5"));
            d.setText((ok > 0 ? "✓ Eklendi" + (ok > 1 ? " (" + ok + ")" : "") : bad.isEmpty() ? "Seçili satır yok" : "") + (bad.isEmpty() ? "" : (ok > 0 ? " · " : "") + String.join("\n", bad))); bt.addView(d);
            turn[1] = turn[1] + (ok > 0 ? "\n(Emre onayladı, eklendi.)" : "\n(Eklenemedi.)");
            if (ok > 0) { Store.updateAll(this); Reminders.scheduleAsync(this); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT); lp.topMargin = px(8); list.addView(box, lp);
        int max = Math.round(getResources().getDisplayMetrics().heightPixels * 0.5f);
        sc.post(() -> { if (sc.getHeight() > max) { sc.getLayoutParams().height = max; sc.requestLayout(); } sc.fullScroll(View.FOCUS_DOWN); });
    }
    /** **kalın**, # başlık ve - madde işaretlerini sade yazıya çevirir */
    CharSequence md(String s) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        for (String line : s.replace("\r", "").split("\n")) {
            String l = line;
            boolean hd = l.matches("^#{1,6}\\s+.*"); if (hd) l = l.replaceFirst("^#{1,6}\\s+", "");
            l = l.replaceFirst("^(\\s*)[-*+] \\[[xX]\\] ", "$1☑ ").replaceFirst("^(\\s*)[-*+] \\[ \\] ", "$1☐ ").replaceFirst("^(\\s*)[-*+] ", "$1• ");
            int st = out.length();
            String[] parts = l.split("\\*\\*", -1);
            for (int i = 0; i < parts.length; i++) { int a = out.length(); out.append(parts[i]); if (i % 2 == 1) out.setSpan(new StyleSpan(Typeface.BOLD), a, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
            if (hd) out.setSpan(new StyleSpan(Typeface.BOLD), st, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.append('\n');
        }
        while (out.length() > 0 && out.charAt(out.length() - 1) == '\n') out.delete(out.length() - 1, out.length());
        return out;
    }
    void setStatus(String s) { h.post(() -> { status.setText(s == null ? "" : s); status.setVisibility(s == null ? View.GONE : View.VISIBLE); }); }

    void go() {
        String q = ed.getText().toString().trim();
        if (q.isEmpty()) return;
        if (busy) { toast("Önceki cevap bekleniyor"); return; }
        if (vOn) { vOn = false; try { if (vSr != null) { vSr.cancel(); vSr.destroy(); } } catch (Exception e) { } vSr = null; mic.setBackground(round(FIELD, 999)); }
        List<String> eng0 = order();
        if (eng0.isEmpty()) { toast("Önce uygulamada Ayarlar → Asistan'dan anahtar gir ya da telefona model indir"); return; }
        ed.setText(""); busy = true; send.setAlpha(.4f);
        chat.add(new String[]{"user", q}); bubble("user", q);
        new Thread(() -> {
            String ctx = notes();
            List<String> errs = new ArrayList<>(); String ans = null, via = null; long t0 = System.currentTimeMillis();
            for (String e : eng0) {
                setStatus(name(e) + " düşünüyor…");
                try { ans = e.equals("claude") ? claude(ctx) : e.equals("gemini") ? gemini(ctx) : phone(ctx); via = name(e); if (ans != null && !ans.trim().isEmpty()) break; }
                catch (Throwable x) { errs.add(name(e) + ": " + (x.getMessage() == null ? x.toString() : x.getMessage())); ans = null; }
            }
            final String a = ans, v = via; final long ms = System.currentTimeMillis() - t0;
            h.post(() -> {
                busy = false; send.setAlpha(1f);
                if (a == null) { setStatus(null); bubble("assistant", "_Cevap alınamadı._\n" + String.join("\n", errs)); return; }
                final String[] turn = {"assistant", a}; chat.add(turn);
                List<AiAct.Cmd> cs = AiAct.parse(a); String say = AiAct.strip(a);
                bubble("assistant", say.isEmpty() ? cs.isEmpty() ? a : "Bunu ekleyeyim mi?" : say);
                if (!cs.isEmpty()) { AiAct.resolve(this, cs); proposal(cs, turn); }
                setStatus(v + " · " + Math.max(1, Math.round(ms / 1000f)) + " sn");
            });
        }).start();
    }

    /* ---------- notlar ---------- */
    String notes() {
        StringBuilder sb = new StringBuilder();
        try {
            File[] fs = new File(Store.root(this), "Pano").listFiles();
            if (fs == null) return "";
            List<File> L = new ArrayList<>(Arrays.asList(fs));
            java.util.Collections.sort(L, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
            for (File f : L) {
                if (!f.isFile() || !f.getName().endsWith(".md")) continue;
                String raw = Store.read(f);
                String head = raw.startsWith("---") && raw.indexOf("\n---", 4) > 0 ? raw.substring(0, raw.indexOf("\n---", 4)) : "";
                if (head.matches("(?s).*\\ntrashed:\\s*true.*")) continue;
                String ti = Store.fmTitle(raw); if (ti == null || ti.isEmpty()) ti = "(başlıksız)";
                String body = Store.stripFm(raw).replaceAll("(?m)^!\\[\\[[^\\]]*\\]\\].*$", "").replaceAll("(?m)^!\\[[^\\]]*\\]\\([^)]*\\).*$", "").trim();
                sb.append("### ").append(ti).append(head.matches("(?s).*\\narchived:\\s*true.*") ? " [arşiv]" : "").append(head.matches("(?s).*\\npinned:\\s*true.*") ? " [sabit]" : "").append('\n').append(body).append("\n\n");
                if (sb.length() > 60000) break;
            }
        } catch (Throwable e) { }
        return sb.length() > 60000 ? sb.substring(0, 60000) : sb.toString();
    }
    String sys(String ctx) {
        return "Sen Emre'nin not uygulaması Pano'daki yardımcısısın. Türkçe, kısa ve net cevap ver; Markdown kullan (listeler için - , yapılacaklar için - [ ]). "
                + "Notlarla ilgili sorularda aşağıdaki notlara, uygulamanın kullanımı sorulursa kılavuza dayan; olmayan bir şeyi uydurma, yoksa öyle söyle. Bugün: "
                + new java.text.SimpleDateFormat("d.MM.yyyy EEEE", TR).format(new java.util.Date()) + ".\n\n" + AiAct.GUIDE + "\n" + AiAct.CMD + "\nNOTLAR:\n" + (ctx.isEmpty() ? "(henüz not yok)" : ctx);
    }

    /* ---------- çevrimiçi ---------- */
    static String http(String url, String[][] hdr, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST"); c.setDoOutput(true); c.setConnectTimeout(20000); c.setReadTimeout(120000);
        c.setRequestProperty("content-type", "application/json");
        for (String[] x : hdr) c.setRequestProperty(x[0], x[1]);
        try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String r = ""; if (in != null) try (InputStream i2 = in) { r = new String(readAll(i2), StandardCharsets.UTF_8); }
        if (code >= 400) {
            String m = ""; try { JSONObject j = new JSONObject(r).getJSONObject("error"); m = j.optString("message"); } catch (Exception e) { }
            if (code == 401 || code == 403) throw new Exception("anahtar geçersiz" + (m.isEmpty() ? "" : " (" + m + ")"));
            if (code == 429) throw new Exception("çok yoğun, biraz sonra dene");
            throw new Exception("HTTP " + code + (m.isEmpty() ? "" : " " + m));
        }
        return r;
    }
    static byte[] readAll(InputStream in) throws Exception { java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n); return b.toByteArray(); }

    String claude(String ctx) throws Exception {
        SharedPreferences p = ai(); String m = p.getString("model", ""); if (m.isEmpty()) m = "claude-sonnet-5-5";
        JSONArray msgs = new JSONArray(); for (String[] c : chat) msgs.put(new JSONObject().put("role", c[0]).put("content", c[1]));
        JSONObject body = new JSONObject().put("model", m).put("max_tokens", 2048).put("system", sys(ctx)).put("messages", msgs);
        JSONObject j = new JSONObject(http("https://api.anthropic.com/v1/messages", new String[][]{{"x-api-key", p.getString("key", "")}, {"anthropic-version", "2023-06-01"}}, body.toString()));
        StringBuilder sb = new StringBuilder(); JSONArray ct = j.optJSONArray("content");
        if (ct != null) for (int i = 0; i < ct.length(); i++) { JSONObject b = ct.getJSONObject(i); if ("text".equals(b.optString("type"))) sb.append(b.optString("text")); }
        return sb.toString().trim();
    }
    String gemini(String ctx) throws Exception {
        SharedPreferences p = ai(); String m = p.getString("gmodel", ""); if (m.isEmpty()) m = "gemini-3.5-flash-lite";
        JSONArray cs = new JSONArray(); for (String[] c : chat) cs.put(new JSONObject().put("role", c[0].equals("user") ? "user" : "model").put("parts", new JSONArray().put(new JSONObject().put("text", c[1]))));
        JSONObject body = new JSONObject().put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys(ctx))))).put("contents", cs)
                .put("generationConfig", new JSONObject().put("maxOutputTokens", 2048));
        JSONObject j = new JSONObject(http("https://generativelanguage.googleapis.com/v1beta/models/" + java.net.URLEncoder.encode(m, "UTF-8") + ":generateContent", new String[][]{{"x-goog-api-key", p.getString("gkey", "")}}, body.toString()));
        StringBuilder sb = new StringBuilder();
        JSONArray cand = j.optJSONArray("candidates");
        if (cand != null && cand.length() > 0) { JSONArray parts = cand.getJSONObject(0).optJSONObject("content") == null ? null : cand.getJSONObject(0).getJSONObject("content").optJSONArray("parts");
            if (parts != null) for (int i = 0; i < parts.length(); i++) sb.append(parts.getJSONObject(i).optString("text")); }
        return sb.toString().trim();
    }

    /* ---------- telefondaki model (LlmService, ayrı süreç) ---------- */
    android.content.BroadcastReceiver rcv; volatile String pRes, pErr; volatile boolean pDone;
    String phone(String ctx) throws Exception {
        String path = getSharedPreferences("n", MODE_PRIVATE).getString("llm_path", "");
        if (path.isEmpty() || !new File(path).isFile()) throw new Exception("telefonda model yok");
        String q = chat.get(chat.size() - 1)[1].toLowerCase(TR);
        // küçük model için: soruyla ilgili notlar önce, en çok 1700 harf
        String[] parts = ctx.split("\n(?=### )"); List<String[]> sc0 = new ArrayList<>();
        String[] ws = q.split("[^\\p{L}\\p{N}]+");
        for (String pa : parts) { int s = 0; String lo = pa.toLowerCase(TR); for (String w : ws) if (w.length() > 2 && lo.contains(w)) s++; sc0.add(new String[]{String.valueOf(s), pa}); }
        java.util.Collections.sort(sc0, (a, b) -> Integer.parseInt(b[0]) - Integer.parseInt(a[0]));
        StringBuilder nb = new StringBuilder(); for (String[] x : sc0) { if (nb.length() + x[1].length() > 1700) { if (nb.length() == 0) nb.append(x[1], 0, Math.min(1700, x[1].length())); continue; } nb.append(x[1]).append('\n'); }
        StringBuilder pr = new StringBuilder();
        int from = Math.max(0, chat.size() - 5);
        for (int i = from; i < chat.size(); i++) pr.append(chat.get(i)[0].equals("user") ? "" : "Asistan: ").append(chat.get(i)[1]).append("\n\n");
        final String id = "w" + System.currentTimeMillis();
        pRes = null; pErr = null; pDone = false;
        final Object lock = new Object();
        rcv = new android.content.BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) {
            if (!id.equals(i.getStringExtra("id"))) return;
            if (i.getBooleanExtra("done", false)) { pRes = i.getStringExtra("text"); pErr = i.getStringExtra("err"); pDone = true; synchronized (lock) { lock.notifyAll(); } }
            else { String st = i.getStringExtra("stage"); setStatus("load".equals(st) ? "📱 Model açılıyor…" : "📱 Telefon yazıyor…"); }
        } };
        android.content.IntentFilter f = new android.content.IntentFilter("com.emre.notlarim.LLM");
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(rcv, f, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(rcv, f);
        try {
            startService(new Intent(this, LlmService.class).putExtra("id", id).putExtra("sys", sys(nb.toString())).putExtra("prompt", pr.toString().trim()).putExtra("path", path));
            long end = System.currentTimeMillis() + 180000;
            synchronized (lock) { while (!pDone && System.currentTimeMillis() < end) lock.wait(1000); }
        } finally { try { unregisterReceiver(rcv); } catch (Exception e) { } rcv = null; }
        if (!pDone) throw new Exception("telefondaki model cevap vermedi");
        if (pErr != null && !pErr.isEmpty()) throw new Exception(pErr);
        return pRes == null ? "" : pRes.trim();
    }

    /* ---------- 🎤 sürekli dinleme: 5 sn sessizlik ya da "gönder" deyince sorar ---------- */
    android.speech.SpeechRecognizer vSr; final StringBuilder vText = new StringBuilder(); long vLast, vStart; boolean vOn; String vPart = "";
    String vAll() { String a = vText.toString().trim(), p = vPart.trim(); return (a + (a.isEmpty() || p.isEmpty() ? "" : " ") + p).trim(); }
    void vShow() { ed.setText(vAll()); ed.setSelection(ed.getText().length()); }
    void vStart() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 9); return; }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) { toast("Bu telefonda ses tanıma bulunamadı"); return; }
        if (busy) { toast("Önceki cevap bekleniyor"); return; }
        vText.setLength(0); vPart = ""; String cur = ed.getText().toString().trim(); if (!cur.isEmpty()) vText.append(cur);
        vOn = true; vStart = vLast = System.currentTimeMillis();
        mic.setBackground(round(Color.parseColor("#8C1D18"), 999)); setStatus("🔴 Dinliyorum — 5 sn susunca ya da “gönder” deyince sorarım");
        vListen(); h.postDelayed(this::vTick, 400);
    }
    @Override public void onRequestPermissionsResult(int rq, String[] p, int[] g) { super.onRequestPermissionsResult(rq, p, g); if (rq == 9 && g.length > 0 && g[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) vStart(); }
    void vEnd(boolean sendIt) {
        if (!vOn) return; vOn = false; h.removeCallbacksAndMessages(null);
        try { if (vSr != null) { vSr.cancel(); vSr.destroy(); } } catch (Exception e) { } vSr = null;
        mic.setBackground(round(FIELD, 999));
        String t = vAll().replaceAll("(?iu)\\s*gönder\\s*[.!]*$", "").trim(); vPart = "";
        ed.setText(t); ed.setSelection(t.length()); setStatus(null);
        if (sendIt && !t.isEmpty()) go();
    }
    void vListen() {
        if (!vOn) return;
        try { if (vSr != null) vSr.destroy(); } catch (Exception e) { }
        vSr = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
        vSr.setRecognitionListener(new android.speech.RecognitionListener() {
            public void onReadyForSpeech(Bundle p) { }
            public void onBeginningOfSpeech() { vLast = System.currentTimeMillis(); }
            public void onRmsChanged(float r) { if (r > 6) vLast = System.currentTimeMillis(); }
            public void onBufferReceived(byte[] b) { }
            public void onEndOfSpeech() { }
            public void onEvent(int t, Bundle p) { }
            public void onPartialResults(Bundle r) {
                java.util.ArrayList<String> m = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (m != null && !m.isEmpty() && !m.get(0).trim().isEmpty()) { vPart = m.get(0); vLast = System.currentTimeMillis(); vShow();
                    if (vAll().toLowerCase(TR).matches("(?s).*\\bgönder\\W*$")) vEnd(true); }
            }
            public void onResults(Bundle r) {
                java.util.ArrayList<String> m = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                String best = m != null && !m.isEmpty() ? m.get(0).trim() : "";
                vPart = ""; if (!best.isEmpty()) { if (vText.length() > 0) vText.append(' '); vText.append(best); vLast = System.currentTimeMillis(); }
                vShow();
                if (vAll().toLowerCase(TR).matches("(?s).*\\bgönder\\W*$")) { vEnd(true); return; }
                h.postDelayed(() -> vListen(), 80);
            }
            public void onError(int e) {
                if (!vOn) return;
                if (e == android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { vEnd(false); toast("Mikrofon iznini verip tekrar bas"); return; }
                h.postDelayed(() -> vListen(), e == android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 400 : 120);
            }
        });
        Intent in = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
        in.putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 5000);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60000);
        try { vSr.startListening(in); } catch (Exception x) { h.postDelayed(() -> vListen(), 300); }
    }
    void vTick() {
        if (!vOn) return;
        long now = System.currentTimeMillis();
        if (!vAll().isEmpty() && now - vLast >= 5000) { vEnd(true); return; }
        if (vAll().isEmpty() && now - vStart >= 20000) { vEnd(false); return; }
        h.postDelayed(this::vTick, 400);
    }
}
