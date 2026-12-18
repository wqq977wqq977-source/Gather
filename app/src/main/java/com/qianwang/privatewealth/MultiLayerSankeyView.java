package com.qianwang.privatewealth;

import android.content.Context;
import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.os.Bundle;
import java.util.*;

/** All tree depths coexist on one canvas. A single value scale conserves every ribbon. */
public final class MultiLayerSankeyView extends View {
    public interface Listener { void selected(AssetTree.Node node); }
    private static final class Item {
        final ArrayList<Item> children=new ArrayList<>(); AssetTree.Node node; Item parent; int depth,color; float center,flow,span; RectF box=new RectF();
        String firstLine,secondLine;
        float nameSize,firstBaseline,secondBaseline,valueBaseline,underline,contentHeight,valueSize;
        String value;
        Item(AssetTree.Node n,Item p,int d,int c){node=n;parent=p;depth=d;color=c;}
    }
    private final ArrayList<Item> items=new ArrayList<>();
    private final AssetTree.Node root;
    private final DisplayMoney money;
    private final SketchStyle style;
    private final Typeface hand,figures;
    private final Paint paint=new Paint(3);
    private final TextPaint text=new TextPaint(3);
    private final boolean hidden,byAccount,summary;
    private final int[] colors;
    private final float unit;
    private final float verticalInset;
    private int levels=1,selected=-1,laidOutWidth=-1;
    private float graphHeight,downX,downY;
    private boolean moved,touchClick;
    private Listener listener;
    public MultiLayerSankeyView(Context c,AssetTree.Node root,DisplayMoney money,Typeface figures,boolean hidden,boolean byAccount){
        this(c,root,money,figures,hidden,byAccount,false);
    }

    MultiLayerSankeyView(Context c,AssetTree.Node root,DisplayMoney money,Typeface figures,
                         boolean hidden,boolean byAccount,boolean summary) {
        super(c);
        this.root=root;
        this.money=money;
        this.figures=figures;
        this.hidden=hidden;
        this.byAccount=byAccount;
        this.summary=summary;
        style=new SketchStyle(c);
        hand=style.body;
        colors=style.colors();
        unit=root.value==0?0:dp(summary?155:290)/(float)root.value;
        verticalInset=dp(style.pencil?7:6);
        if(!hidden&&root.value>0)build(root,null,0,0);
        setFocusable(true);
        setClickable(!hidden&&root.value>0);
        describe();
    }

    private Item build(AssetTree.Node n,Item parent,int depth,int color) {
        int category=AssetTree.categoryColor(n.key);
        if(category>=0)color=category;
        Item item=new Item(n,parent,depth,color);
        items.add(item);
        if(parent!=null)parent.children.add(item);
        levels=Math.max(levels,depth+1);
        int rank=0;
        List<AssetTree.Node> branches=summary?summaryChildren(n,depth):n.children;
        for(AssetTree.Node child:branches){
            int branchColor=byAccount&&depth==0?rank:color;
            if(summary&&depth==1&&rank>0)branchColor=rank+2;
            build(child,item,depth+1,branchColor);
            rank++;
        }
        return item;
    }

    /** Bound the overview height, explicitly accounting for every remaining fen. */
    private List<AssetTree.Node> summaryChildren(AssetTree.Node parent,int depth) {
        List<AssetTree.Node> children=parent.children;
        if(children.size()<=4)return children;
        List<AssetTree.Node> visible=new ArrayList<>(children.subList(0,3));
        long remaining=parent.value;
        for(AssetTree.Node shown:visible)remaining-=shown.value;
        String label="其余"+(children.size()-3)+(depth==0?"账户":"项");
        visible.add(new AssetTree.Node(parent.key+"/more",label,null,null,remaining,Collections.emptyList()));
        return visible;
    }

    private float measureSpan(Item item) {
        item.flow=item.node.value*unit;
        float childSpan=0;
        for(Item c:item.children)childSpan+=measureSpan(c);
        float padding=dp(summary?9:24);
        item.span=Math.max(nodeHeight(item)+padding,childSpan);
        return item.span;
    }

    private float nodeHeight(Item item){
        return Math.max(item.flow,Math.max(dp(48),item.contentHeight+verticalInset*2));
    }
    private float fontHeight(Typeface face,float size){
        text.setTypeface(face);
        text.setTextSize(sp(size));
        return Math.max(text.descent()-text.ascent(),sp(size)*1.2f);
    }
    private void place(Item item,float top){item.center=top+item.span/2;float children=0;for(Item c:item.children)children+=c.span;float y=top+(item.span-children)/2;for(Item c:item.children){place(c,y);y+=c.span;}}
    public int detailWidth(){return (int)dp(levels*150+(levels-1)*90+16);}
    public void setListener(Listener l){listener=l;}

    @Override protected void onMeasure(int w,int h){
        int requested=getLayoutParams()==null?-1:getLayoutParams().width;
        int width=requested>0?requested:MeasureSpec.getSize(w);
        if(width==0&&MeasureSpec.getMode(w)==MeasureSpec.UNSPECIFIED)
            width=(int)dp(260);
        if(!items.isEmpty()&&width>0)boxes(width);
        int height=items.isEmpty()?(int)dp(180):(int)Math.ceil(graphHeight);
        setMeasuredDimension(width,resolveSize(height,h));
    }
    private void boxes(int viewportWidth){
        if(laidOutWidth==viewportWidth)return;
        laidOutWidth=viewportWidth;
        boolean narrow=viewportWidth<dp(346) || getResources().getConfiguration().fontScale>1.15f;
        float inset=dp(summary?3:narrow?5:7);
        float gapFactor=summary?(narrow?.62f:.76f):(narrow?.32f:.52f);
        float width=Math.max(dp(12),(viewportWidth-inset*2)/(levels+(levels-1)*gapFactor));
        float step=width*(1+gapFactor);
        for(Item item:items){
            float x=inset+item.depth*step;
            item.box.set(x,0,x+width,0);
            fitName(item);
            measureContent(item);
        }
        Item first=items.get(0);
        measureSpan(first);
        place(first,dp(summary?10:48));
        graphHeight=first.span+dp(summary?21:70);
        for(Item item:items){
            float h=nodeHeight(item);
            item.box.top=item.center-h/2;
            item.box.bottom=item.center+h/2;
        }
    }

    private void measureContent(Item item){
        boolean wrapped=item.secondLine!=null;
        float nameHeight=fontHeight(hand,item.nameSize);
        float first=nameHeight/2-(text.ascent()+text.descent())/2;
        item.value=money.compact(item.node.value);
        item.valueSize=summary?15:13;
        text.setTypeface(figures);
        text.setTextSize(sp(item.valueSize));
        item.valueSize*=Math.min(1,(item.box.width()-dp(7))/text.measureText(item.value));
        float amount=fontHeight(figures,item.valueSize);
        float amountTop=nameHeight*(wrapped?2:1)+dp(3);
        float strokeSpace=style.pencil?(item.depth==0?dp(7):dp(4)):0;
        item.contentHeight=amountTop+amount+strokeSpace;
        // Baselines are relative until the subtree has been vertically placed.
        float top=-item.contentHeight/2;
        item.firstBaseline=top+first;
        item.secondBaseline=item.firstBaseline+nameHeight;
        item.valueBaseline=top+amountTop+amount/2-(text.ascent()+text.descent())/2;
        item.underline=top+amountTop+amount+dp(1);
    }

    // Measure at the rendered size. A proportional estimate can lose the fourth
    // ideograph to pixel rounding, especially at Android's larger font scales.
    private void fitName(Item item) {
        float available=item.box.width()-dp(6);
        String name=item.node.name;
        text.setTypeface(hand);
        item.nameSize=summary?12:11;
        item.secondLine=null;
        if(summary&&name.endsWith(" ETF")&&textLength(name,item.nameSize)>available)
            name=name.substring(0,name.length()-4);
        while(item.nameSize>10 && textLength(name,item.nameSize)>available)
            item.nameSize-=.5f;
        if(textLength(name,item.nameSize)<=available){
            item.firstLine=name;
            return;
        }
        // Prefer a balanced break without splitting a ticker such as 沪深300.
        int limit=text.breakText(name,true,available,null);
        int split=0;
        float best=Float.MAX_VALUE;
        for(int i=1;i<=limit&&i<name.length();i++){
            if(Character.isLowSurrogate(name.charAt(i))
                    || (Character.isDigit(name.charAt(i-1))&&Character.isDigit(name.charAt(i))))continue;
            String head=name.substring(0,i).trim(), tail=name.substring(i).trim();
            if(head.isEmpty()||tail.isEmpty())continue;
            float a=text.measureText(head),b=text.measureText(tail);
            float cost=Math.abs(a-b)+Math.max(0,b-available)*4;
            if(Character.isWhitespace(name.charAt(i)))cost-=available*.6f;
            if(cost<best){split=i;best=cost;}
        }
        if(split==0){
            item.firstLine=TextUtils.ellipsize(name,text,available,TextUtils.TruncateAt.END).toString();
        }else{
            item.firstLine=name.substring(0,split).trim();
            item.secondLine=TextUtils.ellipsize(name.substring(split).trim(),text,available,TextUtils.TruncateAt.END).toString();
        }
    }

    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        if(hidden||root.value==0){
            label(c,hidden?"金额已隐藏":"暂无可绘制的资产",getWidth()/2f,dp(90),13,style.ink,false);
            return;
        }
        if(!summary){
            String[] headings=byAccount?new String[]{"总资产","账户","现金 / 持仓"}:new String[]{"总资产","资产类别","账户","现金 / 持仓"};
            for(int d=0;d<levels;d++)for(Item i:items)if(i.depth==d){
                label(c,headings[d],i.box.centerX(),dp(25),10,style.muted,false);break;
            }
        }
        for(Item parent:items){
            float used=0;
            for(Item child:parent.children){
                float start=parent.center-parent.flow/2+used, end=child.center-child.flow/2;
                used+=child.flow;
                float x=parent.box.right+dp(1), y=child.box.left-dp(1), dx=(y-x)*.48f;
                Path path=new Path();
                path.moveTo(x,start);
                path.cubicTo(x+dx,start,y-dx,end,y,end);
                path.lineTo(y,end+child.flow);
                path.cubicTo(y-dx,end+child.flow,x+dx,start+child.flow,x,start+child.flow);
                path.close();
                boolean active=selected<0||related(child,items.get(selected));
                int tint=colors[child.color%colors.length];
                style.fillFlow(c,path,tint,density(),active?(style.pencil?74:103):18);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(style.pencil?.85f:.55f));
                paint.setColor(tint);paint.setAlpha(active?198:45);
                c.drawPath(path,paint);
                if(style.pencil && child.flow>dp(5)) {
                    Path arrow=new Path();
                    arrow.moveTo(y-dp(6),child.center-dp(3));
                    arrow.lineTo(y-dp(1),child.center);
                    arrow.lineTo(y-dp(6),child.center+dp(3));
                    paint.setColor(style.ink);paint.setAlpha(active?220:55);
                    c.drawPath(arrow,paint);
                }
            }
        }
        for(int index=0;index<items.size();index++)drawNode(c,items.get(index),index==selected);
    }

    private void drawNode(Canvas c,Item item,boolean active) {
        int tint=colors[item.color%colors.length];
        Path frame=style.nodeFrame(item.box,density());
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(active?style.pale:style.surface);
        c.drawPath(frame,paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(active?style.accent:style.pencil?style.ink:item.depth==0?style.accent:tint);
        paint.setStrokeWidth(dp(active?2:style.pencil?1.35f:1));
        c.drawPath(frame,paint);
        float x=item.box.centerX();
        float available=item.box.width()-dp(7);
        label(c,item.firstLine,x,item.center+item.firstBaseline,item.nameSize,style.ink,false);
        if(item.secondLine!=null)label(c,item.secondLine,x,item.center+item.secondBaseline,item.nameSize,style.ink,false);
        label(c,item.value,x,item.center+item.valueBaseline,item.valueSize,style.pencil?style.ink:style.muted,true);
        if(style.pencil){
            float w=Math.min(available*.48f,text.measureText(item.value)*.46f);
            float y=item.center+item.underline;
            paint.setColor(item.depth==0?style.ink:tint);
            paint.setStrokeWidth(dp(1.55f));
            c.drawLine(x-w,y,x+w,y-dp(1.2f),paint);
            if(item.depth==0)c.drawLine(x-.7f*w,y+dp(3),x+.7f*w,y+dp(2),paint);
        }
    }
    private float textLength(String value,float size){
        text.setTextSize(sp(size));
        return text.measureText(value);
    }

    private boolean related(Item a,Item b){for(Item p=a;p!=null;p=p.parent)if(p==b)return true;for(Item p=b;p!=null;p=p.parent)if(p==a)return true;return false;}
    private boolean hit(RectF box,float x,float y){RectF target=new RectF(box);target.inset(-Math.max(0,(dp(48)-box.width())/2),-Math.max(0,(dp(48)-box.height())/2));return target.contains(x,y);}
    private void choose(int index){selected=index;describe();invalidate();if(listener!=null)listener.selected(index<0?null:items.get(index).node);}
    public String selectedKey(){return selected<0?null:items.get(selected).node.key;}
    public void selectKey(String key){
        if(key!=null)for(int i=0;i<items.size();i++)if(items.get(i).node.key.equals(key)){choose(i);return;}
        choose(-1);
    }
    public void clearSelection(){choose(-1);}
    private void cycle(int step){choose((selected+1+step+items.size()+1)%(items.size()+1)-1);}
    @Override public boolean onTouchEvent(android.view.MotionEvent e){if(summary)return super.onTouchEvent(e);if(!isClickable())return false;switch(e.getActionMasked()){case MotionEvent.ACTION_DOWN:downX=e.getX();downY=e.getY();moved=false;return true;case MotionEvent.ACTION_MOVE:if(Math.abs(e.getX()-downX)+Math.abs(e.getY()-downY)>ViewConfiguration.get(getContext()).getScaledTouchSlop())moved=true;return true;case MotionEvent.ACTION_UP:if(!moved){int hit=-1;for(int i=0;i<items.size();i++)if(hit(items.get(i).box,e.getX(),e.getY()))hit=i;choose(hit);touchClick=true;performClick();touchClick=false;}return true;case MotionEvent.ACTION_CANCEL:moved=true;return true;default:return true;}}
    @Override public boolean performClick(){if(summary)return super.performClick();super.performClick();if(isClickable()&&!touchClick)cycle(1);return true;}
    @Override public boolean onKeyDown(int key,android.view.KeyEvent e){if(summary)return super.onKeyDown(key,e);if(isClickable()&&(key==KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_DPAD_DOWN)){cycle(1);return true;}if(isClickable()&&(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_UP)){cycle(-1);return true;}return super.onKeyDown(key,e);}
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);if(isClickable()&&!summary){info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);}}
    @Override public boolean performAccessibilityAction(int action,Bundle args){if(!summary&&isClickable()&&(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD||action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)){cycle(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD?1:-1);return true;}return super.performAccessibilityAction(action,args);}
    private void describe(){
        if(summary){
            setContentDescription(hidden?"分流金额已隐藏":"总资产 "+money.amount(root.value)+" "+money.code()+"，按账户分流，查看完整桑基图");
            return;
        }
        String s=hidden?"多层桑基图，金额已隐藏":"多层桑基图，全部 "+levels+" 层同时展开，总资产 "+money.amount(root.value)+" "+money.code();if(selected>=0){Item i=items.get(selected);s+="。已选 "+i.node.name+"，"+money.amount(i.node.value)+"，占总资产 "+AssetTree.share(i.node.value,root.value);}setContentDescription(s);}
    private void label(Canvas c,String s,float x,float y,float size,int color,boolean number){text.setStyle(Paint.Style.FILL);text.setTypeface(number?figures:hand);text.setTextSize(sp(size));text.setTextAlign(Paint.Align.CENTER);text.setColor(color);c.drawText(s,x,y,text);}
    private float density(){return getResources().getDisplayMetrics().density;}
    private float dp(float x){return x*density();}
    private float sp(float x){return android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,x,getResources().getDisplayMetrics());}
}
