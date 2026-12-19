package com.qianwang.privatewealth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Synthetic assets only. Exact comparisons are in CNY fen, before display conversion. */
public final class PortfolioMapTest {
    private static int checks;

    private static void check(boolean valid,String message) {
        if(!valid) throw new AssertionError(message);
        checks++;
    }

    private static WealthStore.Account account(String id,String kind,long cash) {
        WealthStore.Account a=new WealthStore.Account();
        a.id=id;a.name=id;a.kind=kind;a.cashFen=cash;
        return a;
    }

    private static WealthStore.Holding stock(String id,String owner,String code,long price) {
        WealthStore.Holding h=new WealthStore.Holding();
        h.id=id;h.accountId=owner;h.code=code;h.quantity=100;
        h.costPriceMicros=price;
        return h;
    }

    private static PortfolioMap verify(PortfolioMap.Mode mode,List<WealthStore.Account> accounts,
                                       List<WealthStore.Holding> holdings,int count,long total) {
        PortfolioMap result=PortfolioMap.build(mode,accounts,holdings);
        check(result.parts.size()==count,"part count "+mode);
        long sum=0;
        Set<String> keys=new HashSet<>();
        for(PortfolioMap.Part p:result.parts){
            check(p.fen>0 && keys.add(p.key),"positive & unique "+mode);
            sum=Math.addExact(sum,p.fen);
        }
        check(result.total==total && sum==total,"exact balance "+mode);
        return result;
    }

    private static void amount(PortfolioMap data,String key,long expected) {
        int i=data.indexOf(key);
        check(i>=0 && data.parts.get(i).fen==expected,"amount "+key);
    }

    public static void main(String[] args) {
        check(PortfolioMap.Mode.from(null)==PortfolioMap.Mode.MERGED,"default");
        check(PortfolioMap.Mode.from("bad")==PortfolioMap.Mode.MERGED,"unknown preference");
        for(PortfolioMap.Mode mode:PortfolioMap.Mode.values()) {
            check(PortfolioMap.Mode.from(mode.name())==mode,"preference round trip");
            verify(mode,Collections.singletonList(account("empty","cash",0)),Collections.emptyList(),0,0);
        }
        // Two cash accounts with identical names, one broker with spare cash and two stocks.
        WealthStore.Account a=account("a","bank",200000),b=account("b","cash",100000);
        b.name=a.name;
        List<WealthStore.Account> accounts=new ArrayList<>(Arrays.asList(a,b,account("s","securities",30000)));
        WealthStore.Holding first=stock("one","s","sh510300",3200000);
        first.lastPriceMicros=4000000;first.quoteTime="20261218150000";
        WealthStore.Holding second=stock("two","s","sz159915",6000000);
        first.name="沪深300 ETF";
        List<WealthStore.Holding> holdings=new ArrayList<>(Arrays.asList(first,second));
        PortfolioMap merged=verify(PortfolioMap.Mode.MERGED,accounts,holdings,2,430000);
        amount(merged,"cash",330000);amount(merged,"class:1",100000);
        PortfolioMap separate=verify(PortfolioMap.Mode.ACCOUNT,accounts,holdings,3,430000);
        amount(separate,"account:a",200000);amount(separate,"account:b",100000);amount(separate,"account:s",130000);
        PortfolioMap positions=verify(PortfolioMap.Mode.HOLDING,accounts,holdings,3,430000);
        amount(positions,"code:sh510300",40000);amount(positions,"code:sz159915",60000);
        check(positions.parts.get(positions.indexOf("code:sz159915")).label.equals("sz159915"),"empty name falls back to code");
        PortfolioMap detail=verify(PortfolioMap.Mode.DETAIL,accounts,holdings,5,430000);
        amount(detail,"cash:s",30000);amount(detail,"holding:one",40000);
        check(detail.parts.get(detail.indexOf("holding:one")).detail.equals("s"),"holding names the account");
        // Same code in two accounts. One fractional coin, plus cash in the crypto account.
        accounts.add(account("t","securities",0));
        accounts.add(account("c","crypto",125));
        WealthStore.Holding coin=stock("coin","c","crypto:bitcoin",600000000000L);
        coin.assetType="crypto";coin.quantityDecimal="0.0025";coin.quantity=0;
        holdings.add(stock("three","t","sh510300",5000000));
        holdings.add(coin);
        merged=verify(PortfolioMap.Mode.MERGED,accounts,holdings,3,630125);
        amount(merged,"cash",330125);amount(merged,"class:1",150000);amount(merged,"class:2",150000);
        separate=verify(PortfolioMap.Mode.ACCOUNT,accounts,holdings,5,630125);
        amount(separate,"account:c",150125);amount(separate,"account:t",50000);
        positions=verify(PortfolioMap.Mode.HOLDING,accounts,holdings,4,630125);
        amount(positions,"code:sh510300",90000);
        detail=verify(PortfolioMap.Mode.DETAIL,accounts,holdings,8,630125);
        amount(detail,"holding:one",40000);amount(detail,"holding:three",50000);
        // A price change must retain selection by key even after the sort order changes.
        String key=positions.parts.get(positions.indexOf("code:sh510300")).key;
        first.lastPriceMicros=50000000;
        PortfolioMap refreshed=verify(PortfolioMap.Mode.HOLDING,accounts,holdings,4,1090125);
        check(refreshed.indexOf(key)==0 && positions.indexOf(key)!=0,"identity survives repricing");
        check(refreshed.indexOf("missing")==-1 && refreshed.indexOf(null)==-1,"unknown selection clears");
        List<WealthStore.Account> uneven=Arrays.asList(account("tiny","bank",1),account("large","bank",8000000000000000L));
        verify(PortfolioMap.Mode.ACCOUNT,uneven,Collections.emptyList(),2,8000000000000001L);
        try {
            PortfolioMap.build(PortfolioMap.Mode.HOLDING,Collections.emptyList(),holdings);
            throw new AssertionError("orphan silently included");
        } catch(IllegalArgumentException expected) { checks++; }
        System.out.println("PASS "+checks+" portfolio map assertions");
    }
}
