package com.wjnocal.novelreader;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import androidx.core.graphics.PathParser;
import androidx.core.view.*;
import java.util.*;

public final class Ink {
    // App chrome and reading paper are deliberately separate preferences.
    public static int PAPER, SURFACE, TEXT, MUTED, LINE, ACCENT, FILL, SOFT, PANEL, PANEL_CONTROL, LIGHT_ACCENT;
    public static final int SEAL=0xffbc4d38, WHITE=0xffffffff;
    private static boolean dark;
    private static final String[] TITLES={"跟随系统","墨灰","海蓝","靛紫","玫瑰","陶土"};
    private static final int[] COLORS={0xff4466a1,0xff4e5361,0xff245fae,0xff7051ae,0xffa03366,0xff994928};
    private static final String THEME="ui_palette";

    private static int selected(Context c) {
        int n=c.getSharedPreferences(THEME,0).getInt("choice",0);
        return n>=0 && n<TITLES.length?n:0;
    }

    private static int seed(Context c,int index) {
        if(index!=0)return COLORS[index];
        if(android.os.Build.VERSION.SDK_INT>=31)
            return c.getColor(android.R.color.system_accent1_600);
        android.util.TypedValue value=new android.util.TypedValue();
        android.content.res.Resources.Theme system=c.getResources().newTheme();
        system.applyStyle(android.R.style.Theme_DeviceDefault_Light,false);
        if(system.resolveAttribute(android.R.attr.colorAccent,value,true)){
            if(value.resourceId!=0)return c.getColor(value.resourceId);
            if(value.type>=android.util.TypedValue.TYPE_FIRST_COLOR_INT &&
                    value.type<=android.util.TypedValue.TYPE_LAST_COLOR_INT)return value.data;
        }
        return COLORS[0];
    }

    private static int mix(int from,int to,float amount){
        return androidx.core.graphics.ColorUtils.blendARGB(from,to,amount);
    }
    private static int readable(int color,int surface, int end){
        for(int i=0;i<18 && androidx.core.graphics.ColorUtils.calculateContrast(color,surface)<4.6;i++)
            color=mix(color,end,.09f);
        return color;
    }

    public static void configure(Context c) {
        dark=(c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                ==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int base=seed(c,selected(c))|0xff000000;
        PAPER=dark?0xff141417:0xfff8f8fa;
        SURFACE=dark?0xff242429:WHITE;
        TEXT=dark?0xfff4f4f6:0xff202027;
        MUTED=dark?0xffb9b9c3:0xff64646d;
        LINE=dark?0xff393940:0xffe5e5eb;
        FILL=readable(base,WHITE,Color.BLACK);
        LIGHT_ACCENT=mix(base,WHITE,.72f);
        SOFT=mix(SURFACE,base,dark?.24f:.11f);
        ACCENT=readable(dark?LIGHT_ACCENT:base,SOFT,dark?WHITE:Color.BLACK);
        PANEL=mix(0xff1b1b1f,FILL,.28f);
        PANEL_CONTROL=mix(PANEL,WHITE,.15f);
    }

    static String choiceName(Context c){ return TITLES[selected(c)]; }
    static void chooseTheme(Activity host) {
        LinearLayout box=column(host);pad(box,18,16,18,12);
        Dialog dialog=sheet(host,box);
        box.addView(text(host,"界面颜色",23,TEXT,true));
        TextView hint=text(host,"浅色与深色随系统切换，阅读纸张单独设置。",14,MUTED,false);
        pad(hint,0,6,0,16);box.addView(hint);
        int chosen=selected(host);
        for(int i=0;i<TITLES.length;i+=3) {
            LinearLayout line=row(host);box.addView(line);
            for(int j=i;j<i+3;j++){
                final int index=j;
                LinearLayout item=column(host);item.setGravity(Gravity.CENTER);pad(item,0,10,0,10);
                int fill=readable(seed(host,j)|0xff000000,WHITE,Color.BLACK);
                TextView swatch=text(host,j==chosen?"✓":"",22,WHITE,true);
                swatch.setGravity(Gravity.CENTER);swatch.setBackground(shape(host,fill,24));
                item.addView(swatch,size(host,46,46));
                TextView name=text(host,TITLES[j],14,TEXT,j==chosen);
                pad(name,0,7,0,0);item.addView(name);
                item.setSelected(j==chosen);item.setContentDescription(TITLES[j]);
                item.setOnClickListener(v->{
                    dialog.dismiss();
                    if(index==chosen)return;
                    host.getSharedPreferences(THEME,0).edit().putInt("choice",index).apply();
                    configure(host);
                    host.recreate();
                });
                ripple(item);line.addView(item,flex());
            }
        }
        box.addView(action(host,"关闭",false,v->dialog.dismiss()));
        dialog.show();
    }

    private Ink() {}
    public static int dp(Context c, float d) {return Math.round(d*c.getResources().getDisplayMetrics().density);}
    public static GradientDrawable shape(Context c, int color, float radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color); bg.setCornerRadius(dp(c,radius));
        return bg;
    }
    public static void pad(View v,int l,int t,int r,int b) {
        Context c=v.getContext(); v.setPadding(dp(c,l),dp(c,t),dp(c,r),dp(c,b));
    }
    public static LinearLayout row(Context c) {
        LinearLayout v=new LinearLayout(c); v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    public static LinearLayout column(Context c) {
        LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.VERTICAL);return v;
    }
    public static LinearLayout.LayoutParams size(Context c,int w,int h) {
        return new LinearLayout.LayoutParams(w>0?dp(c,w):w,h>0?dp(c,h):h);
    }
    public static LinearLayout.LayoutParams spacer() {return new LinearLayout.LayoutParams(0,1,1);}
    public static LinearLayout.LayoutParams flex() {return new LinearLayout.LayoutParams(0,-2,1);}
    public static TextView text(Context c,String value,int sp,int color,boolean bold) {
        TextView v=new TextView(c);v.setText(value);v.setTextSize(sp);v.setTextColor(color);
        if(bold)v.setTypeface(sp>=22?Typeface.SERIF:Typeface.DEFAULT,Typeface.BOLD);
        v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    public static TextView action(Context c,String value,boolean primary,View.OnClickListener listener){
        TextView v=text(c,value,15,primary?WHITE:ACCENT,true);
        v.setGravity(Gravity.CENTER);pad(v,14,9,14,9);
        v.setMinHeight(dp(c,44));v.setBackground(shape(c,primary?FILL:SOFT,26));v.setOnClickListener(listener);
        ripple(v);return v;
    }
    public static void ripple(View v) {
        v.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(ACCENT,32)),null,shape(v.getContext(),WHITE,22)));
    }
    public static void bars(Activity a) {
        Window w=a.getWindow();
        WindowInsetsControllerCompat ctl=WindowCompat.getInsetsController(w,w.getDecorView());
        ctl.setAppearanceLightStatusBars(!dark);ctl.setAppearanceLightNavigationBars(!dark);
        w.setBackgroundDrawable(new ColorDrawable(PAPER));
    }
    public static void safe(View root) {
        ViewCompat.setOnApplyWindowInsetsListener(root,(v,i)->{
            androidx.core.graphics.Insets b=i.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout()|WindowInsetsCompat.Type.ime());
            v.setPadding(b.left,b.top,b.right,b.bottom);return i;
        });
    }
    private static final String[] paths={
        "M4 3 V21 M9 3 V21 M14 4 L20 20 M3 6 H5 M8 17 H10 M15 8 L17 7",
        "M12 2 A10 10 0 1 0 12 22 A10 10 0 1 0 12 2 M16 8 L13 13 L8 16 L11 11 Z",
        "M3 3 H10 V10 H3 Z M14 3 H21 V10 H14 Z M3 14 H10 V21 H3 Z M14 14 H21 V21 H14 Z",
        "M4 20 V13 H7 V20 Z M11 20 V8 H14 V20 Z M18 20 V3 H21 V20 Z",
        "M12 3 A4.5 4.5 0 1 0 12 12 A4.5 4.5 0 1 0 12 3 M4 21 C4 12 20 12 20 21 Z",
        "M10 3 A7 7 0 1 0 10 17 A7 7 0 1 0 10 3 M15 15 L21 21",
        "M12 4 V20 M4 12 H20",
        "M3 12 H4 M11.5 12 H12.5 M20 12 H21",
        "M19 5 L5 19 M5 5 L19 19",
        "M20 10 A8 8 0 1 0 19 17 M20 4 V10 H14",
        "M15 5 L8 12 L15 19"
    };
    public static Drawable icon(Context c,int n,int color,int d) {
        Path path=PathParser.createPathFromPathData(paths[n]);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(n==7?3.2f:2.1f);
        paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        Drawable result=new Drawable(){
            public void draw(Canvas canvas){canvas.save();canvas.translate(getBounds().left,getBounds().top);
                canvas.scale(getBounds().width()/24f,getBounds().height()/24f);canvas.drawPath(path,paint);canvas.restore();}
            public void setAlpha(int a){paint.setAlpha(a);}
            public void setColorFilter(ColorFilter f){paint.setColorFilter(f);}
            public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
        result.setBounds(0,0,dp(c,d),dp(c,d));return result;
    }
    public static void tool(TextView v,int n,String label){
        Context c=v.getContext();v.setText("");v.setContentDescription(label);v.setGravity(Gravity.CENTER);
        v.setBackground(shape(c,SURFACE,24));v.setElevation(dp(c,2));ripple(v);
        v.setCompoundDrawables(null,icon(c,n,TEXT,22),null,null);pad(v,0,10,0,0);
        LinearLayout.LayoutParams params=size(c,42,42);params.leftMargin=dp(c,8);v.setLayoutParams(params);
    }
    static final String[] labels={"书架","发现","广场","足迹","我的"};
    public static void navigate(Activity a,int to){
        Intent i;
        if(to==0||to==4)i=new Intent(a,MainActivity.class).putExtra("section",to)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        else if(to==1)i=new Intent(a,OnlineSearchActivity.class);
        else if(to==2)i=new Intent(a,PlazaActivity.class);
        else i=new Intent(a,ReadingStatsActivity.class);
        a.startActivity(i);
        if(!(a instanceof MainActivity))a.finish();
        a.overridePendingTransition(android.R.anim.fade_in,android.R.anim.fade_out);
    }
    public static void nav(Activity a,LinearLayout bar,int active){
        bar.removeAllViews();bar.setBackground(shape(a,SURFACE,34));bar.setElevation(dp(a,3));
        pad(bar,6,5,6,5);bar.setGravity(Gravity.CENTER);
        for(int n=0;n<5;n++){
            final int index=n;boolean selected=n==active;
            int color=selected?ACCENT:TEXT;
            TextView tab=text(a,labels[n],11,color,selected);tab.setGravity(Gravity.CENTER);
            tab.setSelected(selected);tab.setCompoundDrawables(null,icon(a,n,color,22),null,null);
            tab.setCompoundDrawablePadding(dp(a,2));pad(tab,0,5,0,3);
            if(selected)tab.setBackground(shape(a,SOFT,28));
            else tab.setOnClickListener(v->navigate(a,index));
            ripple(tab);bar.addView(tab,new LinearLayout.LayoutParams(0,-1,1));
        }
    }
    public static LinearLayout screen(Activity a,View body,int active){
        bars(a);LinearLayout root=column(a);root.setBackgroundColor(PAPER);root.setClipToPadding(false);safe(root);
        root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bar=row(a);nav(a,bar,active);
        LinearLayout.LayoutParams p=size(a,-1,64);p.setMargins(dp(a,16),dp(a,6),dp(a,16),dp(a,10));root.addView(bar,p);
        return root;
    }
    public static Dialog sheet(Activity a,View body){
        Dialog dialog=new Dialog(a);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout outer=column(a);outer.setBackground(shape(a,PAPER,26));pad(outer,0,10,0,12);
        View handle=new View(a);handle.setBackground(shape(a,0xffcccec9,2));
        LinearLayout.LayoutParams p=size(a,40,4);p.gravity=Gravity.CENTER_HORIZONTAL;outer.addView(handle,p);
        ScrollView scroll=new ScrollView(a);scroll.addView(body);outer.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        dialog.setContentView(outer);Window w=dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));w.setGravity(Gravity.BOTTOM);
        w.setDimAmount(.26f);w.setWindowAnimations(android.R.style.Animation_Dialog);
        dialog.setOnShowListener(d->{
            w.setLayout(Math.min(dp(a,540),a.getResources().getDisplayMetrics().widthPixels-dp(a,18)),-2);
            WindowManager.LayoutParams lp=w.getAttributes();lp.y=dp(a,10);w.setAttributes(lp);
            outer.setTranslationY(dp(a,64));outer.setAlpha(0f);outer.animate().translationY(0).alpha(1f).setDuration(210).start();
        });
        return dialog;
    }
    public static class Prompt {
        final Activity host;String title="",message="",yes="",no="";View extra;
        DialogInterface.OnClickListener positive,negative;DialogInterface.OnCancelListener cancel;
        public Prompt(Activity a){host=a;}
        public Prompt setTitle(String s){title=s;return this;}
        public Prompt setMessage(String s){message=s;return this;}
        public Prompt setView(View v){extra=v;return this;}
        public Prompt setPositiveButton(String s,DialogInterface.OnClickListener l){yes=s;positive=l;return this;}
        public Prompt setNegativeButton(String s,DialogInterface.OnClickListener l){no=s;negative=l;return this;}
        public Prompt setOnCancelListener(DialogInterface.OnCancelListener l){cancel=l;return this;}
        public Dialog create(){
            LinearLayout box=column(host);pad(box,22,18,22,10);
            box.addView(text(host,title,22,TEXT,true));
            TextView m=text(host,message,16,MUTED,false);m.setLineSpacing(dp(host,5),1);pad(m,0,12,0,18);box.addView(m);
            if(extra!=null)box.addView(extra);
            Dialog d=sheet(host,box);d.setOnCancelListener(cancel);
            box.addView(action(host,yes,true,v->{d.dismiss();if(positive!=null)positive.onClick(d,-1);}));
            TextView back=text(host,no,15,ACCENT,true);back.setGravity(Gravity.CENTER);back.setMinHeight(dp(host,48));
            back.setOnClickListener(v->{d.dismiss();if(negative!=null)negative.onClick(d,-2);});box.addView(back);return d;
        }
        public void show(){create().show();}
    }
}
