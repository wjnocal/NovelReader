package com.wjnocal.novelreader;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import com.wjnocal.novelreader.data.*;
import java.io.*;
import java.util.*;
import org.json.*;

public final class ShelfArt {
    private static final Map<String,Bitmap> panels=new HashMap<>();
    public static final String[] TITLES={"赤壁赋","记承天寺夜游","桃花源记"};
    public static final String[] AUTHORS={"苏轼","苏轼","陶渊明"};

    public static Bitmap jacket(Context c,String title) {
        int i=Arrays.asList(TITLES).indexOf(title);
        if(i<0)i=Math.floorMod(Objects.hashCode(title),3);
        if(panels.isEmpty()){
            BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=2;
            Bitmap all=BitmapFactory.decodeResource(c.getResources(),R.drawable.jackets,o);
            int w=all.getWidth()/3;
            for(int n=0;n<3;n++)panels.put(TITLES[n],Bitmap.createBitmap(all,n*w+2,0,w-4,all.getHeight()));
        }
        return panels.get(TITLES[i]);
    }

    public static void round(View v,int radius){
        v.setBackground(Ink.shape(v.getContext(),Ink.SOFT,radius));v.setClipToOutline(true);
    }

    public static Drawable folderBack(Context c) {
        return folderBack(c, 8f);
    }

    public static Drawable folderBack(Context c, float radiusDp) {
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFEBD99E, 0xFFDCC378}
        );
        bg.setCornerRadius(Ink.dp(c, radiusDp));
        return bg;
    }

    public static Drawable folderPocket(Context c) {
        return folderPocket(c, true);
    }

    public static Drawable folderPocket(Context c, boolean showDots) {
        final float d = c.getResources().getDisplayMetrics().density;
        return new Drawable() {
            private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint dotShadow = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                shadow.setColor(0x22000000);
                rim.setStyle(Paint.Style.STROKE);
                rim.setStrokeWidth(Math.max(1f, 0.95f * d));
                rim.setColor(0xB8FFF8DC);
                dot.setColor(0xFFFFFFFF);
                dotShadow.setColor(0x28000000);
            }

            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                float w = b.width(), h = b.height();
                if (w <= 0 || h <= 0) return;
                canvas.save();
                canvas.translate(b.left, b.top);

                float yLow = h * 0.26f;
                float yHigh = h * 0.06f;

                Path lip = new Path();
                lip.moveTo(0f, yLow);
                lip.lineTo(w * 0.48f, yLow);
                lip.cubicTo(w * 0.56f, yLow, w * 0.58f, yHigh, w * 0.66f, yHigh);
                lip.lineTo(w, yHigh);

                Path body = new Path(lip);
                body.lineTo(w, h);
                body.lineTo(0f, h);
                body.close();

                canvas.save();
                canvas.translate(0f, -1.2f * d);
                canvas.drawPath(body, shadow);
                canvas.restore();

                fill.setShader(new LinearGradient(
                        0f, yHigh, 0f, h,
                        new int[]{0xFFF4E3A3, 0xFFE6CE84, 0xFFC7AD60},
                        new float[]{0f, 0.46f, 1f},
                        Shader.TileMode.CLAMP
                ));
                canvas.drawPath(body, fill);
                canvas.drawPath(lip, rim);

                if (showDots) {
                    float cx = w * 0.82f;
                    float cy = (yHigh + h) * 0.52f;
                    float gap = 5.6f * d;
                    float r = 1.75f * d;
                    for (int i = -1; i <= 1; i++) {
                        float x = cx + i * gap;
                        canvas.drawCircle(x, cy + 0.55f * d, r, dotShadow);
                        canvas.drawCircle(x, cy, r, dot);
                    }
                }
                canvas.restore();
            }

            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(ColorFilter colorFilter) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    public static Drawable moreDots(Context c) {
        final float d = c.getResources().getDisplayMetrics().density;
        return new Drawable() {
            private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                if (b.width() <= 0 || b.height() <= 0) return;
                dot.setColor(Ink.MUTED);
                float cx = b.exactCenterX();
                float cy = b.exactCenterY();
                float gap = 5.8f * d;
                float r = 1.8f * d;
                for (int i = -1; i <= 1; i++) {
                    canvas.drawCircle(cx + i * gap, cy, r, dot);
                }
            }

            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(ColorFilter colorFilter) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    static long importClassic(Context c,AppDatabase db,int index)throws Exception{
        BookEntity old=db.bookDao().getByTitle(TITLES[index]);
        if(old!=null)return old.id;
        String json;
        try(InputStream in=c.getAssets().open("classics.json");Scanner scanner=new Scanner(in,"UTF-8")){
            json=scanner.useDelimiter("\\A").next();
        }
        String text=new JSONArray(json).getJSONObject(index).getString("body");
        BookEntity b=new BookEntity();b.title=TITLES[index];b.author=AUTHORS[index];b.fileType="txt";
        b.syncId=UUID.randomUUID().toString();b.createdAt=b.updatedAt=b.syncUpdatedAt=System.currentTimeMillis();
        b.totalChapters=1;
        File dir=new File(c.getFilesDir(),"books/"+b.syncId);
        File body=new File(dir,"chapters/0000.txt");
        if(!body.getParentFile().mkdirs())throw new IOException();
        b.storageDirPath=dir.getAbsolutePath();
        File original=new File(dir,b.title+".txt");b.originalFilePath=original.getAbsolutePath();
        try(FileOutputStream out=new FileOutputStream(original)){out.write((b.title+"\n\n"+text).getBytes("UTF-8"));}
        try(FileOutputStream out=new FileOutputStream(body)){out.write(text.getBytes("UTF-8"));}
        db.runInTransaction(()->{
            ChapterEntity chapter=new ChapterEntity();
            b.id=db.bookDao().insert(b);chapter.bookId=b.id;
            chapter.title=b.title;chapter.contentPath=body.getAbsolutePath();
            db.chapterDao().insertAll(Collections.singletonList(chapter));
        });
        return b.id;
    }

    static View hero(Context c, BookEntity book,View.OnClickListener open) {
        FrameLayout frame=new FrameLayout(c);round(frame,22);
        ImageView art=new ImageView(c);art.setImageResource(R.drawable.river);art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(art,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout info=Ink.column(c);Ink.pad(info,20,16,18,16);info.setGravity(Gravity.CENTER_VERTICAL);
        int overlayText=0xff212028;
        if(book!=null)info.addView(Ink.text(c,"继续阅读",13,overlayText,false));
        TextView heading=Ink.text(c,book==null?"开卷，入山海":book.title,book==null?27:24,overlayText,true);
        heading.setMaxLines(1);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(heading);
        TextView detail=Ink.text(c,book==null?"从文件添加 TXT 或 EPUB":"第 "+(book.currentChapterIndex+1)+" 章"+(android.text.TextUtils.isEmpty(book.author)?"":"  ·  "+book.author),13,overlayText,false);
        detail.setSingleLine();Ink.pad(detail,0,3,0,9);info.addView(detail);
        TextView go=Ink.action(c,book==null?"导入书籍   ＋":"接着读   →",true,open);
        go.setTextSize(13);go.setMinHeight(Ink.dp(c,35));Ink.pad(go,14,5,14,5);info.addView(go,Ink.size(c,-2,-2));
        frame.addView(info,new FrameLayout.LayoutParams(-1,-1));frame.setOnClickListener(open);Ink.ripple(frame);
        return frame;
    }

    static View classic(Context c,int i,View.OnClickListener open){
        LinearLayout panel=Ink.column(c);
        FrameLayout wrap=new FrameLayout(c);round(wrap,8);wrap.setElevation(Ink.dp(c,3));
        ImageView iv=new ImageView(c);iv.setImageBitmap(jacket(c,TITLES[i]));iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wrap.addView(iv,new FrameLayout.LayoutParams(-1,-1));
        TextView name=Ink.text(c,TITLES[i]+"\n",18,i==1?Ink.WHITE:0xff202027,true);
        name.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);Ink.pad(name,7,15,7,0);wrap.addView(name);
        int height=Math.min(215,Math.round((c.getResources().getDisplayMetrics().widthPixels/c.getResources().getDisplayMetrics().density-74)*.47f));
        panel.addView(wrap,Ink.size(c,-1,height));
        TextView title=Ink.text(c,TITLES[i],14,Ink.TEXT,true);Ink.pad(title,0,8,0,1);panel.addView(title);
        panel.addView(Ink.text(c,AUTHORS[i],12,Ink.MUTED,false));
        panel.setOnClickListener(open);Ink.ripple(panel);return panel;
    }
}
