package com.qianwang.privatewealth;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

/** A three-way treemap. Rectangles use the original fen, even when USD is shown. */
final class PortfolioMapView extends View {
    static final String[] LABELS = {"现金余额", "证券持仓", "数字货币"};
    private final long[] values;
    private final long total;
    private final List<Integer> order = new ArrayList<>();
    private final RectF[] tiles = {new RectF(), new RectF(), new RectF()};
    private final String[] shares = new String[3];
    private final String[] descriptions = new String[3];
    private final SketchStyle style;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private int selected = -1;
    private int pressedTile = -1;
    private float downX, downY;
    private boolean touchClick;
    private WealthCharts.SelectionListener listener;

    PortfolioMapView(Context context, SketchStyle style, long[] amounts, DisplayMoney money) {
        super(context);
        this.style = style;
        density = getResources().getDisplayMetrics().density;
        values = amounts.clone();
        total = Math.addExact(values[0], Math.addExact(values[1], values[2]));
        for(int i=0;i<values.length;i++){
            if(values[i]<=0)continue;
            order.add(i);
            shares[i] = AssetTree.share(values[i], total);
            descriptions[i] = LABELS[i]+"，"+money.amount(values[i])+" "+money.code()+"，占 "+shares[i];
        }
        order.sort((a,b)->Long.compare(values[b],values[a]));
        setFocusable(total>0);
        setClickable(total>0);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        select(-1);
    }

    private float dp(float value){return density*value;}
    private float sp(float value){
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,value,getResources().getDisplayMetrics());
    }
    void setListener(WealthCharts.SelectionListener consumer){listener=consumer;}
    int selected(){return selected;}
    void select(int index){
        selected = order.contains(index) ? index : -1;
        setContentDescription(selected<0 ? "资产版图，"+order.size()+" 类资产，点按逐项查看" : descriptions[selected]);
        invalidate();
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        for(RectF box:tiles)box.setEmpty();
        if(order.isEmpty())return;
        int a=order.get(0);
        if(order.size()==1){tiles[a].set(0,0,w,h);return;}
        int b=order.get(1);
        float split=(float)((double)w*values[a]/total);
        tiles[a].set(0,0,split,h);
        if(order.size()==2){tiles[b].set(split,0,w,h);return;}
        int c=order.get(2);
        float pivot=(float)((double)h*values[b]/(values[b]+values[c]));
        tiles[b].set(split,0,w,pivot);
        tiles[c].set(split,pivot,w,h);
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
            int fill=style.mapFill(i), ink=style.mapInk(i);
            paint.setColor(selected<0||selected==i ? fill : SketchStyle.mix(fill,style.paper,.12f));
            canvas.drawRoundRect(gap,gap,w-gap,h-gap,r,r,paint);
            if(selected==i || (isFocused() && selected<0)){
                paint.setColor(ink);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.6f));
                float pad=gap+dp(3);
                if(w>2*pad && h>2*pad)canvas.drawRoundRect(pad,pad,w-pad,h-pad,r*.7f,r*.7f,paint);
            }
            float left=gap+dp(13);
            float room=w-left*2;
            if(room>=dp(30) && h>=dp(32)){
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ink);
                paint.setTextAlign(Paint.Align.LEFT);
                paint.setTypeface(style.headline);
                paint.setTextSize(sp(h>dp(133)?32:23));
                paint.setTextSize(Math.min(paint.getTextSize(),Math.min(h*.35f,room*paint.getTextSize()/paint.measureText(shares[i]))));
                float numberSize=paint.getTextSize(), numberHeight=paint.descent()-paint.ascent();
                float baseline=h-gap-dp(10)-paint.descent();
                paint.setTypeface(style.body);
                paint.setTextSize(sp(14));
                float titleSize=Math.min(paint.getTextSize(),room*paint.getTextSize()/paint.measureText(LABELS[i]));
                paint.setTextSize(titleSize);
                boolean hasTitle=titleSize>=dp(11) && h>=numberHeight+paint.descent()-paint.ascent()+dp(29);
                if(hasTitle){
                    canvas.drawText(LABELS[i],left,gap+dp(11)-paint.ascent(),paint);
                } else {
                    baseline=h/2+numberSize*.35f;
                    if(titleSize>=dp(10)&&h>paint.descent()-paint.ascent()+dp(10)){
                        float titleWidth=paint.measureText(LABELS[i]);
                        paint.setTypeface(style.headline);paint.setTextSize(numberSize);
                        if(room>=titleWidth+paint.measureText(shares[i])+dp(7)){
                            paint.setTypeface(style.body);paint.setTextSize(titleSize);
                            canvas.drawText(LABELS[i],left,h/2-(paint.ascent()+paint.descent())/2,paint);
                            paint.setTextAlign(Paint.Align.RIGHT);left=w-left;
                        }
                    }
                }
                if(hasTitle&&room>paint.measureText(LABELS[i])+dp(29)&&h>dp(109)){
                    // Three small category glyphs share the same stroke as the app bar.
                    float s=dp(10);
                    float x=w-gap-dp(25), y=gap+dp(21);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp(1.6f));
                    if(i==0){
                        canvas.drawRoundRect(x-s,y-s*.7f,x+s,y+s*.7f,dp(3),dp(3),paint);
                        canvas.drawCircle(x,y,s*.34f,paint);
                    }else if(i==1){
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
