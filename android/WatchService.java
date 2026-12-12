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
            if (Build.VERSION.SDK_INT >= 29) startForeground(70, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); else startForeground(70, note());
        } catch (Throwable t) { stopSelf(); return START_NOT_STICKY; }
        if (at == null) silence();
        ms.setActive(true);
        return START_STICKY;
    }

    void fire() {
        long now = System.currentTimeMillis(); if (now - lastFire < 1500) return; lastFire = now;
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

    @Override public void onDestroy() {
        try { if (at != null) { at.stop(); at.release(); } } catch (Throwable t) { }
        try { ms.setActive(false); ms.release(); } catch (Throwable t) { }
        super.onDestroy();
    }
}
