package com.wjnocal.novelreader;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.webkit.*;
import org.json.*;
import java.util.*;
import java.io.*;
import java.util.function.*;

/** Isolated public page renderer. No Java bridge, credentials, file or content access. */
final class Portal {
    final WebView web;
    private final String script;
    private final Handler main=new Handler(Looper.getMainLooper());
    private Runnable poll;
    private boolean closed;
    private final Uri source;
    private final boolean lookup, board;
    private int generation;
    private Runnable pendingFailure;

    Portal(Context c,String url,boolean search){
        source=Uri.parse(url);lookup=search;
        board=!search && ("www.qidian.com".equals(source.getHost()) || "www.qdmm.com".equals(source.getHost()));
        String js="";
        try(InputStream in=c.getAssets().open(search?"QidianCoverLookup.js":board?"QidianBoardScript.js":"QidianCharts.js");Scanner sc=new Scanner(in,"UTF-8")){
            js=sc.useDelimiter("\\A").next();
        }catch(Exception ignored){}
        script=js;
        web=new WebView(c.getApplicationContext());
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);
        web.getSettings().setDomStorageEnabled(true);
        if(board){
            web.getSettings().setUseWideViewPort(true);
            web.getSettings().setLoadWithOverviewMode(true);
            String ua=web.getSettings().getUserAgentString();
            web.getSettings().setUserAgentString(ua.replaceFirst("\\(Linux;[^)]*\\)","(X11; Linux x86_64)").replace(" Mobile "," "));
        }
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){
                return r.isForMainFrame()&&!allowed(r.getUrl());
            }
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail d){
                Runnable fail=pendingFailure;
                if(fail!=null)fail.run();
                close();return true;
            }
        });
        int width=board?1200:390;
        web.measure(ViewSpec(width,c),ViewSpec(844,c));
        web.layout(0,0,Ink.dp(c,width),Ink.dp(c,844));
        web.loadUrl(url);
    }
    private static int ViewSpec(int size,Context c){
        return android.view.View.MeasureSpec.makeMeasureSpec(Ink.dp(c,size),android.view.View.MeasureSpec.EXACTLY);
    }
    private boolean allowed(Uri u){
        if(!"https".equals(u.getScheme())||!source.getHost().equals(u.getHost()))return false;
        String p=u.getPath();
        return p!=null&&(lookup?(p.startsWith("/search")||p.startsWith("/so/")||p.startsWith("/soushu/")):
                p.replaceAll("/$","").equals(source.getPath().replaceAll("/$","")));
    }
    void read(int after,Consumer<JSONArray> callback){
        if(closed){callback.accept(null);return;}
        final int token=++generation;
        long start=SystemClock.uptimeMillis();
        final Runnable failure=()->{if(token==generation){generation++;callback.accept(null);}};
        pendingFailure=failure;
        main.postDelayed(failure,15000);
        poll=new Runnable(){
            private boolean retried;
            @Override public void run(){
                if(closed||token!=generation)return;
                String here=web.getUrl();
                if(here==null||!allowed(Uri.parse(here))){main.postDelayed(this,400);return;}
                web.evaluateJavascript(script,s->{
                    if(closed||token!=generation)return;
                    JSONArray rows=null;
                    try{
                        Object result=new JSONTokener(s==null?"null":s).nextValue();
                        String payload=result instanceof String?(String)result:"";
                        rows=board?new JSONObject(payload).getJSONArray("books"):new JSONArray(payload);
                        if(board && rows.length()>0) {
                            if(rows.length()<20 && web.getProgress()<100){main.postDelayed(this,400);return;}
                            JSONObject page=new JSONObject(payload);
                            main.removeCallbacks(failure);
                            generation++;
                            boardPage=page;
                            callback.accept(rows);
                            return;
                        }
                    }catch(JSONException ignored){}
                    if(board&&!retried&&web.getProgress()==100&&SystemClock.uptimeMillis()-start>3000
                            && (web.getTitle()==null||web.getTitle().isEmpty())){
                        retried=true;
                        web.loadUrl(source.toString());
                        main.postDelayed(this,500);
                        return;
                    }
                    if(rows!=null&&rows.length()>0&&(lookup||(rows.optJSONObject(rows.length()-1)!=null && rows.optJSONObject(rows.length()-1).optInt("rank")>after))){
                        main.removeCallbacks(failure);generation++;callback.accept(rows);return;
                    }
                    if(after>0&&SystemClock.uptimeMillis()-start>200)
                        web.evaluateJavascript("window.scrollTo(0,document.documentElement.scrollHeight)",null);
                    main.postDelayed(this,450);
                });
            }
        };
        main.postDelayed(poll,300);
    }
    private JSONObject boardPage;
    void readBoard(Consumer<JSONObject> callback){
        read(0, rows -> callback.accept(rows == null ? null : boardPage));
    }
    void close(){
        if(closed)return;
        closed=true;generation++;main.removeCallbacksAndMessages(null);pendingFailure=null;web.destroy();
    }
}
