package com.qianwang.privatewealth;

import android.content.Context;
import android.content.ContextWrapper;
import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** A read-only, in-memory example portfolio shared by all five native layouts. */
final class PreviewLedger {
    private PreviewLedger() {}
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    static WealthStore create(Context context) {
        WealthStore demo = new WealthStore(new ContextWrapper(context) {
            @Override public File getFilesDir() { return new File(getCacheDir(), "design-preview"); }
        });
        LocalDate today = LocalDate.parse(WealthStore.today());
        account(demo, "bank", "招商银行", 48220000);
        account(demo, "securities", "中信证券", 6010036);
        account(demo, "crypto", "数字资产", 0);
        position(demo, "sh510300", "沪深300 ETF", 100000, 3770000);
        position(demo, "sz159915", "创业板 ETF", 30000, 6110000);
        position(demo, "crypto:bitcoin", "比特币", 0, 450000000000L);
        long cash = demo.totalCash();
        List<WealthStore.DailySnapshot> days = new ArrayList<>();
        for (int i=89;i>=0;i--) {
            LocalDate day = today.minusDays(i);
            LocalDate close = WealthStore.stockDay(day);
            int ago = (int)ChronoUnit.DAYS.between(close, WealthStore.stockDay(today));
            WealthStore.DailySnapshot snapshot = new WealthStore.DailySnapshot();
            snapshot.day = day.toString();
            snapshot.cashFen = cash;
            snapshot.recordedAt = i == 0 ? System.currentTimeMillis()
                    : day.plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli()-1;
            if (i == 6) snapshot.recoveredAt = System.currentTimeMillis();
            snapshot.oldestQuoteTime = close.format(DateTimeFormatter.BASIC_ISO_DATE) + "150000";
            snapshot.sourcesKnown = true;
            snapshot.positions = new ArrayList<>();
            for (int j=0;j<demo.holdings.size();j++) {
                WealthStore.Holding h = demo.holdings.get(j);
                boolean crypto=WealthStore.isCrypto(h);
                h.lastPriceMicros = price(j, crypto ? i : ago);
                h.previousCloseMicros = price(j, crypto ? i+1 :
                        (int)ChronoUnit.DAYS.between(WealthStore.stockDay(close.minusDays(1)), WealthStore.stockDay(today)));
                h.quoteTime = crypto ? day.format(DateTimeFormatter.BASIC_ISO_DATE)+"225900" : snapshot.oldestQuoteTime;
                snapshot.marketFen += WealthStore.holdingValue(h);
                snapshot.costFen += WealthStore.holdingCost(h);
                snapshot.positions.add(WealthStore.copyHolding(h));
            }
            days.add(snapshot);
        }
        demo.dailySnapshots=days;
        return demo;
    }

    private static void account(WealthStore demo, String kind, String name, long cash) {
        WealthStore.Account a = new WealthStore.Account();
        a.id="sample-"+kind; a.kind=kind; a.name=name; a.cashFen=cash;
        demo.accounts.add(a);
    }

    private static void position(WealthStore demo, String code, String name, int shares, long cost) {
        WealthStore.Holding h = new WealthStore.Holding();
        h.accountId=shares==0?"sample-crypto":"sample-securities";
        h.code=code; h.id="sample-"+code.replace(':','-'); h.name=name; h.costPriceMicros=cost;
        if(shares==0){h.assetType="crypto";h.quantityDecimal="0.25";}
        else h.quantity=shares;
        demo.holdings.add(h);
    }

    // The last two illustrative closes match the design examples. Earlier prices
    // form a deterministic series, with the last equity close carried on rest days.
    private static long price(int index, int age) {
        long latest = index==0 ? 4069000 : index==1 ? 6240000 : 600032000000L;
        if(age==0)return latest;
        if(age==1)return index==0 ? 4071000 : index==1 ? 6100000 : 601952000000L;
        double factor=1-age*(index==1?.0025:.00145)+.019*Math.sin(.77*age+index)
                +.023*Math.cos(.44*age+index)+.011*Math.sin(2.1*age)-.037*Math.exp(-Math.pow(age-23,2)/30);
        int step=index==2?1000000:1000;
        return Math.round(latest*factor/step)*step;
    }
}
