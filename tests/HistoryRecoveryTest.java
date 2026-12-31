package com.qianwang.privatewealth;

import android.content.ContextWrapper;
import com.qianwang.privatewealth.HistoryRecovery.Price;
import com.qianwang.privatewealth.HistoryRecovery.Prices;
import com.qianwang.privatewealth.WealthStore.DailySnapshot;
import com.qianwang.privatewealth.WealthStore.Holding;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.json.JSONArray;
import org.json.JSONObject;

/** Reproducible missed-job, offline valuation and migration checks. No network or personal data. */
public final class HistoryRecoveryTest {
    private static final String ETF = "sh510300", BTC = "crypto:bitcoin";
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("gather-missed-days-");
        try {
            stockGap(root.resolve("stock"));
            reopenWithHistoryOnly(root.resolve("history-only"));
            lateCoinSample(root.resolve("late-coin"));
            cashBeforePurchase(root.resolve("before-purchase"));
            exchangeHolidays(root.resolve("holiday"));
            newYearRecovery(root.resolve("new-year"));
            newYearObservation(root.resolve("new-year-observation"));
            newYearMixed(root.resolve("new-year-mixed"));
            exchangeCalendar2027();
            offlineDays(root.resolve("offline"));
            partialCorrection(root.resolve("one-delayed-close"));
            firstFriday(root.resolve("first-friday"));
            changedPositions(root.resolve("changed-positions"));
            mixedWeekend(root.resolve("mixed"));
            incomplete(root.resolve("partial"));
            guards(root.resolve("guards"));
            cashLimit(root.resolve("cash"));
            parsers();
            System.out.println("PASS " + checks + " missed-day and quote recovery assertions");
        } finally {
            try (Stream<Path> paths = Files.walk(root)) {
                for (Path path : (Iterable<Path>)paths.sorted(Comparator.reverseOrder())::iterator) Files.delete(path);
            }
        }
    }

    private static void stockGap(Path path) throws Exception {
        Ledger f = new Ledger(path);
        f.buy();
        // An existing 0.9.7 ledger last seen Thursday, then opened by a service on Monday.
        JSONObject v6 = new JSONObject(f.store.exportJson()).put("version", 6);
        f.store.importJson(v6.toString());
        f.at(14);
        f.store.load();
        f.store.recordToday();
        f.store.recordIncome(f.bank, 12345, "奖金", "");
        f.quote(f.stock, "20261214150000", 4_060_000);
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        check(plan != null && plan.first.equals(date(11)), "Friday is the first missed date");
        Prices prices = new Prices();
        prices.add(ETF, new Price("20261211150000", 4_100_000));
        byte[] bytes = Files.readAllBytes(path.resolve("wealth-v1.json"));
        int[] remaining = {plan.targetCount() + 1};
        check(plan.apply(f.store, prices, () -> remaining[0]-- > 0) == 0, "job stopped just before commit");
        check(f.store.dailySnapshots.size() == 2 && Arrays.equals(bytes, Files.readAllBytes(path.resolve("wealth-v1.json"))),
                "interrupted calculation changes neither the UI nor the file");
        Path blocked = Files.createDirectory(path.resolve("wealth-v1.json.new"));
        try {
            plan.apply(f.store, prices);
            throw new AssertionError("expected an atomic write error");
        } catch (IllegalStateException expected) {
            check(f.store.dailySnapshots.size() == 2, "failed repair leaves today's save intact");
            check(Arrays.equals(bytes, Files.readAllBytes(path.resolve("wealth-v1.json"))), "disk bytes preserved");
        } finally { Files.delete(blocked); }
        check(plan.apply(f.store, prices) == 3, "Friday and the weekend are restored together");
        check(plan.apply(f.store, prices) == 0, "results cannot be committed twice");
        check(HistoryRecovery.plan(f.store) == null, "no further historical requests");
        check(!f.store.recordToday(), "repeat snapshot is a no-op");
        List<DailySnapshot> stable = f.store.dailySnapshots;
        f.quote(f.stock, "20261214150000", 4_060_000);
        check(stable == f.store.dailySnapshots, "identical quote does not replace UI data");
        f.store.load();
        check(f.store.dailySnapshots.size() == 5, "all days survive service restart");
        for (int i=1; i<=3; i++) {
            DailySnapshot d = f.day(i);
            check(d.recoveredAt == f.millis() && d.recordedAt < d.recoveredAt, "real repair time retained");
            check(d.cashFen == 100000 && d.incomeFen == 0, "no Monday income copied backwards");
            check(d.marketFen == 41000 && d.observedMarketChangeFen == (i==1 ? 1000 : 0), "one Friday move");
            check(WealthStore.unclassifiedChangeFen(f.day(i-1),d) == 0, "no unclassified movement");
        }
        DailySnapshot monday = f.day(4);
        check(monday.recoveredAt == 0 && monday.incomeFen == 12345 && monday.cashFen == 112345, "actual Monday cash kept");
        check(monday.observedMarketChangeFen == -400, "only Monday movement remains");
        check(monday.totalFen() == f.store.totalAssets(), "current holdings unchanged");
        AssetCalendar.Month month = AssetCalendar.build(f.store.dailySnapshots,YearMonth.of(2026,12));
        check(month.rising==2 && month.falling==0 && month.flat==2 && month.gaps==0, "calendar includes Monday income, not just price returns");
        check(month.delta()==12945, "monthly change is conserved");
        String backup = f.store.exportJson();
        check(new JSONObject(backup).getInt("version")==7, "upgraded format");
        f.store.importJson(backup);
        check(f.day(1).recoveredAt==f.millis(), "backup round trip");
        for (String key : new String[]{"recoveredAt", "recordedAt", "incomeFen", "needsQuoteReview", "sourcesKnown"}) {
            JSONObject bad = new JSONObject(backup);
            JSONObject day = bad.getJSONArray("dailySnapshots").getJSONObject(1);
            if (key.equals("sourcesKnown")) day.put(key, false);
            else if (key.equals("needsQuoteReview")) day.put(key, true);
            else if (key.equals("recordedAt")) day.put(key,day.getLong("recordedAt")-1);
            else day.put(key,1);
            try { f.store.importJson(bad.toString()); throw new AssertionError("unsafe " + key); }
            catch (IllegalArgumentException expected) { check(f.day(1).recoveredAt==f.millis(), "reject invalid " + key); }
        }
        f.at(11);
        check(f.store.hasFutureDay() && !f.store.recordToday(), "clock rollback does not overwrite a recovered day");
        check(f.store.applyQuotes(Collections.singletonList(f.price(f.stock, "20261214150100", 5_000_000)))==0,
                "future ledger protected from automatic prices");
        check(f.day(1).recoveredAt>0 && f.store.totalAssets()==monday.totalFen(), "rollback leaves evidence intact");
    }

    private static void reopenWithHistoryOnly(Path path) throws Exception {
        Ledger f = new Ledger(path);
        f.buy();
        f.at(14);
        f.store.recordToday();
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        Prices prices = new Prices();
        prices.add(ETF, new Price("20261211150000", 4_100_000));
        check(plan.replay(f.store,prices,() -> false)==0 && f.store.totalMarketValue()==40000,
                "stopped replay never promotes a close");
        check(plan.replay(f.store,prices,() -> true)==3, "history alone can recover Friday through Sunday");
        f.store.load();
        check(f.store.dailySnapshots.size()==5 && f.day(4).marketFen==41000
                && f.day(4).needsQuoteReview, "Monday keeps the latest identified price while live quotes are unavailable");
        check(f.store.holdings.get(0).quoteTime.equals("20261211150000") && f.day(4).observedMarketChangeFen==0,
                "the Friday move is not counted on Monday");
        check(f.day(1).observedMarketChangeFen==1000 && HistoryRecovery.plan(f.store)==null,
                "reopening cannot double count a recovered price");
        f.quote(f.stock,"20261214150000",4_070_000);
        check(f.day(4).observedMarketChangeFen==-300 && !f.day(4).needsQuoteReview, "live price resumes from last close");

        Ledger partial = new Ledger(path.resolve("partial"));
        partial.buy();
        partial.at(15);
        partial.store.recordToday();
        check(HistoryRecovery.plan(partial.store).replay(partial.store,prices,() -> true)==3,
                "history can repair Friday even if Monday is unavailable");
        check(partial.day(4).day.equals("2026-12-15") && partial.day(4).needsQuoteReview
                && partial.day(4).positions.get(0).quoteTime.equals("20261211150000"),
                "missing weekday stays blank and Tuesday shows the true quote date");
        prices.add(ETF, new Price("20261214150000", 4_050_000));
        check(HistoryRecovery.plan(partial.store).replay(partial.store,prices,() -> true)==1,
                "later re-open fills only the missing weekday");
        check(partial.day(4).observedMarketChangeFen==-500 && partial.day(5).observedMarketChangeFen==0,
                "retried day owns its change");
    }

    private static void lateCoinSample(Path path) throws Exception {
        Ledger f = new Ledger(path);
        String wallet = f.store.addAccount("Wallet","crypto",0).id;
        String coin = f.store.addCryptoHolding(wallet,BTC,"0.025",400_000_000_000L).id;
        f.quote(coin,"20261210120000",400_000_000_000L);
        f.at(11);
        f.quote(coin,"20261211230000",403_000_000_000L);
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        check(plan!=null && f.day(0).needsQuoteReview, "daytime crypto observation is provisional");
        Prices prices = new Prices();
        prices.add(BTC, new Price("20261210231100",401_000_000_000L));
        check(plan.replay(f.store,prices,() -> true)==1, "use a late sample to correct the retained daytime quote");
        check(f.day(0).positions.get(0).quoteTime.equals("20261210231100") && !f.day(0).needsQuoteReview
                && f.day(1).observedMarketChangeFen==5000, "crypto change uses the corrected evening basis");
        check(HistoryRecovery.plan(f.store)==null, "late samples do not cause repeat requests");
    }

    private static void cashBeforePurchase(Path path) throws Exception {
        Ledger f = new Ledger(path);
        f.at(14);
        f.broker = f.store.addAccount("Broker","securities",0).id;
        f.stock = f.store.addHolding(f.broker,ETF,"Fund",100,4_000_000).id;
        f.quote(f.stock,"20261214150000",4_060_000);
        check(f.store.recordToday() && f.store.dailySnapshots.size()==5, "cash gap before the first purchase is recoverable");
        check(f.day(3).positions.isEmpty() && f.day(3).totalFen()==100000 && f.day(3).recoveredAt!=0,
                "a later purchase cannot leak into earlier days");
        check(f.day(4).holdingAdjustmentFen==40000 && f.day(4).observedMarketChangeFen==600
                && WealthStore.unclassifiedChangeFen(f.day(3),f.day(4))==0, "purchase and quote remain on Monday");
    }

    private static void exchangeHolidays(Path path) throws Exception {
        for (String pair : new String[]{"2026-01-04/2025-12-31","2026-02-23/2026-02-13","2026-04-06/2026-04-03",
                "2026-05-05/2026-04-30","2026-06-21/2026-06-18","2026-09-27/2026-09-24","2026-10-07/2026-09-30"}) {
            LocalDate last = LocalDate.parse(pair.substring(0,10)), close = LocalDate.parse(pair.substring(11));
            check(WealthStore.stockDay(last).equals(close), "verified exchange closure " + last);
            check(WealthStore.stockDay(last.plusDays(1)).equals(last.plusDays(1)), "reopening needs its own price " + last);
        }
        Ledger f = new Ledger(path);
        // Build a fresh, synthetic September book on which the last observed date is the 30th.
        f.instant = Instant.parse("2026-09-30T08:00:00Z");
        f.store.importJson(new JSONObject(f.store.exportJson()).put("dailySnapshots",new JSONArray()).toString());
        f.broker = f.store.addAccount("Broker","securities",0).id;
        f.stock = f.store.addHolding(f.broker,ETF,"Fund",100,4_000_000).id;
        f.quote(f.stock,"20260930150000",4_090_000);
        f.instant = Instant.parse("2026-10-08T08:00:00Z");
        f.quote(f.stock,"20261008150000",4_100_000);
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        Prices prices = plan.fetch(() -> false);
        check(!plan.needsPrices(prices, ETF) && plan.replay(f.store,prices,() -> true)==7,
                "all seven closed days are recoverable from an offline September close");
        f.store.load();
        check(f.day(7).positions.get(0).quoteTime.equals("20260930150000") && f.day(7).marketFen==40900,
                "retain the September quote date across the month boundary");
        check(f.day(8).observedMarketChangeFen==100 && HistoryRecovery.plan(f.store)==null,
                "only October 8 owns its market move");
    }

    private static Ledger yearEndLedger(Path path) throws Exception {
        Ledger f = new Ledger(path, 31);
        f.broker = f.store.addAccount("Broker", "securities", 0).id;
        f.stock = f.store.addHolding(f.broker, ETF, "Fund", 100, 4_000_000).id;
        f.quote(f.stock, "20261231150000", 4_100_000);
        return f;
    }

    private static void newYearRecovery(Path path) throws Exception {
        Ledger f = yearEndLedger(path);
        f.instant = Instant.parse("2027-01-05T08:00:00Z");
        f.quote(f.stock, "20270105150000", 4_050_000);

        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        Prices prices = plan.fetch(() -> false);
        check(plan.replay(f.store, prices, () -> true) == 3,
                "the December 31 close alone must recover January 1-3, never January 4");
        f.store.load();
        YearMonth january = YearMonth.of(2027, 1);
        for (int d = 1; d <= 3; d++) {
            DailySnapshot day = f.day(d);
            check(day.day.equals(january.atDay(d).toString()) && day.recoveredAt == f.millis()
                    && !day.needsQuoteReview && day.marketFen == 41000 && day.observedMarketChangeFen == 0
                    && day.positions.get(0).quoteTime.equals("20261231150000"), "New Year closure day " + d);
        }
        AssetCalendar.Month month = AssetCalendar.build(f.store.dailySnapshots, january);
        check(month.days.get(3).current == null && month.days.get(4).gap() && month.flat == 3,
                "missing Monday is neither a flat day nor a one-day return on Tuesday");
        HistoryRecovery retry = HistoryRecovery.plan(f.store);
        check(retry.targetCount() == 1 && retry.needsPrices(prices, ETF), "retry only the missing session");
        JSONArray rows = new JSONArray()
                .put(new JSONArray(Arrays.asList("2027-01-01", "4", "4.9", "5", "3")))
                .put(new JSONArray(Arrays.asList("2027-01-04", "4", "4.3", "5", "3")));
        JSONObject data = new JSONObject().put(ETF, new JSONObject().put("day", rows));
        HistoryRecovery.parseStocks(new JSONObject().put("code", 0).put("data", data).toString(),
                ETF, date(31), january.atDay(5), prices);
        check(prices.latestBefore(ETF, january.atDay(4)).time.equals("20261231150000"),
                "ignore a spurious holiday bar");
        check(retry.replay(f.store, prices, () -> true) == 1, "restore Monday when its own close arrives");
        f.store.load();
        check(f.day(4).positions.get(0).quoteTime.equals("20270104150000") && f.day(4).marketFen == 43000
                && f.day(4).observedMarketChangeFen == 2000 && f.day(5).observedMarketChangeFen == -2500
                && HistoryRecovery.plan(f.store) == null, "each open session owns its move");

        month = AssetCalendar.build(f.store.dailySnapshots, january);
        check(month.startsAtBoundary() && month.flat == 3 && month.rising == 1 && month.falling == 1
                && month.gaps == 0 && month.delta() == -500, "calendar reconciles to the December baseline");
    }

    private static void newYearObservation(Path path) throws Exception {
        Ledger f = yearEndLedger(path);
        f.instant = Instant.parse("2027-01-01T08:00:00Z");
        f.store.recordIncome(f.bank, 12345, "奖金", "");
        check(!f.day(1).needsQuoteReview, "December close is current on New Year's Day");
        long recorded = f.day(1).recordedAt;
        // v0.9.11 marked an observed holiday with a valid December close as stale.
        JSONObject legacy = new JSONObject(f.store.exportJson());
        legacy.getJSONArray("dailySnapshots").getJSONObject(1).put("needsQuoteReview", true);
        f.store.importJson(legacy.toString());
        f.instant = Instant.parse("2027-01-04T08:00:00Z");
        f.store.recordToday();
        check(f.day(2).needsQuoteReview, "the cached price cannot confirm the reopening session");
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        check(plan.replay(f.store, plan.fetch(() -> false), () -> true) == 3,
                "correct an old observation and fill the two missing days offline");
        f.store.load();
        check(!f.day(1).needsQuoteReview && f.day(1).recordedAt == recorded && f.day(1).recoveredAt == 0
                && f.day(1).quoteCorrectedAt == f.millis() && f.day(1).incomeFen == 12345
                && f.day(3).cashFen == 112345, "keep original holiday income and observation time");
        check(f.day(4).needsQuoteReview && f.day(4).recoveredAt == 0,
                "an unconfirmed January 4 observation stays provisional");
        YearMonth january = YearMonth.of(2027, 1);
        AssetCalendar.Month month = AssetCalendar.build(f.store.dailySnapshots, january);
        check(month.pending() && !month.comparable() && month.days.get(3).pending
                && !month.days.get(3).comparable() && month.flat == 2 && month.rising == 1,
                "an offline observation with no reopening price is not a flat session");
        f.instant = Instant.parse("2027-01-05T08:00:00Z");
        f.quote(f.stock, "20270105150000", 4_300_000);
        month = AssetCalendar.build(f.store.dailySnapshots, january);
        check(!month.days.get(4).comparable() && month.comparable() && month.delta() == 14345,
                "do not report two sessions as a one-day gain against an unconfirmed price");
        Prices monday = new Prices();
        monday.add(ETF, new Price("20270104150000", 4_100_000));
        check(HistoryRecovery.plan(f.store).apply(f.store, monday) == 1, "replace the stale observation");
        month = AssetCalendar.build(f.store.dailySnapshots, january);
        check(month.flat == 3 && month.rising == 2 && month.days.get(4).delta() == 2000,
                "a confirmed unchanged close is flat and the next day owns its gain");

        Ledger intraday = yearEndLedger(path.resolve("intraday"));
        LocalDate mondayDate = january.atDay(4);
        intraday.instant = mondayDate.atTime(14, 0).atZone(intraday.getZone()).toInstant();
        intraday.store.recordToday();
        check(intraday.day(1).missingStockQuote(mondayDate.atTime(14, 0)), "no stale quote during trading");
        intraday.quote(intraday.stock, "20270104140000", 4_200_000);
        check(!intraday.day(1).missingStockQuote(mondayDate.atTime(14, 59))
                && intraday.day(1).missingStockQuote(mondayDate.atTime(15, 0)),
                "a same-session quote can show intraday movement but cannot replace the close");
    }

    private static void newYearMixed(Path path) throws Exception {
        Ledger f = yearEndLedger(path);
        String wallet = f.store.addAccount("Wallet", "crypto", 0).id;
        String coin = f.store.addCryptoHolding(wallet, BTC, "0.025", 400_000_000_000L).id;
        f.quote(coin, "20261231230000", 400_000_000_000L);
        f.instant = Instant.parse("2027-01-03T15:30:00Z");
        f.quote(coin, "20270103230000", 403_000_000_000L);
        check(!f.day(1).needsQuoteReview, "December stock close and January 3 crypto are both current");
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        Prices prices = plan.fetch(() -> false);
        check(!plan.needsPrices(prices, ETF) && plan.needsPrices(prices, BTC) && plan.apply(f.store, prices) == 0,
                "the stock holiday cannot carry forward a crypto quote");
        prices.add(BTC, new Price("20270101230000", 401_000_000_000L));
        check(plan.apply(f.store, prices) == 1 && f.day(2).day.equals("2027-01-03"),
                "January 2 still needs a separate crypto quote");
        prices.add(BTC, new Price("20270102230000", 402_000_000_000L));
        check(HistoryRecovery.plan(f.store).apply(f.store, prices) == 1, "complete the mixed portfolio");
        f.store.load();
        for (int d = 1; d <= 3; d++) {
            check(f.day(d).positions.get(0).quoteTime.equals("20261231150000")
                    && f.day(d).positions.get(1).quoteTime.equals("2027010" + d + "230000")
                    && f.day(d).observedMarketChangeFen == 2500, "only crypto moved on January " + d);
        }
    }

    private static void exchangeCalendar2027() {
        // Weekday closures from the exchange notices, independent of the production date ranges.
        List<String> closedWeekdays = Arrays.asList("01-01", "02-05", "02-08", "02-09", "02-10", "02-11",
                "02-12", "04-05", "05-03", "05-04", "05-05", "06-09", "09-15",
                "10-01", "10-04", "10-05", "10-06", "10-07");
        LocalDate lastClose = date(31);
        check(WealthStore.stockDay(lastClose).equals(lastClose), "December 31 is a trading day");
        for (LocalDate day = lastClose.plusDays(1); day.getYear() == 2027; day = day.plusDays(1)) {
            if (day.getDayOfWeek().getValue() <= 5 && !closedWeekdays.contains(day.toString().substring(5))) {
                lastClose = day;
            }
            check(WealthStore.stockDay(day).equals(lastClose), "expected " + lastClose + " close for " + day);
        }
    }

    private static void offlineDays(Path path) throws Exception {
        Ledger f = new Ledger(path);
        f.buy();
        for (int d=11;d<=14;d++) {
            f.at(d);
            f.store.recordToday();
            f.store.load();
        }
        check(f.day(1).needsQuoteReview && f.day(2).needsQuoteReview, "offline days remember stale quotes");
        check(f.day(1).marketFen==40000, "offline checkpoint retains last valuation");
        long originalTime = f.day(1).recordedAt;
        f.quote(f.stock,"20261214150000",4_050_000);
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        Prices prices = new Prices();
        check(plan.apply(f.store,prices)==0, "no prices cannot create movement");
        prices.add(ETF,new Price("20261211150000",4_100_000));
        check(plan.apply(f.store,prices)==3, "offline observations are revalued on reconnect");
        f.store.load();
        check(f.day(1).recordedAt==originalTime && f.day(1).recoveredAt==0, "original observation remains an observation");
        check(f.day(1).quoteCorrectedAt==f.millis() && !f.day(1).needsQuoteReview, "historical correction time retained");
        check(f.day(1).oldestQuoteTime.equals("20261210150000"), "original quote age retained");
        check(f.day(1).observedMarketChangeFen==1000 && f.day(2).observedMarketChangeFen==0
                && f.day(3).observedMarketChangeFen==0 && f.day(4).observedMarketChangeFen==-500, "offline movements split");
        check(HistoryRecovery.plan(f.store)==null, "no repeated offline correction");

        Ledger intraday = new Ledger(path.resolve("partial-day"));
        intraday.buy();
        intraday.at(11);
        intraday.quote(intraday.stock, "20261211110000",4_020_000);
        intraday.at(14);
        intraday.quote(intraday.stock,"20261214150000",4_050_000);
        check(HistoryRecovery.plan(intraday.store).apply(intraday.store,prices)==3, "complete a partial trading day");
        check(intraday.day(1).marketFen==41000 && intraday.day(2).observedMarketChangeFen==0, "no Saturday price jump");

        Ledger weekend = new Ledger(path.resolve("known-close"));
        weekend.buy();
        weekend.at(13);
        weekend.quote(weekend.stock,"20261211150000",4_100_000);
        HistoryRecovery cached = HistoryRecovery.plan(weekend.store);
        Prices known = new Prices();
        cached.includeKnownCloses(known);
        check(!cached.needsPrices(known, ETF) && cached.apply(weekend.store,known)==2, "Friday cache suffices through Sunday");
        check(HistoryRecovery.plan(weekend.store)==null, "valid Friday close is current on weekends");
    }

    private static void mixedWeekend(Path path) throws Exception {
        Ledger f = new Ledger(path);
        f.buy();
        String wallet = f.store.addAccount("Wallet","crypto",0).id;
        String coin = f.store.addCryptoHolding(wallet,BTC,"0.025",400_000_000_000L).id;
        f.quote(coin,"20261210231000",400_000_000_000L);
        f.at(11);
        f.quote(f.stock,"20261211150000",4_100_000);
        f.quote(coin,"20261211231000",401_000_000_000L);
        f.at(12);
        f.store.recordToday();
        check(f.day(2).needsQuoteReview, "Friday crypto price is stale on Saturday");
        f.at(13);
        f.quote(coin,"20261213231000",405_000_000_000L);
        check(!f.day(3).needsQuoteReview, "Sunday coin and Friday stock are both current");
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        Prices prices = new Prices();
        plan.includeKnownCloses(prices);
        check(plan.apply(f.store,prices)==0, "never substitute Friday crypto price");
        prices.add(BTC,new Price("20261212230000",402_000_000_000L));
        check(plan.apply(f.store,prices)==1, "complete mixed Saturday quote");
        check(f.day(2).observedMarketChangeFen==2500 && f.day(3).observedMarketChangeFen==7500, "coin weekend changes reconciled");
        f.at(14);
        f.quote(f.stock,"20261214150000",4_050_000);
        f.quote(coin,"20261214231000",405_000_000_000L);
        check(HistoryRecovery.plan(f.store)==null && f.day(3).quoteCorrectedAt==0, "observed weekend crypto unchanged");
    }

    private static void partialCorrection(Path path) throws Exception {
        Ledger f = new Ledger(path);
        f.buy();
        String other = f.store.addHolding(f.broker, "600519", "Second", 1, 100_000_000).id;
        f.quote(other, "20261210150000", 100_000_000);
        f.at(11);
        f.quote(f.stock, "20261211140000", 4_020_000);
        f.at(12);
        f.store.recordToday();
        f.quote(f.stock, "20261211150000", 4_100_000);
        check(f.day(1).quoteCorrectedAt > 0 && f.day(1).needsQuoteReview, "Friday still lacks the other close");
        f.quote(other, "20261211150000", 110_000_000);
        f.store.load();
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        check(plan != null, "one corrected holding cannot complete the entire day");
        Prices cached = plan.fetch(() -> false);
        check(plan.apply(f.store, cached) == 1, "both cached closes repair the day offline");
        check(f.day(1).marketFen == 52000 && f.day(1).observedMarketChangeFen == 2000,
                "all price changes belong to Friday");
        check(f.day(2).observedMarketChangeFen == 0 && WealthStore.unclassifiedChangeFen(f.day(1), f.day(2)) == 0,
                "no synthetic price change on Saturday");
        check(HistoryRecovery.plan(f.store) == null, "completed correction is not repeated");
    }

    private static void firstFriday(Path path) throws Exception {
        // Verify both a brand-new ledger and a first investment in an existing cash ledger.
        for (int start : new int[]{11, 10}) {
            Ledger f = new Ledger(path.resolve("start-" + start), start);
            f.at(11);
            f.buy();
            f.quote(f.stock, "20261211140000", 4_020_000);
            f.at(14);
            f.quote(f.stock, "20261214150000", 4_060_000);
            Prices prices = new Prices();
            prices.add(ETF, new Price("20261211150000", 4_100_000));
            HistoryRecovery plan = HistoryRecovery.plan(f.store);
            check(plan.apply(f.store, prices) == 3, "the first Friday close must not appear as a Saturday gain");
            DailySnapshot friday = f.day(11 - start);
            check(friday.marketFen == 41000 && friday.observedMarketChangeFen == 1000
                    && friday.holdingAdjustmentFen == 40000, "preserve initial purchase and separate revaluation");
            check(f.day(12 - start).observedMarketChangeFen == 0 && f.day(13 - start).observedMarketChangeFen == 0,
                    "no weekend market movement after the first observation");
            check(f.day(14 - start).observedMarketChangeFen == -400 && HistoryRecovery.plan(f.store) == null,
                    "Monday only reflects its own move");
        }
    }

    private static void incomplete(Path path) throws Exception {
        Ledger f = new Ledger(path);
        f.buy();
        String second = f.store.addHolding(f.broker,"600519","Second",1,100_000_000).id;
        f.quote(second,"20261210150000",100_000_000);
        f.at(15);
        f.store.recordToday();
        f.quote(f.stock,"20261215150000",4_080_000);
        Prices prices = new Prices();
        prices.add(ETF,new Price("20261211150000",4_100_000));
        prices.add("sh600519",new Price("20261211150000",110_000_000));
        check(HistoryRecovery.plan(f.store).apply(f.store,prices)==0, "newer history cannot outrun a stale live quote");
        f.quote(second,"20261215150000",115_000_000);
        prices.add(ETF,new Price("20261214150000",4_000_000));
        check(HistoryRecovery.plan(f.store).apply(f.store,prices)==3, "only dates with all securities");
        check(f.day(4).day.equals("2026-12-15") && f.store.dailySnapshots.size()==5, "missing Monday stays missing");
        check(AssetCalendar.build(f.store.dailySnapshots,YearMonth.of(2026,12)).days.get(14).gap(), "Tuesday reflects a gap");
        prices.add("sh600519",new Price("20261214150000",113_000_000));
        check(HistoryRecovery.plan(f.store).apply(f.store,prices)==1, "retry fills only the remaining date");
        check(f.day(4).observedMarketChangeFen==-700 && f.day(5).observedMarketChangeFen==1000, "later source recomputed");

        Ledger delayed = new Ledger(path.resolve("delayed"));
        delayed.buy();
        delayed.at(14);
        delayed.store.recordToday();
        delayed.at(15);
        delayed.quote(delayed.stock,"20261215150000",4_080_000);
        Prices partial = new Prices();
        partial.add(ETF,new Price("20261211150000",4_100_000));
        check(HistoryRecovery.plan(delayed.store).apply(delayed.store,partial)==0,
                "do not introduce a false reversal into an unresolved offline observation");
    }

    private static void changedPositions(Path path) throws Exception {
        Ledger f = new Ledger(path);
        f.buy();
        f.at(14);
        f.store.updateHolding(f.stock, 200, 2_000_000);
        f.quote(f.stock, "20261214150000", 4_060_000);
        f.at(16);
        f.store.deleteHolding(f.stock);
        f.store.recordIncome(f.bank, 5000, "工资", "");
        f.store.load();
        check(f.store.holdings.isEmpty(), "fixture has sold all positions before opening");
        Prices quotes = new Prices();
        quotes.add(ETF, new Price("20261211150000", 4_100_000));
        quotes.add(ETF, new Price("20261215150000", 4_080_000));
        HistoryRecovery plan = HistoryRecovery.plan(f.store);
        check(plan != null && plan.apply(f.store, quotes) == 4, "replay both sides of a quantity change");
        f.store.importJson(f.store.exportJson());
        check(f.day(1).positions.get(0).lastPriceMicros == 4_100_000, "per-security closing price stored");
        check(f.day(1).positions.get(0).quantity == 100 && f.day(1).marketFen == 41000, "earlier position preserved");
        check(f.day(3).positions.get(0).quoteTime.equals("20261211150000"), "Sunday shows the Friday price date");
        check(f.day(4).holdingAdjustmentFen == 40000 && f.day(4).observedMarketChangeFen == 200,
                "new quantity starts on its own date");
        check(f.day(5).positions.get(0).quantity == 200 && f.day(5).marketFen == 81600, "later quantity applied");
        check(f.day(6).holdingAdjustmentFen == -81200 && f.day(6).incomeFen == 5000 && f.day(6).marketFen == 0,
                "sale and income remain on the day booked");
        for (int i=1; i<=6; i++)
            check(WealthStore.unclassifiedChangeFen(f.day(i-1), f.day(i)) == 0, "balanced day after replay " + i);
        check(HistoryRecovery.plan(f.store) == null, "no unnecessary history request after a sale");
        for (int index : new int[]{2, 4, 5}) {
            JSONObject bad = new JSONObject(f.store.exportJson());
            JSONArray row = bad.getJSONArray("dailySnapshots").getJSONObject(1).getJSONArray("positions").getJSONArray(0);
            row.put(index, index == 2 ? "200" : index == 4 ? (Object)4_200_000 : "20261215150000");
            try { f.store.importJson(bad.toString()); throw new AssertionError("invalid per-day price input accepted"); }
            catch (IllegalArgumentException expected) { check(f.day(1).marketFen == 41000, "invalid close rejected atomically"); }
        }
    }

    private static void guards(Path path) throws Exception {
        for (String scenario : new String[]{"edit","restore","midnight","stale-source","missing-evidence","legacy","cancelled"}) {
            Ledger f = new Ledger(path.resolve(scenario));
            f.buy();
            f.at(14);
            f.quote(f.stock,"20261214150000",4_060_000);
            HistoryRecovery plan = HistoryRecovery.plan(f.store);
            Prices prices = new Prices();
            prices.add(ETF,new Price("20261211150000",4_100_000));
            if (scenario.equals("edit")) {
                f.store.updateHolding(f.stock,200,2_000_000); // same cost, changed quantity
                check(HistoryRecovery.plan(f.store)!=null,"a new plan can use recorded historic quantities after edits");
                f.store.importJson(new JSONObject(f.store.exportJson()).put("version",6).toString());
                check(HistoryRecovery.plan(f.store)==null,"a legacy ledger cannot infer quantities across edits");
            } else if (scenario.equals("restore")) {
                f.store.importJson(f.store.exportJson());
            } else if (scenario.equals("midnight")) {
                f.at(15);
            } else if (scenario.equals("cancelled")) {
                prices = plan.fetch(() -> false);
                check(prices.get(ETF,date(11))==null,"cancelled recovery skips network");
            } else {
                JSONObject changed = new JSONObject(f.store.exportJson());
                if (scenario.equals("legacy")) changed.put("version",3);
                if (scenario.equals("missing-evidence")) {
                    changed.put("version",6);
                    changed.getJSONArray("holdings").getJSONObject(0).put("quoteBasisAt",0);
                }
                if (scenario.equals("stale-source")) changed.getJSONArray("dailySnapshots").getJSONObject(1).put("observedMarketChangeFen",345);
                f.store.importJson(changed.toString());
                check(HistoryRecovery.plan(f.store)==null, "no safe plan for " + scenario);
            }
            check(plan.apply(f.store,prices)==0 && f.store.dailySnapshots.size()==2,"discard stale results after " + scenario);
        }
    }

    private static void cashLimit(Path path) throws Exception {
        Ledger f = new Ledger(path);
        f.instant = date(10).plusDays(100).atTime(9,0).atZone(HistoryRecovery.ZONE).toInstant();
        check(f.store.recordToday(), "cash catch-up");
        check(f.store.dailySnapshots.size()==92 && f.day(1).day.equals(date(10).plusDays(10).toString()),"90-day repair bound");
        check(f.day(90).recoveredAt==f.millis() && f.day(91).recoveredAt==0, "today is observed");
        check(!f.store.recordToday(), "no rolling duplication");
        Ledger old = new Ledger(path.resolve("legacy"));
        JSONObject v3 = new JSONObject(old.store.exportJson()).put("version",3);
        old.store.importJson(v3.toString());
        old.at(14);
        old.store.recordToday();
        check(old.store.dailySnapshots.size()==2, "do not bridge incomplete cash history");
    }

    private static void parsers() throws Exception {
        Prices prices = new Prices();
        JSONArray rows = new JSONArray();
        rows.put(new JSONArray(Arrays.asList("2026-12-11","4.00","4.062","4.1","3.9")));
        rows.put(new JSONArray(Arrays.asList("2026-12-12","4","7","8","3")));
        rows.put(new JSONArray(Arrays.asList("2026-12-14","4","8","5","3")));
        rows.put(new JSONArray(Arrays.asList("2026-12-15","4","0","5","3")));
        rows.put(new JSONArray(Arrays.asList("2026-12-16","4","4.4","5","3")));
        rows.put(new JSONArray(Arrays.asList("2026-12-10","4","4.1234567","5","3")));
        JSONObject root = new JSONObject().put("code",0).put("data",new JSONObject().put(ETF,new JSONObject().put("day",rows)));
        HistoryRecovery.parseStocks(root.toString(),ETF,date(10),date(16),prices);
        check(prices.get(ETF,date(11)).micros==4_062_000, "unadjusted close, not opening price");
        check(prices.get(ETF,date(13)).time.equals("20261211150000"), "weekend uses Friday close");
        for (int d : new int[]{10,14,15,16}) check(prices.get(ETF,date(d))==null,"reject missing or invalid " + d);
        Prices none = new Prices();
        HistoryRecovery.parseStocks(root.put("code",0.9).toString(),ETF,date(10),date(16),none);
        check(none.get(ETF,date(11))==null, "non-success response rejected");
        try { HistoryRecovery.parseStocks(root.put("code",0).toString().replace("\"day\"","\"qfqday\""),ETF,date(10),date(16),none); }
        catch (org.json.JSONException expected) { /* no unadjusted rows */ }
        check(none.get(ETF,date(11))==null,"adjusted bars not used");
        long midnight = date(12).atStartOfDay(HistoryRecovery.ZONE).toInstant().toEpochMilli();
        JSONArray pairs = new JSONArray();
        pairs.put(new JSONArray(Arrays.asList(midnight-1000,400001.1234566)));
        pairs.put(new JSONArray(Arrays.asList(midnight-3600000,200000)));
        pairs.put(new JSONArray(Arrays.asList(midnight-1,-10)));
        pairs.put(new JSONArray(Arrays.asList(midnight,300000)));
        pairs.put(new JSONArray(Arrays.asList(midnight+86400000L-1,300001)));
        HistoryRecovery.parseCoins(new JSONObject().put("prices",pairs).toString(),BTC,date(11),date(12),prices);
        check(prices.get(BTC,date(11)).time.equals("20261211235959"),"latest valid Shanghai sample selected");
        check(prices.get(BTC,date(11)).micros==400001123457L,"coin price rounded once");
        check(prices.get(BTC,date(12))==null,"no future coin quote");
        HistoryRecovery.parseCoins("{\"prices\":[[" + midnight + ",12345]]}",BTC,date(11),date(13),prices);
        check(prices.get(BTC,date(12))==null,"never use a morning price as end of day");
    }

    private static LocalDate date(int d) { return LocalDate.of(2026,12,d); }
    private static void check(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
    private static final class Ledger extends Clock {
        Instant instant;
        final WealthStore store;
        String bank, broker, stock;
        Ledger(Path path) throws Exception { this(path, 10); }
        Ledger(Path path, int start) throws Exception {
            Files.createDirectories(path);
            at(start);
            store = new WealthStore(new ContextWrapper(null) {
                @Override public File getFilesDir() { return path.toFile(); }
            }, this);
            store.load();
            bank = store.addAccount("Cash","bank",100000).id;
        }
        void at(int d) { instant = date(d).atTime(23,30).atZone(getZone()).toInstant(); }
        @Override public ZoneId getZone() { return HistoryRecovery.ZONE; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant,zone); }
        @Override public Instant instant() { return instant; }
        DailySnapshot day(int index) { return store.dailySnapshots.get(index); }
        void buy() {
            broker = store.addAccount("Broker","securities",0).id;
            stock = store.addHolding(broker,ETF,"Fund",100,4_000_000).id;
            quote(stock,"20261210150000",4_000_000);
        }
        Holding price(String id, String stamp, long micros) {
            Holding item = new Holding();
            item.id = id;
            item.name = "Synthetic";
            item.quoteTime = stamp;
            item.lastPriceMicros = micros;
            return item;
        }
        void quote(String id, String stamp, long micros) {
            store.applyQuotes(Collections.singletonList(price(id,stamp,micros)));
        }
    }
}
