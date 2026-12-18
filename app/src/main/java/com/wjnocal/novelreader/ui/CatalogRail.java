package com.wjnocal.novelreader.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.wjnocal.novelreader.Ink;

/** Index-based thumb: long lists need neither a fixed row height nor a pixel scroll range. */
public final class CatalogRail extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RecyclerView list;
    private LinearLayoutManager manager;
    private boolean dragging;
    private int target;
    private float grab;
    private float downY;
    private int downIndex;

    public CatalogRail(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setTextSize(dp(14));
        paint.setTextAlign(Paint.Align.CENTER);
        setContentDescription("快速定位章节");
    }

    private int dp(int n) { return Ink.dp(getContext(),n); }

    void bind(RecyclerView view) {
        list = view;
        manager = (LinearLayoutManager) list.getLayoutManager();
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView rv,int dx,int dy) { invalidate(); }
        });
        list.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> invalidate());
    }

    private int count() { return manager == null ? 0 : manager.getItemCount(); }
    private boolean needed() {
        return count()>1 && getHeight()>dp(80)
                && (list.canScrollVertically(-1) || list.canScrollVertically(1));
    }
    private int first() { return Math.max(0,manager.findFirstVisibleItemPosition()); }
    private float value() {
        if (dragging) return (float)target/Math.max(1,count()-1);
        if (!list.canScrollVertically(-1)) return 0;
        if (!list.canScrollVertically(1)) return 1;
        int start=first();
        View child=manager.findViewByPosition(start);
        float fraction=child==null?0:Math.max(0,list.getPaddingTop()-child.getTop())/(float)Math.max(1,child.getHeight());
        int visible=Math.max(1,manager.findLastVisibleItemPosition()-start);
        return Math.min(1,(start+fraction)/Math.max(1,count()-visible));
    }
    private float travel() { return getHeight()-dp(64); }
    private float center() { return dp(32)+travel()*value(); }

    @Override protected void onDraw(Canvas canvas) {
        if (!needed()) return;
        float x=getWidth()-dp(10),y=center();
        paint.setColor(Ink.LINE);
        canvas.drawRoundRect(x-dp(2),dp(10),x+dp(2),getHeight()-dp(10),dp(2),dp(2),paint);
        paint.setColor(Ink.ACCENT);
        int radius=dp(dragging?7:5);
        canvas.drawRoundRect(x-radius,y-dp(22),x+radius,y+dp(22),radius,radius,paint);
        if (!dragging) return;
        String label="第 "+(target+1)+" 章 / "+count();
        float right=x-dp(20),left=right-paint.measureText(label)-dp(26);
        paint.setColor(Ink.FILL);
        canvas.drawRoundRect(left,y-dp(19),right,y+dp(19),dp(19),dp(19),paint);
        paint.setColor(0xffffffff);
        canvas.drawText(label,(left+right)/2,y-(paint.ascent()+paint.descent())/2,paint);
    }

    private void seek(int index) {
        if (count()==0) return;
        target=Math.max(0,Math.min(count()-1,index));
        manager.scrollToPositionWithOffset(target,0);
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action=e.getActionMasked();
        if (action==MotionEvent.ACTION_DOWN) {
            if (!needed() || e.getX()<getWidth()-dp(40)) return false;
            getParent().requestDisallowInterceptTouchEvent(true);
            list.stopScroll();
            float distance=e.getY()-center();
            grab=Math.abs(distance)<dp(24)?distance:0;
            target=first();
            downY=e.getY();
            downIndex=target;
            dragging=true;
            if (Math.abs(distance)<dp(24)) { invalidate();return true; }
        }
        if (!dragging) return false;
        if (action==MotionEvent.ACTION_MOVE && Math.abs(e.getY()-downY)<dp(1) && target==downIndex) return true;
        if (action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_MOVE) {
            seek(Math.round((e.getY()-grab-dp(32))/travel()*(count()-1)));
        }
        if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) {
            dragging=false;
            getParent().requestDisallowInterceptTouchEvent(false);
            invalidate();
            if(action==MotionEvent.ACTION_UP)performClick();
        }
        return true;
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (!needed()) return;
        info.setClassName("android.widget.SeekBar");
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,1,count(),first()+1));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
    }

    @Override public boolean performAccessibilityAction(int action,android.os.Bundle args) {
        if (action==android.R.id.accessibilityActionSetProgress && args!=null && needed()) {
            seek(Math.round(args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE))-1);
            return true;
        }
        return super.performAccessibilityAction(action,args);
    }
}
