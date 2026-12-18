package com.qianwang.privatewealth;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** A cash ledger updated while the existing calendar has no active listener. */
public final class BackgroundResumeInstrumentation extends Instrumentation {
    private int checks;
    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }
    @Override public void onStart() {
        Bundle report = new Bundle();
        try {
            test();
            report.putString("stream", "PASS " + checks + " background resume assertions\n");
            finish(Activity.RESULT_OK, report);
        } catch (Throwable failure) {
            report.putString("stream", "FAIL " + android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, report);
        }
    }
    private void test() throws Exception {
        check(getTargetContext().getPackageName().endsWith(".backgroundqa"), "isolated QA package");
        WealthApp app = (WealthApp)getTargetContext().getApplicationContext();
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        LocalDate today = LocalDate.parse(WealthStore.today());
        TestClock clock = new TestClock();
        clock.instant = today.minusDays(1).atTime(12, 0).atZone(zone).toInstant();
        WealthStore previous = new WealthStore(getTargetContext(), clock);
        previous.addAccount("Synthetic QA", "bank", 12345);
        runOnMainSync(() -> app.store = previous);
        MainActivity screen = (MainActivity)startActivitySync(new Intent(getTargetContext(), MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();
        idleRefresh(app);
        View root = (View)field(screen, "root").get(screen);
        check(cell(root, today).getContentDescription().toString().contains("无记录"), "calendar initially has no new day");
        runOnMainSync(() -> callActivityOnPause(screen));
        check(app.listeners.isEmpty(), "no foreground listener during job");
        // Simulate a default calendar retained across the month boundary.
        field(screen,"calendarMonth").set(screen,YearMonth.from(today).minusMonths(1));
        clock.instant = Instant.now();
        check(previous.recordToday(), "background observation committed");
        check(!previous.recordToday(), "resume observation is a no-op");
        runOnMainSync(() -> callActivityOnResume(screen));
        waitForIdleSync();
        check(cell(root, today).getContentDescription().toString().contains("资产变化"), "today is still missing after a successful background save");
        check(root == field(screen, "root").get(screen), "resume preserves the screen");
        check(YearMonth.from(today).equals(field(screen,"calendarMonth").get(screen)), "default selection follows the new month");
        check(today.toString().equals(field(screen,"calendarSelected").get(screen)), "new day selected");
        View current = cell(root,today);
        runOnMainSync(() -> app.saveBackgroundDay(new BackgroundRun(), ignored -> {}));
        idleRefresh(app);
        check(current==cell(root,today), "unchanged observation keeps existing calendar views");
        LocalDate chosen = today.withDayOfMonth(today.getDayOfMonth()==1 ? 2 : 1);
        runOnMainSync(() -> cell(root,chosen).performClick());
        runOnMainSync(() -> callActivityOnPause(screen));
        previous.load(); // New published list with the same dates.
        runOnMainSync(() -> callActivityOnResume(screen));
        idleRefresh(app);
        check(chosen.toString().equals(field(screen,"calendarSelected").get(screen)), "manual selection survives a resume with new data");
        runOnMainSync(screen::finish);
    }
    private void idleRefresh(WealthApp app) throws Exception {
        CountDownLatch idle = new CountDownLatch(1);
        runOnMainSync(() -> app.refresh(ok -> idle.countDown()));
        check(idle.await(5,TimeUnit.SECONDS), "foreground refresh finished");
        waitForIdleSync();
    }
    private static final class TestClock extends Clock {
        volatile Instant instant;
        @Override public ZoneId getZone() { return ZoneId.of("Asia/Shanghai"); }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant, zone); }
        @Override public Instant instant() { return instant; }
    }
    private static Field field(Object object, String name) throws Exception {
        Field f = object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    private static View cell(View view, LocalDate date) {
        if (String.valueOf(view.getContentDescription()).startsWith(date + "，")) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = cell(group.getChildAt(i), date);
                if (match != null) return match;
            }
        }
        return null;
    }
}
