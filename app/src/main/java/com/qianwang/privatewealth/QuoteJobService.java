package com.qianwang.privatewealth;

import android.app.job.JobParameters;
import android.app.job.JobService;

public final class QuoteJobService extends JobService {
    private BackgroundRun running;

    @Override public boolean onStartJob(JobParameters params) {
        WealthApp app = (WealthApp)getApplication();
        BackgroundRun run = running = new BackgroundRun();
        // A failed FX lookup must not precede or block the daily balance and market update.
        app.saveBackgroundDay(run, saved -> {
            if (!run.active()) return;
            if (!saved) {
                finish(run, params, app.loadError == null);
                return;
            }
            app.refreshPrices(run, updated -> {
                if (run.active()) app.refreshFx(false, () -> finish(run, params, !updated));
            });
        });
        return true;
    }

    private void finish(BackgroundRun run, JobParameters params, boolean retry) {
        if (run != running || !run.active()) return;
        running = null;
        jobFinished(params, retry);
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (running != null) running.stop();
        running = null;
        return true;
    }
}
