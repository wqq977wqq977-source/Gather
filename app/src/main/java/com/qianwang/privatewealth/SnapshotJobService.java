package com.qianwang.privatewealth;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Records today's latest known valuation without waiting for a network connection. */
public final class SnapshotJobService extends JobService {
    private BackgroundRun running;
    @Override public boolean onStartJob(JobParameters params){
        WealthApp app=(WealthApp)getApplication();
        BackgroundRun run=running=new BackgroundRun();
        app.saveBackgroundDay(run,success->{
            if(running!=run)return;
            running=null;
            jobFinished(params,!success && app.loadError==null);
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        if(running!=null)running.stop();
        running=null;
        return true;
    }
}
