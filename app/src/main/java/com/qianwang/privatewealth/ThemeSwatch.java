package com.qianwang.privatewealth;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Palette samples in settings are schematic, independent of the user's balance. */
final class ThemeSwatch extends View {
    private final SketchStyle style;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    ThemeSwatch(Context context, SketchStyle style) {
        super(context);
        this.style = style;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas c) {
        float density = getResources().getDisplayMetrics().density;
        c.scale(getWidth()/96f, getHeight()/62f);
        float radius = style.radius(8);
        RectF area = new RectF(0.6f,0.6f,95.4f,61.4f);
        Path clip = new Path();
        clip.addRoundRect(area, radius, radius, Path.Direction.CW);
        c.clipPath(clip);
        c.drawColor(style.paper);
        switch (style.look) {
            case MINT:
                bar(c, 9, 9, 36, 4, style.ink);
                bar(c, 9, 16, 18, 2, style.accent);
                Path line = new Path();
                line.moveTo(8,41);
                line.lineTo(19,30); line.lineTo(29,33); line.lineTo(37,28);
                line.lineTo(46,36); line.lineTo(57,27); line.lineTo(69,29);
                line.lineTo(78,21); line.lineTo(88,18);
                Path fill = new Path(line);
                fill.lineTo(88,45); fill.lineTo(8,45); fill.close();
                p.setColor(style.pale); c.drawPath(fill,p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.9f); p.setColor(style.accent);
                c.drawPath(line,p); p.setStyle(Paint.Style.FILL); c.drawCircle(88,18,2.5f,p);
                bar(c, 8, 51, 33, 3, style.chartColor(0));
                bar(c, 43, 51, 35, 3, style.chartColor(1));
                bar(c, 80, 51, 8, 3, style.chartColor(2));
                break;
            case MOON:
                p.setStrokeWidth(5); p.setStyle(Paint.Style.STROKE);
                p.setColor(style.chartColor(1)); c.drawArc(11,12,49,50,-90,176,false,p);
                p.setColor(style.chartColor(0)); c.drawArc(11,12,49,50,92,124,false,p);
                p.setColor(style.chartColor(2)); c.drawArc(11,12,49,50,222,42,false,p);
                p.setStyle(Paint.Style.FILL);
                bar(c,21,29,18,3,style.ink);
                for(int i=0;i<3;i++) {
                    p.setColor(style.chartColor(i)); c.drawCircle(62,20+i*11,2,p);
                    bar(c,68,19+i*11,17-i*2,2,style.muted);
                }
                break;
            case PENCIL:
                for(int i=0;i<3;i++) {
                    int y=13+i*18, origin=26+i*5;
                    Path flow=new Path();
                    flow.moveTo(23,origin-4); flow.cubicTo(47,origin-4,47,y-4,70,y-4);
                    flow.lineTo(70,y+4); flow.cubicTo(47,y+4,47,origin+4,23,origin+4); flow.close();
                    style.fillFlow(c,flow,style.chartColor(i),1,116);
                    box(c,70,y-6,88,y+6);
                }
                box(c,7,17,23,45); box(c,40,20,56,42);
                break;
            case SEAL:
                bar(c,8,8,22,4,style.ink); bar(c,33,6,7,7,style.accent);
                bar(c,8,17,80,1,style.ink); bar(c,8,19,80,.5f,style.ink);
                for(int i=0;i<21;i++) {
                    int x=8+i%7*12, y=24+i/7*11;
                    bar(c,x,y,8,8,i==9 ? style.accent : i%3==0 ? style.pale : style.line);
                }
                break;
            case AMBER:
                bar(c,8,7,42,5,style.ink);
                bar(c,8,18,43,29,style.mapFill(1));
                bar(c,53,18,35,19,style.mapFill(0));
                bar(c,53,39,35,8,style.mapFill(2));
                bar(c,13,38,16,3,style.mapInk(1));
                bar(c,57,29,14,3,style.mapInk(0));
                for(int i=0;i<3;i++){
                    bar(c,8+28*i,52,4,4,style.mapFill(i));
                    bar(c,15+28*i,53,15,2,style.muted);
                }
                break;
            case TIDE:
                bar(c,-2,-4,100,26,style.masthead());
                bar(c,9,7,37,5,style.onMasthead());bar(c,9,15,19,2,style.accent);
                bar(c,8,40,80,1,style.line);
                int[] heights={-6,8,13,5,-10,-5,9,6,-12,5,10,7,-4,12};
                for(int i=0;i<heights.length;i++){
                    int value=heights[i];
                    bar(c,8+5.8f*i,value>0?39-value:42,4,Math.abs(value),value>0?style.green:style.red);
                }
                break;
            case BLUE:
                bar(c,-2,-4,100,30,style.masthead()); bar(c,9,10,38,6,style.onMasthead());
                for(int i=0;i<3;i++) {
                    int y=32+i*10;
                    bar(c,9,y,22-i*3,3,style.ink); bar(c,44,y,19,3,style.muted);
                    bar(c,70,y-1,17,5,i==1 ? style.green : style.red);
                }
                break;
        }
        p.setStyle(Paint.Style.STROKE); p.setColor(style.line);
        p.setStrokeWidth(Math.max(1, density*96f/getWidth()));
        c.drawPath(clip,p);
    }

    private void bar(Canvas c,float x,float y,float w,float h,int color) {
        p.setStyle(Paint.Style.FILL); p.setColor(color);
        float r=style.seal ? .4f : 1.6f;
        c.drawRoundRect(x,y,x+w,y+h,r,r,p);
    }
    private void box(Canvas c,int left,int top,int right,int bottom) {
        Path outline=style.nodeFrame(new RectF(left,top,right,bottom),.65f);
        p.setStyle(Paint.Style.FILL); p.setColor(style.surface); c.drawPath(outline,p);
        p.setStyle(Paint.Style.STROKE); p.setColor(style.ink); p.setStrokeWidth(1); c.drawPath(outline,p);
    }
}
