package com.manoz.habits.screen;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Background save of the last few days of screen time (see ScreenTime.schedule). */
public class ScreenJob extends JobService {
    @Override
    public boolean onStartJob(final JobParameters params) {
        new Thread(() -> {
            try { ScreenTime.refresh(getApplicationContext(), 3); } catch (Exception ignored) { }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
