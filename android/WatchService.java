package com.emre.notlarim;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;

/**
 * ⌚ Saatten sesli not: telefonda sessiz bir "müzik" oturumu açık tutar. Saatin (ör. Huawei Health) müzik kontrolünde
 * ▶ / ⏸ / ⏭ / ⏮'ye basınca telefonda — kilit ekranında bile — sesli not penceresi açılır. Gerçek müzik başlarsa saat onu kontrol eder.
 */
public class WatchService extends Service {
    static final String CH = "saat";
    MediaSession ms; AudioTrack at; long lastFire;

    static boolean on(Context c) { return c.getSharedPreferences("n", MODE_PRIVATE).getBoolean("watch_on", false); }
    static void set(Context c, boolean v) {
        c.getSharedPreferences("n", MODE_PRIVATE).edit().putBoolean("watch_on", v).apply();
        Intent i = new Intent(c, WatchService.class);
        if (v) { if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i); } else c.stopService(i);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) { NotificationChannel ch = new NotificationChannel(CH, "Saatten sesli not", NotificationManager.IMPORTANCE_LOW); ch.setShowBadge(false); nm.createNotificationChannel(ch); NotificationChannel f = new NotificationChannel("saat_ac", "Saatten sesli not: aç", NotificationManager.IMPORTANCE_HIGH); nm.createNotificationChannel(f); }
        ms = new MediaSession(this, "NotlarimSaat");
        ms.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { fire(); }
            @Override public void onPause() { fire(); }
            @Override public void onStop() { fire(); }
            @Override public void onSkipToNext() { fire(); }
            @Override public void onSkipToPrevious() { fire(); }
            @Override public boolean onMediaButtonEvent(Intent e) {
                android.view.KeyEvent k = e.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                if (k != null && k.getAction() == android.view.KeyEvent.ACTION_DOWN) { fire(); return true; }
                return super.onMediaButtonEvent(e);
            }
        });
        ms.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "🎤 Sesli not").putString(MediaMetadata.METADATA_KEY_ARTIST, "Notlarım — ▶ ya da ⏭ ile konuş").build());
        ms.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP)
                .setState(PlaybackState.STATE_PLAYING, 0, 1f).build());
        ms.setActive(true);
        silence();
    }

    /** Sistemin bu oturumu "çalan" sayması için sessizlik çalar (ses odağı istemez; gerçek müziği durdurmaz). */
    void silence() {
        try {
            int rate = 8000, n = rate; short[] z = new short[n];
            at = new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build();
            at.write(z, 0, n); at.setLoopPoints(0, n, -1); at.setVolume(0f); at.play();
        } catch (Throwable t) { at = null; }
    }

    Notification note() {
        Intent ai = new Intent(this, VoiceNoteActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(this, 71, ai, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent off = new Intent(this, WatchService.class).setAction("off");
        PendingIntent po = PendingIntent.getService(this, 72, off, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("🎤 Sesli not").setContentText("Saatin müzik kontrolünde ▶ ya da ⏭'ye bas, konuş")
                .setContentIntent(pi).setOngoing(true).setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(new Notification.Action.Builder(null, "🎤 Konuş", pi).build())
                .addAction(new Notification.Action.Builder(null, "Kapat", po).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(ms.getSessionToken()).setShowActionsInCompactView(0));
        return b.build();
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        if (i != null && "off".equals(i.getAction())) { getSharedPreferences("n", MODE_PRIVATE).edit().putBoolean("watch_on", false).apply(); stopForeground(true); stopSelf(); return START_NOT_STICKY; }
        try {
            micFgs = false;
            if (Build.VERSION.SDK_INT >= 30) {
                // mikrofon türü: telefon cepteyken de dinleyebilmek için (uygulama açıkken başlatılınca izin verilir)
                try { startForeground(70, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); micFgs = true; }
                catch (Throwable t) { startForeground(70, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); }
            } else if (Build.VERSION.SDK_INT >= 29) { startForeground(70, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); micFgs = true; } else { startForeground(70, note()); micFgs = true; }
        } catch (Throwable t) { stopSelf(); return START_NOT_STICKY; }
        if (at == null) silence();
        ms.setActive(true);
        return START_STICKY;
    }

    void fire() {
        long now = System.currentTimeMillis(); if (now - lastFire < 1500) return; lastFire = now;
        if (vOn) { vEnd(true); return; }   // dinlerken tekrar basınca hemen kaydet
        // dokunmaya gerek yok: telefon cepte/kilitliyken bile hemen dinlemeye başlar
        if (vStart()) return;
        Intent a = new Intent(this, VoiceNoteActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        boolean can = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        if (can) { try { startActivity(a); return; } catch (Throwable t) { } }
        // izin yoksa: tam ekran bildirim (kilit ekranında açılır)
        PendingIntent pi = PendingIntent.getActivity(this, 73, a, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "saat_ac") : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("🎤 Sesli not").setContentText("Konuşmak için dokun").setContentIntent(pi).setFullScreenIntent(pi, true)
                .setCategory(Notification.CATEGORY_CALL).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PUBLIC).setTimeoutAfter(15000);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(74, b.build());
    }

    /* ---------- arka planda dinleme: titreşim → konuş → 5 sn sessizlik ya da "kaydet" → Pano'ya kaydet → iki titreşim ---------- */
    final android.os.Handler vh = new android.os.Handler(android.os.Looper.getMainLooper());
    android.speech.SpeechRecognizer sr; final StringBuilder vAll = new StringBuilder(); String vPart = ""; long vLast, vSt; boolean vOn, micFgs;
    static final java.util.Locale TR = new java.util.Locale("tr", "TR");
    void buzz(long... pat) { try { android.os.Vibrator v = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE); long[] w = new long[pat.length + 1]; System.arraycopy(pat, 0, w, 1, pat.length); v.vibrate(android.os.VibrationEffect.createWaveform(w, -1)); } catch (Throwable t) { } }
    String vText() { String a = vAll.toString().trim(), p = vPart.trim(); return (a + (a.isEmpty() || p.isEmpty() ? "" : " ") + p).trim(); }
    void status(String title, String text) {
        Intent ai = new Intent(this, VoiceNoteActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(this, 71, ai, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "saat_ac") : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi).setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setAutoCancel(true);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(75, b.build());
    }
    boolean vStart() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) return false;
        if (!micFgs) return false;
        vAll.setLength(0); vPart = ""; vOn = true; vSt = vLast = System.currentTimeMillis();
        buzz(120); status("🔴 Dinliyorum", "Konuş — 5 sn susunca ya da “kaydet” deyince kaydederim. Soru için “asistan, …” diye başla");
        vListen(); vh.postDelayed(this::vTick, 400);
        return true;
    }
    void vEnd(boolean keep) {
        if (!vOn) return; vOn = false; vh.removeCallbacksAndMessages(null);
        try { if (sr != null) { sr.cancel(); sr.destroy(); } } catch (Throwable e) { } sr = null;
        final String t = vText().replaceAll("(?iu)\\s*(kaydet|gönder)\\s*[.!]*$", "").trim(); vPart = "";
        if (!keep || t.isEmpty()) { buzz(40, 80, 40); ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(75); return; }
        final String q = AiCore.askText(t);
        if (q != null && !q.isEmpty()) {   // "asistan, …" → cevap bildirimde (saatte de) görünür
            status("✦ Asistan düşünüyor…", q);
            new Thread(() -> {
                String[] r = AiCore.ask(this, q, s0 -> vh.post(() -> status("✦ " + s0, q)));
                vh.post(() -> { if (r[0] != null) { buzz(60, 90, 60); status("✦ " + q, AiCore.plain(r[0]) + "\n— " + r[1]); } else { buzz(400); status("✦ Cevap alınamadı", r[1]); } });
            }).start();
            return;
        }
        new Thread(() -> {
            boolean ok = false;
            try { Store.lastMsg = null; ok = Store.smartAdd(this, VoiceNoteActivity.shape(this, t), Store.index(this)); Store.updateAll(this); Reminders.scheduleAsync(this); } catch (Throwable e) { }
            final boolean r = ok;
            vh.post(() -> { if (r) { buzz(60, 90, 60); status("✓ " + (Store.lastMsg != null ? Store.lastMsg : "Kaydedildi"), t); } else { buzz(400); status("Kaydedilemedi", "Uygulamayı bir kez açıp dosya iznini ver: " + t); } });
        }).start();
    }
    void vListen() {
        if (!vOn) return;
        try { if (sr != null) sr.destroy(); } catch (Throwable e) { }
        sr = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
        sr.setRecognitionListener(new android.speech.RecognitionListener() {
            public void onReadyForSpeech(android.os.Bundle p) { }
            public void onBeginningOfSpeech() { vLast = System.currentTimeMillis(); }
            public void onRmsChanged(float r) { if (r > 6) vLast = System.currentTimeMillis(); }
            public void onBufferReceived(byte[] b) { }
            public void onEndOfSpeech() { }
            public void onEvent(int t, android.os.Bundle p) { }
            public void onPartialResults(android.os.Bundle r) {
                java.util.ArrayList<String> m = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (m != null && !m.isEmpty() && !m.get(0).trim().isEmpty()) { vPart = m.get(0); vLast = System.currentTimeMillis(); status("🔴 Dinliyorum", vText());
                    if (vText().toLowerCase(TR).matches("(?s).*\\b(kaydet|gönder)\\W*$")) vEnd(true); }
            }
            public void onResults(android.os.Bundle r) {
                java.util.ArrayList<String> m = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                String best = m != null && !m.isEmpty() ? m.get(0).trim() : "";
                vPart = ""; if (!best.isEmpty()) { if (vAll.length() > 0) vAll.append(' '); vAll.append(best); vLast = System.currentTimeMillis(); }
                if (vText().toLowerCase(TR).matches("(?s).*\\b(kaydet|gönder)\\W*$")) { vEnd(true); return; }
                vh.postDelayed(() -> vListen(), 80);
            }
            public void onError(int e) {
                if (!vOn) return;
                if (e == android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { vOn = false; buzz(400); status("Mikrofon izni yok", "Notlarım'ı açıp mikrofon iznini ver"); return; }
                vh.postDelayed(() -> vListen(), e == android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 400 : 120);
            }
        });
        Intent in = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
        in.putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 5000);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60000);
        try { sr.startListening(in); } catch (Throwable x) { vh.postDelayed(() -> vListen(), 300); }
    }
    void vTick() {
        if (!vOn) return;
        long now = System.currentTimeMillis();
        if (!vText().isEmpty() && now - vLast >= 5000) { vEnd(true); return; }
        if (vText().isEmpty() && now - vSt >= 15000) { vEnd(false); return; }
        vh.postDelayed(this::vTick, 400);
    }

    @Override public void onDestroy() {
        vOn = false; vh.removeCallbacksAndMessages(null); try { if (sr != null) sr.destroy(); } catch (Throwable t) { }
        try { if (at != null) { at.stop(); at.release(); } } catch (Throwable t) { }
        try { ms.setActive(false); ms.release(); } catch (Throwable t) { }
        super.onDestroy();
    }
}
