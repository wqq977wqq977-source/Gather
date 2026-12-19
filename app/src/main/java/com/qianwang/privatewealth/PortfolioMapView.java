package com.qianwang.privatewealth;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

/** A weighted treemap. Rectangles use the original fen, even when USD is shown. */
final class PortfolioMapView extends View {
    private final PortfolioMap data;
    private final List<Integer> order = new ArrayList<>();
    private final RectF[] tiles;
    private final String[] shares;
    private final int[] fills;
    private final DisplayMoney money;
    private final SketchStyle style;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private int selected = -1;
    private int pressedTile = -1;
    private float downX, downY;
    private boolean touchClick;
    private WealthCharts.SelectionListener listener;

    PortfolioMapView(Context context, SketchStyle style, PortfolioMap data, DisplayMoney money) {
        super(context);
        this.style = style;
        this.data = data;
        this.money = money;
        density = getResources().getDisplayMetrics().density;
        int count=data.parts.size();
        tiles=new RectF[count];
        shares=new String[count];
        fills=new int[count];
        int[] occurrences=new int[3];
        for(int i=0;i<count;i++){
            PortfolioMap.Part part=data.parts.get(i);
            order.add(i);
            tiles[i]=new RectF();
            shares[i]=AssetTree.share(part.fen,data.total);
            fills[i]=style.mapFill(part.kind,occurrences[part.kind]++);
        }
        order.sort((a,b)->Long.compare(data.parts.get(b).fen,data.parts.get(a).fen));
        setFocusable(count>0);
        setClickable(count>0);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        select(-1);
    }

    private float dp(float value){return density*value;}
    private float sp(float value){
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,value,getResources().getDisplayMetrics());
    }
    void setListener(WealthCharts.SelectionListener consumer){listener=consumer;}
    int fill(int index){return fills[index];}
    String share(int index){return shares[index];}
    int selected(){return selected;}
    void select(int index){
        selected = index>=0&&index<tiles.length ? index : -1;
        if(selected<0) setContentDescription("资产版图，"+data.mode.label+"，"+order.size()+" 项，点按逐项查看");
        else {
            PortfolioMap.Part part=data.parts.get(selected);
            setContentDescription(part.description()+"，"+money.amount(part.fen)+" "+money.code()+"，占 "+shares[selected]);
        }
        invalidate();
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        if(!order.isEmpty()) partition(0,order.size(),data.total,0,0,w,h);
    }

    // Bisect the longer edge near half the weight. Both sides share the exact same boundary.
    private void partition(int from,int end,long sum,float left,float top,float right,float bottom){
        if(end-from==1){tiles[order.get(from)].set(left,top,right,bottom);return;}
        int cut=from+1;
        long first=data.parts.get(order.get(from)).fen;
        while(cut<end-1 && first<sum-first){
            long candidate=first+data.parts.get(order.get(cut)).fen;
            if(Math.abs(sum-2*candidate)>=sum-2*first)break;
            first=candidate;
            cut++;
        }
        double fraction=(double)first/sum;
        float width=right-left, height=bottom-top;
        boolean vertical=data.mode==PortfolioMap.Mode.MERGED ? from==0 : width>=height;
        // In a nearly square pair a horizontal strip can fit a label where a sliver cannot.
        if(data.mode!=PortfolioMap.Mode.MERGED && end-from==2 && vertical &&
                width*(1-fraction)<dp(50) && height*(1-fraction)>=dp(28))vertical=false;
        if(vertical){
            float x=(float)(left+(right-left)*fraction);
            partition(from,cut,first,left,top,x,bottom);
            partition(cut,end,sum-first,x,top,right,bottom);
        }else{
            float y=(float)(top+(bottom-top)*fraction);
            partition(from,cut,first,left,top,right,y);
            partition(cut,end,sum-first,left,y,right,bottom);
        }
    }

    @Override protected void onDraw(Canvas canvas){
        for(int i:order){
            RectF tile=tiles[i];
            if(tile.isEmpty())continue;
            float gap=Math.min(dp(1.7f),Math.min(tile.width(),tile.height())*.08f);
            float r=Math.min(dp(9),Math.min(tile.width(),tile.height())*.1f);
            canvas.save();
            canvas.clipRect(tile);
            canvas.translate(tile.left,tile.top);
            float w=tile.width(), h=tile.height();
            paint.setStyle(Paint.Style.FILL);
            PortfolioMap.Part part=data.parts.get(i);
            int fill=fills[i], ink=style.mapInk(part.kind);
            paint.setColor(selected<0||selected==i ? fill : SketchStyle.mix(fill,style.paper,.12f));
            canvas.drawRoundRect(gap,gap,w-gap,h-gap,r,r,paint);
            if(selected==i || (isFocused() && selected<0)){
                paint.setColor(ink);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.6f));
                float pad=gap+dp(3);
                if(w>2*pad && h>2*pad)canvas.drawRoundRect(pad,pad,w-pad,h-pad,r*.7f,r*.7f,paint);
            }
            float left=gap+dp(w<dp(110)?7:13);
            float room=w-left*2;
            if(room>=dp(30) && h>=dp(28)){
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ink);
                paint.setTextAlign(Paint.Align.LEFT);
                paint.setTypeface(style.headline);
                paint.setTextSize(sp(h>dp(133)?32:23));
                paint.setTextSize(Math.min(paint.getTextSize(),Math.min(h*.35f,room*paint.getTextSize()/paint.measureText(shares[i]))));
                float numberSize=paint.getTextSize(), numberHeight=paint.descent()-paint.ascent();
                float pad=gap+dp(h<dp(83)?6:10);
                float baseline=h-pad-paint.descent();
                paint.setTypeface(style.body);
                paint.setTextSize(sp(14));
                float titleSize=Math.max(dp(11),Math.min(paint.getTextSize(),room*paint.getTextSize()/paint.measureText(part.label)));
                paint.setTextSize(titleSize);
                String title=TextUtils.ellipsize(part.label,paint,room,TextUtils.TruncateAt.END).toString();
                float titleHeight=paint.descent()-paint.ascent();
                float available=h-2*pad-titleHeight-dp(4);
                if(available<numberHeight && available*numberSize/numberHeight>=dp(13)){
                    numberSize*=available/numberHeight;
                    numberHeight=available;
                    paint.setTypeface(style.headline);
                    paint.setTextSize(numberSize);
                    baseline=h-pad-paint.descent();
                    paint.setTypeface(style.body);
                    paint.setTextSize(titleSize);
                }
                boolean hasTitle=!title.isEmpty() && available>=numberHeight;
                if(hasTitle){
                    float titleBottom=pad+titleHeight;
                    canvas.drawText(title,left,pad-paint.ascent(),paint);
                    if(!part.detail.isEmpty()){
                        paint.setTextSize(Math.min(titleSize,sp(12)));
                        if(titleBottom+dp(9)+paint.descent()-paint.ascent()<baseline-numberHeight){
                            String sub=TextUtils.ellipsize(part.detail,paint,room,TextUtils.TruncateAt.END).toString();
                            canvas.drawText(sub,left,titleBottom+dp(4)-paint.ascent(),paint);
                        }
                        paint.setTextSize(titleSize);
                    }
                } else {
                    baseline=h/2+numberSize*.35f;
                    if(h>titleHeight+dp(8)){
                        float titleWidth=paint.measureText(title);
                        paint.setTypeface(style.headline);paint.setTextSize(numberSize);
                        float maxNumber=(room-titleWidth-dp(7))*numberSize/paint.measureText(shares[i]);
                        if(maxNumber>=dp(11)){
                            numberSize=Math.min(maxNumber,numberSize);
                            baseline=h/2+numberSize*.35f;
                            paint.setTypeface(style.body);paint.setTextSize(titleSize);
                            canvas.drawText(title,left,h/2-(paint.ascent()+paint.descent())/2,paint);
                            paint.setTextAlign(Paint.Align.RIGHT);left=w-left;
                        }
                    }
                }
                if(hasTitle&&room>paint.measureText(title)+dp(29)&&h>dp(109)){
                    // Three small category glyphs share the same stroke as the app bar.
                    float s=dp(10);
                    float x=w-gap-dp(25), y=gap+dp(21);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(1.6f));
                    if(part.kind==PortfolioMap.CASH){
                        canvas.drawRoundRect(x-s,y-s*.7f,x+s,y+s*.7f,dp(3),dp(3),paint);
                        canvas.drawCircle(x,y,s*.34f,paint);
                    }else if(part.kind==PortfolioMap.SECURITY){
                        for(int j=0;j<3;j++)canvas.drawLine(x+(j-1)*s*.68f,y+s*.8f,x+(j-1)*s*.68f,y-s*(j==0?.1f:j==1?.9f:.55f),paint);
                    }else{
                        canvas.drawCircle(x,y,s*.85f,paint);
                        canvas.drawCircle(x,y,s*.42f,paint);
                    }
                }
                paint.setTypeface(style.headline);
                paint.setStyle(Paint.Style.FILL);
                paint.setTextSize(numberSize);
                if(numberSize>=dp(11))canvas.drawText(shares[i],left,baseline,paint);
            }
            canvas.restore();
        }
    }

    private int hit(MotionEvent event){
        for(int i:order)if(tiles[i].contains(event.getX(),event.getY()))return i;
        return -1;
    }
    private void choose(int target){
        select(target);
        if(listener!=null)listener.onSelection(selected);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(!isClickable())return false;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                downX=e.getX();downY=e.getY();pressedTile=hit(e);return true;
            case MotionEvent.ACTION_MOVE:
                if(Math.hypot(downX-e.getX(),downY-e.getY())>ViewConfiguration.get(getContext()).getScaledTouchSlop())pressedTile=-1;
                return true;
            case MotionEvent.ACTION_UP:
                if(pressedTile>=0&&pressedTile==hit(e)){
                    choose(selected==pressedTile?-1:pressedTile);
                    touchClick=true;performClick();touchClick=false;
                }
                pressedTile=-1;return true;
            case MotionEvent.ACTION_CANCEL:pressedTile=-1;return true;
            default:return super.onTouchEvent(e);
        }
    }
    private void step(int delta){
        int position=order.indexOf(selected)+delta;
        if(position==-2)position=order.size()-1;
        choose(position<0 || position>=order.size()?-1:order.get(position));
    }
    @Override public boolean performClick(){
        if(!isClickable())return false;
        if(!touchClick)step(1);
        super.performClick();return true;
    }
    @Override public boolean onKeyDown(int key, KeyEvent event){
        if(key==KeyEvent.KEYCODE_DPAD_LEFT){step(-1);return true;}
        if(key==KeyEvent.KEYCODE_DPAD_RIGHT){step(1);return true;}
        return super.onKeyDown(key,event);
    }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
        super.onInitializeAccessibilityNodeInfo(info);
        if(isClickable()){
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }
    }
    @Override public boolean performAccessibilityAction(int action, Bundle args){
        if(isClickable()&&action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD){step(1);return true;}
        if(isClickable()&&action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD){step(-1);return true;}
        return super.performAccessibilityAction(action,args);
    }
}
