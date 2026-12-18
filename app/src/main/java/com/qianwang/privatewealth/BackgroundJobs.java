package com.qianwang.privatewealth;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Persistent, idempotent scheduling: opening the app never postpones a pending run. */
public final class BackgroundJobs {
    public static final int QUOTES=721, SNAPSHOT=722;
    private static final long INTERVAL=60*60*1000L;
    private static final int EVENING=723;
    private BackgroundJobs() {}

    public static void ensure(Context context){
        JobScheduler scheduler=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        // Connectivity, jobs and alarms can each be restricted independently.
        boolean snapshot=trySchedule(context,scheduler,SNAPSHOT,SnapshotJobService.class,JobInfo.NETWORK_TYPE_NONE);
        boolean quotes=trySchedule(context,scheduler,QUOTES,QuoteJobService.class,JobInfo.NETWORK_TYPE_ANY);
        boolean alarm=scheduleEvening(context);
        if(!snapshot||!quotes||!alarm)throw new IllegalStateException("部分后台更新未能安排");
    }

    private static boolean trySchedule(Context context,JobScheduler scheduler,int id,Class<?> service,int network){
        try {
            ensure(scheduler,new JobInfo.Builder(id,new ComponentName(context,service))
                    .setRequiredNetworkType(network).setPeriodic(INTERVAL).setPersisted(true).build());
            return true;
        } catch(RuntimeException failure){
            android.util.Log.w("Gather","Cannot schedule job "+id,failure);
            return false;
        }
    }

    static long nextEvening(long now){
        ZonedDateTime time=Instant.ofEpochMilli(now).atZone(ZoneId.of("Asia/Shanghai"));
        ZonedDateTime target=time.withHour(20).withMinute(0).withSecond(0).withNano(0);
        return (target.isAfter(time)?target:target.plusDays(1)).toInstant().toEpochMilli();
    }

    static boolean scheduleEvening(Context context){
        try {
            AlarmManager alarms=context.getSystemService(AlarmManager.class);
            Intent intent=new Intent(context,DailyReceiver.class).setAction(DailyReceiver.EVENING);
            PendingIntent operation=PendingIntent.getBroadcast(context,EVENING,intent,PendingIntent.FLAG_IMMUTABLE);
            // A fixed wall-clock target must not slide forward with every process start.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,nextEvening(System.currentTimeMillis()),operation);
            return true;
        } catch(RuntimeException failure){
            android.util.Log.w("Gather","Cannot schedule evening record",failure);
            return false;
        }
    }
    private static void ensure(JobScheduler scheduler,JobInfo desired){
        JobInfo existing=scheduler.getPendingJob(desired.getId());
        if(existing!=null&&existing.isPeriodic()&&existing.isPersisted()&&existing.getIntervalMillis()==desired.getIntervalMillis()
                &&existing.getNetworkType()==desired.getNetworkType()&&existing.getService().equals(desired.getService()))return;
        if(scheduler.schedule(desired)!=JobScheduler.RESULT_SUCCESS)throw new IllegalStateException("无法安排后台更新");
    }
}
