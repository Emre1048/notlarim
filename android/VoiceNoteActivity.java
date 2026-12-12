package com.emre.notlarim;

import android.Manifest;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** ⌚ Saatten (ya da kilit ekranından) sesli not: kilit açılmadan dinler, 5 sn susunca ya da "kaydet / gönder" deyince Pano'ya kaydeder. */
public class VoiceNoteActivity extends Activity {
    static final Locale TR = new Locale("tr", "TR");
    float dp; TextView txt, head, save; final Handler h = new Handler(Looper.getMainLooper());
    android.speech.SpeechRecognizer sr; final StringBuilder all = new StringBuilder(); String part = ""; long last, start; boolean on, saved;

    /** Sesli metni yönlendir: “görev …”, “kitap …” gibi anahtar kelimeler; yoksa ilk kelime(ler) bir notun adıysa “@Not …” (o notun altına ekler). */
    static String shape(android.content.Context c, String t) {
        String v = InputActivity.voiceShape(t);
        if (!v.equals(t.trim())) return v;
        try {
            String l = t.trim().toLowerCase(TR), best = null;
            for (String ti : Store.index(c).pano) { if (ti == null) continue; String x = ti.trim(); if (x.length() < 2) continue; String xl = x.toLowerCase(TR); if (l.startsWith(xl + " ") && (best == null || x.length() > best.length())) best = x; }
            if (best != null) return "@" + best + " " + t.trim().substring(best.length()).trim();
        } catch (Throwable e) { }
        return v;
    }
    int px(float v) { return Math.round(v * dp); }
    GradientDrawable round(int c, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(px(r)); return g; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dp = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(0x99000000);
        root.setOnClickListener(v -> stop(false));
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setClickable(true);
        card.setPadding(px(22), px(20), px(22), px(22));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(Color.parseColor("#1E1F24")); bg.setCornerRadii(new float[]{px(28), px(28), px(28), px(28), 0, 0, 0, 0}); card.setBackground(bg);
        head = new TextView(this); head.setText("🔴  Dinliyorum — sesli not"); head.setTextColor(Color.parseColor("#9AA0A6")); head.setTextSize(14);
        card.addView(head);
        txt = new TextView(this); txt.setTextColor(Color.parseColor("#E3E3E3")); txt.setTextSize(22); txt.setMinHeight(px(80)); txt.setPadding(0, px(14), 0, px(18));
        txt.setHint("Konuşmaya başla…"); txt.setHintTextColor(Color.parseColor("#5F6368"));
        card.addView(txt);
        LinearLayout row = new LinearLayout(this);
        TextView no = new TextView(this); no.setText("İptal"); no.setTextSize(16); no.setTextColor(Color.parseColor("#E3E3E3")); no.setGravity(Gravity.CENTER); no.setBackground(round(Color.parseColor("#2A2B30"), 16));
        save = new TextView(this); save.setText("Kaydet"); save.setTextSize(16); save.setTypeface(Typeface.DEFAULT_BOLD); save.setTextColor(Color.parseColor("#001D35")); save.setGravity(Gravity.CENTER); save.setBackground(round(Color.parseColor("#C2E7FF"), 16));
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, px(52), 1), c = new LinearLayout.LayoutParams(0, px(52), 1); c.leftMargin = px(10);
        row.addView(no, a); row.addView(save, c); card.addView(row);
        TextView hint = new TextView(this); hint.setText("5 sn susunca ya da “kaydet” deyince kaydedilir · soru için “asistan, …” de"); hint.setTextSize(12); hint.setTextColor(Color.parseColor("#9AA0A6")); hint.setGravity(Gravity.CENTER); hint.setPadding(0, px(12), 0, 0);
        card.addView(hint);
        no.setOnClickListener(v -> stop(false)); save.setOnClickListener(v -> stop(true));
        root.addView(card, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        begin();
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (!on) begin(); }
    @Override protected void onDestroy() { on = false; h.removeCallbacksAndMessages(null); try { if (sr != null) sr.destroy(); } catch (Exception e) { } super.onDestroy(); }

    void begin() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 5); return; }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) { Toast.makeText(this, "Bu telefonda ses tanıma bulunamadı", Toast.LENGTH_LONG).show(); finish(); return; }
        all.setLength(0); part = ""; on = true; saved = false; start = last = System.currentTimeMillis();
        try { ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).playSoundEffect(android.media.AudioManager.FX_KEY_CLICK, 1f); } catch (Exception e) { }
        listen(); h.postDelayed(this::tick, 400);
    }
    @Override public void onRequestPermissionsResult(int rq, String[] p, int[] g) { super.onRequestPermissionsResult(rq, p, g); if (rq == 5) { if (g.length > 0 && g[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) begin(); else finish(); } }
    String text() { String x = all.toString().trim(), p = part.trim(); return (x + (x.isEmpty() || p.isEmpty() ? "" : " ") + p).trim(); }
    boolean endWord() { return text().toLowerCase(TR).matches("(?s).*\\b(kaydet|gönder)\\W*$"); }
    void show() { txt.setText(text()); }
    void stop(boolean keep) {
        if (saved) { if (save.getVisibility() == View.GONE) finish(); return; }
        on = false; h.removeCallbacksAndMessages(null);
        try { if (sr != null) { sr.cancel(); sr.destroy(); } } catch (Exception e) { } sr = null;
        String t = text().replaceAll("(?iu)\\s*(kaydet|gönder)\\s*[.!]*$", "").trim();
        if (!keep || t.isEmpty()) { finish(); return; }
        final String q = AiCore.askText(t);
        if (q != null && !q.isEmpty()) {
            saved = true; head.setText("✦ Asistan düşünüyor…"); save.setVisibility(View.GONE); txt.setText(q);
            new Thread(() -> {
                String[] r = AiCore.ask(this, q, s0 -> h.post(() -> head.setText("✦ " + s0)));
                h.post(() -> { head.setText(r[0] != null ? "✦ " + r[1] : "✦ Cevap alınamadı"); txt.setTextSize(18); txt.setText(r[0] != null ? AiCore.plain(r[0]) : r[1]); });
            }).start();
            return;
        }
        saved = true; head.setText("✓ Kaydediliyor…"); save.setAlpha(.4f);
        new Thread(() -> {
            boolean r = false;
            try { Store.lastMsg = null; r = Store.smartAdd(this, shape(this, t), Store.index(this)); Store.updateAll(this); Reminders.scheduleAsync(this); } catch (Throwable e) { }
            final boolean ok = r;
            h.post(() -> {
                Toast.makeText(this, ok ? "✓ " + (Store.lastMsg != null ? Store.lastMsg : "Kaydedildi") : "Kaydedilemedi: dosya izni gerekiyor, uygulamayı bir kez aç", Toast.LENGTH_LONG).show();
                try { ((android.os.Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(android.os.VibrationEffect.createOneShot(60, android.os.VibrationEffect.DEFAULT_AMPLITUDE)); } catch (Exception e) { }
                finish();
            });
        }).start();
    }
    void listen() {
        if (!on) return;
        try { if (sr != null) sr.destroy(); } catch (Exception e) { }
        sr = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
        sr.setRecognitionListener(new android.speech.RecognitionListener() {
            public void onReadyForSpeech(Bundle p) { }
            public void onBeginningOfSpeech() { last = System.currentTimeMillis(); }
            public void onRmsChanged(float r) { if (r > 6) last = System.currentTimeMillis(); }
            public void onBufferReceived(byte[] b) { }
            public void onEndOfSpeech() { }
            public void onEvent(int t, Bundle p) { }
            public void onPartialResults(Bundle r) {
                java.util.ArrayList<String> m = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (m != null && !m.isEmpty() && !m.get(0).trim().isEmpty()) { part = m.get(0); last = System.currentTimeMillis(); show(); if (endWord()) stop(true); }
            }
            public void onResults(Bundle r) {
                java.util.ArrayList<String> m = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                String best = m != null && !m.isEmpty() ? m.get(0).trim() : "";
                part = ""; if (!best.isEmpty()) { if (all.length() > 0) all.append(' '); all.append(best); last = System.currentTimeMillis(); }
                show(); if (endWord()) { stop(true); return; }
                h.postDelayed(() -> listen(), 80);
            }
            public void onError(int e) {
                if (!on) return;
                if (e == android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { Toast.makeText(VoiceNoteActivity.this, "Mikrofon izni gerekiyor", Toast.LENGTH_LONG).show(); stop(false); return; }
                h.postDelayed(() -> listen(), e == android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 400 : 120);
            }
        });
        Intent in = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
        in.putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 5000);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60000);
        try { sr.startListening(in); } catch (Exception x) { h.postDelayed(() -> listen(), 300); }
    }
    void tick() {
        if (!on) return;
        long now = System.currentTimeMillis();
        if (!text().isEmpty() && now - last >= 5000) { stop(true); return; }
        if (text().isEmpty() && now - start >= 20000) { stop(false); return; }
        h.postDelayed(this::tick, 400);
    }
}
