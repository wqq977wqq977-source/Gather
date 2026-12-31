package com.qianwang.privatewealth;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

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
        newYear(context, app, true);
        newYear(context, app, false);
        weekendSale(context, app);
        check(context.getSystemService(JobScheduler.class).getAllPendingJobs().isEmpty(), "no job mask");
        check(!context.getSharedPreferences("daily",0).contains("success"), "foreground is not a background success");
    }

    private WealthStore.Holding seedClose(WealthStore book, String time) {
        String account = book.addAccount("Synthetic", "securities", 12345).id;
        WealthStore.Holding close = new WealthStore.Holding();
        close.id = book.addHolding(account, "510300", "ETF", 100, 4_000_000).id;
        close.name = "ETF";
        close.quoteTime = time;
        close.lastPriceMicros = 4_100_000;
        book.applyQuotes(Collections.singletonList(close));
        return close;
    }

    private void newYear(Context context, WealthApp app, boolean confirmed) throws Exception {
        TestClock clock = new TestClock();
        clock.instant = Instant.parse("2026-12-31T08:00:00Z");
        WealthStore book = new WealthStore(context, clock);
        WealthStore.Holding close = seedClose(book, "20261231150000");
        clock.instant = Instant.parse("2027-01-04T08:00:00Z");
        if (confirmed) {
            close.quoteTime = "20270104150000";
            close.lastPriceMicros = 4_300_000;
            close.previousCloseMicros = 4_100_000;
            book.applyQuotes(Collections.singletonList(close));
        } // Otherwise only December 31 exists. Opening the app must record January 4 itself.
        check(book.dailySnapshots.size() == (confirmed ? 2 : 1), "no observations during the holiday");
        reopen(context, app, book, 5, screen -> {
            WealthStore saved = new WealthStore(context, clock);
            saved.load();
            check(saved.dailySnapshots.size() == 5, "all five dates persisted across the year boundary");
            for (int i = 1; i <= 3; i++) {
                WealthStore.DailySnapshot day = saved.dailySnapshots.get(i);
                check(day.day.equals("2027-01-0" + i) && day.recoveredAt == clock.millis()
                        && day.positions.get(0).quoteTime.equals("20261231150000")
                        && day.marketFen == 41000 && !day.needsQuoteReview && day.observedMarketChangeFen == 0,
                        "New Year day " + i + " retains the December close");
            }
            WealthStore.DailySnapshot monday = saved.dailySnapshots.get(4);
            check(monday.day.equals("2027-01-04") && monday.recoveredAt == 0, "Monday is observed");
            if (confirmed) {
                check(monday.positions.get(0).quoteTime.equals("20270104150000")
                        && monday.marketFen == 43000 && monday.observedMarketChangeFen == 2000,
                        "the reopening gain belongs to January 4");
            } else {
                check(monday.needsQuoteReview && monday.positions.get(0).quoteTime.equals("20261231150000"),
                        "the cached valuation stays provisional");
            }
            runOnMainSync(() -> verifyCalendar(screen, saved, confirmed));
        });
    }

    private void verifyCalendar(MainActivity screen, WealthStore book, boolean confirmed) {
        LocalDate monday = LocalDate.of(2027, 1, 4);
        // Select the fixture month without changing the emulator's clock.
        try {
            Method open = MainActivity.class.getDeclaredMethod("openCalendarDay", LocalDate.class);
            open.setAccessible(true);
            open.invoke(screen, monday);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        View root = screen.getWindow().getDecorView();
        for (String mode : new String[]{"金额", "涨跌幅"}) {
            find(root, mode).performClick();
            View cell = find(root, "2027-01-04，");
            check(find(cell, confirmed ? (mode.equals("金额") ? "+20" : "+3.75%") : "待核对") != null,
                    "Monday calendar " + mode + " with close=" + confirmed);
        }
        find(root, "2027-01-01，").performClick();
        check(find(root, "较前日 · 已补记") != null, "tap New Year's Day for the restored record");
        SketchStyle style = new SketchStyle(screen);
        DailyBarsView bars = new DailyBarsView(screen, style, new DisplayMoney(false, ""), book.dailySnapshots,
                4, monday, null, style.green, style.red);
        check(bars.level() == 3 && bars.rising() == (confirmed ? 1 : 0)
                && bars.getContentDescription().toString().contains(confirmed ? "+20.00" : "估值待核对"),
                "only verified days count in the daily bars");
        find(root, "总览").performClick();
        check((find(root, "估值待核对") != null) == !confirmed, "overview identifies unresolved quotes");
        View movement = find(root, "行情变动合计");
        check(find((View)movement.getParent(), confirmed ? "+20.00" : "—") != null,
                "no zero market change for a stale quote");
        find(root, "统计").performClick();
        find(root, "全部").performClick();
        View amount = find(root, "期间资产变化");
        View percent = find(root, "变化幅度");
        check(find((View)amount.getParent(), confirmed ? "+20.00" : "—") != null
                && find((View)percent.getParent(), confirmed ? "+3.75%" : "—") != null,
                "range endpoints need a price for both amount and percentage");
        find(root, "日历").performClick();
    }

    private static View find(View view, String label) {
        if (view instanceof TextView && label.contentEquals(((TextView)view).getText())) return view;
        if (String.valueOf(view.getContentDescription()).startsWith(label)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = find(group.getChildAt(i), label);
                if (match != null) return match;
            }
        }
        return null;
    }

    private void weekendSale(Context context, WealthApp app) throws Exception {
        TestClock clock = new TestClock();
        WealthStore book = new WealthStore(context, clock);
        WealthStore.Holding close = seedClose(book, "20261211150000");
        clock.instant = Instant.parse("2026-12-14T08:00:00Z");
        book.deleteHolding(close.id); // Friday's close and Monday's sale are the only observations.
        check(book.dailySnapshots.size() == 2 && book.holdings.isEmpty(), "no background observations");
        reopen(context, app, book, 4, screen -> verifyWeekend(context, clock));
    }

    private void reopen(Context context, WealthApp app, WealthStore book, int expectedDays, Consumer<MainActivity> verify)
            throws Exception {
        int initialDays = book.dailySnapshots.size();
        String before = book.exportJson();
        runOnMainSync(() -> app.store = book);
        CountDownLatch cold = observe(app, book, expectedDays);
        MainActivity screen = (MainActivity)startActivitySync(new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        check(cold.await(6, TimeUnit.SECONDS), "launch must restore the missing days by itself");
        waitForIdleSync();
        verify.accept(screen);

        // Simulate the same missing history becoming available during an absence. A warm
        // resume must bypass the normal hourly history throttle without any manual action.
        runOnMainSync(() -> callActivityOnPause(screen));
        book.importJson(before);
        check(book.dailySnapshots.size() == initialDays, "gap present before warm resume");
        CountDownLatch warm = observe(app, book, expectedDays);
        runOnMainSync(() -> callActivityOnResume(screen));
        check(warm.await(6, TimeUnit.SECONDS), "warm resume must retry immediately");
        waitForIdleSync();
        verify.accept(screen);
        runOnMainSync(screen::finish);
        waitForIdleSync();
    }

    private CountDownLatch observe(WealthApp app, WealthStore book, int expectedDays) {
        CountDownLatch done = new CountDownLatch(1);
        runOnMainSync(() -> app.listeners.add(new Runnable() {
            @Override public void run() {
                if (book.dailySnapshots.size() != expectedDays) return;
                app.listeners.remove(this);
                done.countDown();
            }
        }));
        return done;
    }

    private void verifyWeekend(Context context, Clock clock) {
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
