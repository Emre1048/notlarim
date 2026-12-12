package com.emre.notlarim;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.util.Locale;

/** Sürekli dinleme: konuştukça yazı akar; 5 sn sessizlik ya da “gönder / kaydet” deyince biter (onay beklemez). */
class VoiceLoop {
    interface Cb { void text(String t); void done(String t, boolean send); void error(String m); }
    static final Locale TR = new Locale("tr", "TR");
    final Context c; final Cb cb; final Handler h = new Handler(Looper.getMainLooper());
    android.speech.SpeechRecognizer sr; final StringBuilder all = new StringBuilder(); String part = ""; long last, start; boolean on;
    VoiceLoop(Context c, Cb cb) { this.c = c; this.cb = cb; }
    boolean active() { return on; }
    String text() { String a = all.toString().trim(), p = part.trim(); return (a + (a.isEmpty() || p.isEmpty() ? "" : " ") + p).trim(); }
    boolean endWord() { return text().toLowerCase(TR).matches("(?s).*\\b(gönder|kaydet)\\W*$"); }
    void start(String prefix) {
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(c)) { cb.error("Bu telefonda ses tanıma bulunamadı"); return; }
        all.setLength(0); part = ""; if (prefix != null && !prefix.trim().isEmpty()) all.append(prefix.trim());
        on = true; start = last = System.currentTimeMillis(); listen(); h.postDelayed(this::tick, 400);
    }
    void stop(boolean send) {
        if (!on) return; on = false; h.removeCallbacksAndMessages(null);
        try { if (sr != null) { sr.cancel(); sr.destroy(); } } catch (Throwable e) { } sr = null;
        String t = text().replaceAll("(?iu)\\s*(gönder|kaydet)\\s*[.!]*$", "").trim(); part = "";
        cb.done(t, send && !t.isEmpty());
    }
    void release() { on = false; h.removeCallbacksAndMessages(null); try { if (sr != null) sr.destroy(); } catch (Throwable e) { } sr = null; }
    void listen() {
        if (!on) return;
        try { if (sr != null) sr.destroy(); } catch (Throwable e) { }
        sr = android.speech.SpeechRecognizer.createSpeechRecognizer(c);
        sr.setRecognitionListener(new android.speech.RecognitionListener() {
            public void onReadyForSpeech(Bundle p) { }
            public void onBeginningOfSpeech() { last = System.currentTimeMillis(); }
            public void onRmsChanged(float r) { if (r > 6) last = System.currentTimeMillis(); }
            public void onBufferReceived(byte[] b) { }
            public void onEndOfSpeech() { }
            public void onEvent(int t, Bundle p) { }
            public void onPartialResults(Bundle r) {
                java.util.ArrayList<String> m = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (m != null && !m.isEmpty() && !m.get(0).trim().isEmpty()) { part = m.get(0); last = System.currentTimeMillis(); cb.text(text()); if (endWord()) stop(true); }
            }
            public void onResults(Bundle r) {
                java.util.ArrayList<String> m = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                String best = m != null && !m.isEmpty() ? m.get(0).trim() : "";
                part = ""; if (!best.isEmpty()) { if (all.length() > 0) all.append(' '); all.append(best); last = System.currentTimeMillis(); }
                cb.text(text()); if (endWord()) { stop(true); return; }
                h.postDelayed(() -> listen(), 80);
            }
            public void onError(int e) {
                if (!on) return;
                if (e == android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { on = false; cb.error("Mikrofon izni gerekiyor"); return; }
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
        try { sr.startListening(in); } catch (Throwable x) { h.postDelayed(() -> listen(), 300); }
    }
    void tick() {
        if (!on) return;
        long now = System.currentTimeMillis();
        if (!text().isEmpty() && now - last >= 5000) { stop(true); return; }
        if (text().isEmpty() && now - start >= 20000) { stop(false); return; }
        h.postDelayed(this::tick, 400);
    }
}
