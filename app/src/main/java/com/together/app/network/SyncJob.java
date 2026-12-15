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
                if (token.get()) notifyPartnerUpdates(this, repo, repo.recent(200));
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

    public static synchronized void notifyPartnerUpdates(Context context, Repository repo, List<Event> latest) {
        if (!repo.backend.enabled()) return;
        long checkpoint = repo.prefs.getLong("partnerCheckpoint", 0);
        for (Event event : latest) {
            if (event.created <= checkpoint) return;
            if (event.pending || repo.user().equals(event.sender) || !repo.room().equals(event.room)) continue;
            if (repo.prefs.contains("partnerCheckpoint") && repo.prefs.getBoolean("notifications", true)) {
                showAlert(context, false);
            }
            repo.prefs.edit().putLong("partnerCheckpoint", event.created).apply();
            return;
        }
        if (!repo.prefs.contains("partnerCheckpoint")) repo.prefs.edit().putLong("partnerCheckpoint", 0).apply();
    }

    public static void clearAlert(Context context) {
        NotificationManager manager = (NotificationManager) context.getSystemService(NOTIFICATION_SERVICE);
        manager.cancel(NOTIFICATION);
    }

    public static boolean showAlert(Context context, boolean test) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager manager = (NotificationManager) context.getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 24 && !manager.areNotificationsEnabled()) return false;
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Partner updates", NotificationManager.IMPORTANCE_DEFAULT));
            if (manager.getNotificationChannel(CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
            builder = new Notification.Builder(context, CHANNEL);
        } else {
            builder = new Notification.Builder(context);
        }
        Intent intent = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("openChat", true);
        PendingIntent open = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager.notify(NOTIFICATION, builder.setSmallIcon(R.drawable.heart).setContentTitle("Together")
                .setContentText(test ? "Test notification" : "You have a new update")
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setAutoCancel(true).setContentIntent(open).build());
        return true;
    }
}
