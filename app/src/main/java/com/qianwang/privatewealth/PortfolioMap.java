package com.qianwang.privatewealth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Alternative partitions of the same ledger. Only the grouping preference is stored. */
final class PortfolioMap {
    enum Mode {
        MERGED("合并"), ACCOUNT("按账户"), HOLDING("按持仓"), DETAIL("明细");

        final String label;
        Mode(String label) { this.label=label; }

        static Mode from(String name) {
            for (Mode m:values()) if (m.name().equals(name)) return m;
            return MERGED;
        }
    }

    static final int CASH=0, SECURITY=1, CRYPTO=2;
    static final class Part {
        final String key, label, detail;
        final int kind;
        final long fen;

        private Part(String key,String label,String detail,int kind,long fen) {
            this.key=key;
            this.label=label;
            this.detail=detail;
            this.kind=kind;
            this.fen=fen;
        }

        String description() { return detail.isEmpty()?label:label+" · "+detail; }
    }

    final Mode mode;
    final List<Part> parts;
    final long total;

    private PortfolioMap(Mode mode, Map<String,Part> entries) {
        this.mode=mode;
        List<Part> list=new ArrayList<>(entries.values());
        // Keep the familiar cash / securities / crypto legend in the original view.
        if (mode==Mode.MERGED) list.sort((a,b)->Integer.compare(a.kind,b.kind));
        else list.sort((a,b)->Long.compare(b.fen,a.fen));
        parts=Collections.unmodifiableList(list);
        long sum=0;
        for (Part part:list) sum=Math.addExact(sum,part.fen);
        total=sum;
    }

    int indexOf(String key) {
        if (key!=null) for (int i=0;i<parts.size();i++) if (parts.get(i).key.equals(key)) return i;
        return -1;
    }

    static PortfolioMap build(Mode mode,List<WealthStore.Account> accounts,List<WealthStore.Holding> holdings) {
        Map<String,Part> entries=new LinkedHashMap<>();
        Map<String,WealthStore.Account> byId=new HashMap<>();
        for (WealthStore.Account a:accounts) {
            if (byId.put(a.id,a)!=null) throw new IllegalArgumentException("账户重复");
            if (mode==Mode.ACCOUNT) addAccount(entries,a,a.cashFen);
            else if (mode==Mode.DETAIL) add(entries,"cash:"+a.id,a.name,"可用现金",CASH,a.cashFen);
            else add(entries,"cash","现金余额","",CASH,a.cashFen);
        }
        for (WealthStore.Holding h:holdings) {
            WealthStore.Account a=byId.get(h.accountId);
            if (a==null) throw new IllegalArgumentException("持仓所属账户不存在");
            long value=WealthStore.holdingValue(h);
            int kind=WealthStore.isCrypto(h)?CRYPTO:SECURITY;
            String label=h.name==null||h.name.isEmpty()?h.code:h.name;
            switch (mode) {
                case MERGED:
                    add(entries,"class:"+kind,kind==CRYPTO?"数字货币":"证券持仓","",kind,value);
                    break;
                case ACCOUNT:
                    addAccount(entries,a,value);
                    break;
                case HOLDING:
                    // Ledger codes are canonical and include the exchange or crypto prefix.
                    add(entries,"code:"+h.code,label,"",kind,value);
                    break;
                case DETAIL:
                    add(entries,"holding:"+h.id,label,a.name,kind,value);
                    break;
            }
        }
        return new PortfolioMap(mode,entries);
    }

    private static void addAccount(Map<String,Part> entries,WealthStore.Account a,long value) {
        int kind="securities".equals(a.kind)?SECURITY:"crypto".equals(a.kind)?CRYPTO:CASH;
        add(entries,"account:"+a.id,a.name,"",kind,value);
    }

    private static void add(Map<String,Part> entries,String key,String label,String detail,int kind,long value) {
        if (value<0) throw new IllegalArgumentException("资产金额无效");
        if (value==0) return;
        Part prior=entries.get(key);
        entries.put(key,prior==null?new Part(key,label,detail,kind,value)
                :new Part(key,prior.label,prior.detail,kind,Math.addExact(prior.fen,value)));
    }
}
