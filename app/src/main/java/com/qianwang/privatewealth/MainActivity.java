package com.qianwang.privatewealth;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import java.text.*;
import java.util.*;
import java.util.function.Consumer;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

public class MainActivity extends Activity {
    private WealthApp app; private WealthStore store;
    private LinearLayout root,body; private ScrollView viewport; private int tab=4; private String detailId=null;
    private boolean hidden=false,editing=false,night=false,preview=false;
    private Typeface figures,hand; private SketchStyle sketch;
    private boolean sankeyByAccount=false;
    private DisplayMoney money;
    private ArrayList<String> sankeyPath=new ArrayList<>();
    private int bg, surface, ink, muted, line, accent, pale, red, positive;
    private AlertDialog backupProgress;
    private AlertDialog backupConfirmation;
    private boolean choosingBackup;
    private boolean backupDeferredRender;
    private MultiLayerSankeyView currentSankey;
    private HorizontalScrollView sankeyCanvas;
    private String refreshSelection;
    private boolean sankeyExpanded;
    private int refreshSankeyScroll;
    private int distributionMode=0;
    private View distributionAnchor;
    private int statisticsDays=30;
    private TextView yearStamp;
    private YearMonth calendarMonth=YearMonth.from(LocalDate.parse(WealthStore.today()));
    private String calendarSelected;
    private boolean followToday=true;
    private String displayedDay;
    private List<WealthStore.DailySnapshot> displayedHistory;
    private boolean displayedPendingClose;
    private boolean calendarPercent;
    private boolean sankeyPage=false;
    private String sankeyAccountKey; private int sankeyCategory=-1;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private LinearLayout headerHost,navigationHost;
    private String renderedRoute;
    private boolean renderedSankeyByAccount;
    private View quoteRefreshButton;
    private TextView quoteLabel;
    private Consumer<String> backgroundStatus;
    private boolean checkingHistory;
    private boolean wide;
    private String displayedCurrency;
    private final Runnable onUpdate=()->{
        if(quoteRefreshButton!=null){quoteRefreshButton.setEnabled(!app.refreshing||preview);quoteRefreshButton.setAlpha(quoteRefreshButton.isEnabled()?1f:.4f);}
        syncVisibleDay();
    };
    private void refreshVisibleData(){
        if(body==null||viewport==null||app.loadError!=null)return;
        rememberDisplay();
        try{money=new DisplayMoney(getSharedPreferences("appearance",0).getBoolean("usd",false),getSharedPreferences("appearance",0).getString("fxRate",""));}catch(Exception e){money=new DisplayMoney(false,"");}
        refreshSelection=currentSankey==null?null:currentSankey.selectedKey();refreshSankeyScroll=sankeyCanvas==null?0:sankeyCanvas.getScrollX();
        currentSankey=null;sankeyCanvas=null;quoteLabel=null;
        body.setMinimumHeight(Math.max(body.getMinimumHeight(),body.getHeight()));body.removeAllViews();
        if(detailId!=null)accountDetail();else if(sankeyPage)sankey();else if(tab==0)overview();else if(tab==1)holdings();else if(tab==3)statistics();else calendar();
    }

    private String currencyKey(){
        SharedPreferences prefs=getSharedPreferences("appearance",0);
        return prefs.getBoolean("usd",false)?"usd/"+prefs.getString("fxRate",""):"cny";
    }
    private void rememberDisplay(){
        displayedDay=WealthStore.today();
        displayedHistory=store==null?null:store.dailySnapshots;
        displayedPendingClose=pendingClose(displayedHistory);
        displayedCurrency=currencyKey();
        if(followToday){
            calendarMonth=YearMonth.from(LocalDate.parse(displayedDay));
            calendarSelected=null;
        }
    }
    private static boolean pendingClose(List<WealthStore.DailySnapshot> days){
        return days!=null&&!days.isEmpty()&&days.get(days.size()-1).missingStockQuote();
    }
    private void syncVisibleDay(){
        if(preview||editing||app.backup.busy())return;
        if(settingsPage){updateBackgroundStatus();return;}
        if(app.loadError!=null)return;
        // An unchanged intraday quote can become overdue at the close while offline.
        if(!WealthStore.today().equals(displayedDay)||displayedHistory!=store.dailySnapshots
                ||displayedPendingClose!=pendingClose(displayedHistory)||!currencyKey().equals(displayedCurrency))
            refreshVisibleData();
        else if(quoteLabel!=null&&!app.refreshing)quoteLabel.setText(quoteText());
    }

    private final Runnable ticker=new Runnable(){public void run(){if(!preview&&!app.backup.busy()){app.refreshFx(false,null);app.refresh(null);syncVisibleDay();}handler.postDelayed(this,60000);}};

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        sankeyByAccount=getPreferences(0).getBoolean("sankeyByAccount",false);
        app=(WealthApp)getApplication();store=app.store;tab=navOrder()[0];
        hidden=getPreferences(0).getBoolean("hide",false);
        calendarPercent=getPreferences(0).getBoolean("calendarPercent",false);
        amberMode=PortfolioMap.Mode.from(getSharedPreferences("appearance",0).getString("amberMode",null));
        if(saved!=null){ArrayList<String> path=saved.getStringArrayList("sankeyPath");if(path!=null)sankeyPath=path;tab=saved.getInt("tab",navOrder()[0]);settingsPage=saved.getBoolean("settingsPage",false);navigationSettingsPage=saved.getBoolean("navigationSettingsPage",false);if(tab==2)tab=0;detailId=saved.getString("detail");sankeyPage=saved.getBoolean("sankeyPage",false);sankeyAccountKey=saved.getString("sankeyAccountKey");sankeyCategory=saved.getInt("sankeyCategory",-1);statisticsDays=saved.getInt("statisticsDays",30);calendarMonth=YearMonth.parse(saved.getString("calendarMonth",calendarMonth.toString()));calendarSelected=saved.getString("calendarSelected");calendarPercent=saved.getBoolean("calendarPercent",false);choosingBackup=saved.getBoolean("choosingBackup",false);}
        if(saved!=null) {
            followToday=saved.getBoolean("followToday",true);
            appearancePage=saved.getBoolean("appearancePage",false);
            overviewDays=saved.getInt("overviewDays",30);
            distributionMode=saved.getInt("distributionMode",0);
            moonAccount=saved.getString("moonAccount");
            amberFocus=saved.getString("amberSelection");
            tideDays=saved.getInt("tideDays",14);
            tideDate=saved.getString("tideDate");
        }
        palette();
        if(saved!=null&&saved.getBoolean("preview",false)){
            createPreview();sankeyPage=saved.getBoolean("sankeyPage",false);detailId=saved.getString("detail");
        }
        render();scheduleQuotes();
    }
    @Override protected void onResume(){
        super.onResume();
        app.listeners.add(onUpdate);
        app.backup.listen(this::backupChanged);
        syncVisibleDay();
        if(!preview && !app.backup.busy()) {
            app.refreshOnOpen();
            app.refreshFx(false,null);
        }
        handler.postDelayed(ticker,60000);
    }
    @Override protected void onPause(){super.onPause();app.listeners.remove(onUpdate);app.backup.listen(null);if(backupConfirmation!=null){backupConfirmation.dismiss();backupConfirmation=null;}if(backupProgress!=null){backupProgress.dismiss();backupProgress=null;}handler.removeCallbacks(ticker);}
    @Override protected void onSaveInstanceState(Bundle out){out.putBoolean("appearancePage",appearancePage);out.putInt("overviewDays",overviewDays);out.putInt("distributionMode",distributionMode);out.putString("moonAccount",moonAccount);out.putString("amberSelection",amberFocus);out.putInt("tideDays",tideDays);out.putString("tideDate",tideDate);out.putBoolean("settingsPage",settingsPage);out.putBoolean("navigationSettingsPage",navigationSettingsPage);out.putBoolean("choosingBackup",choosingBackup);out.putStringArrayList("sankeyPath",sankeyPath);out.putBoolean("sankeyPage",sankeyPage);out.putString("sankeyAccountKey",sankeyAccountKey);out.putInt("sankeyCategory",sankeyCategory);out.putInt("statisticsDays",statisticsDays);out.putString("calendarMonth",calendarMonth.toString());out.putString("calendarSelected",calendarSelected);out.putBoolean("followToday",followToday);out.putBoolean("calendarPercent",calendarPercent);out.putBoolean("preview",preview);out.putInt("tab",tab);out.putString("detail",detailId);super.onSaveInstanceState(out);}
    @Override public void onBackPressed(){if(settingsPage){leaveSettings();}else if(detailId!=null){detailId=null;render();}else if(sankeyPage){if(!sankeyPath.isEmpty())sankeyPath.remove(sankeyPath.size()-1);else sankeyPage=false;sankeyAccountKey=null;render();}else if(tab!=navOrder()[0]){tab=navOrder()[0];render();}else if(preview)exitPreview();else super.onBackPressed();}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(focused)applySystemBars(getWindow());}
    private void applySystemBars(Window window){
        // A floating dialog draws a dark scrim behind the system status bar.
        boolean lightStatus=window==getWindow()&&!night&&!sketch.blue;
        if(Build.VERSION.SDK_INT>=30){
            WindowInsetsController c=window.getInsetsController();
            int status=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
            int nav=WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(c!=null)c.setSystemBarsAppearance((lightStatus?status:0)|(night?0:nav),status|nav);
        } else {
            window.getDecorView().setSystemUiVisibility((lightStatus?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:0)
                    |(night?0:View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
        }
    }
    private void palette(){
        sketch=new SketchStyle(this);
        night=sketch.night; bg=sketch.paper; surface=sketch.surface; ink=sketch.ink;
        muted=sketch.muted; line=sketch.line; accent=sketch.accent; pale=sketch.pale;
        red=sketch.red; positive=sketch.green; hand=sketch.body; figures=sketch.digits;
    }
    private String screenRoute(){return (preview?"preview/":"ledger/")+(settingsPage?(appearancePage?"appearance":navigationSettingsPage?"navigation":"settings"):detailId!=null?"account/"+detailId:sankeyPage?"sankey":"tab/"+tab);}
    private void ensureScreenShell(){
        if(root!=null)return;
        root=new ScreenRoot();headerHost=column();navigationHost=column();
        root.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        viewport=new ScrollView(this);viewport.setFillViewport(true);viewport.setClipToPadding(false);viewport.setVerticalScrollBarEnabled(false);
        body=column();body.setClipToPadding(false);viewport.addView(body);
        wide=getResources().getConfiguration().screenWidthDp>=600;
        if(wide){
            root.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout page=column();
            root.addView(navigationHost,new LinearLayout.LayoutParams(-2,-1));
            root.addView(page,new LinearLayout.LayoutParams(0,-1,1));
            page.addView(headerHost);page.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
        }else{
            root.addView(headerHost);root.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));root.addView(navigationHost);
        }
        setContentView(root);root.requestApplyInsets();
    }
    private void render(){
        if(isFinishing())return;
        // Backup workers may hold the store lock or publish restored lists.
        // Do not read the ledger until their main-thread completion callback.
        if(app.backup.busy()){
            backupDeferredRender=true;
            if(root==null){ensureScreenShell();root.setBackgroundColor(bg);}
            return;
        }
        backupDeferredRender=false;
        rememberDisplay();
        String route=screenRoute();boolean samePage=route.equals(renderedRoute);
        if(samePage&&sankeyPage&&renderedSankeyByAccount==sankeyByAccount&&currentSankey!=null){refreshSelection=currentSankey.selectedKey();refreshSankeyScroll=sankeyCanvas==null?0:sankeyCanvas.getScrollX();}
        currentSankey=null;sankeyCanvas=null;quoteRefreshButton=null;quoteLabel=null;backgroundStatus=null;
        try{money=new DisplayMoney(getSharedPreferences("appearance",0).getBoolean("usd",false),getSharedPreferences("appearance",0).getString("fxRate",""));}catch(Exception e){money=new DisplayMoney(false,"");}
        ensureScreenShell();
        body.setMinimumHeight(samePage?Math.max(body.getMinimumHeight(),body.getHeight()):0);
        if(!samePage)viewport.scrollTo(0,0);
        headerHost.removeAllViews();navigationHost.removeAllViews();body.removeAllViews();
        distributionAnchor=null;
        renderedRoute=route;renderedSankeyByAccount=sankeyByAccount;
        root.setBackground(sketch.paper(getResources().getDisplayMetrics().density));
        root.invalidate();
        int side=gutter();
        boolean front=onOverview();
        body.setPadding(side,dp(front?(sketch.blue||sketch.tide||sketch.moon?0:14):16),side,dp(28));
        getWindow().setBackgroundDrawable(new ColorDrawable(bg));
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(bg);
        applySystemBars(getWindow());
        renderHeader(front);
        if(!settingsPage&&app.loadError!=null&&!preview){empty("数据暂时无法读取",app.loadError,"导入备份",this::chooseImport);return;}
        if(settingsPage){if(appearancePage)themeChoices();else if(navigationSettingsPage)navigationSettings();else settingsHome();}else if(detailId!=null)accountDetail();else if(sankeyPage)sankey();else if(tab==0)overview();else if(tab==1)holdings();else if(tab==3)statistics();else calendar();
        if(!settingsPage)navigation();
    }
    private boolean onOverview() {
        return !settingsPage && !sankeyPage && detailId == null && tab == 0;
    }
    private boolean shortLandscape(){
        return wide&&getResources().getConfiguration().screenHeightDp<520;
    }
    private boolean needsRoom(){
        return getResources().getConfiguration().screenWidthDp<375||getResources().getConfiguration().fontScale>1.1f;
    }
    private int gutter() {
        int width=getResources().getConfiguration().screenWidthDp-(wide&&!settingsPage?92:0);
        return dp(Math.max((width-580)/2, width<360 ? 14 : sketch.seal ? 19 : 22));
    }

    /** Paint the status bar inset separately, without replacing the persistent screen root. */
    private final class ScreenRoot extends LinearLayout {
        ScreenRoot() { super(MainActivity.this); setOrientation(VERTICAL); setWillNotDraw(false); }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            if(sketch.blue||sketch.tide) {
                Paint paint=new Paint(); paint.setColor(sketch.masthead());
                c.drawRect(0,0,getWidth(),getPaddingTop(),paint);
            }
        }
    }

    private String screenTitle() {
        if(settingsPage)return appearancePage?"界面风格":navigationSettingsPage?"底部导航":"设置与数据";
        if(detailId!=null)return "账户详情";
        if(sankeyPage)return "资产桑基图";
        if(tab==4)return "资产日历";
        if(tab==1)return "资产持仓";
        if(tab==3)return "资产统计";
        switch(sketch.look) {
            case PENCIL: return "我的资产手帐";
            case MOON: return "资产构成";
            case SEAL: return "资产月历";
            case AMBER: return "资产版图";
            case TIDE: return "每日增减";
            default: return "Gather";
        }
    }

    private void setStampYear(int year) {
        if (yearStamp == null) return;
        String digits=String.format(Locale.ROOT,"%04d",year);
        StringBuilder mark=new StringBuilder();
        for(int i=0;i<4;i++) {
            if(i==2)mark.append('\n');
            mark.append("〇一二三四五六七八九".charAt(digits.charAt(i)-'0'));
        }
        yearStamp.setText(mark);
        yearStamp.setContentDescription(digits+" 年");
    }

    private void renderHeader(boolean front) {
        yearStamp=null;
        LinearLayout top=row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        boolean back=settingsPage||detailId!=null||sankeyPage;
        int side=gutter(), color=sketch.onMasthead();
        top.setPadding(Math.max(0,side-(back?dp(14):0)),dp(4),Math.max(0,side-dp(13)),dp(4));
        if(sketch.blue||sketch.tide)top.setBackgroundColor(sketch.masthead());
        if(back)top.addView(iconButton("back","返回",color,this::onBackPressed));
        if(!back&&!sketch.seal&&(!preview||tab!=1||getResources().getConfiguration().screenWidthDp>=395)){
            String mark=sketch.moon?"phase":sketch.blue?"marketMark":sketch.tide?"tideMark":
                    sketch.amber?"mapMark":sketch.pencil?"pencilMark":"mint";
            top.addView(new Icon(this,mark,sketch.blue?color:accent),new LinearLayout.LayoutParams(dp(22),dp(22)));
            top.addView(new Space(this),new LinearLayout.LayoutParams(dp(7),1));
        }
        LinearLayout label=row();
        label.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(screenTitle(),front?(sketch.pencil||sketch.seal?26:24):21,color,true);
        title.setMinHeight(dp(48));title.setGravity(Gravity.CENTER_VERTICAL);title.setMaxLines(1);
        title.setAutoSizeTextTypeUniformWithConfiguration(13,front?(sketch.pencil||sketch.seal?26:24):21,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        if("Gather".equals(screenTitle())){title.setTypeface(sketch.headline);title.setLetterSpacing(-.035f);}
        if(sketch.seal&&!back) {
            // The title can shrink to fit. The seal stays attached to its trailing edge.
            label.setBaselineAligned(false);
            label.addView(title,new LinearLayout.LayoutParams(-2,-2,1));
            yearStamp=text("",11,sketch.onAccent,false);
            yearStamp.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,11);
            yearStamp.setLineSpacing(0,1);
            yearStamp.setGravity(Gravity.CENTER);
            yearStamp.setBackgroundColor(accent);
            setStampYear(YearMonth.from(LocalDate.parse(WealthStore.today())).getYear());
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(31),dp(31));
            lp.leftMargin=dp(7);
            label.addView(yearStamp,lp);
            FrameLayout slot=new FrameLayout(this);
            slot.addView(label,new FrameLayout.LayoutParams(-2,-2,Gravity.START|Gravity.CENTER_VERTICAL));
            top.addView(slot,weight());
        } else {
            label.addView(title);
            top.addView(label,weight());
        }
        if(appearancePage) {
            TextView show=textAction("看总览",()->{
                settingsPage=appearancePage=false;detailId=null;sankeyPage=false;tab=0;render();
            });
            show.setTextColor(sketch.blue?color:accent);
            top.addView(show);
        } else if(!settingsPage) {
            if(preview) {
                TextView demo=textAction("示例",this::exitPreview);
                demo.setTextColor(sketch.blue?color:ink);
                demo.setBackground(insetShape(SketchStyle.mix(sketch.masthead(),color,.09f),9,2,10));
                demo.setContentDescription("示例预览，点击退出，示例不计入你的资产");
                demo.setPadding(dp(5),0,dp(5),0);
                top.addView(demo);
            }
            if(tab==1 && detailId==null) {
                View refresh=iconButton("refresh",preview?"示例行情说明":app.refreshing?"行情更新中":"刷新行情",color,()->{
                    if(preview)message("此页为静态示例行情，不是你的实际持仓或当前价格。");else app.refresh(null);
                });
                quoteRefreshButton=refresh;
                refresh.setEnabled(!app.refreshing||preview);refresh.setAlpha(refresh.isEnabled()?1f:.4f);
                top.addView(refresh);
            }
            top.addView(iconButton("eye",hidden?"显示金额":"隐藏金额",color,()->{
                hidden=!hidden;getPreferences(0).edit().putBoolean("hide",hidden).apply();render();
            }));
            top.addView(iconButton("settings","设置与备份",color,this::settings));
        }
        headerHost.addView(top);
        if(sketch.seal||sketch.pencil){
            LinearLayout rules=column();rules.setPadding(side,0,side,0);
            if(sketch.seal) {
                View strong=new View(this);strong.setBackgroundColor(ink);
                rules.addView(strong,new LinearLayout.LayoutParams(-1,dp(1.5f)));space(rules,1);
            }
            if(sketch.pencil){View rule=new View(this);rule.setBackground(sketch.pencilRule(density()));rules.addView(rule,new LinearLayout.LayoutParams(-1,dp(4)));}
            else divider(rules);
            headerHost.addView(rules);
        } else if(!front&&!sketch.blue)divider(headerHost);
    }

    private void overview(){
        if(store.accounts.isEmpty()&&store.dailySnapshots.isEmpty()){welcome();return;}
        switch(sketch.look){
            case MINT:
                totalBlock();overviewTrend(158);space(body,13);divider(body);
                frontSection("我的账户","查看分布",this::showDistribution);
                accountStrip();
                break;
            case MOON:
                moonOverview();
                break;
            case PENCIL:
                totalBlock();pencilOverview();
                break;
            case SEAL:
                sealOverview();
                break;
            case BLUE:
                totalBlock();positionsOverview();overviewTrend(124);
                break;
            case AMBER:
                totalBlock();amberOverview();
                break;
            case TIDE:
                totalBlock();tideOverview();
                break;
        }
        if(!sketch.moon){
            if(sketch.look!=SketchStyle.Look.MINT)section("我的账户","添加资产",this::addAssetMenu);
            int index=0;
            long total=store.totalAssets();
            for(WealthStore.Account a:store.accounts)accountRow(a,index++,total);
        }
        space(body,10);
        LinearLayout actions=row();
        actions.setGravity(Gravity.CENTER);
        if(sketch.look==SketchStyle.Look.MINT)actions.addView(textAction("添加资产",this::addAssetMenu));
        if(!store.accounts.isEmpty()){
            actions.addView(textAction("记收入",()->incomeForm(null)));
            actions.addView(textAction("资金划转",this::transferForm));
        }
        body.addView(actions);
        if(!sketch.amber){
            space(body,22);
            LinearLayout split=row();
            split.addView(metric("资金余额",amount(store.totalCash()),ink),weight());
            split.addView(metric("持仓市值",amount(store.totalMarketValue()),ink),weight());
            body.addView(split);
        }
        if(!store.holdings.isEmpty()){
            space(body,22);marketMetrics();
            if(!sketch.blue)quoteLine();
        }
    }

    private void amberOverview(){
        frontSection("资产构成","查看分布",()->{
            distributionMode=amberMode==PortfolioMap.Mode.ACCOUNT?1:amberMode==PortfolioMap.Mode.HOLDING?2:0;
            showDistributionAtSelection();
        });
        if(hidden){
            privacyRow();
            return;
        }
        if(store.totalAssets()<=0){
            amberFocus=null;
            body.addView(text("有余额或持仓后，这里会显示资产构成。",14,muted,false));
            return;
        }
        LinearLayout modes=row(), panel=column();
        modes.setBackground(shape(sketch.chartSurface,7));
        for(PortfolioMap.Mode mode:PortfolioMap.Mode.values()){
            TextView choice=text(mode.label,14,muted,true);
            choice.setGravity(Gravity.CENTER);
            choice.setMinimumHeight(dp(48));
            choice.setFocusable(true);
            choice.setContentDescription("资产版图，"+mode.label);
            styleChoice(choice,mode==amberMode,3);
            choice.setOnClickListener(v->{
                if(amberMode==mode)return;
                amberMode=mode;
                amberFocus=null;
                getSharedPreferences("appearance",0).edit().putString("amberMode",mode.name()).apply();
                for(int i=0;i<modes.getChildCount();i++){
                    TextView item=(TextView)modes.getChildAt(i);
                    styleChoice(item,item==choice,3);
                }
                // Replace just the map and its legend. The header, scroll view and accounts stay attached.
                panel.removeAllViews();
                amberMap(panel);
            });
            modes.addView(choice,weight());
        }
        body.addView(modes);
        space(body,10);
        body.addView(panel);
        amberMap(panel);
    }

    private void amberMap(LinearLayout panel){
        PortfolioMap data=PortfolioMap.build(amberMode,store.accounts,store.holdings);
        PortfolioMapView map=new PortfolioMapView(this,sketch,data,money);
        int height=wide?242:208;
        if(shortLandscape()){
            // Leave room above the gesture inset for the complete map and its mode control.
            height=Math.max(104,Math.min(157,getResources().getConfiguration().screenHeightDp-288));
        }
        panel.addView(map,new LinearLayout.LayoutParams(-1,dp(height)));
        space(panel,9);
        panel.addView(new AmberLegend(data,map));
    }

    /** All positions remain on the map. Bound the number of Android rows for large portfolios. */
    private final class AmberLegend extends LinearLayout {
        private static final int PAGE_SIZE=6;
        private final PortfolioMap data;
        private final PortfolioMapView map;
        private final LinearLayout rows=column();
        private final TextView previous,next,counter;
        private int page=-1;

        AmberLegend(PortfolioMap data,PortfolioMapView map){
            super(MainActivity.this);
            this.data=data;
            this.map=map;
            setOrientation(VERTICAL);
            if(data.parts.size()>PAGE_SIZE){
                LinearLayout controls=row();
                controls.setGravity(Gravity.CENTER_VERTICAL);
                previous=textAction("上一页",()->turnPage(page-1));
                next=textAction("下一页",()->turnPage(page+1));
                counter=text("",13,muted,false);
                counter.setGravity(Gravity.CENTER);
                controls.addView(previous);
                controls.addView(counter,weight());
                controls.addView(next);
                addView(controls);
            }else previous=next=counter=null;
            addView(rows);
            map.setListener(this::focus);
            focus(data.indexOf(amberFocus));
        }

        private void turnPage(int target){
            if(target<0||target*PAGE_SIZE>=data.parts.size())return;
            showPage(target);
            focus(-1);
        }

        private void showPage(int target){
            page=target;
            int start=page*PAGE_SIZE, end=Math.min(start+PAGE_SIZE,data.parts.size());
            rows.removeAllViews();
            for(int i=start;i<end;i++)rows.addView(entry(i));
            if(counter!=null){
                counter.setText((page+1)+" / "+((data.parts.size()+PAGE_SIZE-1)/PAGE_SIZE));
                previous.setEnabled(page>0);
                next.setEnabled(end<data.parts.size());
                previous.setAlpha(previous.isEnabled()?1f:.4f);
                next.setAlpha(next.isEnabled()?1f:.4f);
            }
        }

        private void focus(int index){
            map.select(index);
            amberFocus=index<0?null:data.parts.get(index).key;
            int target=index<0?Math.max(page,0):index/PAGE_SIZE;
            if(target!=page)showPage(target);
            for(int i=0;i<rows.getChildCount();i++){
                View item=rows.getChildAt(i);
                boolean active=index==page*PAGE_SIZE+i;
                item.setSelected(active);
                item.setBackground(active?shape(pale,7):selectable());
            }
        }

        private View entry(int index){
            PortfolioMap.Part part=data.parts.get(index);
            LinearLayout item=row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(8),dp(4),dp(8),dp(4));
            item.setMinimumHeight(dp(52));
            View key=new View(MainActivity.this);
            key.setBackground(shape(map.fill(index),3));
            item.addView(key,new LinearLayout.LayoutParams(dp(13),dp(13)));
            LinearLayout labels=column();
            labels.setPadding(dp(9),0,dp(5),0);
            TextView name=text(part.label,14,ink,true);
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            labels.addView(name);
            if(!part.detail.isEmpty()){
                TextView detail=text(part.detail,12,muted,false);
                detail.setMaxLines(1);
                detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
                labels.addView(detail);
            }
            String amount=amount(part.fen), share=map.share(index);
            TextView value=number(amount,17,ink);
            value.setGravity(Gravity.END);
            fit(value,10,17);
            TextView percent=number(share,14,muted);
            percent.setGravity(Gravity.END);
            fit(percent,10,14);
            if(needsRoom()||amount.length()>14){
                LinearLayout figures=column();
                figures.addView(value);
                space(figures,2);
                figures.addView(percent);
                item.addView(labels,weight());
                item.addView(figures,new LinearLayout.LayoutParams(0,-2,1.22f));
            }else{
                item.addView(labels,weight());
                item.addView(value,new LinearLayout.LayoutParams(0,-2,1.1f));
                percent.setPadding(dp(6),0,0,0);
                item.addView(percent,new LinearLayout.LayoutParams(dp(67),-2));
            }
            item.setContentDescription(part.description()+"，"+amount+"，占 "+share);
            item.setOnClickListener(v->focus(map.selected()==index?-1:index));
            item.setFocusable(true);
            return item;
        }
    }

    private void privacyRow(){
        TextView reveal=textAction("金额已隐藏 · 点击显示",()->{
            hidden=false;getPreferences(0).edit().putBoolean("hide",false).apply();render();
        });
        reveal.setBackground(shape(sketch.chartSurface,12));
        reveal.setMinimumHeight(dp(68));
        body.addView(reveal);
    }

    private void tideOverview(){
        if(hidden){privacyRow();return;}
        LinearLayout panel=column();body.addView(panel);
        tideContent(panel);
    }

    private void tideContent(LinearLayout panel){
        LocalDate today=LocalDate.parse(WealthStore.today());
        DailyBarsView chart=new DailyBarsView(this,sketch,money,store.dailySnapshots,
                tideDays,today,tideDate,changeColor(1),changeColor(-1));
        LinearLayout ranges=row();ranges.setGravity(Gravity.CENTER_VERTICAL);
        TextView rangeTitle=sectionTitle("变化明细");fit(rangeTitle,12,17);
        ranges.addView(rangeTitle,weight());
        for(int days:new int[]{7,14,30}){
            TextView b=textAction(days+" 天",()->{
                if(days==tideDays)return;
                tideDays=days;
                panel.removeAllViews();tideContent(panel);
            });
            b.setPadding(dp(8),0,dp(8),0);
            styleChoice(b,days==tideDays,7);
            b.setContentDescription("增减近 "+days+" 天");
            ranges.addView(b);
        }
        panel.addView(ranges);
        LinearLayout current=row();current.setMinimumHeight(dp(shortLandscape()?48:55));current.setGravity(Gravity.CENTER_VERTICAL);
        TextView date=text("",14,ink,true), amount=number("",21,ink), change=number("",14,ink);
        fit(date,11,14);fit(amount,11,21);fit(change,10,14);
        amount.setGravity(Gravity.END);change.setGravity(Gravity.END);
        current.addView(date,new LinearLayout.LayoutParams(0,-2,.70f));
        current.addView(amount,new LinearLayout.LayoutParams(0,-2,1.12f));
        change.setPadding(dp(6),0,0,0);
        current.addView(change,new LinearLayout.LayoutParams(0,-2,.62f));
        current.addView(new Icon(this,"chevronRight",accent),new LinearLayout.LayoutParams(dp(18),dp(18)));
        current.setBackground(selectable());
        current.setOnClickListener(v->{
            AssetCalendar.Day d=chart.day();
            if(d.current!=null)snapshotInfo(d.current);
            else openCalendarDay(d.date);
        });
        Runnable show=()->{
            AssetCalendar.Day d=chart.day();
            tideDate=today.equals(d.date)?null:d.date.toString();
            date.setText(d.date.format(DateTimeFormatter.ofPattern("M 月 d 日",Locale.CHINA)));
            String state=DailyBarsView.state(d);
            amount.setText(d.comparable()?signed(d.delta()):state);
            amount.setTextColor(changeColor(d.delta()));
            change.setText(d.comparable()?changePercent(d.previous.totalFen(),d.current.totalFen()):"");
            change.setTextColor(changeColor(d.delta()));
            current.setContentDescription(chart.getContentDescription()+(d.current!=null?"，查看记录":"，查看日历"));
        };
        chart.setListener(index->show.run());show.run();
        panel.addView(current);
        panel.addView(chart,new LinearLayout.LayoutParams(-1,dp(shortLandscape()?138:wide?218:180)));
        space(panel,8);
        addDayCounts(panel,chart.rising(),chart.falling(),chart.level(),()->openCalendarDay(chart.day().date));
    }

    private void openCalendarDay(LocalDate day){
        calendarMonth=YearMonth.from(day);calendarSelected=day.toString();
        followToday=calendarSelected.equals(WealthStore.today())&&!store.dailySnapshots.isEmpty()
                &&calendarSelected.equals(store.dailySnapshots.get(store.dailySnapshots.size()-1).day);
        tab=4;render();
    }

    private void addDayCounts(LinearLayout target,int up,int down,int equal,Runnable action){
        LinearLayout totals=row();totals.setGravity(Gravity.CENTER_VERTICAL);
        totals.setMinimumHeight(dp(48));
        String[] names={"上涨","下跌","持平"};
        int[] counts={up,down,equal};
        for(int i=0;i<3;i++){
            TextView label=text(names[i]+" "+counts[i]+" 天",13,changeColor(i==0?1:i==1?-1:0),true);
            label.setGravity(Gravity.CENTER);fit(label,10,13);
            totals.addView(label,weight());
        }
        if(action!=null){
            totals.setOnClickListener(v->action.run());
            totals.setContentDescription("上涨 "+up+" 天，下跌 "+down+" 天，持平 "+equal+" 天，查看日历");
            totals.addView(new Icon(this,"chevronRight",accent),new LinearLayout.LayoutParams(dp(18),dp(18)));
        }
        totals.setBackground(shape(sketch.chartSurface,12));
        target.addView(totals);
    }

    private void showStatistics(){tab=3;statisticsDays=30;render();}
    private void showDistribution(){
        distributionMode=1;showDistributionAtSelection();
    }
    private void showDistributionAtSelection(){
        showStatistics();
        if(distributionAnchor!=null){
            View selected=distributionAnchor;
            viewport.post(()->{if(distributionAnchor==selected&&tab==3&&!settingsPage)viewport.scrollTo(0,selected.getTop());});
        }
    }
    private void showFlow(){
        sankeyPage=true;sankeyPath.clear();sankeyAccountKey=null;sankeyCategory=-1;render();
    }
    private TextView sectionTitle(String title){
        TextView name=text(title,sketch.pencil?21:17,ink,true);
        if(sketch.pencil){
            name.setBackground(new Highlight(name));
            name.setPadding(0,dp(1),dp(3),dp(3));
        }else if(sketch.seal)name.setLetterSpacing(.055f);
        if(Build.VERSION.SDK_INT>=28)name.setAccessibilityHeading(true);
        return name;
    }

    private void frontSection(String title,String action,Runnable run){
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(sectionTitle(title));
        header.addView(new Space(this),weight());
        if(action!=null){
            TextView more=textAction(action,run);
            more.setPadding(dp(8),0,dp(3),0);
            header.addView(more);
            header.addView(new Icon(this,"chevronRight",accent),new LinearLayout.LayoutParams(dp(14),dp(14)));
        }
        body.addView(header);
    }

    private void styleChoice(TextView option,boolean selected,int inset){
        option.setSelected(selected);
        option.setTextColor(selected?sketch.selectionInk():muted);
        option.setBackground(selected?insetShape(sketch.selectionFill(),10,1,inset):selectable());
    }

    private final class Highlight extends ColorDrawable {
        final TextView owner;
        Highlight(TextView title){owner=title;}
        @Override public void draw(Canvas canvas){
            Rect r=getBounds();Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(sketch.blueInk?sketch.chartColor(0):sketch.night?0xff80582f:0xffffdd86);
            float end=Math.min(r.width(),owner.getPaint().measureText(owner.getText().toString())+dp(4));
            if(sketch.blueInk)p.setColor(blendColor(bg,sketch.chartColor(0),.38f));
            canvas.save();canvas.rotate(-2,end/2,r.bottom);
            canvas.drawOval(0,r.bottom-dp(9),end,r.bottom-dp(1),p);canvas.restore();
        }
    }

    private CharSequence majorAmount(long value){
        String raw=(money.usd?"$ ":"¥ ")+amount(value);
        SpannableString result=new SpannableString(raw);
        result.setSpan(new RelativeSizeSpan(.52f),0,2,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int decimal=raw.lastIndexOf('.');
        if(decimal>=0)result.setSpan(new RelativeSizeSpan(.62f),decimal,raw.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    private void totalBlock(){
        LinearLayout hero=column();
        int color=sketch.onMasthead();
        if(sketch.blue||sketch.tide){
            GradientDrawable mast=new GradientDrawable();mast.setColor(sketch.masthead());
            float radius=dp(sketch.tide?32:20);
            mast.setCornerRadii(new float[]{0,0,0,0,radius,radius,radius,radius});
            hero.setBackground(mast);
            hero.setPadding(gutter(),dp(shortLandscape()?0:11),gutter(),dp(shortLandscape()?10:23));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
            p.setMargins(-gutter(),0,-gutter(),0);
            body.addView(hero,p);
        }else body.addView(hero);
        if(!sketch.pencil&&!shortLandscape()){
            hero.addView(text("总资产 · "+money.code(),13,sketch.blue?0xffe1ecff:muted,false));
            space(hero,5);
        } else space(hero,5);
        int size=shortLandscape()?31:sketch.pencil?49:sketch.amber?47:sketch.blue?42:44;
        TextView total=number("",size,color);
        total.setTypeface(sketch.pencil?figures:sketch.headline);
        if(!sketch.pencil)total.setLetterSpacing(-.025f);
        total.setText(majorAmount(store.totalAssets()));
        total.setContentDescription("总资产 "+(hidden?"已隐藏":amount(store.totalAssets())+" "+money.code()));
        fit(total,12,size);
        LinearLayout change=row();change.setGravity(Gravity.CENTER_VERTICAL);
        HeroChange delta=new HeroChange();
        int tint=sketch.blue?0xffe1ecff:muted;
        if(delta.comparable&&!hidden) tint=sketch.blue?onBlueChange(delta.value):changeColor(delta.value);
        TextView label=text(delta.label,sketch.pencil?16:13,sketch.blue?0xffe1ecff:muted,false);
        change.addView(label);
        if(delta.comparable){
            TextView diff=number("  "+signed(delta.value)+"   "+delta.percent,sketch.pencil?20:15,tint);
            fit(diff,10,sketch.pencil?20:15);
            change.addView(diff,weight());
        }
        if(shortLandscape()){
            LinearLayout compact=row();compact.setGravity(Gravity.CENTER_VERTICAL);
            compact.addView(total,new LinearLayout.LayoutParams(0,-2,1.25f));
            compact.addView(change,weight());
            hero.addView(compact);
        }else{
            hero.addView(total);space(hero,6);
            hero.addView(change);
        }
        space(body,shortLandscape()?4:sketch.pencil?17:12);
    }

    private final class HeroChange {
        final String label,percent;
        final long value;
        final boolean comparable;
        HeroChange(){
            List<WealthStore.DailySnapshot> history=store.dailySnapshots;
            int n=history.size();
            if(n<2){
                comparable=false;value=0;label=n==0?"等待第一条记录":"已开始记录 · 累积两天即可对比";percent="";return;
            }
            WealthStore.DailySnapshot last=history.get(n-1),previous=history.get(n-2);
            comparable=!last.pendingChange(previous);
            if(!comparable){
                value=0;label=last.missingStockQuote()?"估值待核对":"上次估值待核对";percent="";return;
            }
            boolean adjacent=LocalDate.parse(previous.day).plusDays(1).toString().equals(last.day);
            label=last.day.equals(WealthStore.today())?(adjacent?"今日":"较上次记录"):"最近记录变化";
            value=last.totalFen()-previous.totalFen();percent=changePercent(previous.totalFen(),last.totalFen());
        }
    }

    private int onBlueChange(long amount){
        return amount==0?Color.WHITE:(amount>0)==redGains()?0xffffc5c4:0xffa5ffda;
    }

    private void overviewTrend(int height){
        LinearLayout panel=column();body.addView(panel);trendContent(panel,height);
    }
    private void trendContent(LinearLayout panel,int height){
        List<WealthStore.DailySnapshot> days=historyInRange(overviewDays);
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tabs=row();
        TextView label=text("",12,muted,false);
        TextView val=number("",13,ink);
        LinearLayout summary=row();summary.setGravity(Gravity.CENTER_VERTICAL);
        summary.addView(label);summary.addView(val,weight());
        boolean comparable=comparableRange(days);
        long diff=comparable?days.get(days.size()-1).totalFen()-days.get(0).totalFen():0;
        label.setText("期间变化  ");
        fit(val,9,13);val.setText(comparable?signed(diff):"—");
        val.setTextColor(hidden||!comparable?muted:changeColor(diff));
        boolean narrow=needsRoom();
        if(narrow){
            summary.setOrientation(LinearLayout.VERTICAL);
            summary.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            val.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));label.setPadding(0,0,0,dp(2));
        }
        summary.setMinimumHeight(dp(48));summary.setBackground(selectable());
        summary.setOnClickListener(v->{tab=3;statisticsDays=overviewDays;render();});
        for(int range:new int[]{7,30,90}){
            boolean selected=range==overviewDays;
            TextView button=textAction(range+" 天",()->{
                if(overviewDays==range)return;
                overviewDays=range;panel.removeAllViews();trendContent(panel,height);
            });
            button.setPadding(dp(5),0,dp(5),0);
            button.setMinWidth(dp(48));styleChoice(button,selected,7);
            button.setContentDescription("总览近 "+range+" 天");
            tabs.addView(button);
        }
        header.addView(summary,weight());
        header.addView(tabs);
        panel.addView(header);
        if(days.isEmpty()){trendPanel(panel,days,height);return;}
        List<WealthCharts.Point> points=new ArrayList<>();
        for(WealthStore.DailySnapshot d:days)points.add(new WealthCharts.Point(d.day,money.fen(d.totalFen())));
        WealthCharts.TrendView plot=new WealthCharts.TrendView(this,points,figures,accent,ink,muted,line,hidden);
        plot.useCompactPlot();plot.setCurrencyLabel(money.code());
        plot.setOnSelectionListener(index->{
            WealthStore.DailySnapshot d=days.get(index);
            label.setText(dayLabel(d.day)+" ");
            val.setText(amount(d.totalFen()));val.setTextColor(ink);
            summary.setOnClickListener(v->snapshotInfo(d));
        });
        panel.addView(plot,new LinearLayout.LayoutParams(-1,dp(height)));
    }

    private String accountSubtitle(WealthStore.Account a){
        String category="crypto".equals(a.kind)?"数字资产":kindName(a.kind);
        if(!a.name.equals(category))return category;
        List<WealthStore.Holding> list=holdingList(a.id);
        if(list.size()==1&&WealthStore.isCrypto(list.get(0)))return WealthStore.coinSymbol(list.get(0).code);
        return list.isEmpty()?"可用现金":"现金与持仓";
    }

    private int accountColor(WealthStore.Account a,int index){
        if("bank".equals(a.kind))return sketch.chartColor(0);
        if("securities".equals(a.kind))return sketch.chartColor(1);
        if("crypto".equals(a.kind))return sketch.chartColor(2);
        return sketch.chartColor(3+index%3);
    }
    private void accountStrip(){
        long total=store.totalAssets();
        if(hidden||total<=0)return;
        LinearLayout strip=row();
        int i=0;
        for(WealthStore.Account a:store.accounts){
            long value=store.accountTotal(a);int color=accountColor(a,i++);
            if(value<=0)continue;
            View part=new View(this);part.setBackground(shape(color,3));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,(float)((double)value/total));
            if(strip.getChildCount()>0&&store.accounts.size()<16)lp.leftMargin=dp(3);
            strip.addView(part,lp);
        }
        body.addView(strip,new LinearLayout.LayoutParams(-1,dp(9)));space(body,7);
    }

    private void moonOverview(){
        LocalDate now=LocalDate.parse(WealthStore.today());
        body.addView(text(now.format(DateTimeFormatter.ofPattern("M 月 d 日    EEEE",Locale.CHINA)),13,muted,false));
        space(body,10);
        ArrayList<WealthStore.Account> accounts=new ArrayList<>();
        Map<String,Long> totals=new HashMap<>();
        for(WealthStore.Account a:store.accounts){
            long value=store.accountTotal(a);
            if(value>0&&!hidden){accounts.add(a);totals.put(a.id,value);}
        }
        accounts.sort((a,b)->Long.compare(totals.get(b.id),totals.get(a.id)));
        ArrayList<WealthCharts.Slice> slices=new ArrayList<>();
        int focus=-1;
        for(int i=0;i<accounts.size();i++){
            WealthStore.Account a=accounts.get(i);
            int color=accountColor(a,i);
            for(WealthCharts.Slice slice:slices)if(slice.color==color)color=sketch.chartColor(3+i%3);
            slices.add(new WealthCharts.Slice(a.name,totals.get(a.id),color));
            if(!hidden&&a.id.equals(moonAccount))focus=i;
        }
        FrameLayout wheel=new FrameLayout(this);
        WealthCharts.DonutView ring=new WealthCharts.DonutView(this,slices,figures,ink,muted,line,hidden);
        ring.usePortfolioRing();
        wheel.addView(ring,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout center=column();center.setGravity(Gravity.CENTER);
        TextView name=text("",13,muted,false);name.setGravity(Gravity.CENTER);fit(name,10,13);
        center.addView(name);space(center,6);
        TextView balance=number("",26,ink);balance.setGravity(Gravity.CENTER);balance.setTypeface(sketch.headline);
        fit(balance,12,26);center.addView(balance);space(center,8);
        TextView detail=text("",13,ink,true);detail.setGravity(Gravity.CENTER);fit(detail,10,13);
        center.addView(detail);
        int diameter=Math.min(shortLandscape()?218:wide?340:278,getResources().getConfiguration().screenWidthDp-38);
        wheel.addView(center,new FrameLayout.LayoutParams(dp(diameter*.625f),-2,Gravity.CENTER));
        body.addView(wheel,new LinearLayout.LayoutParams(-1,dp(diameter)));
        space(body,6);
        frontSection("我的账户","添加资产",this::addAssetMenu);
        divider(body);
        ArrayList<View> rows=new ArrayList<>();
        long total=store.totalAssets();
        HeroChange change=new HeroChange();
        Consumer<Integer> select=index->{
            WealthStore.Account a=index<0?null:accounts.get(index);
            moonAccount=a==null?null:a.id;
            ring.selectAccount(index);
            name.setText(a==null?"总资产 · "+money.code():a.name);
            balance.setText(amount(a==null?total:store.accountTotal(a)));
            detail.setText(hidden?"金额已隐藏":a!=null?AssetTree.share(store.accountTotal(a),total)
                    :change.comparable?change.label+"  "+signed(change.value):change.label);
            detail.setTextColor(hidden?muted:a==null&&change.comparable?changeColor(change.value):accent);
            for(int j=0;j<rows.size();j++){
                View item=rows.get(j);item.setSelected(j==index);
                item.setBackground(j==index?shape(pale,10):selectable());
            }
        };
        ring.setOnSelectionListener(select::accept);
        for(int i=0;i<slices.size();i++){
            int index=i;
            WealthStore.Account a=accounts.get(i);WealthCharts.Slice slice=slices.get(i);
            LinearLayout item=row();item.setGravity(Gravity.CENTER_VERTICAL);item.setMinimumHeight(dp(65));
            View dot=new View(this);dot.setBackground(shape(slice.color,6));
            item.addView(dot,new LinearLayout.LayoutParams(dp(10),dp(10)));
            LinearLayout label=column();label.setPadding(dp(11),dp(7),dp(5),dp(7));
            TextView kind=text(a.name,14,ink,true);
            kind.setMaxLines(2);kind.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.addView(kind);space(label,4);
            String desc=accountSubtitle(a);
            TextView sub=text(desc,12,muted,false);sub.setMaxLines(2);sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.addView(sub);
            item.addView(label,weight());
            TextView value=number(amount(slice.valueFen),16,ink);value.setGravity(Gravity.END);fit(value,10,16);
            TextView share=number(AssetTree.share(slice.valueFen,total),13,muted);
            share.setGravity(Gravity.END);fit(share,10,13);
            if(needsRoom()){
                LinearLayout stack=column();
                stack.setPadding(dp(5),dp(6),0,dp(6));
                stack.addView(value);space(stack,3);stack.addView(share);
                item.addView(stack,new LinearLayout.LayoutParams(0,-2,1.25f));
            }else{
                item.addView(value,new LinearLayout.LayoutParams(0,-2,1.18f));
                share.setPadding(dp(9),0,0,0);
                item.addView(share,new LinearLayout.LayoutParams(dp(65),-2));
            }
            item.setContentDescription(a.name+"，"+amount(slice.valueFen)+"，占 "+share.getText());
            item.setFocusable(true);
            item.setOnClickListener(v->select.accept(a.id.equals(moonAccount)?-1:index));
            rows.add(item);
            LinearLayout entry=row();entry.setGravity(Gravity.CENTER_VERTICAL);
            entry.addView(item,weight());
            entry.addView(iconButton("chevronRight",a.name+"，"+amount(slice.valueFen)+"，查看账户",
                    muted,()->{detailId=a.id;render();}));
            body.addView(entry);divider(body);
        }
        select.accept(focus);
        int fallback=0;
        for(WealthStore.Account a:store.accounts)if(!totals.containsKey(a.id))accountRow(a,fallback++,total);
        space(body,16);
        List<WealthStore.DailySnapshot> days=historyInRange(30);
        boolean comparable=comparableRange(days);
        long diff=comparable?days.get(days.size()-1).totalFen()-days.get(0).totalFen():0;
        LinearLayout trend=row();trend.setGravity(Gravity.CENTER_VERTICAL);trend.setPadding(dp(16),0,dp(12),0);
        trend.setMinimumHeight(dp(54));trend.setBackground(shape(surface,14));
        trend.addView(text("近 30 天变化",14,ink,false),weight());
        TextView val=number(comparable?signed(diff):"—",16,hidden||!comparable?muted:changeColor(diff));
        val.setGravity(Gravity.END);fit(val,10,16);trend.addView(val,weight());
        trend.addView(new Icon(this,"chevronRight",accent),new LinearLayout.LayoutParams(dp(22),dp(20)));
        trend.setOnClickListener(v->showStatistics());body.addView(trend);
    }

    private void pencilOverview(){
        frontSection("钱在哪里","展开桑基图",this::showFlow);
        AssetTree.Node data=AssetTree.build(store.accounts,store.holdings,true);
        MultiLayerSankeyView flow=new MultiLayerSankeyView(this,data,money,figures,hidden,true,true);
        flow.setOnClickListener(v->showFlow());
        body.addView(flow,new LinearLayout.LayoutParams(-1,ViewGroup.LayoutParams.WRAP_CONTENT));
        space(body,12);divider(body);
        WealthStore.DailySnapshot selected=null;
        for(WealthStore.DailySnapshot day:store.dailySnapshots){
            if(selected==null||day.recoveredAt>0||selected.recoveredAt==0)selected=day;
        }
        if(selected!=null){
            final WealthStore.DailySnapshot day=selected;
            LinearLayout link=row();link.setGravity(Gravity.CENTER_VERTICAL);link.setMinimumHeight(dp(55));
            link.addView(new Icon(this,"calendar",accent),new LinearLayout.LayoutParams(dp(22),dp(22)));
            TextView date=text("   "+LocalDate.parse(day.day).format(DateTimeFormatter.ofPattern("M 月 d 日",Locale.CHINA))
                    +(day.recoveredAt>0?" · 已补记":" · 资产记录"),16,accent,false);
            link.addView(date,weight());
            link.addView(new Icon(this,"chevronRight",accent),new LinearLayout.LayoutParams(dp(18),dp(18)));
            link.setOnClickListener(v->snapshotInfo(day));link.setBackground(selectable());
            body.addView(link);divider(body);
        }
        frontSection("资产走势","看趋势",this::showStatistics);
    }

    private void positionsOverview(){
        frontSection("我的持仓","全部持仓",()->{tab=1;render();});
        if(store.holdings.isEmpty()){
            body.addView(text("暂无持仓",14,muted,false));
            body.addView(textAction("添加持仓",()->holdingForm(null,null)));return;
        }
        quoteLine();space(body,5);positionHead();positionList(store.holdings,true);space(body,9);
    }

    private void positionHead(){
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);header.setMinimumHeight(dp(34));
        TextView note=text("持仓 / 代码",12,muted,false);
        header.addView(note,weight());
        TextView amounts=text("市值 / 单价",12,muted,false);amounts.setGravity(Gravity.END);header.addView(amounts,weight());
        TextView pct=text("涨跌幅",12,muted,false);pct.setGravity(Gravity.END);
        header.addView(pct,new LinearLayout.LayoutParams(dp(86),-2));
        body.addView(header);divider(body);
    }

    private void positionList(List<WealthStore.Holding> source,boolean summary){
        List<WealthStore.Holding> positions=new ArrayList<>(source);
        if(!hidden)positions.sort((a,b)->Long.compare(WealthStore.holdingValue(b),WealthStore.holdingValue(a)));
        for(int i=0;i<(summary?Math.min(3,positions.size()):positions.size());i++){
            WealthStore.Holding h=positions.get(i);
            LinearLayout r=row();r.setGravity(Gravity.CENTER_VERTICAL);r.setMinimumHeight(dp(64));r.setPadding(0,dp(9),0,dp(9));
            LinearLayout name=column();
            TextView title=text(h.name==null||h.name.isEmpty()?h.code:h.name,14,ink,true);
            title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setPadding(0,0,dp(7),0);
            name.addView(title);space(name,6);
            name.addView(text(WealthStore.isCrypto(h)?WealthStore.coinSymbol(h.code):h.code.toUpperCase(Locale.ROOT),11,muted,false));
            r.addView(name,weight());
            LinearLayout data=column();
            TextView value=number(amount(WealthStore.holdingValue(h)),15,ink);value.setGravity(Gravity.END);fit(value,9,15);
            data.addView(value);space(data,6);
            TextView last=number(quoted(h)?displayPrice(h.lastPriceMicros):"成本估值",11,muted);
            last.setGravity(Gravity.END);fit(last,9,11);data.addView(last);
            r.addView(data,weight());
            int color=hidden||!quoted(h)||h.previousCloseMicros<=0?muted:changeColor(h.lastPriceMicros-h.previousCloseMicros);
            TextView movement=number(hidden?"•••":WealthStore.movementPercent(h),14,color);
            movement.setGravity(Gravity.CENTER);fit(movement,9,14);
            movement.setBackground(shape(blendColor(bg,color,night?.16f:.09f),9));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(78),dp(39));lp.leftMargin=dp(8);
            r.addView(movement,lp);r.setFocusable(true);
            r.setContentDescription(title.getText()+"，"+(hidden?"金额已隐藏":"市值 "+value.getText()+" "+money.code()
                    +"，"+(quoted(h)?"单价 "+last.getText():"成本估值")+"，"
                    +(WealthStore.isCrypto(h)?"24 小时涨跌幅":"较昨收涨跌幅")+movement.getText()));
            r.setOnClickListener(v->holdingDetail(h));r.setBackground(selectable());body.addView(r);divider(body);
        }
    }

    private void sealOverview(){
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(text("总资产 · "+money.code()+"    ",14,muted,false));
        TextView balance=number("",33,ink);balance.setText(majorAmount(store.totalAssets()));
        balance.setContentDescription("总资产 "+(hidden?"已隐藏":amount(store.totalAssets())+" "+money.code()));
        balance.setGravity(Gravity.END);fit(balance,10,33);line.addView(balance,weight());
        body.addView(line);space(body,9);divider(body);
        calendar();
        frontSection("资产走势","查看曲线",this::showStatistics);
    }

    private void statistics(){
        if(store.accounts.isEmpty()&&store.dailySnapshots.isEmpty()){empty("看见资产的每一步。","建立账户后，每天保留一份资产记录。", "添加账户",()->accountForm(null));space(body,12);LinearLayout sample=row();sample.setGravity(Gravity.CENTER);sample.addView(textAction("先看看示例",()->{safe(this::createPreview);render();}));body.addView(sample);return;}
        rangeSelector();List<WealthStore.DailySnapshot> history=historyInRange(statisticsDays);space(body,22);
        boolean comparable=comparableRange(history);long first=history.isEmpty()?0:history.get(0).totalFen(),last=history.isEmpty()?0:history.get(history.size()-1).totalFen();
        LinearLayout metrics=row();metrics.addView(metric("期间资产变化",comparable?signed(last-first):"—",comparable&&!hidden?changeColor(last-first):ink),weight());metrics.addView(metric("变化幅度",comparable?changePercent(first,last):"—",ink),weight());body.addView(metrics);space(body,18);
        trendPanel(body,history,190);
        section("资产分布","桑基图",this::showFlow);distributionAnchor=body.getChildAt(body.getChildCount()-2);distribution();
        if(!history.isEmpty()){space(body,24);long high=history.get(0).totalFen(),low=high;for(WealthStore.DailySnapshot d:history){high=Math.max(high,d.totalFen());low=Math.min(low,d.totalFen());}LinearLayout range=row();range.addView(metric("期间最高",amount(high),ink),weight());range.addView(metric("期间最低",amount(low),ink),weight());body.addView(range);}
    }
    private void calendar(){
        // Expand the real hit area along with the drawing on narrow displays.
        int width=dp(getResources().getConfiguration().screenWidthDp);
        int reclaim=Math.max(0,Math.min(gutter()-dp(2),(dp(350)-width+2*gutter())/2));
        LinearLayout content=column();
        content.setPadding(reclaim,0,reclaim,0);
        content.setClipToPadding(false);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.setMargins(-reclaim,0,-reclaim,0);
        body.addView(content,lp);
        calendarContent(content);
    }
    private void refreshCalendar(LinearLayout content){
        content.setMinimumHeight(Math.max(content.getMinimumHeight(),content.getHeight()));content.removeAllViews();calendarContent(content);
    }
    private void calendarContent(LinearLayout parent){
        boolean compact=onOverview()&&sketch.seal;
        setStampYear(calendarMonth.getYear());
        List<Runnable> selectionUpdates=new ArrayList<>();LinearLayout dayDetail=column();
        AssetCalendar.Month month=AssetCalendar.build(store.dailySnapshots,calendarMonth);
        YearMonth now=YearMonth.from(LocalDate.parse(WealthStore.today()));
        YearMonth earliest=store.dailySnapshots.isEmpty()?now:YearMonth.from(LocalDate.parse(store.dailySnapshots.get(0).day));
        LinearLayout heading=row();heading.setGravity(Gravity.CENTER_VERTICAL);
        View before=iconButton("chevronLeft","上个月",()->{calendarMonth=calendarMonth.minusMonths(1);followToday=false;calendarSelected=null;refreshCalendar(parent);});
        before.setEnabled(calendarMonth.isAfter(earliest));before.setAlpha(before.isEnabled()?1f:.3f);heading.addView(before);
        String periodTitle=compact&&calendarMonth.getYear()==now.getYear()?calendarMonth.getMonthValue()+" 月"
                :calendarMonth.getYear()+" 年 "+calendarMonth.getMonthValue()+" 月";
        TextView title=text(periodTitle,compact?18:21,ink,true);
        title.setGravity(Gravity.CENTER);
        if(compact){
            fit(title,11,18);heading.addView(title,new LinearLayout.LayoutParams(0,dp(48),1));
        }else heading.addView(title,weight());
        View after=iconButton("chevronRight","下个月",()->{calendarMonth=calendarMonth.plusMonths(1);followToday=calendarMonth.equals(now);calendarSelected=null;refreshCalendar(parent);});
        after.setEnabled(calendarMonth.isBefore(now));after.setAlpha(after.isEnabled()?1f:.3f);
        heading.addView(after);parent.addView(heading);
        LinearLayout tools=compact?heading:row();tools.setGravity(Gravity.CENTER_VERTICAL);
        if(!compact){
            if(store.accounts.isEmpty()&&store.dailySnapshots.isEmpty())tools.addView(textAction("添加账户",()->accountForm(null)),weight());
            else tools.addView(textAction("回到本月",()->{calendarMonth=YearMonth.from(LocalDate.parse(WealthStore.today()));followToday=true;calendarSelected=null;refreshCalendar(parent);}),weight());
        }
        for(boolean percent:new boolean[]{false,true}){
            TextView option=textAction(percent?"涨跌幅":"金额",()->{
                if(calendarPercent==percent)return;
                calendarPercent=percent;
                getPreferences(0).edit().putBoolean("calendarPercent",percent).apply();
                refreshCalendar(parent);
            });
            option.setPadding(dp(7),0,dp(7),0);
            styleChoice(option,calendarPercent==percent,6);
            tools.addView(option);
        }
        if(!compact)parent.addView(tools);
        space(parent,4);divider(parent);space(parent,3);
        LinearLayout grid=column();
        LinearLayout weekdays=row();
        for(String label:new String[]{"一","二","三","四","五","六","日"}){TextView day=text(label,12,muted,false);day.setGravity(Gravity.CENTER);weekdays.addView(day,new LinearLayout.LayoutParams(0,dp(32),1));}
        grid.addView(weekdays);
        if(calendarSelected==null||!calendarSelected.startsWith(calendarMonth.toString()))calendarSelected=month.last==null?null:month.last.day;
        LocalDate todayDate=LocalDate.parse(WealthStore.today());
        int offset=calendarMonth.atDay(1).getDayOfWeek().getValue()-1;
        int rows=(offset+month.days.size()+6)/7;
        int rowHeight=dp(Math.max(compact?50:59,47*getResources().getConfiguration().fontScale));
        for(int week=0;week<rows;week++){
            LinearLayout weekRow=row();
            for(int weekday=0;weekday<7;weekday++){
                int index=week*7+weekday-offset;
                if(index<0||index>=month.days.size()){weekRow.addView(new Space(this),new LinearLayout.LayoutParams(0,rowHeight,1));continue;}
                AssetCalendar.Day day=month.days.get(index);
                boolean selected=day.date.toString().equals(calendarSelected),today=day.date.equals(todayDate);
                int color=hidden||!day.comparable()?muted:changeColor(day.delta());
                LinearLayout cell=column();cell.setGravity(Gravity.CENTER);cell.setPadding(0,dp(3),0,dp(3));
                cell.setMinimumHeight(rowHeight);
                TextView date=text(String.valueOf(day.date.getDayOfMonth()),sketch.seal?17:15,ink,selected||today);
                date.setGravity(Gravity.CENTER);cell.addView(date);
                space(cell,3);
                String value=day.current==null&&day.date.isAfter(todayDate)?"":calendarCellValue(day);
                TextView change=text(value,11,color,false);change.setGravity(Gravity.CENTER);fit(change,8,11);
                cell.addView(change,new LinearLayout.LayoutParams(-1,dp(Math.max(16,15*getResources().getConfiguration().fontScale))));
                String description=hidden?"金额已隐藏":day.comparable()
                        ?"资产变化 "+money.signed(day.delta())+"，"+changePercent(day.previous.totalFen(),day.current.totalFen())
                        :day.pending?"估值待核对":day.gap()?"记录有间隔，点击查看":day.current==null?"无记录":"首条记录";
                cell.setSelected(selected);cell.setFocusable(true);cell.setContentDescription(day.date+"，"+description);
                Runnable updateSelection=()->calendarSelection(cell,date,change,day);selectionUpdates.add(updateSelection);updateSelection.run();
                cell.setOnClickListener(v->{if(day.date.toString().equals(calendarSelected))return;calendarSelected=day.date.toString();followToday=calendarSelected.equals(WealthStore.today());for(Runnable update:selectionUpdates)update.run();dayDetail.setMinimumHeight(Math.max(dayDetail.getMinimumHeight(),dayDetail.getHeight()));dayDetail.removeAllViews();calendarDayDetail(dayDetail,month);});
                weekRow.addView(cell,new LinearLayout.LayoutParams(0,-1,1));
            }
            grid.addView(weekRow,new LinearLayout.LayoutParams(-1,-2));
        }
        int reclaim=parent.getPaddingLeft();
        LinearLayout.LayoutParams gridParams=new LinearLayout.LayoutParams(-1,-2);
        gridParams.setMargins(-reclaim,0,-reclaim,0);
        parent.addView(grid,gridParams);space(parent,compact?6:15);divider(parent);
        if(compact){
            LinearLayout result=row();result.setGravity(Gravity.CENTER_VERTICAL);result.setMinimumHeight(dp(48));
            result.addView(text(month.startsAtBoundary()?"本月变化  ":"期间变化  ",13,ink,false));
            String delta=!month.comparable()?"—":calendarPercent?
                    changePercent(month.baseline.totalFen(),month.last.totalFen()):signed(month.delta());
            TextView figure=number(delta,15,month.comparable()?changeColor(month.delta()):muted);
            fit(figure,10,15);result.addView(figure,weight());
            result.addView(text(hidden?"••• / •••":month.rising+" 涨    "+month.falling+" 跌",13,ink,false));
            parent.addView(result);divider(parent);parent.addView(dayDetail);calendarDayDetail(dayDetail,month);
            return;
        }
        space(parent,16);
        LinearLayout summary=row();String label=month.startsAtBoundary()?"本月资产变化":"有记录期间变化";
        summary.addView(metric(label,month.comparable()?(calendarPercent?changePercent(month.baseline.totalFen(),month.last.totalFen()):signed(month.delta())):"—",hidden||!month.comparable()?ink:changeColor(month.delta())),weight());
        LinearLayout count=column();count.addView(text("上涨 / 下跌天数",12,muted,false));space(count,8);count.addView(number(hidden?"••• / •••":month.rising+" / "+month.falling,20,ink));summary.addView(count,weight());parent.addView(summary);space(parent,10);
        String period=month.comparable()?month.baseline.day+" → "+month.last.day:month.pending()?"估值待核对":month.recorded==0?"本月暂无记录":"尚无可比较的两条记录";
        parent.addView(text(period,12,muted,false));
        int observations=month.rising+month.falling+month.flat;
        if(!hidden&&observations>0){
            space(parent,12);
            LinearLayout strip=row();
            int[] values={month.rising,month.flat,month.falling};
            for(int i=0;i<values.length;i++){
                if(values[i]==0)continue;
                View part=new View(this);part.setBackground(shape(i==1?line:changeColor(1-i),3));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(5),values[i]);
                if(strip.getChildCount()>0)lp.leftMargin=dp(2);
                strip.addView(part,lp);
            }
            strip.setContentDescription("上涨 "+month.rising+" 天，持平 "+month.flat+" 天，下跌 "+month.falling+" 天");
            parent.addView(strip);
        }
        space(parent,22);parent.addView(sectionTitle("当日记录"));space(parent,12);parent.addView(dayDetail);calendarDayDetail(dayDetail,month);
        if(store.accounts.isEmpty()&&store.dailySnapshots.isEmpty()){
            space(parent,18);primary(parent,"添加第一个账户",()->accountForm(null),true);
            parent.addView(textAction("先看看示例",()->{safe(this::createPreview);render();}));
        }
    }
    private void calendarSelection(LinearLayout cell,TextView date,TextView change,AssetCalendar.Day day){
        boolean selected=day.date.toString().equals(calendarSelected);
        boolean today=day.date.toString().equals(WealthStore.today());
        boolean valued=day.comparable()&&!hidden&&day.delta()!=0;
        int color=valued?changeColor(day.delta()):muted;
        boolean solid=selected&&!sketch.pencil;
        int solidText=sketch.amber?sketch.selectionInk():sketch.onAccent;
        cell.setSelected(selected);
        date.setTypeface(sketch.seal?figures:hand,selected||today?Typeface.BOLD:Typeface.NORMAL);
        date.setTextColor(solid?solidText:today?accent:valued?color:day.current==null?muted:ink);
        change.setTextColor(solid?solidText:color);
        if(solid)cell.setBackground(insetShape(sketch.amber?sketch.selectionFill():accent,9,1,1));
        else if(selected)cell.setBackground(sketch.box(pale,accent,density()));
        else if(valued)cell.setBackground(insetShape(blendColor(bg,color,night?.15f:.076f),9,1,1));
        else if(today)cell.setBackground(sketch.box(bg,accent,density()));
        else cell.setBackground(selectable());
    }
    private void calendarDayDetail(LinearLayout target,AssetCalendar.Month month){
        AssetCalendar.Day selected=null;for(AssetCalendar.Day day:month.days)if(day.date.toString().equals(calendarSelected))selected=day;
        if(selected!=null&&selected.current!=null&&onOverview()&&sketch.seal){
            WealthStore.DailySnapshot snapshot=selected.current;
            LinearLayout row=row();row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(72));
            LinearLayout left=column();
            left.addView(text(selected.date.format(DateTimeFormatter.ofPattern("M 月 d 日",Locale.CHINA)),16,ink,true));
            space(left,4);
            String state=selected.pending||pendingValuation(snapshot)?"估值待核对":
                    snapshot.recoveredAt>0?"已补记":selected.gap()?"记录有间隔":"当日记录";
            left.addView(text(state,12,muted,false));
            row.addView(left,weight());
            LinearLayout right=column();
            TextView balance=number(amount(snapshot.totalFen()),18,ink);balance.setGravity(Gravity.END);fit(balance,10,18);
            right.addView(balance);space(right,4);
            TextView delta=number(selected.comparable()?signed(selected.delta()):"—",13,changeColor(selected.delta()));
            delta.setGravity(Gravity.END);fit(delta,10,13);right.addView(delta);
            row.addView(right,new LinearLayout.LayoutParams(0,-2,1.25f));
            row.addView(new Icon(this,"chevronRight",muted),new LinearLayout.LayoutParams(dp(18),dp(18)));
            row.setOnClickListener(v->snapshotInfo(snapshot));row.setBackground(selectable());target.addView(row);divider(target);
        }
        else if(selected!=null&&selected.current!=null)dailyRow(target,selected.current);
        else target.addView(text(selected==null?"选择日期，查看资产变化与来源。":selected.date+" · 没有资产记录",13,muted,false));
    }
    private String calendarCellValue(AssetCalendar.Day day){
        if(hidden)return day.current==null?"—":"•••";
        if(day.current==null)return "—";
        if(day.pending)return "待核对";
        if(day.gap())return "间隔";
        if(!day.comparable())return "首记";
        if(calendarPercent){
            String rate=changePercent(day.previous.totalFen(),day.current.totalFen());
            if(!"—".equals(rate)&&(rate.length()>6||getResources().getConfiguration().fontScale>1.15f)){
                double value=100d*day.delta()/day.previous.totalFen();
                if(Math.abs(value)>=1000)return value>0?">999%":"<−999%";
                if(Math.abs(value)>=.1)return String.format(Locale.CHINA,Math.abs(value)>=100?"%+.0f%%":"%+.1f%%",value);
            }
            return rate;
        }
        double value=Double.parseDouble(money.amount(day.delta()).replace(",",""));
        double absolute=Math.abs(value);String sign=value>0?"+":value<0?"−":"";
        if(absolute>=100000000)return sign+String.format(Locale.CHINA,"%.1f亿",absolute/100000000);
        if(absolute>=10000)return sign+String.format(Locale.CHINA,"%.1f万",absolute/10000);
        if(absolute>=1000||absolute==Math.rint(absolute)||(absolute>=100&&getResources().getConfiguration().fontScale>1.15f))return sign+String.format(Locale.CHINA,"%.0f",absolute);
        return sign+String.format(Locale.CHINA,"%.2f",absolute);
    }
    private int blendColor(int base,int tint,float amount){return SketchStyle.mix(base,tint,amount);}
    private void calendarInfo(){new HandDialogBuilder().setTitle("日历统计口径").setMessage("日历记录的是总资产变化，包含资金进出、余额与持仓调整、行情变化，不是投资收益率。\n\n单日金额 = 当日资产 − 前日资产；涨跌幅以前日资产为基准，前日为零时显示 —。只有相邻两天均有记录，才计入上涨、下跌或持平天数。近 90 天内有余额或完整历史行情依据的缺口会自动补记。其余日期保留间隔，可点击查看较上次记录的差额。\n\n月度变化优先以上月最后一天为基准；没有该日记录时，使用本月第一条记录，并标注实际比较日期。百分比由区间首尾资产计算，不累加每日涨跌幅。\n\n格内金额为简写，点击日期可查看精确金额。美元按当前选定汇率换算。日期按北京时间。").setPositiveButton("知道了",null).show();}

    private void rangeSelector(){
        LinearLayout control=row();control.setPadding(dp(4),dp(4),dp(4),dp(4));control.setBackground(shape(surface,14));String[] labels={"近 7 天","近 30 天","近 90 天","全部"};int[] days={7,30,90,0};
        for(int i=0;i<days.length;i++){final int range=days[i];boolean chosen=statisticsDays==range;TextView option=text(labels[i],13,chosen?accent:muted,chosen);option.setGravity(Gravity.CENTER);option.setMinimumHeight(dp(48));styleChoice(option,chosen,1);option.setContentDescription(labels[i]);option.setSelected(chosen);option.setFocusable(true);option.setOnClickListener(v->{if(statisticsDays==range)return;statisticsDays=range;render();});control.addView(option,new LinearLayout.LayoutParams(0,-2,1));}body.addView(control);
    }
    private static boolean comparableRange(List<WealthStore.DailySnapshot> days){
        return days.size()>1&&!days.get(days.size()-1).pendingChange(days.get(0));
    }
    private List<WealthStore.DailySnapshot> historyInRange(int days){
        List<WealthStore.DailySnapshot> result=new ArrayList<>();String start=days==0?"":LocalDate.parse(WealthStore.today()).minusDays(days-1).toString();for(WealthStore.DailySnapshot value:store.dailySnapshots)if(start.isEmpty()||value.day.compareTo(start)>=0)result.add(value);return result;
    }
    private void trendPanel(LinearLayout parent,List<WealthStore.DailySnapshot> history,int height){
        if(history.isEmpty()){LinearLayout empty=column();empty.setGravity(Gravity.CENTER);empty.setPadding(dp(12),dp(24),dp(12),dp(24));empty.addView(text("等待第一条记录",16,ink,true));space(empty,10);empty.addView(text("记录会随账户和行情更新。",12,muted,false));parent.addView(empty,new LinearLayout.LayoutParams(-1,dp(height)));return;}
        WealthStore.DailySnapshot latest=history.get(history.size()-1);LinearLayout selected=row();selected.setGravity(Gravity.CENTER_VERTICAL);TextView date=text(snapshotLabel(latest),12,muted,false);selected.addView(date,weight());TextView value=number(amount(latest.totalFen()),16,ink);value.setGravity(Gravity.END);fit(value,10,16);selected.addView(value,weight());selected.setPadding(0,0,0,dp(8));parent.addView(selected);
        List<WealthCharts.Point> points=new ArrayList<>();for(WealthStore.DailySnapshot d:history)points.add(new WealthCharts.Point(d.day,money.fen(d.totalFen())));
        WealthCharts.TrendView chart=new WealthCharts.TrendView(this,points,figures,accent,ink,muted,line,hidden);chart.setCurrencyLabel(money.code());chart.setOnSelectionListener(index->{WealthStore.DailySnapshot d=history.get(index);date.setText(snapshotLabel(d));value.setText(amount(d.totalFen()));});parent.addView(chart,new LinearLayout.LayoutParams(-1,dp(height)));
    }
    private void distribution(){
        LinearLayout modes=row(),content=column();String[] labels={"类别","账户","持仓"};
        for(int i=0;i<labels.length;i++){
            final int mode=i;TextView option=text(labels[i],14,distributionMode==i?accent:muted,true);
            option.setGravity(Gravity.CENTER);option.setMinimumHeight(dp(48));option.setSelected(distributionMode==i);
            styleChoice(option,distributionMode==i,3);
            option.setOnClickListener(v->{
                if(distributionMode==mode)return;
                distributionMode=mode;
                for(int j=0;j<modes.getChildCount();j++){TextView item=(TextView)modes.getChildAt(j);boolean selected=j==mode;styleChoice(item,selected,3);}
                // Preserve the page and its scroll range even when the new legend is shorter.
                content.setMinimumHeight(Math.max(content.getMinimumHeight(),content.getHeight()));
                content.removeAllViews();distributionContent(content);
            });
            modes.addView(option,weight());
        }
        body.addView(modes);space(body,12);body.addView(content);distributionContent(content);
    }
    private void distributionContent(LinearLayout parent){
        List<WealthCharts.Slice> slices=new ArrayList<>();int[] colors=sketch.colors();
        if(distributionMode==0){AssetSankey allocation=AssetSankey.build(store.accounts,store.holdings);for(int k=0;k<AssetSankey.CATEGORY_NAMES.length;k++)if(allocation.categoryValue(k)>0)slices.add(new WealthCharts.Slice(AssetSankey.CATEGORY_NAMES[k],allocation.categoryValue(k),colors[k%colors.length]));}
        else if(distributionMode==1){for(WealthStore.Account account:store.accounts){long value=store.accountTotal(account);if(value>0)slices.add(new WealthCharts.Slice(account.name,value,colors[slices.size()%colors.length]));}}
        else {java.util.LinkedHashMap<String,Long> values=new java.util.LinkedHashMap<>();java.util.Map<String,String> names=new java.util.HashMap<>();for(WealthStore.Holding h:store.holdings){values.put(h.code,values.getOrDefault(h.code,0L)+WealthStore.holdingValue(h));names.put(h.code,h.name==null||h.name.isEmpty()?h.code:h.name);}for(String code:values.keySet())if(values.get(code)>0)slices.add(new WealthCharts.Slice(names.get(code),values.get(code),colors[slices.size()%colors.length]));if(store.totalCash()>0)slices.add(new WealthCharts.Slice("现金余额",store.totalCash(),colors[slices.size()%colors.length]));}
        if(!hidden)java.util.Collections.sort(slices,(a,b)->Long.compare(b.valueFen,a.valueFen));
        boolean stacked=getResources().getConfiguration().screenWidthDp<376||getResources().getConfiguration().fontScale>1.15f;
        LinearLayout panel=stacked?column():row();
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(dp(9),dp(10),dp(9),dp(10));panel.setBackground(shape(surface,14));
        WealthCharts.DonutView chart=new WealthCharts.DonutView(this,slices,figures,ink,muted,line,hidden);
        int diameter=wide?196:stacked?163:140;
        panel.addView(chart,new LinearLayout.LayoutParams(dp(diameter),dp(diameter)));
        LinearLayout legend=column();legend.setPadding(stacked?0:dp(7),0,0,0);
        long total=store.totalAssets();
        if(slices.isEmpty())legend.addView(text("余额为零，暂无占比",13,muted,false));
        Consumer<Integer> select=index->{
            if(hidden)return;
            chart.setSelectedIndex(index);
            for(int i=0;i<legend.getChildCount();i++){
                View entry=legend.getChildAt(i);
                entry.setSelected(i==index);
                entry.setBackground(i==index?shape(sketch.indicator,9):selectable());
            }
        };
        for(int i=0;i<slices.size();i++){
            final int index=i;
            WealthCharts.Slice slice=slices.get(i);
            LinearLayout item=column();item.setMinimumHeight(dp(52));item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(7),dp(5),dp(7),dp(5));
            LinearLayout title=row();title.setGravity(Gravity.CENTER_VERTICAL);
            View dot=new View(this);dot.setBackground(shape(slice.color,4));
            title.addView(dot,new LinearLayout.LayoutParams(dp(8),dp(8)));
            TextView name=text(slice.label,12,ink,false);name.setPadding(dp(6),0,dp(3),0);
            name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.addView(name,weight());
            String percent=hidden?"•••":AssetTree.share(slice.valueFen,total);
            title.addView(number(percent,12,muted));item.addView(title);
            TextView figure=number(amount(slice.valueFen),14,ink);
            figure.setPadding(dp(14),dp(3),0,0);fit(figure,10,14);item.addView(figure);
            item.setContentDescription(slice.label+"，"+(hidden?"金额已隐藏":amount(slice.valueFen)+"，占 "+percent));
            if(!hidden){
                item.setFocusable(true);
                item.setOnClickListener(v->select.accept(index));
            }
            legend.addView(item);
        }
        chart.setOnSelectionListener(select::accept);
        if(!slices.isEmpty())select.accept(chart.getSelectedIndex());
        panel.addView(legend,stacked?new LinearLayout.LayoutParams(-1,-2):weight());
        parent.addView(panel);
        if(!slices.isEmpty()&&total>0){
            space(parent,16);
            LinearLayout insight=row();
            insight.addView(metric(hidden?"最大占比":"最大占比 · "+slices.get(0).label,hidden?"•••":AssetTree.share(slices.get(0).valueFen,total),ink),weight());
            insight.addView(metric("现金占比",hidden?"•••":AssetTree.share(store.totalCash(),total),ink),weight());
            parent.addView(insight);
        }
    }

    private void sankey(){
        sankeyPath.clear();
        AssetTree.Node data=AssetTree.build(store.accounts,store.holdings,sankeyByAccount);
        LinearLayout modes=row();for(int i=0;i<2;i++){final boolean accounts=i==1;TextView option=text(accounts?"按账户":"按类别",14,sankeyByAccount==accounts?accent:muted,true);option.setGravity(Gravity.CENTER);option.setMinimumHeight(dp(48));styleChoice(option,sankeyByAccount==accounts,3);option.setFocusable(true);option.setOnClickListener(v->{if(sankeyByAccount==accounts)return;sankeyByAccount=accounts;refreshSelection=null;sankeyExpanded=false;refreshSankeyScroll=0;getPreferences(0).edit().putBoolean("sankeyByAccount",accounts).apply();render();});modes.addView(option,new LinearLayout.LayoutParams(0,-2,1));}body.addView(modes);
        space(body,12);
        MultiLayerSankeyView chart=new MultiLayerSankeyView(this,data,money,figures,hidden,sankeyByAccount);
        currentSankey=chart;HorizontalScrollView canvas=new HorizontalScrollView(this);sankeyCanvas=canvas;canvas.setFillViewport(true);canvas.setHorizontalScrollBarEnabled(true);canvas.addView(chart,new android.widget.FrameLayout.LayoutParams(sankeyExpanded?chart.detailWidth():-1,ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout tools=row();
        TextView zoom=textAction(sankeyExpanded?"适合屏幕":"放大细看",()->{});
        zoom.setOnClickListener(v->{
            sankeyExpanded=!sankeyExpanded;
            chart.setLayoutParams(new FrameLayout.LayoutParams(sankeyExpanded?chart.detailWidth():-1,ViewGroup.LayoutParams.WRAP_CONTENT));
            canvas.scrollTo(0,0);
            zoom.setText(sankeyExpanded?"适合屏幕":"放大细看");
        });
        tools.addView(zoom);body.addView(tools);body.addView(canvas);space(body,12);
        body.addView(number("总资产  "+amount(data.value)+" "+money.code(),20,ink));space(body,12);LinearLayout detail=column();body.addView(detail);
        chart.setListener(node->{detail.removeAllViews();if(node==null){return;}detail.addView(text(node.name,18,ink,true));detail.addView(number(amount(node.value)+" "+money.code(),24,ink));detail.addView(text(hidden?"比例已隐藏":"占总资产 "+AssetTree.share(node.value,data.value),12,muted,false));detail.addView(textAction("清除选择",chart::clearSelection));});
        chart.selectKey(refreshSelection);refreshSelection=null;int scroll=refreshSankeyScroll;refreshSankeyScroll=0;canvas.post(()->canvas.scrollTo(scroll,0));

    }
    private void sankeyAmountRow(LinearLayout parent,String title,long value,Runnable action){
        LinearLayout row=row();row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(48));TextView label=text(title,13,ink,false);label.setPadding(0,dp(8),dp(10),dp(8));row.addView(label,weight());TextView balance=number(amount(value),14,muted);balance.setGravity(Gravity.END);row.addView(balance,weight());if(action!=null){row.setBackground(selectable());row.setOnClickListener(v->action.run());row.setFocusable(true);row.setContentDescription(title+"，"+amount(value)+"，管理账户");}parent.addView(row);divider(parent);
    }

    private WealthStore.DailySnapshot previousSnapshot(WealthStore.DailySnapshot current){
        WealthStore.DailySnapshot previous=null;
        for(WealthStore.DailySnapshot d:store.dailySnapshots){if(d.day.compareTo(current.day)>=0)break;previous=d;}
        return previous;
    }
    private void dailyRow(LinearLayout target,WealthStore.DailySnapshot current){
        WealthStore.DailySnapshot previous=previousSnapshot(current);
        boolean pending=current.pendingChange(previous);
        String state=previous==null?"首条记录":LocalDate.parse(previous.day).plusDays(1).toString().equals(current.day)?"较前日":"较上次记录";
        LinearLayout card=column();card.setPadding(0,dp(14),0,dp(14));
        LinearLayout row=row();row.setGravity(Gravity.CENTER_VERTICAL);
        if(pending)state=current.missingStockQuote()?"估值待核对":"上次估值待核对";
        else if(current.recoveredAt>0)state+=" · 已补记";
        else if(pendingValuation(current))state+=" · 估值待核对";
        LinearLayout left=column();left.addView(text(current.day+(current.day.equals(WealthStore.today())?" · 今天":""),13,ink,true));space(left,6);left.addView(text(state,11,muted,false));row.addView(left,weight());
        LinearLayout right=column();TextView balance=number(amount(current.totalFen()),16,ink);balance.setGravity(Gravity.END);right.addView(balance);space(right,6);
        boolean comparable=previous!=null&&!pending;
        long delta=comparable?current.totalFen()-previous.totalFen():0;
        String changeText=comparable?signed(delta):"—";
        TextView change=number(changeText,12,hidden?muted:changeColor(delta));change.setGravity(Gravity.END);right.addView(change);row.addView(right,weight());card.addView(row);
        String sources=DailyChangeText.describe(previous,current,money,hidden);
        space(card,8);card.addView(text(sources,11,muted,false));
        card.setBackground(selectable());card.setFocusable(true);card.setContentDescription(current.day+"，总资产 "+amount(current.totalFen())+"，"+state+" "+changeText+"，"+sources);card.setOnClickListener(v->snapshotInfo(current));target.addView(card);divider(target);
    }
    private String snapshotLabel(WealthStore.DailySnapshot value){return dayLabel(value.day)+(value.missingStockQuote()?" · 待核对":value.recoveredAt>0?" · 已补记":value.day.equals(WealthStore.today())?" · 当天最新":" · 日记录");}
    private String dayLabel(String day){return day.substring(0,4).equals(WealthStore.today().substring(0,4))?day.substring(5,7)+"."+day.substring(8,10):day.replace('-','.');}
    private String changePercent(long first,long last){if(hidden)return "•••";if(first==0)return "—";double value=100d*(last-first)/first;return String.format(Locale.CHINA,(value>0?"+":"")+"%.2f%%",value);}
    private boolean pendingValuation(WealthStore.DailySnapshot value){
        return value.needsQuoteReview && (value.day.compareTo(WealthStore.today())<0 || value.missingStockQuote());
    }
    private void snapshotInfo(WealthStore.DailySnapshot value){
        String source=value.oldestQuoteTime.isEmpty()?(value.quoteCorrectedAt>0?"原记录缺少报价":value.marketFen==0?"不含持仓":"尚无有效报价，按录入成本估值"):(preview?"示例行情 ":value.recoveredAt>0?"历史估值基准 ":value.quoteCorrectedAt>0?"原记录最早行情 ":"最早行情 ")+quoteTime(value.oldestQuoteTime);if(value.unquotedCount>0)source+="\n"+value.unquotedCount+" 笔未报价，按成本估值";
        if(value.quoteCorrectedAt>0)source+="\n已按报价日期回补行情 · "+snapshotTime(value.quoteCorrectedAt);
        if(pendingValuation(value))source+="\n估值待核对，部分持仓缺少当日完整报价。";
        String changes=DailyChangeText.describe(previousSnapshot(value),value,money,hidden);
        String record=value.recoveredAt>0?(value.oldestQuoteTime.isEmpty()?"按已核对的账本余额补记":"按历史行情和当时持仓补记")+"\n补记时间 "+snapshotTime(value.recoveredAt):"记录更新 "+snapshotTime(value.recordedAt);
        String details="总资产  "+amount(value.totalFen())+"\n资金余额  "+amount(value.cashFen)+"\n持仓市值  "+amount(value.marketFen)
                +"\n\n变化来源\n"+changes+positionBreakdown(value)+"\n\n"+record+"\n"+source;
        new HandDialogBuilder().setTitle(value.day+" 资产记录").setMessage(details).setPositiveButton("知道了",null).show();
    }
    private String positionBreakdown(WealthStore.DailySnapshot day){
        if(hidden||day.positions.isEmpty())return "";
        StringBuilder result=new StringBuilder("\n\n当日持仓 · ").append(money.code());
        for(WealthStore.Holding h:day.positions){
            boolean coin=WealthStore.isCrypto(h);
            String label=coin?WealthStore.coinSymbol(h.code):h.code.toUpperCase(Locale.ROOT);
            String basis="录入成本";
            if(quoted(h)){
                boolean closed=!coin&&h.quoteTime.substring(8).compareTo("150000")>=0;
                basis=quoteTime(h.quoteTime).substring(5,closed?10:16)+(closed?" 收盘价":" 报价");
            }
            result.append("\n").append(label).append(" · ").append(basis)
                    .append("\n").append(WealthStore.quantityText(h)).append(" × ")
                    .append(price(quoted(h)?h.lastPriceMicros:h.costPriceMicros))
                    .append(money.usd ? " ≈ " : " = ").append(amount(WealthStore.holdingValue(h)));
        }
        return result.toString();
    }
    private String snapshotTime(long timestamp){SimpleDateFormat format=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.CHINA);format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));return format.format(new Date(timestamp))+"（北京时间）";}
    private void statisticsInfo(){new HandDialogBuilder().setTitle("关于资产统计").setMessage("每天保留当天最新记录，时间按北京时间。打开应用、更新账户或行情时记录；后台记录不依赖联网，重启后自动恢复；由 Android 择机执行，不保证准点。\n\n资产变化 = 两次记录的总资产差额。包含收入、新增账户、余额调整、持仓数量和市场价格变化，并非投资收益率。账户间划转不改变总资产。每日变化下方的小字按收入、余额调整、持仓调整和行情 / 估值列出来源；来源不完整时，已记录的行情更新仍单独显示，仅无法追溯的差额保留为未分类变化。\n\n曲线从首次记录开始。未能核对的日期保留间隔，曲线用虚线连接。仅有一条记录时不计算增长。期间变化与最高、最低只统计选定范围内已有记录。\n\n资产分布按当前银行存款、证券持仓、证券现金、其他资金和数字货币计算。行情未更新时沿用上次报价或录入成本，点击每日记录可查看行情时间。\n\n每日记录随加密备份一起保存。").setPositiveButton("知道了",null).show();}
    private void welcome(){
        space(body,22);
        LinearLayout intro=row();intro.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout copy=column();copy.setPadding(0,0,dp(14),0);
        copy.addView(text("还没有账户",23,ink,true));space(copy,8);
        copy.addView(text("添加余额或持仓，开始记录资产变化。",14,muted,false));
        intro.addView(copy,weight());
        intro.addView(new ThemeSwatch(this,sketch),new LinearLayout.LayoutParams(dp(104),dp(67)));
        body.addView(intro);
        space(body,26);
        primary(body,"添加第一个账户",()->accountForm(null),true);
        space(body,5);
        body.addView(textAction("先看看示例",()->{safe(this::createPreview);render();}));
    }
    private void heroAmount(long value){
        TextView balance=number("",42,ink);
        balance.setText(majorAmount(value));
        balance.setTypeface(sketch.pencil||sketch.seal?figures:sketch.headline);
        balance.setContentDescription("账户总资产 "+(hidden?"已隐藏":amount(value)+" "+money.code()));
        fit(balance,12,42);
        space(body,6);body.addView(balance);
    }
    private void marketMetrics(){
        LinearLayout panel=row();panel.setPadding(dp(14),dp(13),dp(8),dp(13));
        panel.setBackground(shape(sketch.chartSurface,14));
        boolean pending=pendingClose(store.dailySnapshots);
        long change=store.dailyChange();
        panel.addView(metric("行情变动合计",pending?"—":signed(change),pending?muted:changeColor(change)),weight());
        panel.addView(metric("持仓浮盈",signed(store.totalProfit()),changeColor(store.totalProfit())),weight());body.addView(panel);
    }
    private void accountRow(WealthStore.Account a,int index,long overviewTotal){
        LinearLayout r=row();r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(0,dp(10),0,dp(10));
        String auto="securities".equals(a.kind)?"hold":"crypto".equals(a.kind)?"coin":"bank".equals(a.kind)?"bank":"wallet";
        int tint=accountColor(a,index);
        boolean strong="securities".equals(a.kind)&&!night&&!sketch.pencil;
        Icon icon=new Icon(this,"auto".equals(a.icon)?auto:a.icon,strong?sketch.onAccent:night?tint:ink);
        icon.setPadding(dp(8),dp(8),dp(8),dp(8));
        icon.setBackground(shape(strong?accent:blendColor(bg,tint,night?.16f:.23f),12));
        r.addView(icon,new LinearLayout.LayoutParams(dp(37),dp(37)));
        LinearLayout texts=column();texts.setPadding(dp(12),0,dp(6),0);
        TextView name=text(a.name,15,ink,true);name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);texts.addView(name);space(texts,4);
        String sub=accountSubtitle(a);
        if(!hidden&&sketch.look==SketchStyle.Look.MINT&&overviewTotal>0)
            sub+="  "+AssetTree.share(store.accountTotal(a),overviewTotal);
        TextView label=text(sub,12,muted,false);label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(label);r.addView(texts,weight());
        TextView balance=number(amount(store.accountTotal(a)),16,ink);
        balance.setGravity(Gravity.END);fit(balance,10,sketch.pencil?20:16);r.addView(balance,weight());
        Icon arrow=new Icon(this,"chevronRight",muted);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(15),dp(15));lp.leftMargin=dp(8);r.addView(arrow,lp);
        r.setMinimumHeight(dp(62));r.setContentDescription(a.name+"，"+(hidden?"金额已隐藏":amount(store.accountTotal(a)))+"，查看账户");
        r.setOnClickListener(v->{detailId=a.id;render();});r.setBackground(selectable());body.addView(r);divider(body);
    }
    private void holdings(){
        body.addView(text("持仓市值 · "+money.code(),14,muted,false));
        TextView total=number("",39,ink);total.setText(majorAmount(store.totalMarketValue()));
        total.setTypeface(sketch.pencil||sketch.seal?figures:sketch.headline);
        fit(total,16,39);space(body,6);body.addView(total);space(body,15);
        marketMetrics();space(body,8);quoteLine();
        frontSection("我的持仓","添加持仓",()->holdingForm(null,null));
        if(store.holdings.isEmpty()){
            space(body,24);empty("从一笔持仓开始","录入股票、ETF 或数字货币，行情变化更新估值。",null,null);return;
        }
        for(WealthStore.Account a:store.accounts){
            List<WealthStore.Holding> positions=holdingList(a.id);
            if(positions.isEmpty())continue;
            space(body,10);
            LinearLayout account=row();account.setGravity(Gravity.CENTER_VERTICAL);account.setMinimumHeight(dp(48));
            TextView accountName=text(a.name,15,ink,true);
            accountName.setMaxLines(2);accountName.setEllipsize(android.text.TextUtils.TruncateAt.END);
            accountName.setPadding(0,0,dp(8),0);account.addView(accountName,weight());
            TextView available=text("可用现金  "+amount(a.cashFen),12,muted,false);
            available.setGravity(Gravity.END);fit(available,9,12);
            account.addView(available,new LinearLayout.LayoutParams(0,-2,1.28f));
            account.setOnClickListener(v->{detailId=a.id;render();});account.setBackground(selectable());body.addView(account);
            positionHead();
            positionList(positions,false);
        }
    }
    private void holdingRow(WealthStore.Holding h){
        LinearLayout card=column();card.setPadding(0,dp(18),0,dp(18));
        LinearLayout head=row();LinearLayout name=column();TextView nameText=text(h.name==null||h.name.isEmpty()?h.code:h.name,15,ink,true);nameText.setMaxLines(2);name.addView(nameText);space(name,7);name.addView(text((WealthStore.isCrypto(h)?WealthStore.coinSymbol(h.code):h.code.toUpperCase(Locale.ROOT))+" · "+(hidden?"••••":WealthStore.quantityText(h)+(WealthStore.isCrypto(h)?" 枚":" 股 / 份")),11,muted,false));name.setPadding(0,0,dp(8),0);head.addView(name,weight());
        LinearLayout val=column();TextView market=number(amount(WealthStore.holdingValue(h)),19,ink);market.setGravity(Gravity.END);val.addView(market);space(val,6);TextView profit=number(signed(WealthStore.holdingProfit(h)),12,changeColor(WealthStore.holdingProfit(h)));profit.setGravity(Gravity.END);val.addView(profit);head.addView(val,weight());card.addView(head);space(card,13);
        space(card,4);TextView move=text((WealthStore.isCrypto(h)?"24h ":"较昨收 ")+(hidden?"•••":WealthStore.movementPercent(h)),14,hidden?muted:changeColor(h.lastPriceMicros-h.previousCloseMicros),true);if(!quoted(h)||h.previousCloseMicros<=0)move.setTextColor(muted);card.addView(move);space(card,8);
        boolean quoted=quoted(h);card.addView(text(quoted?"现价 "+price(h.lastPriceMicros)+"    成本 "+price(h.costPriceMicros)+" "+money.code():"尚无报价 · 暂按成本估值",11,quoted?muted:red,false));
        card.setOnClickListener(v->holdingDetail(h));card.setMinimumHeight(dp(94));card.setBackground(selectable());body.addView(card);divider(body);
    }
    private void accountDetail(){
        WealthStore.Account a;try{a=store.accountById(detailId);}catch(Exception e){detailId=null;render();return;}
        body.addView(text(a.name,26,ink,true));space(body,9);body.addView(text(kindName(a.kind),12,muted,false));space(body,30);
        body.addView(text("账户总资产 · "+money.code(),14,muted,false));heroAmount(store.accountTotal(a));space(body,20);
        if("securities".equals(a.kind)||"crypto".equals(a.kind)){
            LinearLayout split=row();
            split.addView(metric("可用现金",amount(a.cashFen),ink),weight());
            split.addView(metric("持仓市值",amount(store.accountTotal(a)-a.cashFen),ink),weight());
            body.addView(split);space(body,24);
        }
        primary(body,"更新现金余额",()->accountForm(a),true);space(body,8);LinearLayout actions=row();actions.setGravity(Gravity.CENTER);actions.addView(textAction("记收入",()->incomeForm(a)));actions.addView(textAction("转入 / 转出",this::transferForm));body.addView(actions);
        if("securities".equals(a.kind)||"crypto".equals(a.kind)){section("账户持仓","添加",()->holdingForm(null,a));List<WealthStore.Holding> list=holdingList(a.id);if(list.isEmpty())body.addView(text("添加持仓，市值将计入这个账户。",14,muted,false));for(WealthStore.Holding h:list)holdingRow(h);}
        section("账户管理",null,null);primary(body,"编辑名称与余额",()->accountForm(a),false);space(body,10);
        Button delete=button("删除账户",()->{if(previewGuard())return;new HandDialogBuilder().setTitle("删除“"+a.name+"”？").setMessage("删除后该账户不再计入总资产。有持仓的账户需先移除持仓。已有变更记录保留。").setNegativeButton("取消",null).setPositiveButton("删除",(d,w)->safe(()->{store.deleteAccount(a.id);detailId=null;render();})).show();},false);delete.setTextColor(red);body.addView(delete,new LinearLayout.LayoutParams(-1,dp(52)));
    }
    private void createPreview(){
        store=PreviewLedger.create(this);preview=true;detailId=null;sankeyPage=false;
    }
    private void exitPreview(){preview=false;store=app.store;detailId=null;sankeyPage=false;sankeyAccountKey=null;sankeyCategory=-1;tab=navOrder()[0];followToday=true;calendarSelected=null;render();}
    private boolean previewGuard(){if(!preview)return false;new HandDialogBuilder().setTitle("正在浏览示例").setMessage("示例只用于体验界面。回到自己的账本后即可添加和管理资产。").setNegativeButton("继续看看",null).setPositiveButton("回到我的账本",(d,w)->exitPreview()).show();return true;}

    private ScrollView scrollingDetails(LinearLayout panel){
        ScrollView content=new ScrollView(this);
        content.addView(panel);
        return content;
    }
    private void holdingDetail(WealthStore.Holding h){
        LinearLayout panel=form();addInfo(panel,"当前市值",amount(WealthStore.holdingValue(h)));addInfo(panel,"持仓浮盈",signed(WealthStore.holdingProfit(h)));addInfo(panel,"持仓数量",hidden?"••••":WealthStore.quantityText(h));addInfo(panel,"单位成本 · "+money.code(),price(h.costPriceMicros));addInfo(panel,WealthStore.isCrypto(h)?"24 小时涨跌幅":"较昨收涨跌幅",hidden?"•••":WealthStore.movementPercent(h));
        addInfo(panel,"最新报价",quoted(h)?price(h.lastPriceMicros):"尚未取得");
        TextView hint=text("添加或修改已有持仓，不会自动增减账户现金。买卖后请同步更新可用现金。",13,muted,false);hint.setPadding(0,dp(18),0,0);panel.addView(hint);
        new HandDialogBuilder().setTitle(h.name+" · "+(WealthStore.isCrypto(h)?WealthStore.coinSymbol(h.code):h.code.toUpperCase(Locale.ROOT))).setView(scrollingDetails(panel)).setPositiveButton("修改持仓",(d,w)->holdingForm(h,null)).setNegativeButton("返回",null).setNeutralButton("移除",(d,w)->{if(previewGuard())return;new HandDialogBuilder().setTitle("移除这笔持仓？").setMessage("市值将从账户中移除，现金余额保持不变。卖出款请更新到账户现金。").setNegativeButton("取消",null).setPositiveButton("移除",(x,y)->safe(()->{store.deleteHolding(h.id);render();})).show();}).show();
    }
    private void addAssetMenu(){
        if(previewGuard())return;
        new HandDialogBuilder().setTitle("添加资产")
                .setItems(new String[]{"添加账户","添加持仓","记一笔收入"},(dialog,index)->{
                    if(index==0)accountForm(null);
                    else if(index==1)holdingForm(null,null);
                    else incomeForm(null);
                }).setNegativeButton("取消",null).show();
    }
    private void incomeForm(WealthStore.Account preferred){
        if(previewGuard())return;
        if(store.accounts.isEmpty()){
            new HandDialogBuilder().setTitle("先添加收款账户")
                    .setMessage("收入需要记入一个账户。先填写本次收入到账前的现金余额，再记收入。")
                    .setNegativeButton("稍后",null)
                    .setPositiveButton("添加账户",(dialog,which)->accountForm(null)).show();
            return;
        }
        List<WealthStore.Account> choices=new ArrayList<>(store.accounts);
        String[] names=new String[choices.size()];int selected=0;
        for(int i=0;i<names.length;i++){
            WealthStore.Account a=choices.get(i);names[i]=a.name+" · "+kindName(a.kind);
            if(preferred!=null&&preferred.id.equals(a.id))selected=i;
        }
        LinearLayout f=form();label(f,"收入到账账户");Spinner account=spinner(names);account.setSelection(selected);f.addView(account);
        String[] sources={"工资","奖金","其他收入"};label(f,"收入来源");Spinner source=spinner(sources);f.addView(source);
        EditText value=input(f,"收入金额（人民币元）","","例如 8000.00",true);
        EditText memo=input(f,"备注（可选）","","例如：10 月工资",false);
        note(f,"保存后增加所选账户的现金余额，按保存时的北京时间记入当天。已计入余额的收入无需重复录入。");
        showForm("记一笔收入",f,"确认入账",()->store.recordIncome(
                choices.get(account.getSelectedItemPosition()).id,
                WealthStore.parseMoney(value.getText().toString()),
                sources[source.getSelectedItemPosition()],memo.getText().toString()));
    }
    private void accountForm(WealthStore.Account account){accountForm(account,"bank");}
    private void accountForm(WealthStore.Account account,String preferredKind){
        if(previewGuard())return;
        LinearLayout f=form();EditText name=input(f,"账户名称",account==null?"":account.name,"例如：招商银行 / 股票账户",false);
        label(f,"账户类型");Spinner kind=spinner(new String[]{"银行存款","证券账户","其他资金","数字资产账户"});f.addView(kind);String selectedKind=account==null?preferredKind:account.kind;kind.setSelection("securities".equals(selectedKind)?1:"cash".equals(selectedKind)?2:"crypto".equals(selectedKind)?3:0);if(account!=null)kind.setEnabled(false);
        EditText cash=input(f,"现金余额（元）",account==null?"":decimal(account.cashFen),"0.00",true);
        note(f,"金额录入使用人民币 CNY。只填可用现金，不含股票或币的市值；USDT 等作为持仓添加。");
        label(f,"账户图标");final String[] selectedIcon={account==null?"auto":account.icon};ArrayList<LinearLayout> iconCells=new ArrayList<>();
        for(int rowIndex=0;rowIndex<(WealthStore.ICON_IDS.length+3)/4;rowIndex++){LinearLayout icons=row();for(int col=0;col<4;col++){final int index=rowIndex*4+col;if(index>=WealthStore.ICON_IDS.length){icons.addView(new Space(this),new LinearLayout.LayoutParams(0,dp(68),1));continue;}String id=WealthStore.ICON_IDS[index];LinearLayout cell=column();cell.setGravity(Gravity.CENTER);cell.setMinimumHeight(dp(68));cell.setBackground(id.equals(selectedIcon[0])?shape(pale,10):selectable());Icon icon=new Icon(this,"auto".equals(id)?"bank":id,ink);cell.addView(icon,new LinearLayout.LayoutParams(dp(24),dp(24)));TextView caption=text(WealthStore.ICON_NAMES[index],11,muted,false);caption.setGravity(Gravity.CENTER);caption.setPadding(0,dp(6),0,0);cell.addView(caption);cell.setContentDescription("图标："+WealthStore.ICON_NAMES[index]);cell.setFocusable(true);cell.setSelected(id.equals(selectedIcon[0]));cell.setOnClickListener(v->{selectedIcon[0]=id;for(int j=0;j<iconCells.size();j++){boolean active=WealthStore.ICON_IDS[j].equals(id);iconCells.get(j).setSelected(active);iconCells.get(j).setBackground(active?shape(pale,10):selectable());}});iconCells.add(cell);icons.addView(cell,new LinearLayout.LayoutParams(0,dp(68),1));}f.addView(icons);}

        showForm(account==null?"添加账户":"更新账户",f,"保存",()->{
            String type=new String[]{"bank","securities","cash","crypto"}[kind.getSelectedItemPosition()];long value=WealthStore.parseMoney(cash.getText().toString().trim());
            if(account==null)store.addAccount(name.getText().toString().trim(),type,value,selectedIcon[0]);else store.updateAccount(account.id,name.getText().toString().trim(),value,selectedIcon[0]);
        });
    }
    private void holdingForm(WealthStore.Holding holding,WealthStore.Account fixed){
        if(previewGuard())return;
        if(holding==null&&fixed==null){new HandDialogBuilder().setTitle("添加哪类持仓").setItems(new String[]{"股票 / ETF","数字货币"},(d,index)->positionForm(null,null,index==1)).setNegativeButton("取消",null).show();return;}
        positionForm(holding,fixed,holding!=null?WealthStore.isCrypto(holding):"crypto".equals(fixed.kind));
    }
    private void positionForm(WealthStore.Holding holding,WealthStore.Account fixed,boolean crypto){
        List<WealthStore.Account> accounts=new ArrayList<>();for(WealthStore.Account a:store.accounts)if((crypto?"crypto":"securities").equals(a.kind))accounts.add(a);
        if(accounts.isEmpty()){new HandDialogBuilder().setTitle(crypto?"先添加数字资产账户":"先添加证券账户").setMessage("持仓需要归属到账户，才能与可用现金一起计算资产。").setNegativeButton("稍后",null).setPositiveButton("添加账户",(d,w)->accountForm(null,crypto?"crypto":"securities")).show();return;}
        LinearLayout f=form();label(f,"所属账户");String[] names=new String[accounts.size()];int selected=0;for(int i=0;i<names.length;i++){names[i]=accounts.get(i).name;if((holding!=null&&accounts.get(i).id.equals(holding.accountId))||(fixed!=null&&accounts.get(i).id.equals(fixed.id)))selected=i;}
        Spinner account=spinner(names);account.setSelection(selected);if(holding!=null)account.setEnabled(false);f.addView(account);
        EditText code;Spinner coin;
        if(crypto){code=null;label(f,"币种");coin=spinner(WealthStore.COIN_SYMBOLS);if(holding!=null){for(int i=0;i<WealthStore.COIN_IDS.length;i++)if(holding.code.equals("crypto:"+WealthStore.COIN_IDS[i]))coin.setSelection(i);coin.setEnabled(false);}f.addView(coin);}else{coin=null;code=input(f,"A 股 / ETF 代码",holding==null?"":holding.code,"例如 600519、510300",false);if(holding!=null)code.setEnabled(false);}
        EditText quantity=input(f,crypto?"持仓数量（币）":"持仓数量（股 / 份）",holding==null?"":WealthStore.quantityText(holding),crypto?"例如 0.025，最多 8 位小数":"请输入整数",true);if(!crypto)quantity.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText cost=input(f,crypto?"每枚成本（人民币元）":"每股 / 每份成本（元）",holding==null?"":new java.math.BigDecimal(holding.costPriceMicros).movePointLeft(6).stripTrailingZeros().toPlainString(),"单位成本，最多 6 位小数",true);
        note(f,"录入统一使用人民币 CNY，不会扣减现金。"+(crypto?"CoinGecko 行情显示 24 小时涨跌；数量和成本由你维护。":"买卖后需更新数量、成本和账户现金。"));
        showForm(holding==null?(crypto?"添加数字货币":"添加持仓"):"修改持仓",f,"保存并更新行情",()->{
            long costValue=WealthStore.parsePrice(cost.getText().toString());String accountId=accounts.get(account.getSelectedItemPosition()).id;
            if(crypto){String qty=WealthStore.parseCoinQuantity(quantity.getText().toString());if(holding==null)store.addCryptoHolding(accountId,WealthStore.COIN_SYMBOLS[coin.getSelectedItemPosition()],qty,costValue);else store.updateCryptoHolding(holding.id,qty,costValue);}
            else{long qty;try{qty=Long.parseLong(quantity.getText().toString());}catch(Exception e){throw new IllegalArgumentException("持仓数量请输入有效整数");}if(holding==null){String symbol=QuoteClient.normalizeCode(code.getText().toString());store.addHolding(accountId,symbol,symbol.toUpperCase(Locale.ROOT),qty,costValue);}else store.updateHolding(holding.id,qty,costValue);}
            handler.post(()->app.refresh(null));
        });
    }
    private void transferForm(){
        if(previewGuard())return;
        if(store.accounts.size()<2){message("至少需要两个账户，才能进行资金划转。");return;}
        LinearLayout f=form();String[] names=new String[store.accounts.size()];for(int i=0;i<names.length;i++)names[i]=store.accounts.get(i).name;
        label(f,"从哪个账户转出");Spinner from=spinner(names);f.addView(from);label(f,"转入哪个账户");Spinner to=spinner(names);to.setSelection(1);f.addView(to);
        EditText amount=input(f,"划转金额（人民币元）","","0.00",true);EditText memo=input(f,"备注（可选）","","例如：转入证券账户",false);
        note(f,"仅在两个账户的现金间划转，总资产不变。手续费请另行调整余额。");
        showForm("资金划转",f,"确认划转",()->store.transfer(store.accounts.get(from.getSelectedItemPosition()).id,store.accounts.get(to.getSelectedItemPosition()).id,WealthStore.parseMoney(amount.getText().toString()),memo.getText().toString()));
    }
    private boolean settingsPage, navigationSettingsPage, appearancePage;
    private int overviewDays=30;
    private String moonAccount;
    private PortfolioMap.Mode amberMode;
    private String amberFocus;
    private int tideDays=14;
    private String tideDate;
    private void settings(){settingsPage=true;navigationSettingsPage=appearancePage=false;render();}
    private void leaveSettings(){
        if(appearancePage)appearancePage=false;
        else if(navigationSettingsPage)navigationSettingsPage=false;
        else settingsPage=false;
        render();
    }
    private void settingsHome(){
        settingsGroup("显示与外观");
        settingsRow("star","界面风格",sketch.label()+" · "+sketch.look.focus,this::appearance);
        settingsRow("hold","涨跌配色",redGains()?"红涨绿跌":"绿涨红跌",this::changeColorSettings);
        settingsRow("globe","显示币种",money.usd?"美元 USD · 汇率 "+getSharedPreferences("appearance",0).getString("fxDate",""):"人民币 CNY",this::currencySettings);
        settingsRow("overview","底部导航","调整顺序与图标",()->{navigationSettingsPage=true;render();});
        settingsGroup("数据与备份");
        backgroundStatus=settingsRow("calendar","每日自动记录",backgroundSummary(),this::backgroundInfo);
        settingsRow("book","变更记录","查看账本操作",this::history);
        settingsRow("safe","导出加密备份","保存一份安全副本",this::exportBackup);
        settingsRow("refresh","从备份恢复","恢复前核对备份内容",this::chooseImport);
        settingsGroup("帮助与说明");
        settingsRow("hold","行情与计算","数据来源与估值口径",this::quoteInfo);
        settingsRow("calendar","日历与统计","涨跌、间隔与月度计算",this::calendarInfo);
        settingsRow("eye","预览示例","独立体验，不写入账本",()->{safe(this::createPreview);settingsPage=false;tab=navOrder()[0];render();});
        settingsRow("info","关于 Gather",versionName()+" · 开源与更新",this::about);
    }
    private boolean backgroundRestricted(){
        ActivityManager manager=getSystemService(ActivityManager.class);
        return Build.VERSION.SDK_INT>=28&&manager!=null&&manager.isBackgroundRestricted();
    }
    private void updateBackgroundStatus(){
        if(backgroundStatus!=null)backgroundStatus.accept(backgroundSummary());
    }
    private String backgroundWarning(){
        if(preview)return "查看真实账本的记录状态";
        if(app.loadError!=null)return "账本读取失败，已暂停写入";
        if(backgroundRestricted())return "系统已限制后台运行";
        if(app.schedulingFailed)return "部分任务未能安排";
        SharedPreferences status=getSharedPreferences("daily",0);
        long last=status.getLong("success",0);
        String result=status.getString("result","");
        if("clock".equals(result)||last>System.currentTimeMillis()+300000)return "请检查手机的日期和时间";
        if("write".equals(result))return "最近保存失败，将重试";
        if("busy".equals(result))return "备份占用，将重试";
        if(store.accounts.isEmpty()&&store.dailySnapshots.isEmpty())return "添加账户后开始记录";
        if(last==0)return "已安排，等待首次后台记录";
        if(System.currentTimeMillis()-last>36*3600000L)return "后台记录已延迟，点击检查";
        return "";
    }
    private String backgroundSummary(){
        if(checkingHistory)return "正在检查…";
        String warning=backgroundWarning();
        return warning.isEmpty()?"后台已确认 · "+snapshotTime(getSharedPreferences("daily",0).getLong("success",0)).substring(5,16):warning;
    }
    private void backgroundInfo(){
        if(previewGuard())return;
        SharedPreferences status=getSharedPreferences("daily",0);
        long last=status.getLong("success",0);
        List<WealthStore.DailySnapshot> days=store==null?Collections.emptyList():store.dailySnapshots;
        String latest=days.isEmpty()?"尚无记录":days.get(days.size()-1).day;
        String warning=backgroundWarning();
        String body="最近记录  "+latest+"\n后台确认  "+(last>0?snapshotTime(last).substring(0,16):"暂无")
                +(warning.isEmpty()?"":"\n"+warning)
                +"\n\n每次打开都会按当时的持仓和每日收盘价核对近 90 天的记录。点日历中的当日记录可查看计算明细。资料不足的日期保留间隔。"
                +"\n\n若后台记录长期延迟，可在应用信息中检查电池与后台运行权限。强行停止后需重新打开一次。";
        new HandDialogBuilder().setTitle("每日自动记录").setMessage(body)
                .setNegativeButton("关闭",null)
                .setNeutralButton("应用信息",(d,w)->safe(()->startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())))))
                .setPositiveButton("重新检查",(d,w)->{
                    if(checkingHistory)return;
                    checkingHistory=true;
                    updateBackgroundStatus();
                    app.recheckHistory(message->{
                        checkingHistory=false;
                        if(isFinishing()||isDestroyed())return;
                        updateBackgroundStatus();
                        Toast.makeText(this,message,Toast.LENGTH_LONG).show();
                    });
                }).show();
    }
    private void settingsGroup(String title){
        if(body.getChildCount()>0)space(body,22);
        LinearLayout heading=row();heading.addView(sectionTitle(title));
        body.addView(heading);space(body,4);
    }
    private Consumer<String> settingsRow(String icon,String title,String detail,Runnable action){
        LinearLayout item=row();item.setGravity(Gravity.CENTER_VERTICAL);item.setMinimumHeight(dp(72));item.setPadding(0,dp(12),0,dp(12));
        Icon mark=new Icon(this,icon,accent);
        mark.setBackground(shape(sketch.indicator,10));
        mark.setPadding(dp(7),dp(7),dp(7),dp(7));
        item.addView(mark,new LinearLayout.LayoutParams(dp(34),dp(34)));
        TextView summary=text(detail,12,muted,false);
        LinearLayout words=column();words.setPadding(dp(14),0,dp(8),0);words.addView(text(title,15,ink,true));space(words,4);words.addView(summary);item.addView(words,weight());
        item.addView(new Icon(this,"chevronRight",muted),new LinearLayout.LayoutParams(dp(18),dp(18)));item.setBackground(selectable());item.setFocusable(true);item.setContentDescription(title+"，"+detail);item.setOnClickListener(v->action.run());body.addView(item);divider(body);
        return updated->{
            if(updated.contentEquals(summary.getText()))return;
            summary.setText(updated);
            item.setContentDescription(title+"，"+updated);
        };
    }
    private int[] navOrder(){return NavigationLayout.parse(getSharedPreferences("appearance",0).getString("navOrder",""));}
    private String navIcon(int page){return NavigationLayout.icon(page,getSharedPreferences("appearance",0).getString("navIcon_"+page,""));}
    private void navigationSettings(){
        body.addView(text("按你的习惯，安排四个入口。",16,ink,false));space(body,8);body.addView(text("上下移动调整顺序，点击图标即可更换。",12,muted,false));space(body,20);
        LinearLayout previewBar=row();previewBar.setPadding(dp(4),dp(10),dp(4),dp(10));previewBar.setBackground(shape(surface,12));
        for(int page:navOrder()){
            LinearLayout item=column();item.setGravity(Gravity.CENTER);item.addView(new Icon(this,navIcon(page),accent),new LinearLayout.LayoutParams(dp(24),dp(24)));space(item,7);TextView title=text(NavigationLayout.label(page),12,ink,false);title.setGravity(Gravity.CENTER);item.addView(title);previewBar.addView(item,new LinearLayout.LayoutParams(0,-2,1));
        }
        body.addView(previewBar);space(body,20);
        int[] order=navOrder();
        for(int i=0;i<order.length;i++){
            final int position=i,page=order[i];String name=NavigationLayout.label(page);
            LinearLayout item=row();item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(0,dp(10),0,dp(10));
            View icon=iconButton(navIcon(page),"更换"+name+"图标",()->navIconForm(page));icon.setBackground(shape(pale,10));item.addView(icon);
            LinearLayout title=column();title.setPadding(dp(12),0,0,0);title.addView(text(name,16,ink,true));space(title,5);title.addView(text(i==0?"启动时显示":"第 "+(i+1)+" 个入口",11,muted,false));item.addView(title,weight());
            View up=iconButton("chevronUp","将"+name+"上移",()->moveNavigation(position,-1));up.setEnabled(i>0);up.setAlpha(i>0?1f:.25f);item.addView(up);
            View down=iconButton("chevronDown","将"+name+"下移",()->moveNavigation(position,1));down.setEnabled(i<order.length-1);down.setAlpha(i<order.length-1?1f:.25f);item.addView(down);body.addView(item);divider(body);
        }
        space(body,18);body.addView(text("修改自动保存。图标跟随页面，不会随排序错位。",12,muted,false));space(body,16);
        body.addView(textAction("恢复默认导航",()->{android.content.SharedPreferences.Editor prefs=getSharedPreferences("appearance",0).edit().remove("navOrder");for(int page:NavigationLayout.defaults())prefs.remove("navIcon_"+page);prefs.apply();render();}));
    }
    private void moveNavigation(int position,int direction){getSharedPreferences("appearance",0).edit().putString("navOrder",NavigationLayout.encode(NavigationLayout.move(navOrder(),position,direction))).apply();render();}
    private void navIconForm(int page){
        LinearLayout form=form();note(form,"只改变图标，页面名称和功能保持不变。");final String[] selected={navIcon(page)};ArrayList<LinearLayout> cells=new ArrayList<>();
        for(int r=0;r<(NavigationLayout.ICON_IDS.length+3)/4;r++){
            LinearLayout gridRow=row();
            for(int c=0;c<4;c++){
                int index=r*4+c;
                if(index>=NavigationLayout.ICON_IDS.length){gridRow.addView(new Space(this),new LinearLayout.LayoutParams(0,dp(76),1));continue;}
                String id=NavigationLayout.ICON_IDS[index];LinearLayout cell=column();cell.setGravity(Gravity.CENTER);cell.setMinimumHeight(dp(76));cell.setSelected(selected[0].equals(id));cell.setBackground(selected[0].equals(id)?shape(pale,10):selectable());
                cell.addView(new Icon(this,id,ink),new LinearLayout.LayoutParams(dp(24),dp(24)));space(cell,6);TextView caption=text(NavigationLayout.ICON_NAMES[index],11,muted,false);caption.setGravity(Gravity.CENTER);cell.addView(caption);cell.setContentDescription("导航图标："+NavigationLayout.ICON_NAMES[index]);cell.setFocusable(true);
                cell.setOnClickListener(v->{selected[0]=id;for(int j=0;j<cells.size();j++){boolean active=NavigationLayout.ICON_IDS[j].equals(id);cells.get(j).setSelected(active);cells.get(j).setBackground(active?shape(pale,10):selectable());}});cells.add(cell);gridRow.addView(cell,new LinearLayout.LayoutParams(0,-2,1));
            }
            form.addView(gridRow);
        }
        showForm("更换"+NavigationLayout.label(page)+"图标",form,"保存图标",()->getSharedPreferences("appearance",0).edit().putString("navIcon_"+page,selected[0]).apply());
    }
    private boolean redGains(){return getSharedPreferences("appearance",0).getBoolean("redGains",false);}
    private void changeColorSettings(){
        new HandDialogBuilder().setTitle("涨跌配色").setSingleChoiceItems(new String[]{"绿涨红跌","红涨绿跌"},redGains()?1:0,(dialog,index)->{
            getSharedPreferences("appearance",0).edit().putBoolean("redGains",index==1).apply();dialog.dismiss();render();
        }).setNegativeButton("取消",null).show();
    }
    private void currencySettings(){
        new HandDialogBuilder().setTitle("显示币种").setSingleChoiceItems(new String[]{"人民币 CNY","美元 USD"},money.usd?1:0,(dialog,index)->{
            dialog.dismiss();
            android.content.SharedPreferences prefs=getSharedPreferences("appearance",0);
            prefs.edit().putBoolean("usd",index==1).apply();
            if(index==0){render();return;}
            try{DisplayMoney.parseRate(prefs.getString("fxRate",""));render();}catch(Exception e){Toast.makeText(this,"正在获取汇率…",Toast.LENGTH_SHORT).show();}
            app.refreshFx(true,()->{if(isFinishing())return;render();if(app.fxError!=null)message(app.fxError);});
        }).setNegativeButton("取消",null).show();
    }
    private String versionName(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "未知版本";}}
    private void openProject(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));}catch(Exception e){message("无法打开浏览器："+url);}}
    private void about(){
        new HandDialogBuilder().setTitle("Gather  "+versionName()).setMessage("只关心值得关注的资产。\n\n开源地址\nhttps://github.com/wqq977wqq977-source/Gather")
            .setPositiveButton("检查更新",(d,w)->checkUpdate()).setNeutralButton("GitHub",(d,w)->openProject(UpdateClient.REPOSITORY)).setNegativeButton("关闭",null).show();
    }
    private boolean checkingUpdate;
    private void checkUpdate(){
        if(checkingUpdate)return;checkingUpdate=true;Toast.makeText(this,"正在检查更新…",Toast.LENGTH_SHORT).show();
        new Thread(()->{try{String latest=UpdateClient.latest();boolean newer=UpdateClient.isNewer(latest,versionName());handler.post(()->{checkingUpdate=false;if(isFinishing())return;if(newer)new HandDialogBuilder().setTitle("发现新版本 "+latest).setMessage("当前版本 "+versionName()).setPositiveButton("前往下载",(d,w)->openProject(UpdateClient.REPOSITORY+"/releases/latest")).setNegativeButton("稍后",null).show();else message("当前版本 "+versionName()+"，暂无更新。");});}catch(Exception e){handler.post(()->{checkingUpdate=false;if(!isFinishing())message("暂时无法检查更新，请稍后重试。");});}},"gather-update").start();
    }
    private void appearance(){appearancePage=true;render();}

    private void chooseStyle(int key) {
        SharedPreferences prefs=getSharedPreferences("appearance",0);
        if(key==prefs.getInt("sketch",0))return;
        SketchStyle.save(prefs,key);
        palette();render();
    }

    private void themeChoices(){
        SharedPreferences prefs=getSharedPreferences("appearance",0);
        for(SketchStyle.Look look:SketchStyle.Look.values()){
            int key=SketchStyle.choice(prefs,look);
            boolean selected=sketch.look==look;
            SketchStyle sample=new SketchStyle(this,key);
            LinearLayout item=row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(10),dp(8),dp(12),dp(8));
            item.setBackground(selected?sketch.box(pale,accent,density()):selectable());
            item.addView(new ThemeSwatch(this,sample),new LinearLayout.LayoutParams(dp(84),dp(54)));
            LinearLayout copy=column();
            copy.setPadding(dp(16),0,dp(6),0);
            copy.addView(text(look.name,18,ink,true));space(copy,4);
            copy.addView(text(look.focus,13,muted,false));
            item.addView(copy,weight());
            item.addView(new Icon(this,selected?"checked":"radio",selected?accent:muted),new LinearLayout.LayoutParams(dp(23),dp(23)));
            item.setFocusable(true);item.setSelected(selected);
            item.setContentDescription(look.name+"，"+look.focus+(selected?"，使用中":""));
            item.setOnClickListener(v->chooseStyle(key));
            body.addView(item);space(body,4);
        }
        if(sketch.pencil){
            space(body,6);divider(body);space(body,12);
            LinearLayout pens=row();pens.setGravity(Gravity.CENTER_VERTICAL);
            TextView penLabel=text("手帐用笔",14,ink,true);fit(penLabel,10,14);
            pens.addView(penLabel,weight());
            for(int i=0;i<2;i++){
                int key=i;
                boolean chosen=sketch.blueInk==(i==1);
                TextView pen=textAction(i==0?"彩色铅笔":"蓝色墨水",()->chooseStyle(key));
                pen.setPadding(dp(8),0,dp(8),0);
                styleChoice(pen,chosen,4);
                pens.addView(pen);
            }
            body.addView(pens);
        }
    }
    private int dialogTheme(){
        return night?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert;
    }

    private class HandDialogBuilder extends AlertDialog.Builder {
        HandDialogBuilder(){super(MainActivity.this,MainActivity.this.dialogTheme());}
        @Override public AlertDialog create(){AlertDialog d=super.create();d.setOnShowListener(ignored->{applySystemBars(d.getWindow());d.getWindow().setBackgroundDrawable(shape(surface,12));styleDialog(d.getWindow().getDecorView());if(d.getListView()!=null)d.getListView().setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener(){public void onChildViewAdded(View p,View c){styleDialog(c);}public void onChildViewRemoved(View p,View c){}});});return d;}
    }
    private void styleDialog(View v){
        if(v instanceof TextView&&v.getId()!=View.NO_ID){
            TextView t=(TextView)v;
            t.setTypeface(hand,t.getTypeface()!=null&&t.getTypeface().isBold()&&!sketch.pencil?Typeface.BOLD:Typeface.NORMAL);
            t.setTextColor(v instanceof Button?accent:ink);
            if(t instanceof CheckedTextView)((CheckedTextView)t).setCheckMarkTintList(ColorStateList.valueOf(accent));
        }
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)styleDialog(g.getChildAt(i));
        }
    }
    private void history(){
        LinearLayout list=form();if(store.entries.isEmpty())list.addView(text("还没有变更记录。",15,muted,false));
        int count=0;for(WealthStore.Entry e:store.entries){if(count++>=100)break;list.addView(text(e.title,16,ink,true));list.addView(text(dateTime(e.time)+" · "+(hidden?"金额已隐藏":e.detail),12,muted,false));space(list,8);divider(list);space(list,14);}
        ScrollView sc=new ScrollView(this);sc.addView(list);new HandDialogBuilder().setTitle("最近变更").setView(sc).setPositiveButton("关闭",null).show();
    }
    private void quoteInfo(){
        new HandDialogBuilder().setTitle("行情与计算").setMessage("A 股和 ETF 使用腾讯行情，补记采用不复权收盘价。数字货币使用 CoinGecko 人民币报价，补记采用北京时间当晚 22 时至午夜前的最后一个可用样本。\n\n打开 App 自动刷新，前台每 60 秒检查一次；后台自动记录最近已知估值，联网后更新行情，手机重启后任务自动恢复。Android 省电限制可能延迟执行；强行停止应用后需重新打开。持仓页顶部统一展示最早有效报价时间，断网时保留上次报价。公共接口可能延迟或不可用。\n\n总资产 = 所有账户现金 + 持仓市值。\n持仓浮盈 = 当前市值 − 录入成本。\n股票较昨收变动 = 当前数量 ×（现价 − 昨收）；数字货币显示 24 小时涨跌。行情变动合计混合这两种周期，只供观察，不是投资收益。不含日内交易、手续费、分红或已实现收益。\n\n无有效报价时暂按成本估值。股票数量、成本及证券可用现金需要你手动核对；本工具不自动识别交易或拆并股。\n\n查询行情会发送证券或币种代码及所需日期范围，不发送账户名称、持仓数量或资产金额。").setPositiveButton("知道了",null).show();
    }
    private void backupChanged(){
        if(app.backup.busy()){
            if(backupProgress==null){
                LinearLayout panel=form();panel.setOrientation(LinearLayout.HORIZONTAL);panel.setGravity(Gravity.CENTER_VERTICAL);
                panel.setPadding(dp(24),dp(24),dp(24),dp(24));
                ProgressBar progress=new ProgressBar(this);progress.setIndeterminateTintList(ColorStateList.valueOf(accent));
                panel.addView(progress,new LinearLayout.LayoutParams(dp(30),dp(30)));
                panel.addView(text("    正在处理备份…",16,ink,false),weight());
                backupProgress=new HandDialogBuilder().setView(panel).setCancelable(false).show();
            }
            return;
        }
        if(backupProgress!=null){backupProgress.dismiss();backupProgress=null;}
        if(backupDeferredRender)render();
        BackupWork.Result result=app.backup.peek();if(result==null)return;
        if(!"confirm".equals(result.kind))app.backup.take();
        if("choose".equals(result.kind)){
            choosingBackup=true;
            Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Gather-"+new SimpleDateFormat("yyyyMMdd-HHmm",Locale.ROOT).format(new Date())+".guilong");
            try{startActivityForResult(intent,100);}catch(Exception e){choosingBackup=false;app.backup.pendingFile().delete();message("无法打开保存位置");}
        }else if("saved".equals(result.kind))message("加密备份已保存");
        else if("error".equals(result.kind))message(result.value);
        else if("restored".equals(result.kind)){app.loadError=null;detailId=null;sankeyPage=false;followToday=true;calendarSelected=null;getSharedPreferences("daily",0).edit().clear().apply();render();app.refresh(null);message("备份已恢复");}
        else if("confirm".equals(result.kind)){
            String json=result.value;
            if(backupConfirmation!=null)return;
            backupConfirmation=new HandDialogBuilder().setTitle("恢复这份备份？").setMessage("备份包含 "+result.accounts+" 个账户、"+result.holdings+" 笔持仓。\n\n恢复将替换当前账本。建议先导出当前账本的备份。").setNegativeButton("取消",(d,w)->{backupConfirmation=null;app.backup.take();}).setPositiveButton("替换并恢复",(d,w)->{backupConfirmation=null;app.backup.take();app.invalidateQuotes();app.backup.restore(store,json);}).setCancelable(false).show();
        }
    }
    private void exportBackup(){
        if(previewGuard())return;
        if(store==null||app.loadError!=null){message("当前数据未能读取，无法导出。");return;}
        if(app.backup.busy()||choosingBackup){message("备份操作正在进行");return;}
        LinearLayout f=form();EditText pwd=input(f,"设置备份密码","","至少 8 位，请妥善保管",false);pwd.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        note(f,"文件使用 AES-GCM 加密。忘记密码无法恢复，请保存到你自己的位置。");
        showForm("导出加密备份",f,"选择保存位置",()->{char[] password=pwd.getText().toString().toCharArray();if(password.length<8){Arrays.fill(password,'\0');throw new IllegalArgumentException("备份密码至少 8 位");}pwd.setText("");app.backup.encrypt(store,password);});
    }
    private void chooseImport(){if(previewGuard())return;if(app.backup.busy()||choosingBackup){message("备份操作正在进行");return;}startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),101);}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==100){choosingBackup=false;if(result!=RESULT_OK||data==null||data.getData()==null){app.backup.pendingFile().delete();return;}if(!app.backup.pendingFile().isFile()){message("备份已失效，请重新导出");return;}app.backup.save(data.getData());}
        if(request==101&&result==RESULT_OK&&data!=null&&data.getData()!=null)importPassword(data.getData());
    }
    private void importPassword(android.net.Uri uri){
        LinearLayout f=form();EditText pwd=input(f,"备份密码","","输入导出时设置的密码",false);pwd.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        showForm("解密备份",f,"检查备份",()->{char[] password=pwd.getText().toString().toCharArray();pwd.setText("");app.backup.decrypt(uri,password);});
    }
    private String quoteText(){
        String timestamp="";int missing=0;for(WealthStore.Holding h:store.holdings){if(!quoted(h)){missing++;continue;}if(timestamp.isEmpty()||h.quoteTime.compareTo(timestamp)<0)timestamp=h.quoteTime;}
        String value=preview?"示例行情 · 静态展示":app.refreshing?"行情更新中…":missing>0?missing+" 笔暂无报价 · 按成本估值":timestamp.isEmpty()?"添加持仓后自动更新行情":"腾讯 / CoinGecko · "+quoteTime(timestamp);
        if(!preview&&!app.refreshing&&!store.holdings.isEmpty()){
            String basis=timestamp.isEmpty()?"暂无报价，按成本估值":"最近估值 "+quoteTime(timestamp);
            if(app.quoteStatus.contains("失败")||app.quoteStatus.contains("无法更新"))value="更新失败 · "+basis;
            else if(app.quoteStatus.contains("部分持仓"))value="部分持仓未更新 · "+basis;
        }
        return value;
    }
    private void quoteLine(){
        LinearLayout r=row();r.setGravity(Gravity.CENTER_VERTICAL);quoteLabel=text(quoteText(),12,muted,false);r.addView(quoteLabel,weight());body.addView(r);
    }
    private void navigation(){
        if(!wide)divider(navigationHost);
        LinearLayout nav=wide?column():row();
        nav.setPadding(dp(8),dp(5),dp(8),dp(4));nav.setBackgroundColor(wide?surface:bg);
        nav.setGravity(Gravity.CENTER);
        int[] pages=navOrder();
        for(int i=0;i<4;i++){final int index=pages[i];boolean active=tab==index;LinearLayout item=column();item.setGravity(Gravity.CENTER);FrameLayout capsule=new FrameLayout(this);capsule.setBackground(active&&!sketch.seal?shape(sketch.selectionFill(),16):new ColorDrawable(Color.TRANSPARENT));Icon icon=new Icon(this,navIcon(index),active?sketch.selectionInk():muted);FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER);capsule.addView(icon,ip);
            if(active&&sketch.seal){
                View underline=new View(this);underline.setBackgroundColor(accent);
                capsule.addView(underline,new FrameLayout.LayoutParams(dp(30),dp(2),Gravity.TOP|Gravity.CENTER_HORIZONTAL));
            }
            item.addView(capsule,new LinearLayout.LayoutParams(dp(52),dp(30)));TextView label=text(NavigationLayout.label(index),12,active?accent:muted,active);label.setGravity(Gravity.CENTER);label.setPadding(0,dp(5),0,0);item.addView(label);item.setBackground(selectable());item.setContentDescription(NavigationLayout.label(index));item.setFocusable(true);item.setSelected(active);item.setOnClickListener(v->{if(tab==index&&detailId==null&&!sankeyPage)return;tab=index;detailId=null;sankeyPage=false;render();});nav.addView(item,wide?new LinearLayout.LayoutParams(dp(76),dp(78)):new LinearLayout.LayoutParams(0,dp(64),1));
        }
        if(wide){
            ScrollView rail=new ScrollView(this);rail.setFillViewport(true);rail.setVerticalScrollBarEnabled(false);rail.addView(nav);
            navigationHost.addView(rail,new LinearLayout.LayoutParams(dp(92),-1));
        }else navigationHost.addView(nav);
    }

    private void scheduleQuotes(){
        app.ensureBackgroundJobs();
        if(app.schedulingFailed)Toast.makeText(this,"部分后台任务未能安排，可在设置中检查",Toast.LENGTH_LONG).show();
    }
    private void showForm(String title,LinearLayout form,String action,Runnable submit){
        editing=true;
        Dialog dialog=new Dialog(this,night?android.R.style.Theme_Material_Dialog_NoActionBar:android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        LinearLayout sheet=column();sheet.setBackground(shape(surface,24));
        LinearLayout top=row();top.setPadding(dp(24),dp(12),dp(12),0);top.setGravity(Gravity.CENTER_VERTICAL);top.addView(sectionTitle(title),weight());top.addView(iconButton("close","取消",dialog::dismiss));sheet.addView(top);
        ScrollView sc=new ScrollView(this);sc.setFillViewport(false);sc.addView(form);sheet.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=column();footer.setPadding(dp(24),dp(12),dp(24),dp(24));primary(footer,action,()->{try{submit.run();dialog.dismiss();render();}catch(Exception e){message(e.getMessage()==null?"未能保存，请检查输入":e.getMessage());}},true);sheet.addView(footer);
        dialog.setContentView(sheet);
        dialog.setOnDismissListener(d->{editing=false;syncVisibleDay();});
        Window window=dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.60f);
        dialog.show();
        int sheetWidth=Math.min(dp(580),getResources().getDisplayMetrics().widthPixels);
        form.measure(View.MeasureSpec.makeMeasureSpec(sheetWidth,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        final int desiredHeight=Math.min(form.getMeasuredHeight()+dp(148),(int)(getResources().getDisplayMetrics().heightPixels*.86));
        window.setLayout(sheetWidth,desiredHeight);window.setNavigationBarColor(surface);
        sheet.getViewTreeObserver().addOnGlobalLayoutListener(()->{Rect visible=new Rect();window.getDecorView().getWindowVisibleDisplayFrame(visible);int available=visible.height();if(available>dp(200)){int target=Math.min(desiredHeight,available);if(window.getAttributes().height!=target)window.setLayout(sheetWidth,target);}});
        applySystemBars(window);
    }

    private void safe(Runnable action){try{action.run();}catch(Exception e){message(e.getMessage()==null?"操作未完成，请重试":e.getMessage());}}
    private void message(String message){new HandDialogBuilder().setMessage(message).setPositiveButton("知道了",null).show();}
    private void empty(String title,String description,String action,Runnable run){body.addView(text(title,26,ink,false));space(body,13);body.addView(text(description,15,muted,false));if(action!=null){space(body,23);primary(body,action,run,true);}}
    private void section(String title,String action,Runnable run){
        space(body,20);
        frontSection(title,action,run);
        space(body,action==null?12:4);
    }
    private void primary(LinearLayout p,String text,Runnable action,boolean filled){p.addView(button(text,action,filled),new LinearLayout.LayoutParams(-1,dp(52)));}
    private Button button(String value,Runnable action,boolean filled){Button b=new Button(this);b.setText(value);b.setTextSize(14);b.setAllCaps(false);b.setTextColor(filled?sketch.primaryText:ink);b.setTypeface(hand,sketch.pencil?Typeface.NORMAL:Typeface.BOLD);b.setBackground(new RippleDrawable(ColorStateList.valueOf((accent&0xffffff)|0x22000000),filled?shape(sketch.pencil?pale:accent,12):sketch.box(surface,line,density()),null));b.setStateListAnimator(null);b.setElevation(0);b.setMinHeight(dp(52));b.setPadding(dp(12),dp(10),dp(12),dp(10));b.setOnClickListener(v->action.run());return b;}
    private TextView textAction(String value,Runnable action){TextView t=text(value,13,accent,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(12),0,dp(12),0);t.setMinimumHeight(dp(48));t.setMinWidth(dp(48));t.setBackground(selectable());t.setOnClickListener(v->action.run());t.setFocusable(true);return t;}
    private TextView number(String value,float size,int color){TextView t=text(value,size,color,false);t.setTypeface(figures);t.setFontFeatureSettings("tnum");return t;}

    private View iconButton(String icon,String description,Runnable action){return iconButton(icon,description,muted,action);}
    private View iconButton(String icon,String description,int color,Runnable action){Icon view=new Icon(this,icon,color);view.setContentDescription(description);view.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));view.setPadding(dp(13),dp(13),dp(13),dp(13));view.setBackground(selectable());view.setOnClickListener(v->action.run());view.setFocusable(true);return view;}
    private LinearLayout metric(String label,String value,int color){LinearLayout col=column();col.addView(text(label,12,muted,false));TextView v=number(value,20,color);fit(v,11,20);v.setPadding(0,dp(8),dp(6),0);col.addView(v);return col;}
    private void addInfo(LinearLayout form,String label,String value){
        form.addView(new HoldingInfoRow(label,value));
    }

    /** Measure both strings at the user's type scale before splitting a row. */
    final class HoldingInfoRow extends LinearLayout {
        private final TextView key,detail;
        HoldingInfoRow(String label,String value){
            super(MainActivity.this);
            setGravity(Gravity.CENTER_VERTICAL);setPadding(0,dp(9),0,dp(9));
            key=text(label,14,muted,false);key.setPadding(0,0,dp(12),0);
            detail=text(value,15,ink,true);detail.setGravity(Gravity.END);
            addView(key,new LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT));
            addView(detail,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int available=MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
            double required=Math.ceil(key.getPaint().measureText(key.getText().toString()))+key.getPaddingRight()
                    +Math.ceil(detail.getPaint().measureText(detail.getText().toString()));
            boolean stacked=MeasureSpec.getMode(widthSpec)!=MeasureSpec.UNSPECIFIED&&required>available;
            setOrientation(stacked?VERTICAL:HORIZONTAL);
            if(stacked!=(detail.getPaddingTop()>0))detail.setPadding(0,stacked?dp(4):0,0,0);
            super.onMeasure(widthSpec,heightSpec);
        }
    }

    private android.graphics.drawable.Drawable fieldOutline(){
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},sketch.box(bg,accent,density()));
        states.addState(new int[]{android.R.attr.state_pressed},sketch.box(pale,accent,density()));
        states.addState(new int[0],sketch.box(bg,line,density()));
        return states;
    }
    private EditText input(LinearLayout f,String title,String value,String hint,boolean number){
        label(f,title);
        EditText e=new EditText(this);
        e.setTextSize(16);e.setTextColor(ink);e.setHintTextColor(muted);
        e.setText(value);e.setHint(hint);e.setSingleLine(true);
        e.setInputType(number?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL:InputType.TYPE_CLASS_TEXT);
        e.setBackground(fieldOutline());e.setPadding(dp(14),dp(12),dp(14),dp(12));
        e.setHighlightColor(blendColor(bg,accent,.32f));e.setMinimumHeight(dp(50));
        e.setTypeface(number?figures:hand);e.setSelectAllOnFocus(true);e.setContentDescription(title);
        f.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;
    }
    private Spinner spinner(String[] items){
        Spinner spinner=new Spinner(this);
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,items){
            @Override public View getView(int position,View convert,ViewGroup parent){
                TextView v=(TextView)super.getView(position,convert,parent);
                v.setTypeface(hand);v.setTextColor(ink);v.setTextSize(16);
                v.setPadding(dp(12),dp(12),dp(14),dp(12));
                ColorDrawable arrow=new ColorDrawable(){
                    @Override public void draw(Canvas c){
                        Rect b=getBounds();
                        Paint stroke=new Paint(Paint.ANTI_ALIAS_FLAG);
                        stroke.setColor(accent);stroke.setStrokeWidth(dp(1.7f));
                        stroke.setStrokeCap(Paint.Cap.ROUND);
                        float x=b.exactCenterX(),y=b.exactCenterY();
                        c.drawLine(x-dp(5),y-dp(2),x,y+dp(3),stroke);
                        c.drawLine(x,y+dp(3),x+dp(5),y-dp(2),stroke);
                    }
                };
                arrow.setBounds(0,0,dp(16),dp(16));
                v.setCompoundDrawablesRelative(null,null,arrow,null);
                v.setCompoundDrawablePadding(dp(8));
                return v;
            }
            @Override public View getDropDownView(int position,View convert,ViewGroup parent){
                TextView v=(TextView)super.getDropDownView(position,convert,parent);
                v.setTypeface(hand);v.setTextColor(ink);v.setBackgroundColor(surface);
                v.setMinimumHeight(dp(48));
                if(v instanceof CheckedTextView)((CheckedTextView)v).setCheckMarkTintList(ColorStateList.valueOf(accent));
                return v;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);spinner.setMinimumHeight(dp(50));
        spinner.setPopupBackgroundDrawable(shape(surface,10));spinner.setBackground(fieldOutline());
        return spinner;
    }
    private void label(LinearLayout f,String value){TextView t=text(value,13,muted,true);t.setPadding(0,dp(18),0,dp(8));f.addView(t);}
    private void note(LinearLayout f,String value){TextView t=text(value,12,muted,false);t.setPadding(0,dp(18),0,dp(6));f.addView(t);}
    private LinearLayout form(){LinearLayout f=column();f.setPadding(dp(24),dp(4),dp(24),dp(20));return f;}
    private TextView text(String s,float size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setFontFeatureSettings("tnum");t.setIncludeFontPadding(false);t.setLineSpacing(dp(2),1f);t.setTypeface(hand,bold&&!sketch.pencil?Typeface.BOLD:Typeface.NORMAL);return t;}
    private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);return r;}
    private LinearLayout column(){LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);return c;}
    private LinearLayout.LayoutParams weight(){return new LinearLayout.LayoutParams(0,-2,1);}
    private void space(LinearLayout parent,int height){Space space=new Space(this);parent.addView(space,new LinearLayout.LayoutParams(1,dp(height)));}
    private void divider(LinearLayout p){View v=new View(this);v.setBackground(sketch.rule(getResources().getDisplayMetrics().density));p.addView(v,new LinearLayout.LayoutParams(-1,sketch.pencil?dp(3):Math.max(1,dp(.75f))));}
    private android.graphics.drawable.Drawable shape(int color,int radius){return sketch.shape(color,radius,density());}
    private android.graphics.drawable.Drawable insetShape(int color,int radius,int x,int y){
        return new android.graphics.drawable.InsetDrawable(shape(color,radius),dp(x),dp(y),dp(x),dp(y));
    }
    private void fit(TextView view,int min,int max){
        view.setMaxLines(1);
        view.setAutoSizeTextTypeUniformWithConfiguration(min,max,1,android.util.TypedValue.COMPLEX_UNIT_SP);
    }
    private android.graphics.drawable.Drawable selectable(){
        return new RippleDrawable(ColorStateList.valueOf((accent&0xffffff)|0x26000000),null,new ColorDrawable(Color.WHITE));
    }
    private float density(){return getResources().getDisplayMetrics().density;}
    private int dp(float value){return (int)(getResources().getDisplayMetrics().density*value+0.5f);}
    private String amount(long fen){return hidden?"••••••":money.amount(fen);}
    private String signed(long fen){return hidden?"••••":money.signed(fen);}
    private String price(long micros){return hidden?"••••":money.price(micros);}
    private String displayPrice(long micros){
        if(hidden)return "••••";
        String value=money.price(micros);
        DecimalFormat f=new DecimalFormat("#,##0.00####",DecimalFormatSymbols.getInstance(Locale.CHINA));
        return f.format(new java.math.BigDecimal(value));
    }
    private String decimal(long fen){return new java.math.BigDecimal(fen).movePointLeft(2).toPlainString();}
    private int changeColor(long value){if(hidden)return muted;return value>0?(redGains()?red:positive):value<0?(redGains()?positive:red):muted;}
    private String kindName(String kind){return "securities".equals(kind)?"证券账户":"crypto".equals(kind)?"数字资产账户":"bank".equals(kind)?"银行存款":"其他资金";}
    private String date(long timestamp){return new SimpleDateFormat("MM.dd",Locale.CHINA).format(new Date(timestamp));}
    private String dateTime(long timestamp){return new SimpleDateFormat("MM-dd HH:mm",Locale.CHINA).format(new Date(timestamp));}
    private boolean quoted(WealthStore.Holding h){return h.lastPriceMicros>0&&h.quoteTime!=null&&!h.quoteTime.isEmpty();}
    private String quoteTime(String time){if(time==null||time.length()!=14)return "未取得";return time.substring(0,4)+"-"+time.substring(4,6)+"-"+time.substring(6,8)+" "+time.substring(8,10)+":"+time.substring(10,12);}
    private List<WealthStore.Holding> holdingList(String account){List<WealthStore.Holding> list=new ArrayList<>();for(WealthStore.Holding h:store.holdings)if(h.accountId.equals(account))list.add(h);return list;}

    private class Allocation extends View{
        final long cash,market;Allocation(Context c,long cash,long market){super(c);this.cash=cash;this.market=market;setContentDescription("资产配置比例");}
        protected void onDraw(Canvas c){Paint p=new Paint(3);p.setColor(line);c.drawRoundRect(0,0,getWidth(),getHeight(),dp(4),dp(4),p);if(cash+market>0){float w=getWidth()*(float)((double)cash/(cash+market));p.setColor(ink);c.drawRoundRect(0,0,w,getHeight(),dp(4),dp(4),p);p.setColor(accent);if(w<getWidth())c.drawRoundRect(w+dp(3),0,getWidth(),getHeight(),dp(4),dp(4),p);}}
    }
    private class Icon extends View{
        final String kind;final int color;Icon(Context c,String kind,int color){super(c);this.kind=kind;this.color=color;}
        protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.save();canvas.translate(getPaddingLeft(),getPaddingTop());float w=getWidth()-getPaddingLeft()-getPaddingRight(),h=getHeight()-getPaddingTop()-getPaddingBottom();canvas.scale(w/24f,h/24f);Paint p=new Paint(3);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);if(sketch.pencil)p.setPathEffect(new DiscretePathEffect(2,.13f));
            if("mint".equals(kind)){
                canvas.rotate(8,12,12);p.setStyle(Paint.Style.FILL);
                Path seed=new Path();seed.moveTo(7,1);seed.cubicTo(18,1,22,6,22,17);
                seed.quadTo(22,23,17,23);seed.cubicTo(6,23,2,18,2,7);seed.quadTo(2,1,7,1);
                canvas.drawPath(seed,p);
            }
            else if("phase".equals(kind)){
                Path moon=new Path();moon.moveTo(15,1.7f);
                moon.cubicTo(-1,0,-3,21,12,22.4f);
                moon.quadTo(20,22,22.5f,14);
                moon.cubicTo(13,18.5f,7,7,15,1.7f);
                p.setStyle(Paint.Style.FILL);canvas.drawPath(moon,p);
                canvas.drawCircle(18.5f,6,1.8f,p);
            }
            else if("marketMark".equals(kind)){
                p.setStyle(Paint.Style.FILL);
                for(int i=0;i<3;i++)canvas.drawRoundRect(2+i*7,13-i*5,7+i*7,21,1.25f,1.25f,p);
            }
            else if("mapMark".equals(kind)){
                p.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(1,2,11,22,2,2,p);
                p.setColor(sketch.mapFill(0));canvas.drawRoundRect(13,2,23,13,2,2,p);
                p.setColor(sketch.mapFill(2));canvas.drawRoundRect(13,15,23,22,2,2,p);
            }
            else if("tideMark".equals(kind)){
                p.setStrokeWidth(2.6f);
                for(int y=7;y<=17;y+=5){
                    Path wave=new Path();wave.moveTo(2,y);
                    wave.cubicTo(9,y-8,15,y+8,22,y);canvas.drawPath(wave,p);
                }
            }
            else if("pencilMark".equals(kind)){
                Path pen=new Path();pen.moveTo(2,22);pen.lineTo(4,15);pen.lineTo(17,2);
                pen.lineTo(22,7);pen.lineTo(9,20);pen.close();canvas.drawPath(pen,p);
                canvas.drawLine(4,15,9,20,p);canvas.drawLine(14,5,19,10,p);
                canvas.drawLine(12,22,22,21,p);
            }
            else if("settings".equals(kind)){
                canvas.drawLine(3,7,8,7,p);canvas.drawCircle(10.5f,7,2.5f,p);canvas.drawLine(13,7,21,7,p);
                canvas.drawLine(3,17,12,17,p);canvas.drawCircle(14.5f,17,2.5f,p);canvas.drawLine(17,17,21,17,p);
            }
            else if("checked".equals(kind)||"radio".equals(kind)){
                canvas.drawCircle(12,12,9,p);
                if("checked".equals(kind)){p.setStyle(Paint.Style.FILL);canvas.drawCircle(12,12,5,p);}
            }
            else if("mark".equals(kind)){Path path=new Path();path.moveTo(10,3);path.lineTo(3,3);path.lineTo(3,21);path.lineTo(21,21);path.lineTo(21,14);canvas.drawPath(path,p);path=new Path();path.moveTo(14,3);path.lineTo(21,3);path.lineTo(21,10);canvas.drawPath(path,p);p.setStyle(Paint.Style.FILL);p.setColor(accent);canvas.drawRect(9,9,15,15,p);}
            else if("close".equals(kind)){canvas.drawLine(6,6,18,18,p);canvas.drawLine(18,6,6,18,p);}
            else if("info".equals(kind)){canvas.drawCircle(12,12,9,p);canvas.drawLine(12,11,12,17,p);p.setStyle(Paint.Style.FILL);canvas.drawCircle(12,7,1,p);}
            else if("refresh".equals(kind)){canvas.drawArc(4,4,20,20,35,290,false,p);canvas.drawLine(20,4,20,10,p);canvas.drawLine(14,10,20,10,p);}
            else if("overview".equals(kind)){canvas.drawRoundRect(3,3,10,10,1.5f,1.5f,p);canvas.drawRoundRect(14,3,21,10,1.5f,1.5f,p);canvas.drawRoundRect(3,14,10,21,1.5f,1.5f,p);canvas.drawRoundRect(14,14,21,21,1.5f,1.5f,p);}
            else if("stats".equals(kind)){canvas.drawLine(4,20,21,20,p);canvas.drawLine(6,16,6,11,p);canvas.drawLine(12,16,12,4,p);canvas.drawLine(18,16,18,8,p);}
            else if("hold".equals(kind)){canvas.drawLine(4,20,4,4,p);canvas.drawLine(4,20,21,20,p);Path path=new Path();path.moveTo(7,15);path.lineTo(12,10);path.lineTo(16,12);path.lineTo(21,5);canvas.drawPath(path,p);}
            else if("bank".equals(kind)){Path path=new Path();path.moveTo(3,8);path.lineTo(12,3);path.lineTo(21,8);path.close();canvas.drawPath(path,p);canvas.drawLine(3,21,21,21,p);for(int x=6;x<=18;x+=6)canvas.drawLine(x,11,x,18,p);}
            else if("wallet".equals(kind)){canvas.drawRoundRect(3,5,21,20,2,2,p);canvas.drawLine(4,5,17,2,p);canvas.drawRoundRect(14,10,22,16,1,1,p);canvas.drawPoint(17,13,p);}
            else if("card".equals(kind)){canvas.drawRoundRect(2,5,22,19,2,2,p);canvas.drawLine(2,10,22,10,p);canvas.drawLine(5,15,10,15,p);}
            else if("coin".equals(kind)){canvas.drawCircle(12,12,9,p);canvas.drawCircle(12,12,6,p);canvas.drawLine(10,7,10,17,p);canvas.drawArc(8,7,16,12,-90,180,false,p);canvas.drawArc(8,12,16,17,-90,180,false,p);}
            else if("safe".equals(kind)){canvas.drawRoundRect(3,3,21,21,2,2,p);canvas.drawCircle(12,12,5,p);canvas.drawLine(12,8,12,16,p);canvas.drawLine(8,12,16,12,p);}
            else if("home".equals(kind)){Path q=new Path();q.moveTo(2,11);q.lineTo(12,3);q.lineTo(22,11);q.moveTo(5,9);q.lineTo(5,21);q.lineTo(19,21);q.lineTo(19,9);canvas.drawPath(q,p);canvas.drawRect(10,14,14,21,p);}
            else if("globe".equals(kind)){canvas.drawCircle(12,12,9,p);canvas.drawOval(8,3,16,21,p);canvas.drawLine(3,12,21,12,p);}
            else if("briefcase".equals(kind)){canvas.drawRoundRect(3,7,21,20,2,2,p);canvas.drawRect(8,3,16,7,p);canvas.drawLine(3,12,21,12,p);canvas.drawLine(12,11,12,15,p);}
            else if("star".equals(kind)){Path q=new Path();for(int i=0;i<10;i++){double a=-Math.PI/2+i*Math.PI/5;float r=i%2==0?10:4.5f,x=12+(float)Math.cos(a)*r,y=12+(float)Math.sin(a)*r;if(i==0)q.moveTo(x,y);else q.lineTo(x,y);}q.close();canvas.drawPath(q,p);}
            else if("gift".equals(kind)){canvas.drawRect(4,10,20,21,p);canvas.drawRect(2,7,22,11,p);canvas.drawLine(12,7,12,21,p);canvas.drawOval(5,2,12,7,p);canvas.drawOval(12,2,19,7,p);}
            else if("calendar".equals(kind)){canvas.drawRoundRect(3,5,21,22,2,2,p);canvas.drawLine(3,10,21,10,p);canvas.drawLine(8,2,8,7,p);canvas.drawLine(16,2,16,7,p);for(int y=14;y<=18;y+=4)for(int x=7;x<=17;x+=5)canvas.drawPoint(x,y,p);}
            else if("chevronUp".equals(kind)){canvas.drawLine(5,15,12,8,p);canvas.drawLine(12,8,19,15,p);}
            else if("chevronDown".equals(kind)){canvas.drawLine(5,9,12,16,p);canvas.drawLine(12,16,19,9,p);}
            else if("chevronLeft".equals(kind)){canvas.drawLine(15,5,8,12,p);canvas.drawLine(8,12,15,19,p);}
            else if("chevronRight".equals(kind)){canvas.drawLine(9,5,16,12,p);canvas.drawLine(16,12,9,19,p);}
            else if("shield".equals(kind)){Path q=new Path();q.moveTo(12,2);q.lineTo(21,6);q.cubicTo(21,14,18,19,12,22);q.cubicTo(6,19,3,14,3,6);q.close();canvas.drawPath(q,p);canvas.drawLine(8,12,11,15,p);canvas.drawLine(11,15,16,9,p);}
            else if("piggy".equals(kind)){canvas.drawOval(3,6,20,19,p);canvas.drawRect(19,10,23,15,p);canvas.drawLine(7,18,7,22,p);canvas.drawLine(16,18,16,22,p);canvas.drawLine(8,9,13,9,p);canvas.drawLine(15,6,18,3,p);canvas.drawLine(18,3,18,8,p);canvas.drawPoint(17,10,p);canvas.drawArc(0,9,5,14,60,260,false,p);}
            else if("building".equals(kind)){canvas.drawRect(5,2,19,22,p);for(int x=9;x<18;x+=6)for(int y=6;y<16;y+=4)canvas.drawLine(x,y,x+1,y,p);canvas.drawRect(10,18,14,22,p);}
            else if("gold".equals(kind)){Path q=new Path();q.moveTo(6,7);q.lineTo(18,7);q.lineTo(22,18);q.lineTo(2,18);q.close();q.moveTo(6,7);q.lineTo(9,13);q.lineTo(22,18);q.moveTo(9,13);q.lineTo(2,18);canvas.drawPath(q,p);canvas.drawLine(11,2,11,4,p);canvas.drawLine(17,3,16,5,p);}
            else if("car".equals(kind)){canvas.drawRoundRect(2,10,22,18,2,2,p);Path q=new Path();q.moveTo(4,10);q.lineTo(7,4);q.lineTo(17,4);q.lineTo(20,10);canvas.drawPath(q,p);canvas.drawCircle(6,18,2,p);canvas.drawCircle(18,18,2,p);canvas.drawLine(5,13,8,13,p);canvas.drawLine(16,13,19,13,p);}
            else if("plane".equals(kind)){Path q=new Path();q.moveTo(12,2);q.lineTo(14,10);q.lineTo(22,15);q.lineTo(22,17);q.lineTo(14,14);q.lineTo(14,19);q.lineTo(17,21);q.lineTo(7,21);q.lineTo(10,19);q.lineTo(10,14);q.lineTo(2,17);q.lineTo(2,15);q.lineTo(10,10);q.close();canvas.drawPath(q,p);}
            else if("book".equals(kind)){Path q=new Path();q.moveTo(12,6);q.quadTo(6,2,2,5);q.lineTo(2,20);q.quadTo(6,17,12,21);q.quadTo(18,17,22,20);q.lineTo(22,5);q.quadTo(18,2,12,6);q.lineTo(12,21);canvas.drawPath(q,p);}
            else if("leaf".equals(kind)){Path q=new Path();q.moveTo(4,18);q.cubicTo(0,5,14,4,21,2);q.cubicTo(21,15,16,23,4,18);q.moveTo(2,22);q.lineTo(16,8);q.moveTo(9,15);q.lineTo(9,10);canvas.drawPath(q,p);}
            else if("target".equals(kind)){canvas.drawCircle(11,13,9,p);canvas.drawCircle(11,13,5,p);canvas.drawLine(11,13,21,3,p);canvas.drawLine(16,3,21,3,p);canvas.drawLine(21,3,21,8,p);}
            else if("diamond".equals(kind)){Path q=new Path();q.moveTo(6,3);q.lineTo(18,3);q.lineTo(23,9);q.lineTo(12,22);q.lineTo(1,9);q.close();q.moveTo(1,9);q.lineTo(23,9);q.moveTo(8,9);q.lineTo(12,22);q.lineTo(16,9);q.moveTo(8,9);q.lineTo(12,3);q.lineTo(16,9);canvas.drawPath(q,p);}
            else if("heart".equals(kind)){Path q=new Path();q.moveTo(12,21);q.cubicTo(5,16,1,12,2,7);q.cubicTo(3,1,10,2,12,7);q.cubicTo(14,2,21,1,22,7);q.cubicTo(23,12,19,16,12,21);canvas.drawPath(q,p);}
            else if("cloud".equals(kind)){Path q=new Path();q.moveTo(6,20);q.cubicTo(-1,20,0,10,6,10);q.cubicTo(5,0,20,0,20,11);q.cubicTo(25,12,24,20,18,20);q.close();canvas.drawPath(q,p);}
            else if("eye".equals(kind)){Path path=new Path();path.moveTo(2,12);path.cubicTo(7,4,17,4,22,12);path.cubicTo(17,20,7,20,2,12);canvas.drawPath(path,p);canvas.drawCircle(12,12,3,p);if(hidden)canvas.drawLine(3,3,21,21,p);}
            else if("back".equals(kind)){canvas.drawLine(19,12,5,12,p);canvas.drawLine(5,12,11,6,p);canvas.drawLine(5,12,11,18,p);}
            else{for(int y=5;y<=19;y+=7){canvas.drawLine(3,y,21,y,p);p.setStyle(Paint.Style.FILL);canvas.drawCircle(y==12?15:8,y,2.6f,p);p.setStyle(Paint.Style.STROKE);}}
            canvas.restore();}
    }
}
