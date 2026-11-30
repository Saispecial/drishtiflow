package in.drishtiflow.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.database.sqlite.SQLiteException;

import androidx.core.content.ContextCompat;

import java.util.concurrent.TimeUnit;

public final class HistoryCleanupJob extends JobService {
    private static final int JOB_ID = 1040;
    private JobParameters running;

    static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler != null && scheduler.getPendingJob(JOB_ID) == null) {
            scheduler.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, HistoryCleanupJob.class))
                    .setPeriodic(TimeUnit.HOURS.toMillis(6))
                    .setPersisted(true)
                    .build());
        }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        running = params;
        new Thread(() -> {
            boolean retry = false;
            try (QuestionHistory history = new QuestionHistory(getApplicationContext())) {
                history.removeExpired();
            } catch (SQLiteException error) {
                retry = true;
            }
            boolean reschedule = retry;
            ContextCompat.getMainExecutor(this).execute(() -> {
                if (running != params) return;
                running = null;
                jobFinished(params, reschedule);
            });
        }, "history-cleanup").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (running == params) running = null;
        return true;
    }
}
