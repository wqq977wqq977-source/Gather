package com.qianwang.privatewealth;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

import com.qianwang.privatewealth.WealthStore.DailySnapshot;
import com.qianwang.privatewealth.WealthStore.Holding;

/** Replay each day using the last positions recorded before it, never today's quantity by default. */
final class HistoryRecovery {
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("uuuuMMddHHmmss", java.util.Locale.ROOT);

    static final class Price {
        final String time;
        final long micros;
        Price(String time, long micros) {
            if (!WealthStore.isValidQuoteTime(time) || micros <= 0 || micros > WealthStore.MAX_PRICE_MICROS)
                throw new IllegalArgumentException("历史报价无效");
            this.time = time;
            this.micros = micros;
        }
        LocalDate date() { return LocalDate.parse(time.substring(0,8), DateTimeFormatter.BASIC_ISO_DATE); }
    }

    static final class Prices {
        private final Map<String, TreeMap<LocalDate, Price>> byCode = new LinkedHashMap<>();
        void add(String code, Price price) {
            TreeMap<LocalDate, Price> series = byCode.computeIfAbsent(code, key -> new TreeMap<>());
            Price previous = series.get(price.date());
            if (previous == null || previous.time.compareTo(price.time) < 0) series.put(price.date(), price);
        }
        Price get(String code, LocalDate date) {
            TreeMap<LocalDate, Price> series = byCode.get(code);
            if (series == null) return null;
            if (code.startsWith("crypto:")) return series.get(date);
            // Never turn a missing weekday response into a zero return.
            return series.get(WealthStore.stockDay(date));
        }
        Price latestBefore(String code, LocalDate date) {
            TreeMap<LocalDate, Price> series = byCode.get(code);
            Map.Entry<LocalDate,Price> last = series == null ? null : series.lowerEntry(date);
            return last == null ? null : last.getValue();
        }
    }

    final LocalDate first, today;
    final Set<String> codes;
    private final List<DailySnapshot> expected;
    private final Map<String,Holding> current = new LinkedHashMap<>();
    private final Map<LocalDate,List<Holding>> targets;

    private HistoryRecovery(List<DailySnapshot> expected, List<Holding> positions,
                            Map<LocalDate,List<Holding>> targets, LocalDate today) {
        this.expected = expected;
        for (Holding h : positions) current.put(h.id, h);
        this.targets = targets;
        this.today = today;
        first = Collections.min(targets.keySet());
        codes = new LinkedHashSet<>();
        for (List<Holding> holdingDay : targets.values()) for (Holding h : holdingDay) codes.add(h.code);
    }

    /** Called after saving today's valuation. Account edits and discontinuities bound the proof. */
    static HistoryRecovery plan(WealthStore store) {
        synchronized (store) {
            List<DailySnapshot> days = store.dailySnapshots;
            if (days.size() < 2) return null;
            long now = store.nowMillis();
            LocalDate today = dateAt(now);
            DailySnapshot last = days.get(days.size()-1);
            if (!last.day.equals(today.toString()) || last.recordedAt > now || last.recoveredAt != 0
                    || last.cashFen != store.totalCash() || last.marketFen != store.totalMarketValue()) return null;
            long unchangedSince = 0;
            long cost = 0;
            boolean inferLegacy = !store.holdings.isEmpty();
            for (Holding h : store.holdings) {
                if (!WealthStore.isQuoted(h) || h.quoteBasisAt <= 0 || h.quoteBasisAt > now) inferLegacy = false;
                long edited = store.accountById(h.accountId).updatedAt;
                if (edited <= 0 || edited > now) inferLegacy = false;
                unchangedSince = Math.max(unchangedSince, edited);
                cost = Math.addExact(cost, WealthStore.holdingCost(h));
            }
            LocalDate limit = today.minusDays(WealthStore.RECOVERY_DAYS);
            Map<LocalDate,List<Holding>> targets = new LinkedHashMap<>();
            for (int i = days.size()-1; i > 0; i--) {
                DailySnapshot left = days.get(i-1), right = days.get(i);
                LocalDate end = LocalDate.parse(right.day);
                if (!end.isAfter(limit)) break;
                if (!left.sourcesKnown || !right.sourcesKnown
                        || left.quoteCorrectedAt > now || right.quoteCorrectedAt > now || left.recoveredAt > now
                        || WealthStore.unclassifiedChangeFen(left, right) != 0) {
                    inferLegacy = false;
                    continue;
                }
                // Older backups contain totals only. Use current quantities solely for
                // the continuous, unchanged span that can be checked against the ledger.
                inferLegacy &= left.recordedAt >= unchangedSince && left.costFen == cost
                        && right.costFen == cost && right.holdingAdjustmentFen == 0;
                List<Holding> basis = left.positions;
                if (basis.isEmpty()) {
                    if (!inferLegacy) continue;
                    basis = store.holdings;
                }
                LocalDate start = LocalDate.parse(left.day);
                for (LocalDate date = end.minusDays(1); date.isAfter(start) && !date.isBefore(limit); date = date.minusDays(1))
                    targets.put(date, basis);
                // The left observation already includes that day's holding edits. Its closing
                // valuation can be corrected without extending the portfolio further back.
                if (!start.isBefore(limit) && stale(left, start, basis)
                        && (i == 1 || (days.get(i-2).sourcesKnown
                        && WealthStore.unclassifiedChangeFen(days.get(i-2), left) == 0))) targets.put(start, basis);
            }
            if (targets.isEmpty()) return null;
            return new HistoryRecovery(days, store.holdings, targets, today);
        }
    }

    private static boolean stale(DailySnapshot day, LocalDate date, List<Holding> positions) {
        if (day.recoveredAt != 0) return false;
        // A delayed stock quote can correct just one position while another is still stale.
        // A full historical valuation clears this flag after checking every position.
        if (day.needsQuoteReview || day.unquotedCount > 0) return true;
        if (day.quoteCorrectedAt != 0) return false;
        if (day.oldestQuoteTime.isEmpty()) return false;
        boolean coinsOnly = true, hasCoins = false;
        for (Holding h : positions) {
            if (WealthStore.isCrypto(h)) hasCoins = true;
            else coinsOnly = false;
        }
        // In legacy mixed portfolios the oldest timestamp may simply be a valid Friday close.
        LocalDate expected = coinsOnly ? date : WealthStore.stockDay(date);
        String earliest = expected.format(DateTimeFormatter.BASIC_ISO_DATE) + (hasCoins ? "000000" : "150000");
        return day.oldestQuoteTime.compareTo(earliest) < 0;
    }

    /** A stored close can cover a weekend or a known exchange holiday without network access. */
    void includeKnownCloses(Prices prices) {
        String earliest = WealthStore.stockDay(first).toString();
        for (int i=expected.size()-1; i>=0; i--) {
            DailySnapshot day = expected.get(i);
            if (day.day.compareTo(earliest) < 0) break;
            for (Holding h : day.positions) includeKnown(prices, h);
        }
        for (Holding h : current.values()) includeKnown(prices, h);
    }

    private void includeKnown(Prices prices, Holding h) {
        if (!WealthStore.isQuoted(h) || h.quoteTime.substring(8).compareTo(WealthStore.isCrypto(h) ? "220000" : "150000") < 0) return;
        Price q = new Price(h.quoteTime, h.lastPriceMicros);
        if (q.date().isBefore(today)) prices.add(h.code, q);
    }

    boolean needsPrices(Prices prices, String code) {
        for (LocalDate date : targets.keySet()) {
            if (prices.get(code,date) != null) continue;
            for (Holding h : targets.get(date)) if (code.equals(h.code)) return true;
        }
        return false;
    }

    int targetCount() { return targets.size(); }

    /** Fetch per symbol, never sending balances, quantities, account labels or a ledger. */
    Prices fetch(BooleanSupplier active) {
        Prices prices = new Prices();
        includeKnownCloses(prices);
        LocalDate from = WealthStore.stockDay(first);
        long deadline = System.nanoTime() + 60_000_000_000L;
        for (String code : codes) {
            if (!active.getAsBoolean() || System.nanoTime() >= deadline) break;
            if (!needsPrices(prices, code)) continue;
            try {
                if (code.startsWith("crypto:")) {
                    String id = WealthStore.normalizeCryptoCode(code).substring(7);
                    long days = Math.min(90, today.toEpochDay() - first.toEpochDay() + 1);
                    String body = QuoteClient.read("https://api.coingecko.com/api/v3/coins/" + id
                            + "/market_chart?vs_currency=cny&days=" + days);
                    parseCoins(body, code, first, today, prices);
                } else {
                    String body = QuoteClient.read("https://web.ifzq.gtimg.cn/appstock/app/fqkline/get?param="
                            + WealthStore.normalizeSecurityCode(code) + ",day," + from + "," + today.minusDays(1) + ",120,");
                    parseStocks(body, code, from, today, prices);
                }
            } catch (Exception unavailable) {
                // Unavailable data must not prevent current quotes or a verified day from being saved.
            }
        }
        return prices;
    }

    static void parseStocks(String body, String code, LocalDate from, LocalDate today, Prices prices) throws JSONException {
        JSONObject root = new JSONObject(body);
        if (!"0".equals(root.get("code").toString())) return;
        // Only unadjusted 'day' rows. qfqday/hfqday change the original unit price.
        JSONArray rows = root.getJSONObject("data").getJSONObject(code).getJSONArray("day");
        if (rows.length() > 125) return;
        for (int i=0; i<rows.length(); i++) {
            try {
                JSONArray row = rows.getJSONArray(i);
                LocalDate date = LocalDate.parse(row.getString(0));
                if (date.isBefore(from) || !date.isBefore(today) || !WealthStore.stockDay(date).equals(date)) continue;
                long micros = price(row.get(2), RoundingMode.UNNECESSARY);
                if (micros > price(row.get(3), RoundingMode.UNNECESSARY)
                        || micros < price(row.get(4), RoundingMode.UNNECESSARY)) continue;
                prices.add(code, new Price(date.format(DateTimeFormatter.BASIC_ISO_DATE) + "150000", micros));
            } catch (Exception invalid) { /* Reject just this date. */ }
        }
    }

    static void parseCoins(String body, String code, LocalDate from, LocalDate today, Prices prices) throws JSONException {
        JSONArray rows = new JSONObject(body).getJSONArray("prices");
        if (rows.length() > 2300) return;
        for (int i=0; i<rows.length(); i++) {
            try {
                JSONArray pair = rows.getJSONArray(i);
                Object timestamp = pair.get(0);
                if (!(timestamp instanceof Long)) continue;
                long millis = (Long)timestamp;
                LocalDate day = dateAt(millis);
                if (day.isBefore(from) || !day.isBefore(today)) continue;
                // The most recent hourly sample in the last two hours of the Shanghai day.
                String time = stamp(millis);
                if (time.substring(8).compareTo("220000") < 0) continue;
                prices.add(code, new Price(time, price(pair.get(1), RoundingMode.HALF_UP)));
            } catch (Exception invalid) { /* Ignore invalid samples. */ }
        }
    }

    private static long price(Object raw, RoundingMode rounding) {
        String value = raw.toString();
        if (value.length() > 40 || !value.matches("[0-9]+(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]{1,2})?"))
            throw new IllegalArgumentException("报价格式无效");
        long micros = new BigDecimal(value).movePointRight(6).setScale(0, rounding).longValueExact();
        if (micros <= 0 || micros > WealthStore.MAX_PRICE_MICROS) throw new IllegalArgumentException("历史报价超出范围");
        return micros;
    }

    /** Live and historical feeds are independent. Keep a newer verified close as the latest
     * known price when the live feed failed. Its original date remains visible in the UI. */
    int replay(WealthStore store, Prices prices, BooleanSupplier active) {
        List<Holding> updates = new ArrayList<>();
        for (Holding h : current.values()) {
            // Even a partial response can advance the last known quote. It must never be
            // used as the closing price of a different, missing trading day.
            Price last = prices.latestBefore(h.code, today);
            if (last == null || last.time.compareTo(h.quoteTime) <= 0) continue;
            Holding close = WealthStore.copyHolding(h);
            close.quoteTime = last.time;
            close.lastPriceMicros = last.micros;
            close.previousCloseMicros = 0;
            updates.add(close);
        }
        if (updates.isEmpty()) return apply(store, prices, active);
        HistoryRecovery next;
        synchronized (store) {
            if (!active.getAsBoolean() || store.dailySnapshots != expected || !dateAt(store.nowMillis()).equals(today)) return 0;
            store.applyQuotes(updates);
            next = plan(store);
        }
        if (next == null) return targetCount();
        int alreadyCorrected = Math.max(0, targetCount() - next.targetCount());
        return alreadyCorrected + next.apply(store, prices, active);
    }

    /** Calculate from copied values; never let a missing symbol partially value a day. */
    int apply(WealthStore store, Prices prices) {
        return apply(store, prices, () -> true);
    }
    int apply(WealthStore store, Prices prices, BooleanSupplier active) {
        if (!active.getAsBoolean()) return 0;
        long now = store.nowMillis();
        if (!dateAt(now).equals(today) || store.dailySnapshots != expected) return 0;
        TreeMap<LocalDate, DailySnapshot> days = new TreeMap<>();
        for (DailySnapshot d : expected) days.put(LocalDate.parse(d.day), d);
        int count = 0;
        for (LocalDate date : targets.keySet()) {
            if (!active.getAsBoolean()) return 0;
            List<Holding> positions = targets.get(date);
            DailySnapshot old = days.get(date);
            // Targets run newest first. Do not insert a price followed by a known offline
            // valuation that we failed to repair, which would create a false reversal.
            Map.Entry<LocalDate, DailySnapshot> following = days.higherEntry(date);
            if (!following.getKey().equals(today) && stale(following.getValue(), following.getKey(),
                    following.getValue().positions.isEmpty() ? positions : following.getValue().positions)) continue;
            DailySnapshot value = old == null
                    ? WealthStore.recoveredDay(date, days.lowerEntry(date).getValue().cashFen, now)
                    : WealthStore.copyDay(old);
            value.marketFen = 0;
            value.unquotedCount = 0;
            value.needsQuoteReview = false;
            value.costFen = 0;
            value.oldestQuoteTime = "";
            boolean complete = true;
            List<Holding> closes = new ArrayList<>();
            for (Holding h : positions) {
                Price quote = prices.get(h.code, date);
                Holding live = current.get(h.id);
                if (quote == null || (live != null && live.quoteTime.compareTo(quote.time) < 0)) { complete = false; break; }
                Holding close = WealthStore.copyHolding(h);
                close.quoteTime = quote.time;
                close.lastPriceMicros = quote.micros;
                closes.add(close);
                value.costFen = Math.addExact(value.costFen, WealthStore.holdingCost(h));
                value.marketFen = Math.addExact(value.marketFen, WealthStore.holdingPositionValue(quote.micros, h));
                if (value.oldestQuoteTime.isEmpty() || quote.time.compareTo(value.oldestQuoteTime) < 0)
                    value.oldestQuoteTime = quote.time;
            }
            if (!complete) continue;
            value.positions = Collections.unmodifiableList(closes);
            if (old != null) {
                // A correction preserves the observation and original quote-age evidence.
                value.oldestQuoteTime = old.oldestQuoteTime;
                value.quoteCorrectedAt = now;
                // This may be the very first observation. Never assume a zero baseline.
                value.observedMarketChangeFen = Math.addExact(old.observedMarketChangeFen, value.marketFen - old.marketFen);
            } else {
                value.observedMarketChangeFen = WealthStore.otherChangeFen(days.lowerEntry(date).getValue(), value);
            }
            DailySnapshot after = WealthStore.copyDay(following.getValue());
            after.observedMarketChangeFen = WealthStore.otherChangeFen(value, after);
            days.put(date, value);
            days.put(LocalDate.parse(after.day), after);
            count++;
        }
        if (count == 0) return 0;
        synchronized (store) {
            if (!active.getAsBoolean() || !dateAt(store.nowMillis()).equals(today)) return 0;
            return store.saveRecoveredHistory(expected, new ArrayList<>(days.values())) ? count : 0;
        }
    }

    static LocalDate dateAt(long millis) { return Instant.ofEpochMilli(millis).atZone(ZONE).toLocalDate(); }
    static String stamp(long millis) { return Instant.ofEpochMilli(millis).atZone(ZONE).format(STAMP); }
}
