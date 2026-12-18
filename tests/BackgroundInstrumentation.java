package com.qianwang.privatewealth;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Looper;
import java.io.File;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Dedicated QA package only. Exercises real asynchronous storage without opening any screen. */
public final class BackgroundInstrumentation extends Instrumentation {
    private int checks;
    private WealthApp app;
    private SharedPreferences status;

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    private void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            check(context.getPackageName().endsWith(".backgroundqa"), "isolated package");
            waitForIdleSync();
            app = (WealthApp)context.getApplicationContext();
            check(app.loadError==null,"QA startup ledger readable");
            status = app.getSharedPreferences("daily",0);
            // Isolate failure injection from Android's immediate first dispatch on registration.
            context.getSystemService(JobScheduler.class).cancelAll();
            waitForIdleSync();
            writes(context);
            schedule(context);
            result.putString("stream", "PASS " + checks + " background assertions, no Activity launched\n");
            finish(Activity.RESULT_OK,result);
        } catch (Throwable failure) {
            result.putString("stream","FAIL " + android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED,result);
        }
    }

    private void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        scheduler.schedule(new JobInfo.Builder(721,new ComponentName(context,QuoteJobService.class))
                .setPeriodic(3600000).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(false).build());
        BackgroundJobs.ensure(context);
        JobInfo quote = scheduler.getPendingJob(721), daily = scheduler.getPendingJob(722);
        check(quote.isPersisted(),"migrates legacy quote job");
        check(daily.isPersisted(),"snapshot persists");
        check(daily.getNetworkType()==JobInfo.NETWORK_TYPE_NONE,"snapshot requires no network");
        check(quote.getNetworkType()==JobInfo.NETWORK_TYPE_ANY,"quotes require connection");
        check(daily.getIntervalMillis()==3600000L,"hourly observation");
        BackgroundJobs.ensure(context);
        check(scheduler.getAllPendingJobs().size()==2,"no duplicate jobs");
        long evening = Instant.parse("2026-12-31T12:00:00Z").toEpochMilli();
        check(BackgroundJobs.nextEvening(evening-1)==evening,"20:00 Shanghai even at year end");
        check(BackgroundJobs.nextEvening(evening)==evening+86400000,"re-arm for the next day");
    }

    private boolean observe(BackgroundRun run) throws Exception {
        CountDownLatch completed = new CountDownLatch(1);
        AtomicBoolean ok = new AtomicBoolean();
        runOnMainSync(() -> app.saveBackgroundDay(run, saved -> {
            ok.set(saved && Looper.myLooper()==Looper.getMainLooper());
            completed.countDown();
        }));
        check(completed.await(5,TimeUnit.SECONDS),"background completion delivered");
        return ok.get();
    }

    private void writes(Context context) throws Exception {
        Clock yesterday = Clock.fixed(LocalDate.parse(WealthStore.today()).minusDays(1)
                .atTime(12,0).atZone(ZoneId.of("Asia/Shanghai")).toInstant(),ZoneId.of("Asia/Shanghai"));
        WealthStore seed = new WealthStore(context,yesterday);
        seed.addAccount("Synthetic QA","bank",12345);
        WealthStore ledger = new WealthStore(context);
        ledger.load();
        runOnMainSync(() -> app.store = ledger);
        check(ledger.totalAssets()==12345 && ledger.dailySnapshots.size()==1,"seed balance");

        CountDownLatch locked = new CountDownLatch(1), release = new CountDownLatch(1), finished = new CountDownLatch(1);
        runOnMainSync(() -> {
            app.backup.listen(() -> { if(app.backup.peek()!=null)finished.countDown(); });
            app.backup.start(() -> {
                synchronized (ledger) {
                    locked.countDown();
                    if(!release.await(8,TimeUnit.SECONDS))throw new IllegalStateException("backup stalled");
                }
                return new BackupWork.Result("saved",null,0,0);
            });
        });
        try {
            check(locked.await(2,TimeUnit.SECONDS),"backup holds the ledger");
            status.edit().clear().putLong("success",1).commit();
            check(!observe(new BackgroundRun()),"backup deferral requests another run without waiting for the lock");
            check("busy".equals(status.getString("result","")) && status.getLong("success",0)==1,"busy preserves the previous confirmation");
        } finally { release.countDown(); }
        check(finished.await(3,TimeUnit.SECONDS),"backup finished");
        runOnMainSync(() -> { app.backup.listen(null); app.backup.take(); });

        AtomicBoolean callback = new AtomicBoolean();
        synchronized (ledger) {
            BackgroundRun stopped = new BackgroundRun();
            runOnMainSync(() -> {
                app.saveBackgroundDay(stopped, ignored -> callback.set(true));
                stopped.stop();
            });
        }
        File blocked = new File(context.getFilesDir(),"wealth-v1.json.new");
        check(blocked.mkdir(),"temporary write obstacle");
        try {
            check(!observe(new BackgroundRun()),"write failure requests retry");
            check("write".equals(status.getString("result","")) && status.getLong("success",0)==1,"failure preserves previous confirmation");
            check(!callback.get() && ledger.dailySnapshots.size()==1,"stopped work neither commits nor calls jobFinished");
        } finally { blocked.delete(); }

        CountDownLatch both = new CountDownLatch(2);
        runOnMainSync(() -> {
            for(int i=0; i<2; i++)app.saveBackgroundDay(new BackgroundRun(), saved -> { if(saved)both.countDown(); });
        });
        check(both.await(5,TimeUnit.SECONDS),"concurrent retries both finish");
        check(status.getLong("success",0)>1 && "ok".equals(status.getString("result","")),"real background confirmation");
        check(observe(new BackgroundRun()),"same-day confirmation succeeds");
        ledger.load();
        check(ledger.dailySnapshots.size()==2 && ledger.dailySnapshots.get(1).day.equals(WealthStore.today()),"day saved once on disk");
        check(ledger.totalAssets()==12345,"amount unchanged");

        status.edit().clear().commit();
        CountDownLatch manual = new CountDownLatch(1);
        runOnMainSync(() -> app.refresh(ok -> { if(ok)manual.countDown(); }));
        check(manual.await(5,TimeUnit.SECONDS),"manual refresh completes");
        check(!status.contains("success"),"manual refresh is not background evidence");
        CountDownLatch checked = new CountDownLatch(1);
        AtomicReference<String> message = new AtomicReference<>();
        runOnMainSync(() -> app.recheckHistory(text -> { message.set(text); checked.countDown(); }));
        check(checked.await(5,TimeUnit.SECONDS) && message.get().contains("已检查"),"manual recheck completes");
    }
}
