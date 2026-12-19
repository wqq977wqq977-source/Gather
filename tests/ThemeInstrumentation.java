package com.qianwang.privatewealth;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Locale;

/** Drive actual theme controls with synthetic data. No production package access. */
public final class ThemeInstrumentation extends Instrumentation {
    private MainActivity a;
    private int checks;
    private boolean capture;
    private SharedPreferences prefs;
    private View root, viewport;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        capture=args!=null && "yes".equals(args.getString("capture"));
        start();
    }

    @Override public void onStart() {
        Bundle out=new Bundle();
        try {
            test();
            out.putString("stream","PASS "+checks+" native theme assertions\n");
            finish(Activity.RESULT_OK,out);
        } catch(Throwable e) {
            out.putString("stream","FAIL "+android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED,out);
        }
    }

    private void launch(){
        a=(MainActivity)startActivitySync(new Intent(getTargetContext(),MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();
        root=(View)field("root");
        viewport=(View)field("viewport");
    }

    private void test() throws Exception {
        check(getTargetContext().getPackageName().endsWith(".selftest.themesqa"),"isolated package");
        prefs=getTargetContext().getSharedPreferences("appearance",0);
        prefs.edit().putInt("sketch",1).putString("navIcon_0","star").putString("navOrder","0,4,3,1").remove("amberMode").commit();
        launch();
        check(theme().pencil && theme().blueInk,"legacy blue ink");
        check(SketchStyle.Look.fromKey(53)==SketchStyle.Look.PENCIL,"unknown key falls back");
        WealthStore real=((WealthApp)a.getApplication()).store;
        check(real.accounts.isEmpty(),"starts empty");
        click("先看看示例");
        WealthStore sample=(WealthStore)field("store");
        check(sample!=real && sample.totalAssets()==128640836L,"separate preview");
        check(sample.dailySnapshots.size()==90 && sample.dailySnapshots.get(83).recoveredAt>0,"history");
        String data=contents(sample);
        String original=contents(real);
        openPicker(); click("彩色铅笔");
        check(!theme().blueInk && prefs.getInt("sketch",-1)==0,"pencils");
        click("蓝色墨水");click("清屿");click("彩铅");
        check(theme().blueInk,"ink retained after switching");
        click("彩色铅笔");
        check(SketchStyle.Look.values().length==7,"seven theme choices");
        for(SketchStyle.Look look:SketchStyle.Look.values()){
            String key=look.name().toLowerCase(Locale.ROOT);
            click(look.name);
            check(theme().look==look && prefs.getInt("sketch",-1)==look.key,"picker "+key);
            check(((TextView)find("界面风格")).getCurrentTextColor()==theme().onMasthead(),"header "+key);
            check(findPrefix(look.name+"，"+look.focus+"，使用中")!=null,"picker state "+key);
            if(look==SketchStyle.Look.MOON)check(theme().night,"always dark");
            shot(key+"-picker");
            click("看总览");
            check((Integer)field("tab")==0 && (Boolean)field("preview"),"return to overview");
            check(find("添加资产")!=null,"account management");
            check(find("招商银行")!=null,"account list");
            shot(key);
            if(look==SketchStyle.Look.BLUE||look==SketchStyle.Look.TIDE)checkMasthead();
            switch(look){
                case MINT:
                case BLUE:
                    click("总览近 90 天");
                    check((Integer)field("overviewDays")==90,"trend range");
                    WealthCharts.TrendView trend=widget(root,WealthCharts.TrendView.class);
                    check(trend!=null && trend.getSelectedIndex()==89,"90 observations");
                    click("总览近 7 天");click("总览近 30 天");
                    if(look==SketchStyle.Look.BLUE)check(find("全部持仓")!=null,"positions link");
                    else {click("查看分布");check((Integer)field("distributionMode")==1,"account distribution");page("总览");}
                    break;
                case MOON:
                    WealthCharts.DonutView ring=widget(root,WealthCharts.DonutView.class);
                    check(ring!=null && ring.getSelectedIndex()==-1,"ring begins at total");
                    clickView(findPrefix("中信证券，"));check(ring.getSelectedIndex()==0,"account focuses ring");
                    clickView(findPrefix("中信证券，"));check(ring.getSelectedIndex()==-1,"repeat returns to total");
                    ui(ring::performClick);
                    check(ring.getSelectedIndex()==0 && "sample-securities".equals(field("moonAccount")),"ring focuses row");
                    clickView(findPrefix("中信证券，"));
                    break;
                case PENCIL:
                    check(find("钱在哪里")!=null,"flow title");
                    clickView(widget(root,MultiLayerSankeyView.class));
                    check((Boolean)field("sankeyPage"),"flow opens full map");click("返回");
                    break;
                case SEAL:
                    check(find("涨跌幅")!=null && find("上个月")!=null,"inline calendar");
                    checkGrid();
                    checkSealYear();
                    click("涨跌幅");click("金额");click("上个月");checkSealYear();click("下个月");
                    break;
                case AMBER:
                    PortfolioMapView map=widget(root,PortfolioMapView.class);
                    check(map!=null&&map.selected()==-1,"treemap begins at total");
                    View cash=findPrefix("现金余额，542,300.36，占 42.2%");
                    clickView(cash);
                    check(cash.isSelected()&&map.selected()==0,"legend focuses cash");
                    clickView(cash);check(map.selected()==-1,"cash clears");
                    tapOrDrag(map,.88f,.88f,.96f);
                    check(map.selected()==2,"bottom-right tile selects digital currency");
                    tapOrDrag(map,.88f,.88f,.96f);check(map.selected()==-1,"tap again clears tile");
                    ui(map::performClick);
                    check(map.selected()==1 && findPrefix("证券持仓，594,100.00，占 46.2%").isSelected(),"map focuses securities");
                    shot("amber-selected");
                    click("查看分布");
                    check((Integer)field("distributionMode")==0,"opens categories");
                    page("总览");
                    check(widget(root,PortfolioMapView.class).selected()==1,"selection restored");
                    checkMapModes(sample);
                    break;
                case TIDE:
                    DailyBarsView bars=widget(root,DailyBarsView.class);
                    long todayDiff=sample.dailySnapshots.get(89).totalFen()-sample.dailySnapshots.get(88).totalFen();
                    check(bars!=null&&bars.selected()==13&&bars.day().delta()==todayDiff,"current daily change");
                    check(bars.rising()+bars.falling()+bars.level()==14,"includes prior boundary");
                    tapOrDrag(bars,.05f,.51f,.45f);
                    check(bars.selected()==7,"horizontal drag picks day");
                    tapOrDrag(bars,.99f,.99f,.4f);check(bars.selected()==13,"select today");
                    ui(bars::performClick);
                    check(bars.selected()==0&&bars.day().date.toString().equals(field("tideDate")),"the first day");
                    click("增减近 30 天");
                    check(widget(root,DailyBarsView.class).selected()==16,"retains selected date in wider range");
                    shot("tide-selected");
                    click("增减近 7 天");
                    check(widget(root,DailyBarsView.class).selected()==6&&field("tideDate")==null,"returns to latest");
                    click("增减近 14 天");
                    clickView(findPrefix(WealthStore.today()+"，当日变化，"));
                    shot("tide-detail-dialog");back();
                    checkSparseDays();
                    clickView(findPrefix("上涨 "+bars.rising()+" 天，"));
                    check((Integer)field("tab")==4&&WealthStore.today().equals(field("calendarSelected")),"daily chart opens calendar");
                    page("总览");
                    break;
            }
            click("隐藏金额");
            check(findPrefix("总资产 1,286,408")==null && !contains(root,"1,286,408")
                    && !contains(root,"654,200") && !contains(root,"+3,520"),"masked amounts "+key);
            check(widget(root,PortfolioMapView.class)==null&&widget(root,DailyBarsView.class)==null,"no private chart values");
            check(!contains(root,"594,100")&&!contains(root,"42.2%")&&!contains(root,new DisplayMoney(false,"").signed(sample.dailySnapshots.get(89).totalFen()-sample.dailySnapshots.get(88).totalFen())),"private distribution and change");
            shot(key+"-private");
            click("显示金额");
            clickView(find("招商银行，482,200.00，查看账户"));
            check(find("更新现金余额")!=null,"account "+key);
            shot(key+"-account");click("返回");
            page("日历");shot(key+"-calendar");checkGrid();
            click("涨跌幅");click("金额");
            clickView(findPrefix(WealthStore.today().substring(0,7)+"-01，"));
            check(((String)field("calendarSelected")).endsWith("-01"),"calendar selection");
            click("回到本月");
            page("统计");click("类别");shot(key+"-statistics");
            WealthCharts.DonutView pie=widget(root,WealthCharts.DonutView.class);
            View bank=findPrefix("银行存款，482,200.00");
            clickView(bank);
            check(pie.getSelectedIndex()==1&&bank.isSelected(),"row selects ring");
            ui(pie::performClick);
            check(pie.getSelectedIndex()==2&&!bank.isSelected(),"ring selects next legend");
            if(look==SketchStyle.Look.MINT){
                ui(()->((android.widget.ScrollView)viewport).fullScroll(View.FOCUS_DOWN));shot("mint-distribution");
            }
            clickView(findIn((View)field("body"),"账户",false));
            check((Integer)field("distributionMode")==1,"distribution mode");
            click("桑基图");click("按类别");
            check(field("currentSankey") instanceof MultiLayerSankeyView,"multi level sankey");
            shot(key+"-sankey");
            checkFlowLabels();
            click("放大细看");check((Boolean)field("sankeyExpanded"),"enlarged diagram");
            click("适合屏幕");check(!(Boolean)field("sankeyExpanded"),"fit diagram");
            click("按账户");click("按类别");click("返回");
            page("持仓");shot(key+"-holdings");
            check(find("沪深300 ETF")!=null && find("比特币")!=null,"equity and crypto");
            click("沪深300 ETF");shot(key+"-dialog");
            checkHoldingInfoRows();back();
            click("设置与备份");shot(key+"-settings");
            click("底部导航");shot(key+"-nav");click("返回");click("界面风格");
            check(root==field("root") && viewport==field("viewport"),"stable shell "+key);
            check(data.equals(contents(sample)) && original.equals(contents(real)),"unchanged ledgers "+key);
            check("star".equals(prefs.getString("navIcon_0","")) &&
                    "0,4,3,1".equals(prefs.getString("navOrder","")),"custom navigation intact");
        }
        ui(()->prefs.edit().putBoolean("usd",true).putString("fxRate","7.25").putBoolean("redGains",true).apply());
        for(SketchStyle.Look look:SketchStyle.Look.values()){
            click(look.name);click("看总览");
            DisplayMoney dollars=(DisplayMoney)field("money");
            check(dollars.usd && contains(root,dollars.amount(sample.totalAssets())),"USD total "+look);
            check(prefs.getBoolean("redGains",false),"color setting "+look);
            if(look==SketchStyle.Look.TIDE){
                DailyBarsView chart=widget(root,DailyBarsView.class);
                check(chart.getContentDescription().toString().contains(" USD"),"dollar daily delta");
                String delta=dollars.signed(chart.day().delta());
                TextView number=(TextView)find(delta);
                check(number!=null&&number.getCurrentTextColor()==(chart.day().delta()>0?theme().red:theme().green),"red gains color");
                shot("tide-usd-red");
            }
            if(look==SketchStyle.Look.AMBER){
                check(find("按账户").isSelected(),"account mode survives changing themes and currency");
                check(findPrefix("中信证券，"+dollars.amount(65420036)+"，占 50.9%")!=null,"USD labels use unchanged share");
                shot("amber-usd");
            }
            page("持仓");openPicker();
        }
        ui(()->prefs.edit().putBoolean("usd",false).remove("fxRate").putBoolean("redGains",false).apply());
        click("月相");
        click("返回");check((Boolean)field("settingsPage"),"back to settings");
        click("返回");check((Integer)field("tab")==1,"returns to previous page");
        click("示例");
        check(!(Boolean)field("preview") && field("store")==real,"back to empty real ledger");
        check(find("添加第一个账户")!=null,"empty overview");
        ui(a::finish);launch();
        check(theme().look==SketchStyle.Look.MOON && !((Boolean)field("preview")),"cold activity preference");
        check(field("amberMode")==PortfolioMap.Mode.ACCOUNT,"account choice survives restart");
        for(SketchStyle.Look look:SketchStyle.Look.values()){
            openPicker();click(look.name);click("看总览");
            shot(look.name().toLowerCase(Locale.ROOT)+"-empty");
            click("添加第一个账户");
            check((Boolean)field("editing"),"form opens "+look.name);
            shot(look.name().toLowerCase(Locale.ROOT)+"-form");back();
            check(!(Boolean)field("editing") && real.accounts.isEmpty(),"dismiss unmodified");
        }
    }

    private void checkMapModes(WealthStore sample)throws Exception {
        View header=findPrefix("总资产 1,286,408"), account=find("招商银行，482,200.00，查看账户");
        check(find("合并").isSelected(),"merged by default");
        int scroll=viewport.getScrollY();
        for(PortfolioMap.Mode mode:PortfolioMap.Mode.values()){
            TextView label=(TextView)find(mode.label);
            check(label!=null && label.getLineCount()==1 && label.getLayout().getEllipsisCount(0)==0,
                    "mode fits "+mode);
            click(mode.label);
            check(label.isSelected() && field("amberMode")==mode,"mode "+mode);
            PortfolioMapView map=widget(root,PortfolioMapView.class);
            click(mode.label);
            check(widget(root,PortfolioMapView.class)==map && viewport.getScrollY()==scroll,
                    "stable current mode");
            android.graphics.Rect visible=new android.graphics.Rect();
            check(map.getGlobalVisibleRect(visible) && visible.width()==map.getWidth() &&
                    visible.height()==map.getHeight(),"entire map visible above navigation "+mode);
            check(findPrefix("总资产 1,286,408")==header && find("招商银行，482,200.00，查看账户")==account,
                    "no whole-page refresh");
            verifyTiles(sample,map,mode);
            if(mode!=PortfolioMap.Mode.MERGED){
                check(map.selected()==-1,"does not reuse position as identity");
                shot("amber-map-"+mode.name().toLowerCase(Locale.ROOT));
            }
            switch(mode){
                case ACCOUNT:
                    View broker=findPrefix("中信证券，654,200.36，占 50.9%");
                    clickView(broker);
                    check(broker.isSelected() && map.selected()==0,"broker includes available balance");
                    break;
                case HOLDING:
                    check(findPrefix("沪深300 ETF，406,900.00，占 31.6%")!=null &&
                            findPrefix("创业板 ETF，187,200.00，占 14.6%")!=null,"separate securities");
                    break;
                case DETAIL:
                    check(findPrefix("中信证券 · 可用现金，60,100.36，占 4.7%")!=null &&
                            findPrefix("沪深300 ETF · 中信证券，406,900.00")!=null,"cash and holdings by account");
                    break;
                default:break;
            }
        }
        // Temporarily replace the isolated in-memory sample, keeping its total and every snapshot intact.
        java.util.List<WealthStore.Account> accounts=new java.util.ArrayList<>(sample.accounts);
        java.util.List<WealthStore.Holding> holdings=sample.holdings;
        WealthStore.Account savings=new WealthStore.Account();
        savings.name="储蓄账户";savings.id="savings";savings.cashFen=15000800;
        ui(()->{
            sample.accounts.set(2,savings);
            sample.holdings=new java.util.ArrayList<>(holdings.subList(0,2));
        });
        page("日历");page("总览");
        click("按账户");
        check(findPrefix("储蓄账户，150,008.00")!=null && findPrefix("招商银行，482,200.00，占")!=null &&
                findPrefix("中信证券，654,200.36，占")!=null,"two cash accounts and one broker");
        check(widget(root,PortfolioMapView.class).getContentDescription().toString().contains("3 项"),"three blocks");
        shot("amber-three-accounts");
        click("合并");
        check(findPrefix("现金余额，692,308.36")!=null && findPrefix("证券持仓，594,100.00")!=null,
                "merge both balances and free cash");
        check(widget(root,PortfolioMapView.class).getContentDescription().toString().contains("2 项"),"merged into two blocks");
        shot("amber-two-groups");
        click("按持仓");
        shot("amber-three-positions");
        click("明细");
        shot("amber-three-detail");
        // More assets than the legend's first page, including a long name and a one-fen balance.
        ui(()->{
            long remaining=savings.cashFen;
            for(int i=1;i<=9;i++){
                WealthStore.Account other=new WealthStore.Account();
                other.id="extra"+i;
                other.name=i==1?"教育储蓄与长期存款专用备用账户":"储蓄"+i;
                other.cashFen=i==9?1:2000000-i*100000;
                remaining-=other.cashFen;
                sample.accounts.add(other);
            }
            savings.cashFen=remaining;
        });
        click("按账户");
        PortfolioMap many=PortfolioMap.build(PortfolioMap.Mode.ACCOUNT,sample.accounts,sample.holdings);
        PortfolioMapView grid=widget(root,PortfolioMapView.class);
        check(many.parts.size()==12 && grid.getContentDescription().toString().contains("12 项"),"no aggregation cap");
        shot("amber-many");
        click("下一页");
        View tiny=findPrefix("储蓄9，0.01，占 <0.1%");
        clickView(tiny);
        check(grid.selected()==11 && tiny.isSelected(),"tiny segment selectable via row");
        click("上一页");
        check(grid.selected()==-1 && !find("上一页").isEnabled(),"paging clears selection");
        ui(()->{for(int i=0;i<7;i++)grid.performClick();});
        check(find("2 / 2")!=null && grid.selected()==6,"selection follows legend page");
        click("合并");
        check(find("下一页")==null && findPrefix("现金余额，692,308.36")!=null,"merge preserves paginated amounts");
        ui(()->{
            sample.accounts.clear();sample.accounts.addAll(accounts);
            sample.holdings=holdings;
        });
        page("日历");page("总览");
        click("按账户");
        check("ACCOUNT".equals(prefs.getString("amberMode","")),"persist grouping");
        click("查看分布");
        check((Integer)field("distributionMode")==1,"account shortcut");
        page("总览");
        check(find("按账户").isSelected(),"return to saved grouping");
    }

    private void verifyTiles(WealthStore sample,PortfolioMapView map,PortfolioMap.Mode mode)throws Exception {
        Field boxes=PortfolioMapView.class.getDeclaredField("tiles");
        boxes.setAccessible(true);
        android.graphics.RectF[] tiles=(android.graphics.RectF[])boxes.get(map);
        PortfolioMap data=PortfolioMap.build(mode,sample.accounts,sample.holdings);
        check(tiles.length==data.parts.size() && data.total==sample.totalAssets(),"map accounts for every fen");
        for(int i=0;i<tiles.length;i++){
            android.graphics.RectF tile=tiles[i];
            check(!tile.isEmpty() && tile.left>=0 && tile.top>=0 && tile.right<=map.getWidth() &&
                    tile.bottom<=map.getHeight(),"tile fits "+i);
            double area=tile.width()*tile.height()/(map.getWidth()*map.getHeight());
            check(Math.abs(area-(double)data.parts.get(i).fen/data.total)<.00001,"proportional area "+i);
            for(int j=0;j<i;j++)check(!android.graphics.RectF.intersects(tile,tiles[j]),"disjoint "+i+" "+j);
            float x=tile.centerX()/map.getWidth(),y=tile.centerY()/map.getHeight();
            if(map.selected()==i)tapOrDrag(map,x,x,y);
            tapOrDrag(map,x,x,y);
            check(map.selected()==i && findPrefix(data.parts.get(i).description()+"，"+
                    ((DisplayMoney)field("money")).amount(data.parts.get(i).fen)+"，占").isSelected(),"linked legend "+i);
            tapOrDrag(map,x,x,y);
            check(map.selected()==-1,"deselect "+i);
        }
    }

    private void tapOrDrag(View view,float startX,float endX,float y){
        ui(()->{
            long start=SystemClock.uptimeMillis();
            int[] actions={MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP};
            for(int i=0;i<actions.length;i++){
                MotionEvent event=MotionEvent.obtain(start,start+i*16,actions[i],
                        (i==0?startX:endX)*view.getWidth(),y*view.getHeight(),0);
                view.dispatchTouchEvent(event);
                event.recycle();
            }
        });
    }
    private void checkSparseDays(){
        java.time.LocalDate end=java.time.LocalDate.parse(WealthStore.today());
        java.util.List<WealthStore.DailySnapshot> history=new java.util.ArrayList<>();
        for(int i:new int[]{-3,-2,0}){
            WealthStore.DailySnapshot d=new WealthStore.DailySnapshot();
            d.day=end.plusDays(i).toString();d.cashFen=i==0?70000:60000;history.add(d);
        }
        ui(()->{
            DisplayMoney usd=new DisplayMoney(true,"7.0");
            DailyBarsView sparse=new DailyBarsView(a,theme(),usd,history,3,end,null,theme().green,theme().red);
            check(sparse.day().gap()&&!sparse.day().comparable()&&sparse.day().delta()==0,"no return across gap");
            check(sparse.level()==1&&sparse.rising()==0&&sparse.falling()==0,"only adjacent days count");
            sparse.performClick();
            check(sparse.day().comparable()&&sparse.getContentDescription().toString().contains("0.00 USD"),"flat USD update");
            sparse.performClick();
            check("无记录".equals(DailyBarsView.state(sparse.day())),"absent day");
            WealthStore.Account only=new WealthStore.Account();
            only.id="one";only.kind="securities";only.cashFen=70000;
            PortfolioMap singlePart=PortfolioMap.build(PortfolioMap.Mode.ACCOUNT,
                    Collections.singletonList(only),Collections.emptyList());
            PortfolioMapView single=new PortfolioMapView(a,theme(),singlePart,usd);
            single.performClick();
            check(single.selected()==0&&single.getContentDescription().toString().contains("100.00 USD"),"one category in USD");
            single.performClick();check(single.selected()==-1,"single category deselects");
        });
    }

    private void checkHoldingInfoRows(){
        ui(()->{
            float scale=a.getResources().getDisplayMetrics().density;
            int height=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED);
            int width=View.MeasureSpec.makeMeasureSpec(Math.round(278*scale),View.MeasureSpec.EXACTLY);
            String[][] samples={{"单位成本 · CNY","3.77"},{"较昨收涨跌幅","-0.05%"},
                    {"24 小时涨跌幅","-0.05%"},{"当前市值","90,000,000,000,000.00"}};
            for(String[] sample:samples){
                MainActivity.HoldingInfoRow row=a.new HoldingInfoRow(sample[0],sample[1]);
                row.measure(width,height);row.layout(0,0,row.getMeasuredWidth(),row.getMeasuredHeight());
                TextView key=(TextView)row.getChildAt(0),value=(TextView)row.getChildAt(1);
                check(key.getLineCount()==1&&key.getLayout().getEllipsisCount(0)==0,"whole label "+sample[0]);
                check(value.getRight()<=row.getWidth()&&value.getBottom()<=row.getHeight()&&
                        value.getLayout().getLineEnd(value.getLineCount()-1)==sample[1].length(),"uncropped value "+sample[0]);
                if(sample[1].length()<10)check(value.getLeft()>=key.getRight()&&value.getLineCount()==1,"one-line detail "+sample[0]);
                else check(value.getTop()>=key.getBottom()||value.getLeft()>=key.getRight(),"large amount fits");
            }
        });
    }

    private void checkSealYear(){
        TextView seal=(TextView)field("yearStamp");
        String year=field("calendarMonth").toString().substring(0,4);
        android.graphics.Rect rect=new android.graphics.Rect();
        check(seal!=null && (year+" 年").contentEquals(seal.getContentDescription())
                && seal.getGlobalVisibleRect(rect) && rect.width()==seal.getWidth()
                && seal.getLineCount()==2 && seal.getLayout().getHeight()<=rect.height(),"visible year seal");
    }

    private void checkFlowLabels()throws Exception {
        MultiLayerSankeyView flow=(MultiLayerSankeyView)field("currentSankey");
        Field entries=flow.getClass().getDeclaredField("items");
        entries.setAccessible(true);
        int count=0;
        for(Object item:(java.util.List<?>)entries.get(flow)){
            AssetTree.Node node=(AssetTree.Node)item.getClass().getDeclaredField("node").get(item);
            String first=(String)item.getClass().getDeclaredField("firstLine").get(item);
            String last=(String)item.getClass().getDeclaredField("secondLine").get(item);
            String rendered=first+(last==null?"":last);
            check(node.name.replace(" ","").equals(rendered.replace(" ","")),"readable "+node.name);
            android.graphics.RectF box=(android.graphics.RectF)item.getClass().getDeclaredField("box").get(item);
            float height=item.getClass().getDeclaredField("contentHeight").getFloat(item);
            float margin=(box.height()-height)/2;
            check(margin>=5*flow.getResources().getDisplayMetrics().density
                    && box.top>=0 && box.bottom<=flow.getHeight(),"uncropped lines "+node.name);
            count++;
        }
        check(count>5,"nested labels");
    }
    private void checkMasthead(){
        View amount=findPrefix("总资产 1,286,408");
        check(amount!=null,"masthead amount present");
        // Compact landscape has a horizontal row inside the full-width colored masthead.
        View hero=(View)amount.getParent();
        while(hero.getParent()!=field("body")&&hero.getParent() instanceof View){
            hero=(View)hero.getParent();
        }
        android.graphics.Rect rect=new android.graphics.Rect();
        check(hero.getParent()==field("body")&&hero.getBackground()!=null
                &&hero.getGlobalVisibleRect(rect)&&rect.width()==viewport.getWidth()
                &&amount.getGlobalVisibleRect(rect)&&rect.width()==amount.getWidth(),"full width masthead and visible amount");
    }
    private void checkGrid(){
        // The first full week has both an outer Monday and an outer Sunday.
        String month=WealthStore.today().substring(0,7);
        for(int i=8;i<=14;i++){
            View day=findPrefix(month+String.format(Locale.ROOT,"-%02d，",i));
            android.graphics.Rect rect=new android.graphics.Rect();
            check(day!=null,"day present "+i);
            if(!day.getGlobalVisibleRect(rect)){
                // In landscape a complete week may initially be below the fold.
                ui(()->day.requestRectangleOnScreen(new android.graphics.Rect(0,0,day.getWidth(),day.getHeight()),true));
            }
            check(day.getGlobalVisibleRect(rect)&&rect.width()==day.getWidth(),"uncropped day "+i);
        }
    }
    private String contents(WealthStore store)throws Exception{
        org.json.JSONObject data=new org.json.JSONObject(store.exportJson());
        data.remove("exportedAt");
        return data.toString();
    }
    private void openPicker(){click("设置与备份");click("界面风格");}
    private void page(String name){clickView(findIn((View)field("navigationHost"),name,false));}
    private SketchStyle theme(){return (SketchStyle)field("sketch");}
    private Object field(String name){
        try {
            Field field=MainActivity.class.getDeclaredField(name);
            field.setAccessible(true);return field.get(a);
        } catch(Exception e){throw new RuntimeException(e);}
    }
    private void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private void ui(Runnable action){runOnMainSync(action);waitForIdleSync();}
    private void click(String text){
        View v=find(text);check(v!=null,"control "+text+" in "+theme().look);
        clickView(v);
    }
    private void clickView(View view){
        check(view!=null,"missing view");
        while(!view.isClickable() && view.getParent() instanceof View)view=(View)view.getParent();
        check(view.isEnabled()&&view.isClickable(),"enabled control "+theme().look+" "+view);
        ui(view::performClick);
    }
    private void back(){
        SystemClock.sleep(250);sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        waitForIdleSync();SystemClock.sleep(230);
    }
    private View find(String value){return findIn(root,value,false);}
    private View findPrefix(String value){return findIn(root,value,true);}
    private View findIn(View v,String value,boolean prefix){
        String desc=String.valueOf(v.getContentDescription());
        String text=v instanceof TextView?((TextView)v).getText().toString():"";
        if(prefix?(desc.startsWith(value)||text.startsWith(value)):(desc.equals(value)||text.equals(value)))return v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                View found=findIn(group.getChildAt(i),value,prefix);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private boolean contains(View v,String token){
        if(String.valueOf(v.getContentDescription()).contains(token))return true;
        if(v instanceof TextView && ((TextView)v).getText().toString().contains(token))return true;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)if(contains(group.getChildAt(i),token))return true;
        }
        return false;
    }
    private <T> T widget(View v,Class<T> type){
        if(type.isInstance(v))return type.cast(v);
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                T found=widget(group.getChildAt(i),type);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private void shot(String name)throws Exception{
        if(!capture)return;
        waitForIdleSync();
        SystemClock.sleep(name.endsWith("dialog")||name.endsWith("form")?470:160);
        Bitmap image=getUiAutomation().takeScreenshot();
        check(image!=null,"capture "+name);
        File dir=new File(getTargetContext().getFilesDir(),"theme-captures");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IllegalStateException("capture folder");
        try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){
            image.compress(Bitmap.CompressFormat.PNG,100,out);
        }
        image.recycle();
    }
}
