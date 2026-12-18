package com.qianwang.privatewealth;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Only Activity.onResume can trigger this recovery. No services, internet or manual refresh. */
public final class ReopenInstrumentation extends Instrumentation {
    private int checks;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            test();
            result.putString("stream", "PASS " + checks + " foreground-only replay assertions\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAIL " + android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void check(boolean success, String reason) {
        if (!success) throw new AssertionError(reason);
        checks++;
    }

    private void test() throws Exception {
        Context context = getTargetContext();
        check(context.getPackageName().equals("com.qianwang.privatewealth.selftest.reopenqa"), "isolated ledger");
        check(context.checkSelfPermission(android.Manifest.permission.INTERNET) == PackageManager.PERMISSION_DENIED,
                "offline fixture cannot query a live service");
        WealthApp app = (WealthApp)context.getApplicationContext();
        TestClock clock = new TestClock();
        WealthStore book = new WealthStore(context, clock);
        String account = book.addAccount("Synthetic", "securities", 12345).id;
        WealthStore.Holding close = new WealthStore.Holding();
        close.id = book.addHolding(account, "510300", "ETF", 100, 4_000_000).id;
        close.name = "ETF";
        close.quoteTime = "20261211150000";
        close.lastPriceMicros = 4_100_000;
        book.applyQuotes(Collections.singletonList(close));
        clock.instant = Instant.parse("2026-12-14T08:00:00Z");
        book.deleteHolding(close.id); // Friday's close and Monday's sale are the only observations.
        check(book.dailySnapshots.size() == 2 && book.holdings.isEmpty(), "no background observations");
        String before = book.exportJson();
        runOnMainSync(() -> app.store = book);
        CountDownLatch cold = observe(app, book);
        MainActivity screen = (MainActivity)startActivitySync(new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        check(cold.await(6, TimeUnit.SECONDS), "launch must restore the missing weekend by itself");
        waitForIdleSync();
        verify(context, clock);

        // Simulate the same missing history becoming available during an absence. A warm
        // resume must bypass the normal hourly history throttle without any manual action.
        runOnMainSync(() -> callActivityOnPause(screen));
        book.importJson(before);
        check(book.dailySnapshots.size() == 2, "gap present before warm resume");
        CountDownLatch warm = observe(app, book);
        runOnMainSync(() -> callActivityOnResume(screen));
        check(warm.await(6, TimeUnit.SECONDS), "warm resume must retry immediately");
        waitForIdleSync();
        verify(context, clock);
        check(context.getSystemService(JobScheduler.class).getAllPendingJobs().isEmpty(), "no job mask");
        check(!context.getSharedPreferences("daily",0).contains("success"), "foreground is not a background success");
        runOnMainSync(screen::finish);
    }

    private CountDownLatch observe(WealthApp app, WealthStore book) {
        CountDownLatch done = new CountDownLatch(1);
        runOnMainSync(() -> app.listeners.add(new Runnable() {
            @Override public void run() {
                if (book.dailySnapshots.size() != 4) return;
                app.listeners.remove(this);
                done.countDown();
            }
        }));
        return done;
    }

    private void verify(Context context, Clock clock) {
        WealthStore saved = new WealthStore(context, clock);
        saved.load();
        check(saved.dailySnapshots.size() == 4 && saved.holdings.isEmpty(), "recovered file keeps sale");
        for (int i = 1; i <= 2; i++) {
            WealthStore.DailySnapshot day = saved.dailySnapshots.get(i);
            check(day.day.equals("2026-12-" + (11 + i)) && day.recoveredAt == clock.millis(), "correct date");
            check(day.marketFen == 41000 && day.cashFen == 12345 && day.observedMarketChangeFen == 0,
                    "closed market uses the stored Friday price");
            check(day.positions.size() == 1 && day.positions.get(0).quantity == 100
                    && day.positions.get(0).quoteTime.equals("20261211150000"), "per-position evidence");
        }
        WealthStore.DailySnapshot monday = saved.dailySnapshots.get(3);
        check(monday.marketFen == 0 && monday.holdingAdjustmentFen == -41000
                && WealthStore.unclassifiedChangeFen(saved.dailySnapshots.get(2), monday) == 0, "sale stays on Monday");
    }

    private static final class TestClock extends Clock {
        Instant instant = Instant.parse("2026-12-11T08:00:00Z");
        @Override public ZoneId getZone() { return ZoneId.of("Asia/Shanghai"); }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant, zone); }
        @Override public Instant instant() { return instant; }
    }
}
