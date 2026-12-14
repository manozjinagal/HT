package com.manoz.habits.rec;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import com.manoz.habits.MainActivity;
import com.manoz.habits.R;

/**
 * Keeps a voice note recording while the screen is off or another app is open.
 * Android only lets an app use the microphone in the background from a foreground
 * service of type "microphone" started while the app is on screen.
 */
public class RecService extends Service {
    private static final String CHANNEL = "rec";
    private static final int NOTE_ID = 8;

    public static void start(Context c) {
        try { c.startForegroundService(new Intent(c, RecService.class)); } catch (Exception ignored) { }
    }

    public static void refresh(Context c) {
        if (!Recorder.active()) return;
        try { c.startForegroundService(new Intent(c, RecService.class)); } catch (Exception ignored) { }
    }

    public static void stop(Context c) {
        try { c.stopService(new Intent(c, RecService.class)); } catch (Exception ignored) { }
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Voice notes", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Shown while Habits is recording a voice note");
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 2, new Intent(this, MainActivity.class).putExtra("open", "recorder"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        boolean paused = Recorder.isPaused();
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_note)
                .setContentTitle(paused ? "Voice note paused" : "Recording a voice note")
                .setContentText("Tap to go back to it")
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(!paused);
        if (!paused) b.setWhen(Recorder.startedAtWall()).setUsesChronometer(true);
        Notification n = b.build();
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(NOTE_ID, n);
        } catch (Exception e) {
            // Without the notification the recording still runs while the app is open.
            stopSelf();
        }
        if (!Recorder.active()) stopSelf();
        return START_NOT_STICKY;
    }
}
