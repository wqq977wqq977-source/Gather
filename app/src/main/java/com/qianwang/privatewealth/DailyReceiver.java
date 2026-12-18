package com.qianwang.privatewealth;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** A short offline checkpoint, including when the OS has lost the non-persistent alarm. */
public final class DailyReceiver extends BroadcastReceiver {
    static final String EVENING = "com.qianwang.privatewealth.EVENING";

    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!EVENING.equals(action) && !Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action) && !Intent.ACTION_TIME_CHANGED.equals(action)) return;
        WealthApp app = (WealthApp)context.getApplicationContext();
        // Re-arm before doing any IO, including on a busy or temporarily unwritable ledger.
        app.ensureBackgroundJobs();
        PendingResult pending = goAsync();
        app.saveBackgroundDay(new BackgroundRun(), success -> pending.finish());
    }
}
