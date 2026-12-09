package com.together.app.network;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import com.together.app.MainActivity;
import com.together.app.R;
import com.together.app.data.Event;
import com.together.app.data.Repository;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SyncJob extends JobService {
    private static final int JOB = 104, NOTIFICATION = 105;
    private static final String CHANNEL = "together_updates";
    public static volatile boolean foreground;
    private AtomicBoolean running;

    public static void schedule(Context context) {
        JobScheduler jobs = (JobScheduler) context.getSystemService(JOB_SCHEDULER_SERVICE);
        for (JobInfo job : jobs.getAllPendingJobs()) if (job.getId() == JOB) return;
        jobs.schedule(new JobInfo.Builder(JOB, new ComponentName(context, SyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60 * 1000L).setPersisted(true).build());
    }

    public static void cancel(Context context) {
        ((JobScheduler) context.getSystemService(JOB_SCHEDULER_SERVICE)).cancel(JOB);
        ((NotificationManager) context.getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIFICATION);
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (foreground) return false;
        AtomicBoolean token = new AtomicBoolean(true);
        running = token;
        Repository.IO.execute(() -> {
            boolean failed = false;
            try {
                if (!token.get() || foreground) return;
                Repository repo = Repository.open(this);
                if (!repo.backend.enabled() || repo.room().isEmpty()) return;
                repo.sync();
                if (token.get() && !foreground) notifyPartnerUpdates(repo);
            } catch (Exception error) {
                failed = true;
            } finally {
                if (token.getAndSet(false)) jobFinished(params, failed);
            }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (running != null) running.set(false);
        return true;
    }

    private void notifyPartnerUpdates(Repository repo) {
        long checkpoint = repo.prefs.getLong("notificationCheckpoint", 0);
        List<Event> latest = repo.recent(24);
        if (latest.isEmpty()) return;
        long newest = latest.get(0).created;
        if (newest <= checkpoint) return;
        repo.prefs.edit().putLong("notificationCheckpoint", newest).apply();
        if (!repo.prefs.getBoolean("notifications", false)) return;
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED) return;
        boolean hasPartnerUpdate = false;
        for (Event event : latest) {
            if (event.created <= checkpoint) break;
            if (!repo.user().equals(event.sender)) {
                hasPartnerUpdate = true;
                break;
            }
        }
        if (!hasPartnerUpdate) return;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Partner updates", NotificationManager.IMPORTANCE_DEFAULT));
            builder = new Notification.Builder(this, CHANNEL);
        } else {
            builder = new Notification.Builder(this);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager.notify(NOTIFICATION, builder.setSmallIcon(R.drawable.heart).setContentTitle("Together")
                .setContentText("You have a new update").setVisibility(Notification.VISIBILITY_SECRET)
                .setAutoCancel(true).setContentIntent(open).build());
    }
}