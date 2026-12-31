package com.qianwang.privatewealth;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A fixed date axis. Missing records never turn into flat or multi-day returns. */
final class DailyBarsView extends View {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M/d",Locale.CHINA);
    private final ArrayList<AssetCalendar.Day> days=new ArrayList<>();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SketchStyle style;
    private final DisplayMoney currency;
    private final int gain,loss,slop;
    private int selected;
    private long maximum;
    private int rising,falling,level;
    private final float density;
    private float downX,downY,cursor;
    private boolean dragging,cancelled,touchClick;
    private ValueAnimator slide;
    private WealthCharts.SelectionListener listener;

    DailyBarsView(Context context,SketchStyle style,DisplayMoney money,List<WealthStore.DailySnapshot> snapshots,
                  int count,LocalDate end, String date,int gain,int loss){
        super(context);
        this.style=style;
        currency=money;
        this.gain=gain;this.loss=loss;
        density=getResources().getDisplayMetrics().density;
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        LocalDate first=end.minusDays(count-1);
        int pos=0;
        while(pos<snapshots.size()&&snapshots.get(pos).day.compareTo(first.toString())<0)pos++;
        WealthStore.DailySnapshot previous=pos>0?snapshots.get(pos-1):null;
        selected=count-1;
        for(int i=0;i<count;i++){
            LocalDate day=first.plusDays(i);
            WealthStore.DailySnapshot current=pos<snapshots.size()&&snapshots.get(pos).day.equals(day.toString())?
                    snapshots.get(pos++):null;
            AssetCalendar.Day observation=new AssetCalendar.Day(day,current,previous);
            days.add(observation);
            if(current!=null)previous=current;
            if(day.toString().equals(date))selected=i;
            if(!observation.comparable())continue;
            maximum=Math.max(maximum,Math.abs(observation.delta()));
            if(observation.delta()>0)rising++;
            else if(observation.delta()<0)falling++;
            else level++;
        }
        cursor=selected;
        setClickable(true);setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        describe();
    }

    int rising(){return rising;}
    int falling(){return falling;}
    int level(){return level;}
    int selected(){return selected;}
    AssetCalendar.Day day(){return days.get(selected);}
    void setListener(WealthCharts.SelectionListener value){listener=value;}
    private float dp(float value){return density*value;}
    private float sp(float value){
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,value,getResources().getDisplayMetrics());
    }
    private float step(){return (getWidth()-dp(4))/days.size();}
    private float center(float i){return dp(2)+(i+.5f)*step();}
    private int nearest(float x){return Math.max(0,Math.min(days.size()-1,(int)((x-dp(2))/step())));}

    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float step=step();
        if(step<=0)return;
        float w=Math.min(step*.65f,dp(18));
        paint.setTypeface(style.digits);paint.setTextSize(sp(11));
        float baseline=getHeight()-paint.descent()-dp(3);
        float top=dp(8),bottom=baseline+paint.ascent()-dp(14);
        float mid=(top+bottom)/2,unit=mid-top-dp(12);
        if(unit<=0)return;
        paint.setStyle(Paint.Style.FILL);
        float track=Math.min(step*.94f,dp(32));
        paint.setColor(style.indicator);
        canvas.drawRoundRect(center(cursor)-track/2,top,center(cursor)+track/2,bottom,dp(6),dp(6),paint);
        paint.setStrokeWidth(dp(.8f));
        for(int j=-1;j<=1;j++){
            paint.setColor(j==0?SketchStyle.mix(style.line,style.ink,.3f):style.line);
            canvas.drawLine(0,mid+j*unit,getWidth(),mid+j*unit,paint);
        }
        for(int i=0;i<days.size();i++){
            AssetCalendar.Day day=days.get(i);
            long delta=day.delta();
            float x=center(i);
            paint.setStyle(Paint.Style.FILL);
            if(!day.comparable()){
                paint.setColor(style.muted);paint.setStrokeWidth(dp(1.2f));
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawCircle(x,mid,Math.min(dp(2.6f),w*.36f),paint);
            }else if(delta==0){
                paint.setColor(style.muted);
                canvas.drawRoundRect(x-w/2,mid-dp(1.35f),x+w/2,mid+dp(1.35f),dp(1),dp(1),paint);
            }else{
                float end=mid-(float)((double)delta/maximum)*unit;
                float radius=Math.min(Math.abs(mid-end)*.35f,w*.35f);
                int color=delta>0?gain:loss;
                paint.setColor(i==selected?color:SketchStyle.mix(style.paper,color,style.night?.86f:.82f));
                canvas.drawRoundRect(x-w/2,Math.min(mid,end),x+w/2,Math.max(mid,end),radius,radius,paint);
            }
            if(i==selected){
                paint.setStyle(Paint.Style.FILL);paint.setColor(style.accent);
                canvas.drawCircle(x,bottom-dp(5),dp(2.4f),paint);
            }
        }
        int middle=days.size()/2;
        float used=0;
        for(int i:new int[]{0,middle,days.size()-1}){
            String label=days.get(i).date.format(DATE);
            float width=paint.measureText(label);
            float left=i==0?0:i==middle?(getWidth()-width)/2:getWidth()-width;
            if(left<used)continue;
            paint.setColor(style.muted);paint.setStyle(Paint.Style.FILL);
            canvas.drawText(label,left,baseline,paint);used=left+width+dp(8);
        }
        if(isFocused()){
            paint.setColor(style.accent);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1.5f));
            canvas.drawRoundRect(dp(1),dp(1),getWidth()-dp(1),getHeight()-dp(1),dp(9),dp(9),paint);
        }
    }

    static String state(AssetCalendar.Day day){
        if(day.current==null)return "无记录";
        if(day.pending)return "估值待核对";
        if(day.previous==null)return "首条记录";
        if(day.gap())return "记录有间隔";
        return day.current.recoveredAt>0?"已补记":"当日变化";
    }

    private void describe(){
        AssetCalendar.Day d=day();
        String description=d.date+"，"+state(d);
        if(d.comparable())description+="，"+currency.signed(d.delta())+" "+currency.code();
        setContentDescription(description);
    }
    private void choose(int index,boolean animate){
        if(index<0||index>=days.size()||index==selected)return;
        if(slide!=null)slide.cancel();
        selected=index;
        if(animate&&ValueAnimator.areAnimatorsEnabled()&&isAttachedToWindow()){
            slide=ValueAnimator.ofFloat(cursor,index);
            slide.setDuration(160);
            slide.setInterpolator(new DecelerateInterpolator(2.2f));
            slide.addUpdateListener(a->{cursor=(float)a.getAnimatedValue();invalidate();});
            slide.start();
        }else cursor=index;
        describe();invalidate();
        if(listener!=null)listener.onSelection(selected);
    }
    @Override protected void onDetachedFromWindow(){
        if(slide!=null)slide.cancel();
        super.onDetachedFromWindow();
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        float x=event.getX();
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                downX=x;downY=event.getY();dragging=cancelled=false;return true;
            case MotionEvent.ACTION_MOVE:
                if(cancelled)return false;
                if(!dragging){
                    float dx=Math.abs(x-downX),dy=Math.abs(event.getY()-downY);
                    if(dy>slop&&dy>dx){cancelled=true;return false;}
                    if(dx<slop)return true;
                    dragging=true;getParent().requestDisallowInterceptTouchEvent(true);
                }
                choose(nearest(x),false);return true;
            case MotionEvent.ACTION_UP:
                if(cancelled)return false;
                choose(nearest(x),!dragging);
                touchClick=true;performClick();touchClick=false;
                getParent().requestDisallowInterceptTouchEvent(false);return true;
            case MotionEvent.ACTION_CANCEL:
                cancelled=true;dragging=false;
                getParent().requestDisallowInterceptTouchEvent(false);return true;
            default:return super.onTouchEvent(event);
        }
    }
    @Override public boolean performClick(){
        if(!touchClick)choose((selected+1)%days.size(),true);
        super.performClick();return true;
    }
    @Override public boolean onKeyDown(int code,KeyEvent event){
        if(code==KeyEvent.KEYCODE_DPAD_LEFT){choose(selected-1,true);return true;}
        if(code==KeyEvent.KEYCODE_DPAD_RIGHT){choose(selected+1,true);return true;}
        return super.onKeyDown(code,event);
    }
    @SuppressWarnings("deprecation") // RangeInfo.obtain remains necessary on API 26–29.
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setScrollable(true);
        int type=AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT;
        info.setRangeInfo(android.os.Build.VERSION.SDK_INT>=30
                ?new AccessibilityNodeInfo.RangeInfo(type,0,days.size()-1,selected)
                :AccessibilityNodeInfo.RangeInfo.obtain(type,0,days.size()-1,selected));
        if(selected>0)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if(selected<days.size()-1)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
    }
    @Override public boolean performAccessibilityAction(int action,Bundle arguments){
        if(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD&&selected<days.size()-1){choose(selected+1,true);return true;}
        if(action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD&&selected>0){choose(selected-1,true);return true;}
        return super.performAccessibilityAction(action,arguments);
    }
}
