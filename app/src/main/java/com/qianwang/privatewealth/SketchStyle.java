package com.qianwang.privatewealth;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/** One set of materials shared by Android views, dialogs and canvas charts. */
public final class SketchStyle {
    enum Look {
        MINT(2, "清屿", "趋势总览"),
        MOON(3, "月相", "资产配置"),
        PENCIL(0, "彩铅", "手绘分流"),
        SEAL(4, "朱印", "涨跌月历"),
        BLUE(5, "蓝调", "持仓速览"),
        AMBER(6, "琥珀", "资产版图"),
        TIDE(7, "潮汐", "每日增减");

        final int key;
        final String name, focus;
        Look(int key, String name, String focus) {
            this.key = key;
            this.name = name;
            this.focus = focus;
        }

        static Look fromKey(int key) {
            for (Look look : values()) if (key == look.key) return look;
            // Both original notebook preferences (0 and 1) belong to 彩铅.
            return PENCIL;
        }
    }

    final Look look;
    final boolean blueInk, night, pencil, seal, blue, amber, tide, moon;
    final int heading, primaryText, chartSurface, indicator;
    final int paper, surface, ink, muted, line, accent, pale, red, green, onAccent;
    final Typeface body, digits, headline;
    private final int[] series;
    private static Typeface handwriting, numerals, manrope, display;

    SketchStyle(Context c) {
        this(c, c.getSharedPreferences("appearance", 0).getInt("sketch", 0));
    }

    static int choice(SharedPreferences prefs, Look look) {
        boolean ink = prefs.getBoolean("blueInk", prefs.getInt("sketch", 0) == 1);
        return look == Look.PENCIL && ink ? 1 : look.key;
    }

    static void save(SharedPreferences prefs, int key) {
        // Keep the old ink preference even after a trip through another theme.
        boolean ink = Look.fromKey(key) == Look.PENCIL ? key == 1 : choice(prefs, Look.PENCIL) == 1;
        prefs.edit().putInt("sketch", key).putBoolean("blueInk", ink).apply();
    }

    SketchStyle(Context c, int key) {
        look = Look.fromKey(key);
        blueInk = key == 1;
        pencil = look == Look.PENCIL;
        seal = look == Look.SEAL;
        blue = look == Look.BLUE;
        amber = look == Look.AMBER;
        tide = look == Look.TIDE;
        moon = look == Look.MOON;
        night = moon || (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        body = pencil ? handwriting(c) : seal ? Typeface.SERIF : Typeface.DEFAULT;
        digits = pencil ? numerals(c) : seal ? Typeface.SERIF : manrope(c, false);
        headline = pencil ? body : seal ? Typeface.create(Typeface.SERIF, Typeface.BOLD) : manrope(c, true);
        switch (look) {
            case MINT:
                paper = night ? 0xff101e1b : 0xfffcfdfb;
                surface = night ? 0xff1a2d28 : 0xffffffff;
                ink = night ? 0xffedf9f2 : 0xff15312b;
                muted = night ? 0xffacc7bc : 0xff536b63;
                line = night ? 0xff334c43 : 0xffdbe8e1;
                accent = night ? 0xff7be0bb : 0xff00765a;
                pale = night ? 0xff214d40 : 0xffd7f3e4;
                series = night ? new int[]{0xff9edae1, 0xff40be92, 0xffffc660, 0xffac9aea, 0xfff09b89, 0xff87b8ff}
                        : new int[]{0xff7fcbb4, 0xff087659, 0xffefb451, 0xff8269af, 0xffcc7365, 0xff5791c3};
                break;
            case MOON:
                paper = 0xff161923; surface = 0xff28293b; ink = 0xfff8f6ef;
                muted = 0xffb4b6c6; line = 0xff35384a; accent = 0xffd4c3fe; pale = 0xff373250;
                series = new int[]{0xff82c6ee, 0xffbba2fd, 0xfff7b883, 0xff87dbbe, 0xffff99b8, 0xffd0df86};
                break;
            case SEAL:
                paper = night ? 0xff251d1a : 0xfff9f5ed;
                surface = night ? 0xff322723 : 0xfffffcf6;
                ink = night ? 0xfffcf1df : 0xff302525;
                muted = night ? 0xffd2bdab : 0xff71655c;
                line = night ? 0xff574239 : 0xffd9cbb8;
                accent = night ? 0xffffa18d : 0xffa63723;
                pale = night ? 0xff562e28 : 0xfff5dfd4;
                series = night ? new int[]{0xffebc585,0xfff99b84,0xff9bc8b7,0xffadb4d4,0xffe9acc6,0xffc7ce9c}
                        : new int[]{0xffb98b45,0xffa63723,0xff53786e,0xff667395,0xffa95c80,0xff838440};
                break;
            case AMBER:
                paper = night ? 0xff261f18 : 0xfffff9ee;
                surface = night ? 0xff352c23 : 0xfffffdfa;
                ink = night ? 0xfffff3de : 0xff332313;
                muted = night ? 0xffd7c1a8 : 0xff705b46;
                line = night ? 0xff544435 : 0xffebdbc6;
                accent = night ? 0xffffc267 : 0xff954600;
                pale = night ? 0xff543719 : 0xffffe7bb;
                series = night ? new int[]{0xffffc257,0xff75c8b3,0xffe5a58c,0xffb5affb,0xfff5846e,0xffacc6d3}
                        : new int[]{0xffdf9420,0xff17665c,0xffa44c78,0xff7263a8,0xffc5573b,0xff5888a1};
                break;
            case TIDE:
                paper = night ? 0xff0a232c : 0xfff4fbfc;
                surface = night ? 0xff11333e : 0xffffffff;
                ink = night ? 0xffe9fcff : 0xff0b3341;
                muted = night ? 0xffa2cbd2 : 0xff456674;
                line = night ? 0xff27515c : 0xffcde3e7;
                accent = night ? 0xff76e6ec : 0xff006779;
                pale = night ? 0xff154957 : 0xffd0f2f5;
                series = night ? new int[]{0xff6bd5e2,0xff85a9ff,0xffffcc83,0xffbfabfd,0xfff699a2,0xff75dfbc}
                        : new int[]{0xff1b969c,0xff2462aa,0xffdc9146,0xff8265b6,0xffc65777,0xff388768};
                break;
            case BLUE:
                paper = night ? 0xff10192a : 0xfff8faff;
                surface = night ? 0xff1b2840 : 0xffffffff;
                ink = night ? 0xfff1f5ff : 0xff142447;
                muted = night ? 0xffafc2e5 : 0xff53617c;
                line = night ? 0xff364660 : 0xffd7deed;
                accent = night ? 0xff99bfff : 0xff1647bd;
                pale = night ? 0xff253e70 : 0xffe0e9ff;
                series = night ? new int[]{0xff8acaff,0xff6d92ff,0xfff9bc71,0xff8bd8d6,0xffc89ced,0xfff8a0a8}
                        : new int[]{0xff7eafff,0xff1744be,0xffe79539,0xff258b8b,0xff9462c8,0xffcf6c7a};
                break;
            default:
                paper = night ? (blueInk ? 0xff18222d : 0xff24231f) : blueInk ? 0xfff4f7fa : 0xfffcf9ef;
                surface = night ? (blueInk ? 0xff223140 : 0xff302e29) : blueInk ? 0xfffcfdff : 0xfffffdf6;
                ink = night ? 0xfff4f0e5 : blueInk ? 0xff203c52 : 0xff302e29;
                muted = night ? 0xffc7c5b9 : blueInk ? 0xff526777 : 0xff655e52;
                line = night ? 0xff5b615c : blueInk ? 0xffb8c9d5 : 0xffd6cdb7;
                accent = night ? 0xffa4cbe6 : blueInk ? 0xff275d86 : 0xff295e8b;
                pale = night ? 0xff354944 : blueInk ? 0xffdfeaf3 : 0xffdcead1;
                series = blueInk ? new int[]{0xff528bb9,0xff689dab,0xff7183ba,0xff4f999b,0xff6a9bc8,0xff8ca7bd}
                        : night ? new int[]{0xff96bcdd,0xffb6cca2,0xffe3b782,0xffcab2dc,0xff8cc9c2,0xffe6aeaa}
                        : new int[]{0xff498bc5,0xff86ae68,0xff9778be,0xffcf853d,0xff359b98,0xffbd7269};
        }
        red = night ? 0xffff999f : seal ? 0xffa8301d : 0xffb52b35;
        green = night ? 0xff89e4ba : seal ? 0xff206044 : 0xff006b4a;
        onAccent = night ? paper : Color.WHITE;
        heading = blue ? 0xffffffff : tide ? (night ? 0xffd9fbff : 0xff073f4b) : ink;
        primaryText = pencil ? ink : onAccent;
        chartSurface = pencil || moon ? surface : mix(paper, accent, night ? .09f : .052f);
        indicator = pencil && blueInk ? mix(paper, accent, .20f) : pale;
    }

    static int mix(int base, int tint, float fraction) {
        int r = Math.round(Color.red(base)*(1-fraction)+Color.red(tint)*fraction);
        int g = Math.round(Color.green(base)*(1-fraction)+Color.green(tint)*fraction);
        int b = Math.round(Color.blue(base)*(1-fraction)+Color.blue(tint)*fraction);
        return Color.rgb(r,g,b);
    }
    int masthead() {
        if (tide) return night ? 0xff103d47 : 0xffd5f4f5;
        return blue ? (night ? 0xff173772 : 0xff1646bc) : paper;
    }
    int onMasthead() { return heading; }
    int mapFill(int index) {
        if (index == 0) return night ? 0xffefb64d : 0xffffc65c;
        if (index == 1) return night ? 0xff16574f : 0xff144940;
        return night ? 0xff963f2d : 0xfff5a486;
    }
    // Keep the same family as the merged tile, with distinct shades for siblings.
    int mapFill(int kind,int sibling) {
        int base=mapFill(kind);
        int variant=sibling%5;
        if (variant==0) return base;
        boolean darkTile=kind==PortfolioMap.SECURITY || (kind==PortfolioMap.CRYPTO && night);
        if (darkTile) return variant%2==1 ? mix(base,Color.BLACK,variant==1?.37f:.18f)
                : mix(base,Color.WHITE,variant==2?.13f:.065f);
        return variant%2==1 ? mix(base,Color.WHITE,variant==1?.49f:.25f)
                : mix(base,Color.BLACK,variant==2?.17f:.085f);
    }
    int mapInk(int index) {
        return index == 1 || (index == 2 && night) ? 0xfffff9ee : 0xff35210f;
    }
    int selectionFill() { return amber ? ink : tide ? accent : indicator; }
    int selectionInk() { return amber ? paper : tide ? onAccent : accent; }
    int chartColor(int index) { return series[index % series.length]; }
    int[] colors() { return series.clone(); }
    float radius(float requested) {
        if (seal) return Math.min(3, requested);
        if (amber) return Math.min(7, requested);
        if (tide || moon) return Math.min(24, requested * 1.35f);
        return requested;
    }
    String label() { return blueInk ? "彩铅 · 蓝墨" : look.name; }

    private static Typeface handwriting(Context c) {
        if (handwriting == null) handwriting = Typeface.createFromAsset(c.getAssets(),"fonts/WenKai.ttf");
        return handwriting;
    }
    private static Typeface numerals(Context c) {
        if (numerals == null) numerals = Typeface.createFromAsset(c.getAssets(),"fonts/PatrickHand.ttf");
        return numerals;
    }
    private static Typeface manrope(Context c, boolean heavy) {
        if (heavy && display != null) return display;
        if (!heavy && manrope != null) return manrope;
        Typeface face = new Typeface.Builder(c.getAssets(), "fonts/Manrope.ttf")
                .setFontVariationSettings(heavy ? "'wght' 800" : "'wght' 650").build();
        if (face == null) face = Typeface.DEFAULT_BOLD;
        if (heavy) display = face; else manrope = face;
        return face;
    }

    Drawable paper(float d) { return pencil ? new Surface(paper,line,d,false,true) : new ColorDrawable(paper); }
    Drawable shape(int fill, float radius, float d) {
        if (pencil && radius > 4) return new Surface(fill,line,d,true,false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius(radius) * d);
        return g;
    }
    Drawable box(int fill, int border, float d) {
        if (pencil) return new Surface(fill,border,d,true,false);
        GradientDrawable g = (GradientDrawable) shape(fill, 9, d);
        g.setStroke(Math.max(1,Math.round(d)),border);
        return g;
    }
    Drawable pencilRule(float d) { return new Surface(Color.TRANSPARENT,muted,d,false,false); }
    Drawable rule(float d) {
        return pencil ? new Surface(Color.TRANSPARENT,line,d,false,false) : new ColorDrawable(line);
    }
    Path nodeFrame(RectF r, float d) {
        if (pencil) return frame(r, d);
        Path path = new Path();
        path.addRoundRect(r, radius(7)*d, radius(7)*d, Path.Direction.CW);
        return path;
    }
    void fillFlow(Canvas c, Path path, int tint, float d, int alpha) {
        if (pencil) pencilFill(c, path, tint, d, alpha);
        else {
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(tint);
            paint.setAlpha(alpha);
            c.drawPath(path, paint);
        }
    }
    public static Path frame(RectF r,float d){
        float k=Math.min(8*d,Math.min(r.width(),r.height())*.18f),wave=Math.min(d,Math.min(r.width(),r.height())*.05f),cx=Math.min(20*d,r.width()*.18f),cy=Math.min(8*d,r.height()*.18f);Path p=new Path();
        p.moveTo(r.left+k,r.top+wave);p.cubicTo(r.centerX()-cx,r.top-wave,r.centerX()+cx,r.top+wave,r.right-k,r.top);
        p.quadTo(r.right+wave,r.top,r.right,r.top+k);p.cubicTo(r.right-wave,r.centerY()-cy,r.right+wave,r.centerY()+cy,r.right,r.bottom-k);
        p.quadTo(r.right,r.bottom+wave,r.right-k,r.bottom);p.cubicTo(r.centerX()+cx,r.bottom-wave,r.centerX()-cx,r.bottom+wave,r.left+k,r.bottom);
        p.quadTo(r.left-wave,r.bottom,r.left,r.bottom-k);p.cubicTo(r.left+wave,r.centerY()+cy,r.left-wave,r.centerY()-cy,r.left,r.top+k);p.quadTo(r.left,r.top,r.left+k,r.top+wave);p.close();return p;
    }
    public static void pencilFill(Canvas c,Path path,int color,float d,int alpha){
        Paint p=new Paint(3);p.setColor(color);p.setAlpha(alpha);c.drawPath(path,p);
        c.save();c.clipPath(path);RectF bounds=new RectF();path.computeBounds(bounds,true);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.55f*d);p.setAlpha(Math.min(40,alpha/2+5));
        float h=bounds.height();int i=0;for(float x=bounds.left-h;x<bounds.right+h;x+=2.3f*d){float drift=(float)Math.sin(++i*2.37f)*2*d;Path mark=new Path();mark.moveTo(x,bounds.bottom);mark.cubicTo(x+h*.25f+drift,bounds.bottom-h*.3f,x+h*.7f-drift,bounds.top+h*.3f,x+h+drift,bounds.top);c.drawPath(mark,p);}c.restore();
    }
    private static final class Surface extends Drawable {
        final int fill,border;final float d;final boolean framed,grain;final Paint p=new Paint(3);
        Surface(int fill,int border,float d,boolean framed,boolean grain){this.fill=fill;this.border=border;this.d=d;this.framed=framed;this.grain=grain;}
        public void draw(Canvas c){Rect b=getBounds();p.setStyle(Paint.Style.FILL);p.setColor(fill);
            if(framed){float inset=Math.min(2*d,Math.min(b.width(),b.height())*.12f);RectF r=new RectF(b.left+inset,b.top+inset,b.right-inset,b.bottom-inset);Path path=frame(r,d);c.drawPath(path,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.05f*d);p.setColor(border);c.drawPath(path,p);}
            else if(grain){c.drawRect(b,p);p.setColor(border);p.setAlpha(30);for(int y=b.top;y<b.bottom;y+=(int)(13*d))for(int x=b.left+(y%17);x<b.right;x+=(int)(19*d))c.drawPoint(x,y,p);p.setAlpha(255);}
            else{p.setColor(border);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(d);Path path=new Path();path.moveTo(b.left,b.centerY());path.cubicTo(b.width()*.3f,b.centerY()-d,b.width()*.7f,b.centerY()+d,b.right,b.centerY());c.drawPath(path,p);}
        }
        public void setAlpha(int a){} public void setColorFilter(ColorFilter f){} public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
