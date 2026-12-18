package com.qianwang.privatewealth;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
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
        prefs.edit().putInt("sketch",1).putString("navIcon_0","star").putString("navOrder","0,4,3,1").commit();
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
        check(SketchStyle.Look.values().length==5,"five theme choices");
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
            if(look==SketchStyle.Look.BLUE)checkMasthead();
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
            }
            click("隐藏金额");
            check(findPrefix("总资产 1,286,408")==null && !contains(root,"1,286,408")
                    && !contains(root,"654,200") && !contains(root,"+3,520"),"masked amounts "+key);
            if(look==SketchStyle.Look.MOON)shot("moon-private");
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
            click("沪深300 ETF");shot(key+"-dialog");back();
            click("设置与备份");shot(key+"-settings");
            click("底部导航");shot(key+"-nav");click("返回");click("界面风格");
            check(root==field("root") && viewport==field("viewport"),"stable shell "+key);
            check(data.equals(contents(sample)) && original.equals(contents(real)),"unchanged ledgers "+key);
            check("star".equals(prefs.getString("navIcon_0","")) &&
                    "0,4,3,1".equals(prefs.getString("navOrder","")),"custom navigation intact");
        }
        click("月相");
        click("返回");check((Boolean)field("settingsPage"),"back to settings");
        click("返回");check((Integer)field("tab")==1,"returns to previous page");
        click("示例");
        check(!(Boolean)field("preview") && field("store")==real,"back to empty real ledger");
        check(find("添加第一个账户")!=null,"empty overview");
        ui(a::finish);launch();
        check(theme().look==SketchStyle.Look.MOON && !((Boolean)field("preview")),"cold activity preference");
        for(SketchStyle.Look look:SketchStyle.Look.values()){
            openPicker();click(look.name);click("看总览");
            click("添加第一个账户");
            check((Boolean)field("editing"),"form opens "+look.name);
            shot(look.name().toLowerCase(Locale.ROOT)+"-form");back();
            check(!(Boolean)field("editing") && real.accounts.isEmpty(),"dismiss unmodified");
        }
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
        check(amount!=null,"blue amount visible");
        View hero=(View)amount.getParent();
        android.graphics.Rect rect=new android.graphics.Rect();
        check(hero.getGlobalVisibleRect(rect)&&rect.width()==viewport.getWidth(),"full width blue header");
    }
    private void checkGrid(){
        // The first full week has both an outer Monday and an outer Sunday.
        String month=WealthStore.today().substring(0,7);
        for(int i=8;i<=14;i++){
            View day=findPrefix(month+String.format(Locale.ROOT,"-%02d，",i));
            android.graphics.Rect rect=new android.graphics.Rect();
            check(day!=null && day.getGlobalVisibleRect(rect) && rect.width()==day.getWidth(),"uncropped day "+i);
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
