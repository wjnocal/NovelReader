package com.wjnocal.novelreader;

import android.app.Dialog;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import org.json.*;
import java.util.*;
import java.text.SimpleDateFormat;
import static com.wjnocal.novelreader.Ink.*;

public class PlazaActivity extends AppCompatActivity {
    private final TextView[] channels=new TextView[2];
    private final Portal[] loaders=new Portal[2];
    private final JSONArray[] lists=new JSONArray[2];
    private final boolean[] loading=new boolean[2],failed=new boolean[2];
    private final long[] stamps=new long[2];
    private SharedPreferences prefs;
    private int channel,rotation;
    private LinearLayout picks,ranking;
    private ScrollView scroll;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable refresh=()->select(channel,false);

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("plaza",0);
        channel=getIntent().getIntExtra("channel",0);
        if(getIntent().getBooleanExtra("directory",false)){showDirectory();return;}
        String slug=getIntent().getStringExtra("board");
        if(slug!=null){
            board=new BoardQuery(channel,slug);
            boardTitle=getIntent().getStringExtra("title");
            showBoard();return;
        }
        LinearLayout page=column(this),top=row(this);pad(top,20,14,20,12);
        top.addView(text(this,"广场",31,TEXT,true),flex());
        LinearLayout segment=row(this);segment.setBackground(shape(this,LINE,22));pad(segment,3,3,3,3);
        for(int i=0;i<2;i++){
            final int n=i;
            TextView tab=text(this,i==0?"男频":"女频",14,TEXT,true);tab.setGravity(Gravity.CENTER);
            tab.setOnClickListener(v->{scroll.scrollTo(0,0);select(n,false);});
            segment.addView(tab,size(this,68,32));channels[i]=tab;
        }
        top.addView(segment);page.addView(top);
        scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content=column(this);pad(content,20,6,20,26);
        picks=column(this);ranking=column(this);
        content.addView(picks);directoryButton(content);content.addView(ranking);
        scroll.addView(content);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(screen(this,page,2));
        select(prefs.getInt("channel",0),false);
    }
    private BoardQuery board;
    private JSONArray categories = new JSONArray(), periods = new JSONArray();
    private String boardTitle, nextPath = "";
    private LinearLayout filters;
    private int requestId;

    private void directoryButton(LinearLayout content) {
        LinearLayout bar=row(this);
        bar.setBackground(shape(this,SOFT,16));
        bar.addView(text(this,"全部榜单",17,ACCENT,true),flex());
        bar.addView(text(this,"畅销 · 推荐 · 新书    ›",13,ACCENT,false));
        pad(bar,16,14,16,14);ripple(bar);
        bar.setOnClickListener(v->startActivity(new Intent(this,PlazaActivity.class)
                .putExtra("directory",true).putExtra("channel",channel)));
        LinearLayout.LayoutParams p=size(this,-1,-2);
        p.bottomMargin=dp(this,16);
        content.addView(bar,p);
    }

    private void showDirectory() {
        LinearLayout container=column(this);
        bars(this);safe(container);container.setBackgroundColor(PAPER);
        LinearLayout nav=row(this);pad(nav,12,6,16,6);
        nav.addView(link("‹  返回",v->finish()));
        nav.addView(text(this,"全部榜单",21,TEXT,true),flex());
        container.addView(nav);
        scroll=new ScrollView(this);
        LinearLayout body=column(this);
        pad(body,18,8,18,24);
        LinearLayout toggle=row(this);toggle.setBackground(shape(this,LINE,20));pad(toggle,3,3,3,3);
        for(int i=0;i<2;i++){
            final int c=i;
            TextView t=text(this,i==0?"男频":"女频",15,TEXT,true);
            t.setGravity(Gravity.CENTER);t.setSelected(i==channel);
            if(i==channel)t.setBackground(shape(this,SURFACE,18));
            t.setOnClickListener(v->{channel=c;showDirectory();});
            toggle.addView(t,new LinearLayout.LayoutParams(0,dp(this,36),1));
        }
        body.addView(toggle);
        try(java.io.InputStream input=getAssets().open("QidianBoards.json");
                Scanner scanner=new Scanner(input,"UTF-8")){
            JSONArray entries=new JSONObject(scanner.useDelimiter("\\A").next()).getJSONArray(channel==0?"male":"female");
            String group="";
            LinearLayout line=null;
            for(int i=0;i<entries.length();i++){
                JSONObject entry=entries.getJSONObject(i);
                if(!entry.getString("group").equals(group)){
                    group=entry.getString("group");
                    TextView label=text(this,group,21,TEXT,true);
                    pad(label,0,22,0,12);body.addView(label);
                    line=null;
                }
                if(line==null || line.getChildCount()>=2) {
                    line=row(this);body.addView(line);
                }
                String title=entry.getString("name"),slug=entry.getString("slug");
                TextView tile=text(this,title+"  ›",15,TEXT,true);
                tile.setMinHeight(dp(this,54));pad(tile,12,10,8,10);
                tile.setBackground(shape(this,SURFACE,16));ripple(tile);
                tile.setOnClickListener(v->startActivity(new Intent(this,PlazaActivity.class)
                        .putExtra("board",slug).putExtra("title",title).putExtra("channel",channel)));
                LinearLayout.LayoutParams p=flex();p.bottomMargin=dp(this,10);
                if(line.getChildCount()==0)p.rightMargin=dp(this,10);
                line.addView(tile,p);
            }
        }catch(Exception unavailable){
            body.addView(text(this,"暂时无法读取榜单列表",15,MUTED,false));
        }
        body.addView(link("起点排行榜 ↗",v->open("https://www."+(channel==0?"qidian":"qdmm")+".com/rank/")));
        scroll.addView(body);container.addView(scroll);setContentView(container);
    }

    private void showBoard() {
        LinearLayout container=column(this);
        bars(this);safe(container);container.setBackgroundColor(PAPER);
        LinearLayout nav=row(this);pad(nav,8,6,16,6);
        nav.addView(link("‹  返回",v->finish()));
        nav.addView(text(this,boardTitle,20,TEXT,true),flex());
        nav.addView(link("原榜 ↗",v->open(board.url())));
        container.addView(nav);
        filters=row(this);
        container.addView(filters);
        scroll=new ScrollView(this);
        ranking=column(this);pad(ranking,18,0,18,22);
        scroll.addView(ranking);
        container.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(container);
        loadBoard(false,false);
    }

    private void filter(boolean category,JSONArray options,String initial,int start) {
        String current=category?board.category:board.period, name=initial;
        for(int i=start;i<options.length();i++){
            JSONObject item=options.optJSONObject(i);
            if(item!=null && item.optString("value").equals(current))name=item.optString("name");
        }
        TextView button=link(name+"  ﹀",v->{
            LinearLayout box=column(this);pad(box,16,12,16,12);
            Dialog dialog=sheet(this,box);
            for(int i=start-1;i<options.length();i++){
                JSONObject option=i<start?null:options.optJSONObject(i);
                String value=option==null?"":option.optString("value");
                String label=option==null?initial:option.optString("name");
                if(!value.matches("[0-9]{0,6}")) continue;
                TextView optionView=link(label+(current.equals(value)?"   ✓":""),view->{
                    dialog.dismiss();
                    if(category)board.category=value;else board.period=value;
                    if(!value.equals(current))loadBoard(false,false);
                });
                optionView.setMinHeight(dp(this,46));box.addView(optionView);
            }
            dialog.show();
        });
        button.setBackground(shape(this,SOFT,18));pad(button,14,9,14,9);
        LinearLayout.LayoutParams p=size(this,-2,-2);p.rightMargin=dp(this,10);
        filters.addView(button,p);
    }

    private String boardError;
    private LinearLayout bookRows;
    private JSONArray renderedBooks;
    private void loadBoard(boolean more,boolean force) {
        final int ticket=++requestId;
        if(loaders[1]!=null){loaders[1].close();loaders[1]=null;}
        String key="board-"+board.host+board.path();
        if(!more && !force){
            scroll.scrollTo(0,0);nextPath="";lists[1]=new JSONArray();stamps[1]=0;
            try{
                JSONObject cache=new JSONObject(prefs.getString(key,"{}"));
                if(cache.has("books")){
                    lists[1]=cache.getJSONArray("books");
                    stamps[1]=cache.getLong("time");
                    updateOptions(cache);
                }
            }catch(JSONException ignored){}
        }
        boardError=null;
        loading[1]=more || force || lists[1].length()==0 || System.currentTimeMillis()-stamps[1]>=900000;
        renderBoard();
        if(!loading[1])return;
        int before=more?lists[1].length():0;
        String url=more?board.next(nextPath,before):board.url();
        try{
            if(url.isEmpty())throw new IllegalArgumentException();
            Portal source=new Portal(this,url,false);
            loaders[1]=source;
            source.readBoard(page->{
                if(ticket!=requestId || isFinishing() || isDestroyed())return;
                source.close();loaders[1]=null;loading[1]=false;
                JSONArray rows=page==null?null:page.optJSONArray("books");
                JSONArray combined=merge(more?lists[1]:new JSONArray(),rows,false);
                if(rows==null || rows.length()==0)boardError="榜单暂不可用";
                else if(combined.length()!=before+rows.length())boardError="排名已变化，请刷新";
                else{
                    lists[1]=combined;
                    Covers.index(this,rows);
                    if(!more){
                        stamps[1]=System.currentTimeMillis();
                        updateOptions(page);
                        try{
                            page.put("time",stamps[1]);
                            prefs.edit().putString(key,page.toString()).apply();
                        }catch(JSONException ignored){}
                    }else nextPath=page.optString("nextPath");
                }
                renderBoard();
            });
        }catch(RuntimeException error){
            loading[1]=false;boardError="无法打开榜单";renderBoard();
        }
    }

    private void updateOptions(JSONObject data) {
        JSONArray cats=data.optJSONArray("categories"),dates=data.optJSONArray("periods");
        if(cats!=null && cats.length()>0)categories=cats;
        if(dates!=null && dates.length()>0)periods=dates;
        nextPath=data.optString("nextPath");
    }

    private void renderBoard() {
        filters.removeAllViews();
        pad(filters,18,6,12,8);
        if(categories.length()>0)filter(true,categories,"全部分类",0);
        if(board.slug.equals("yuepiao"))filter(false,BoardQuery.months(),"当月",0);
        else if(periods.length()>1)filter(false,periods,periods.optJSONObject(0).optString("name"),1);
        ranking.removeAllViews();
        LinearLayout header=row(this);
        String status=channel==0?"男频":"女频";
        if(stamps[1]>0)status+="   ·   "+new SimpleDateFormat("M月d日 HH:mm",Locale.CHINA).format(new Date(stamps[1]))+" 更新";
        header.addView(text(this,status,12,MUTED,false),flex());
        TextView reload=link("刷新",v->loadBoard(false,true));
        reload.setEnabled(!loading[1]);header.addView(reload);ranking.addView(header);
        int count=lists[1].length();
        if(boardError!=null)ranking.addView(text(this,boardError+(count>0?"，已保留上次结果":""),14,MUTED,false));
        if(bookRows==null)bookRows=column(this);
        int existing=renderedBooks==null?0:renderedBooks.length();
        if(existing>count || (existing>0 && renderedBooks.optJSONObject(0)!=lists[1].optJSONObject(0))){
            bookRows.removeAllViews();
            existing=0;
        }
        for(int i=existing;i<count;i++)addRow(bookRows,lists[1].optJSONObject(i));
        renderedBooks=lists[1];
        ranking.addView(bookRows);
        if(loading[1]){
            TextView progress=text(this,"正在读取排名…",15,MUTED,false);
            progress.setGravity(Gravity.CENTER);ranking.addView(progress,size(this,-1,80));
        }else if(count==0)ranking.addView(action(this,"重新加载",false,v->loadBoard(false,true)));
        else if(!board.next(nextPath,count).isEmpty())
            ranking.addView(action(this,"继续查看排名   ↓",false,v->loadBoard(true,false)));
    }

    private String host(){return channel==0?"m.qidian.com":"m.qdmm.com";}
    private String url(int i){return "https://"+host()+(i==1?"/rank/yuepiao/":channel==0?"/rank/newbook/":"/strongrec/");}
    private String key(int i){
        SimpleDateFormat month=new SimpleDateFormat("yyyyMM",Locale.US);month.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return month.format(new Date())+"-"+channel+"-"+i;
    }
    private void select(int n,boolean force){
        timer.removeCallbacks(refresh);
        timer.postDelayed(refresh,900000);
        channel=n;rotation=0;prefs.edit().putInt("channel",n).apply();
        for(int i=0;i<2;i++){
            channels[i].setSelected(i==n);
            channels[i].setBackground(i==n?shape(this,SURFACE,20):null);
            if(loaders[i]!=null)loaders[i].close();
            loaders[i]=null;loading[i]=false;failed[i]=false;
            try{lists[i]=new JSONArray(prefs.getString(key(i),"[]"));}catch(Exception e){lists[i]=new JSONArray();}
            stamps[i]=prefs.getLong(key(i)+"-time",0);
            Covers.index(this,lists[i]);
            if(force||lists[i].length()==0||System.currentTimeMillis()-stamps[i]>=900000)fetch(i,false);
            else render(i);
        }
    }
    private void fetch(int i,boolean more){
        if(loading[i])return;
        loading[i]=true;failed[i]=false;render(i);
        final String slot=key(i);
        try {
            if(!more||loaders[i]==null){
                if(loaders[i]!=null)loaders[i].close();
                loaders[i]=new Portal(this,url(i),false);
            }
            int before=more?lists[i].length():0;
            loaders[i].read(before,rows->{
                if(isDestroyed()||isFinishing())return;
                if(!slot.equals(key(i))){select(channel,true);return;}
                loading[i]=false;
                JSONArray next=merge(more?lists[i]:new JSONArray(),rows,i==1);
                failed[i]=next.length()<=before;
                if(!failed[i]){
                    lists[i]=next;
                    if(!more)stamps[i]=System.currentTimeMillis();
                    prefs.edit().putString(slot,next.toString()).putLong(slot+"-time",stamps[i]).apply();
                    Covers.index(this,next);
                }
                if(i==0||failed[i]){loaders[i].close();loaders[i]=null;}
                render(i);
            });
        }catch(RuntimeException e){loading[i]=false;failed[i]=true;render(i);}
    }
    static JSONArray merge(JSONArray previous,JSONArray rows,boolean monthly){
        JSONArray out=new JSONArray();Set<String> ids=new HashSet<>();
        for(int i=0;i<previous.length();i++){JSONObject b=previous.optJSONObject(i);if(b==null)break;out.put(b);ids.add(b.optString("id"));}
        for(int i=0;rows!=null&&i<rows.length();i++){
            JSONObject b=rows.optJSONObject(i);if(b==null)break;
            int rank=b.optInt("rank");String id=b.optString("id");
            if(rank>0&&rank<=previous.length()){
                if(!previous.optJSONObject(rank-1).optString("id").equals(id))return previous;
                continue;
            }
            if(rank!=out.length()+1||!id.matches("[0-9]{1,16}")||b.optString("title").isEmpty()
                    ||(monthly&&!b.optString("votes").contains("月票"))||!ids.add(id))break;
            out.put(b);
        }
        return out;
    }
    private TextView link(String s,View.OnClickListener listener){
        TextView v=text(this,s,14,ACCENT,true);pad(v,8,10,4,10);v.setOnClickListener(listener);ripple(v);return v;
    }
    private void open(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(ActivityNotFoundException missing){startActivity(BrowserActivity.createIntent(this,url));}
    }
    private View cover(JSONObject b){
        android.widget.FrameLayout jacket=new android.widget.FrameLayout(this);
        jacket.setBackground(shape(this,SOFT,6));jacket.setClipToOutline(true);jacket.setElevation(dp(this,2));
        String title=b.optString("title");
        TextView letter=text(this,title.isEmpty()?"":title.substring(0,title.offsetByCodePoints(0,1)),22,ACCENT,true);
        letter.setGravity(Gravity.CENTER);jacket.addView(letter);
        ImageView iv=new ImageView(this);jacket.addView(iv);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);Covers.bind(iv,b.optString("id"));return jacket;
    }
    private TextView label(JSONObject b){
        TextView t=text(this,b.optString("title"),16,TEXT,true);
        t.setMaxLines(2);t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }
    private void render(int i){
        LinearLayout box=i==0?picks:ranking;box.removeAllViews();
        LinearLayout h=row(this);box.addView(h);
        JSONArray data=lists[i];int count=data.length();
        TextView heading=text(this,i==0?"人气新书  ›":"月票总榜",23,TEXT,true);h.addView(heading,flex());
        if(i==0){
            heading.setOnClickListener(v->allBooks());
            if(count>3)h.addView(link("换一批",v->{rotation=(rotation+3)%count;render(0);picks.setAlpha(.65f);picks.animate().alpha(1).setDuration(190).start();}));
            if(count>0){
                LinearLayout line=row(this);line.setGravity(Gravity.TOP);pad(line,0,12,0,20);box.addView(line);
                int height=Math.round((getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density-72)*.46f);
                for(int n=0;n<Math.min(count,3);n++){
                    JSONObject b=data.optJSONObject((rotation+n)%count);
                    LinearLayout tile=column(this);LinearLayout.LayoutParams p=flex();if(n>0)p.leftMargin=dp(this,16);
                    line.addView(tile,p);tile.addView(cover(b),size(this,-1,Math.min(235,height)));
                    TextView title=label(b);title.setTextSize(14);title.setMinLines(2);pad(title,0,9,0,2);tile.addView(title);
                    TextView author=text(this,b.optString("author"),12,MUTED,false);author.setSingleLine();tile.addView(author);
                    tile.setOnClickListener(v->detail(b));ripple(tile);
                }
            }
        }else{
            h.addView(link("起点原榜 ↗",v->open(url(1))));
            if(count>0){
                LinearLayout info=row(this);box.addView(info);
                info.addView(text(this,"当月 · "+(channel==0?"男频":"女频")+"全站   /   "+new SimpleDateFormat("M月d日 HH:mm",Locale.CHINA).format(new Date(stamps[i]))+" 更新",12,MUTED,false),flex());
                info.addView(link("刷新",v->select(channel,true)));
            }
            for(int n=0;n<count;n++)addRow(box,data.optJSONObject(n));
        }
        if(loading[i]){
            TextView t=text(this,i==0?"正在挑选人气新书…":"正在读取排名…",14,MUTED,false);t.setGravity(Gravity.CENTER);
            box.addView(t,size(this,-1,count==0?130:55));
        }else if(failed[i]){
            LinearLayout err=row(this);err.addView(text(this,count>0?"已保留上次结果":"起点暂未返回榜单",14,MUTED,false),flex());
            err.addView(link("重试",v->fetch(i,false)));err.addView(link("原榜 ↗",v->open(url(i))));box.addView(err);
        }else if(i==1)box.addView(action(this,"继续查看排名   ↓",false,v->fetch(1,true)));
    }
    private void addRow(LinearLayout box,JSONObject b){
        LinearLayout line=row(this);pad(line,0,12,0,12);
        int n=b.optInt("rank");
        line.addView(text(this,String.format(Locale.US,"%02d",n),18,n<=3?SEAL:MUTED,true),size(this,44,-2));
        line.addView(cover(b),size(this,50,70));
        LinearLayout meta=column(this);pad(meta,12,0,0,0);meta.addView(label(b));
        TextView author=text(this,b.optString("author")+" · "+b.optString("category"),12,MUTED,false);
        author.setSingleLine();pad(author,0,4,0,3);meta.addView(author);
        meta.addView(text(this,b.optString("votes").isEmpty()?b.optString("words"):b.optString("votes"),13,ACCENT,true));
        line.addView(meta,flex());line.setOnClickListener(v->detail(b));ripple(line);box.addView(line);
        View rule=new View(this);rule.setBackgroundColor(LINE);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,1);
        p.leftMargin=dp(this,101);box.addView(rule,p);
    }
    private void allBooks(){
        if(lists[0].length()==0)return;
        LinearLayout content=column(this);pad(content,18,16,18,24);
        content.addView(text(this,"人气新书",23,TEXT,true));
        for(int i=0;i<lists[0].length();i++)addRow(content,lists[0].optJSONObject(i));
        sheet(this,content).show();
    }
    private void detail(JSONObject b){
        LinearLayout body=column(this);pad(body,20,22,20,18);
        Dialog d=sheet(this,body);
        LinearLayout header=row(this);header.addView(cover(b),size(this,95,133));
        LinearLayout info=column(this);pad(info,16,0,0,0);
        info.addView(text(this,b.optString("title"),21,TEXT,true));
        TextView name=text(this,b.optString("author"),15,TEXT,false);pad(name,0,8,0,6);info.addView(name);
        info.addView(text(this,b.optString("category")+" · "+b.optString("words"),13,MUTED,false));
        info.addView(text(this,b.optString("votes"),14,ACCENT,true));header.addView(info,flex());
        pad(header,0,0,0,22);body.addView(header);
        body.addView(action(this,"在线搜这本书",true,v->{
            d.dismiss();startActivity(new Intent(this,OnlineSearchActivity.class).putExtra("plazaTitle",b.optString("title")));
        }));
        body.addView(link("到起点查看作品  ↗",v->open("https://"+host()+"/book/"+b.optString("id")+"/")));
        body.addView(text(this,"作品简介",20,TEXT,true));
        TextView intro=text(this,b.optString("intro"),16,TEXT,false);intro.setLineSpacing(dp(this,7),1f);
        intro.setTextIsSelectable(true);pad(intro,0,12,0,14);body.addView(intro);
        body.addView(action(this,"关闭",false,v->d.dismiss()));d.show();
    }
    @Override protected void onDestroy(){
        timer.removeCallbacksAndMessages(null);
        requestId++;
        for(Portal p:loaders)if(p!=null)p.close();
        super.onDestroy();
    }
}
