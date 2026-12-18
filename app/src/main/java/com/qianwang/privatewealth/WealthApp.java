package com.qianwang.privatewealth;

import android.app.Application;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class WealthApp extends Application {
    public WealthStore store;
    BackupWork backup;
    public String loadError;
    public boolean refreshing=false;
    public String quoteStatus="行情随打开自动更新";
    public final List<Runnable> listeners=new ArrayList<>();
    private volatile int quoteGeneration;
    void invalidateQuotes(){quoteGeneration++;lastRepairDay="";}
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private final ExecutorService dailyWriter=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    boolean schedulingFailed;
    @Override public void onCreate() {
        super.onCreate();
        backup=new BackupWork(this);
        ensureBackgroundJobs();
        try {store=new WealthStore(this); store.load();}
        catch(Exception e) {loadError="本地数据未能读取，已停止写入。请保留应用数据并从备份恢复。";}
    }

    void ensureBackgroundJobs(){
        try {BackgroundJobs.ensure(this);schedulingFailed=false;}
        catch(RuntimeException error){schedulingFailed=true;android.util.Log.w("Gather","Background scheduling failed",error);}
    }

    void saveBackgroundDay(BackgroundRun run, BackgroundRun.Completion done){
        saveDay(run,true,done);
    }

    private void saveDay(BackgroundRun run, boolean background, BackgroundRun.Completion done){
        if(store==null || loadError!=null || backup.busy()){
            main.post(()->{
                if(!run.active())return;
                if(background)backgroundResult(loadError!=null?"read":"busy");
                done.finish(false);
            });
            return;
        }
        int generation=quoteGeneration;
        dailyWriter.execute(()->{
            if(!run.active())return;
            boolean changed=false;
            String outcome;
            try {
                synchronized(store){
                    if(!run.active())return;
                    if(generation!=quoteGeneration || backup.busy())outcome="busy";
                    else if(store.hasFutureDay())outcome="clock";
                    else {
                        changed=store.recordToday();
                        outcome=store.dailySnapshots.isEmpty()?"empty":store.hasFutureDay()?"clock":"ok";
                    }
                }
            } catch(RuntimeException error){
                android.util.Log.w("Gather","Daily snapshot save failed",error);
                outcome="write";
            }
            final boolean notify=changed;
            final String result=outcome;
            main.post(()->{
                if(!run.active())return;
                if(background)backgroundResult(generation==quoteGeneration?result:"busy");
                if("write".equals(result))quoteStatus="资产记录保存失败，请重试";
                if((notify || background || "write".equals(result)) && generation==quoteGeneration)notifyListeners();
                done.finish(generation==quoteGeneration && ("ok".equals(result)||"empty".equals(result)));
            });
        });
    }

    private void backgroundResult(String outcome){
        android.content.SharedPreferences.Editor status=getSharedPreferences("daily",0).edit();
        long now=System.currentTimeMillis();
        status.putLong("attempt",now).putString("result",outcome);
        if("ok".equals(outcome))status.putLong("success",now);
        status.apply();
    }
    public String fxError;
    private boolean fxRefreshing;
    private final List<Runnable> fxCallbacks=new ArrayList<>();
    public void refreshFx(boolean force,Runnable finished){
        android.content.SharedPreferences prefs=getSharedPreferences("appearance",0);
        if(fxRefreshing){if(finished!=null)fxCallbacks.add(finished);return;}
        long now=System.currentTimeMillis();
        if(!force&&(!prefs.getBoolean("usd",false)||WealthStore.today().equals(prefs.getString("fxCheckedDay",""))||now-prefs.getLong("fxAttempt",0)<3600000)){if(finished!=null)finished.run();return;}
        fxRefreshing=true;fxError=null;if(finished!=null)fxCallbacks.add(finished);prefs.edit().putLong("fxAttempt",now).apply();
        new Thread(()->{String[] rate=null;try{rate=QuoteClient.fetchUsdRate();}catch(Exception ignored){}final String[] result=rate;main.post(()->{
            if(result!=null)prefs.edit().putString("fxRate",result[0]).putString("fxDate",result[1]).putString("fxCheckedDay",WealthStore.today()).apply();
            else {boolean cached=false;try{DisplayMoney.parseRate(prefs.getString("fxRate",""));cached=true;}catch(Exception ignored){}if(!cached)prefs.edit().putBoolean("usd",false).apply();fxError=cached?"汇率更新失败，沿用 "+prefs.getString("fxDate","")+" 的汇率。":"汇率获取失败，暂用人民币。请稍后重试。";}
            fxRefreshing=false;notifyListeners();List<Runnable> callbacks=new ArrayList<>(fxCallbacks);fxCallbacks.clear();for(Runnable callback:callbacks)callback.run();
        });},"gather-fx").start();
    }
    private boolean repairing;
    private boolean pendingOpen;
    private long lastRepairAttempt;
    private String lastRepairDay = "";
    private static int repairs(List<WealthStore.DailySnapshot> days) {
        int count=0;
        for(WealthStore.DailySnapshot day:days)if(day.recoveredAt>0 || day.quoteCorrectedAt>0)count++;
        return count;
    }

    void recheckHistory(Consumer<String> result){
        ensureBackgroundJobs();
        if(loadError!=null || store==null){result.accept("账本读取失败，未写入数据");return;}
        if(backup.busy()){result.accept("请在备份完成后重试");return;}
        if(refreshing || repairing){result.accept("正在更新行情，请稍后再试");return;}
        if(store.accounts.isEmpty() && store.dailySnapshots.isEmpty()){result.accept("添加账户后开始记录");return;}
        int before=repairs(store.dailySnapshots);
        int generation=quoteGeneration;
        lastRepairDay = "";
        refresh(ok -> {
            if(generation!=quoteGeneration || backup.busy()){result.accept("账本已变更，请重新检查");return;}
            int count=repairs(store.dailySnapshots)-before;
            if(schedulingFailed)result.accept("部分后台任务未能安排，请检查系统设置");
            else if(count>0)result.accept("已补记或更新 "+count+" 天的记录");
            else if(!ok)result.accept("检查未完成，请检查网络或存储后重试");
            else result.accept("已检查后台任务，暂无可补记的日期");
        });
    }

    /** Opening the ledger always checks the missing dates, even if a background attempt just ran. */
    void refreshOnOpen() {
        if (refreshing || repairing) {
            pendingOpen = true;
            return;
        }
        lastRepairDay = "";
        refresh(null);
    }

    private void resumePendingOpen() {
        if (!pendingOpen || refreshing || repairing) return;
        pendingOpen = false;
        refreshOnOpen();
    }

    void refresh(BackgroundRun.Completion finished) {
        BackgroundRun run = new BackgroundRun();
        BackgroundRun.Completion done = finished == null ? ok -> {} : finished;
        saveDay(run,false,saved -> {
            if(saved)refreshPrices(run,done);
            else done.finish(false);
        });
    }

    void refreshPrices(BackgroundRun run, BackgroundRun.Completion done) {
        if (refreshing || backup.busy() || store == null || loadError != null) {
            done.finish(false);
            return;
        }
        if (store.holdings.isEmpty()) {
            // The ledger can still hold positions for earlier dates after a sale.
            recoverHistory(run, quoteGeneration, done);
            return;
        }
        refreshing = true;
        quoteStatus = "正在获取行情…";
        notifyListeners();
        int generation = quoteGeneration;
        List<WealthStore.Holding> positions = store.holdings;
        List<String> codes = new ArrayList<>();
        for (WealthStore.Holding h : positions) codes.add(h.code);
        executor.execute(() -> {
            boolean success = false;
            String status = "暂时无法更新 · 显示上次估值";
            try {
                Map<String,QuoteClient.Quote> result = QuoteClient.fetch(codes,
                        () -> run.active() && generation == quoteGeneration && !backup.busy());
                List<WealthStore.Holding> updates = new ArrayList<>();
                for (WealthStore.Holding h : positions) {
                    QuoteClient.Quote q = result.get(h.code);
                    if (q == null) continue;
                    WealthStore.Holding update = new WealthStore.Holding();
                    update.id=h.id; update.name=q.name; update.lastPriceMicros=q.priceMicros;
                    update.previousCloseMicros=q.previousMicros; update.quoteTime=q.time;
                    updates.add(update);
                }
                synchronized (store) {
                    if (run.active() && !backup.busy() && generation == quoteGeneration && positions == store.holdings) {
                        status = "行情保存失败，请重试";
                        int updated = store.applyQuotes(updates);
                        success = updated == positions.size();
                        status = success ? "行情已更新 · 腾讯 / CoinGecko" : "部分持仓未更新 · 保留原估值";
                    }
                }
            } catch (Exception unavailable) {
                // The offline checkpoint was saved independently. History can use prices already on hand.
            }
            final boolean updated = success;
            final String message = status;
            main.post(() -> {
                refreshing = false;
                if (run.active() && generation == quoteGeneration) quoteStatus = message;
                notifyListeners();
                if (!run.active() || generation != quoteGeneration || backup.busy()) {
                    if (run.active()) done.finish(false);
                    resumePendingOpen();
                    return;
                }
                recoverHistory(run, generation, checked -> done.finish(updated && checked));
                resumePendingOpen();
            });
        });
    }

    private boolean online() {
        android.net.ConnectivityManager network = getSystemService(android.net.ConnectivityManager.class);
        return network != null && network.getActiveNetwork() != null;
    }

    private void recoverHistory(BackgroundRun run, int generation, BackgroundRun.Completion done) {
        long elapsed = SystemClock.elapsedRealtime();
        String day = WealthStore.today();
        if (repairing || (day.equals(lastRepairDay) && elapsed - lastRepairAttempt < 3600000L)) {
            done.finish(true);
            return;
        }
        repairing = true;
        executor.execute(() -> {
            int count = 0;
            List<WealthStore.DailySnapshot> before = store.dailySnapshots;
            boolean attempted = false, success = false;
            try {
                if(!run.active() || generation!=quoteGeneration || backup.busy())return;
                HistoryRecovery plan = HistoryRecovery.plan(store);
                if (plan == null) success = true;
                else {
                    // An offline attempt may still prove a weekend from cached closes. It
                    // must never consume the next online attempt after connectivity returns.
                    java.util.function.BooleanSupplier active = () ->
                            run.active() && generation == quoteGeneration && !backup.busy();
                    boolean connected = online();
                    HistoryRecovery.Prices prices = plan.fetch(() -> connected && active.getAsBoolean());
                    if (active.getAsBoolean()) {
                        count = plan.replay(store, prices, active);
                        attempted = connected && active.getAsBoolean();
                        success = count == plan.targetCount();
                    }
                }
            } catch (RuntimeException failure) {
                android.util.Log.w("Gather","Historical valuation could not be saved",failure);
            } finally {
                // History can advance the latest known price without completing a whole day
                // when another security is missing. Publish that valuation as well.
                final boolean changed = before != store.dailySnapshots;
                final boolean checked = attempted, complete = success;
                main.post(() -> {
                    repairing = false;
                    if (checked && generation == quoteGeneration) {
                        lastRepairDay = day;
                        lastRepairAttempt = elapsed;
                    } else lastRepairDay = "";
                    if (changed && generation == quoteGeneration) notifyListeners();
                    if (run.active()) done.finish(complete && generation == quoteGeneration);
                    resumePendingOpen();
                });
            }
        });
    }
    private void notifyListeners(){for(Runnable r:new ArrayList<>(listeners))r.run();}
}
