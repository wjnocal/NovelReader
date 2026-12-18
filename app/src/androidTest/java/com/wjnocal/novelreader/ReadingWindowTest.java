package com.wjnocal.novelreader;

import android.content.Context;
import android.graphics.Paint;
import android.os.SystemClock;
import android.text.TextPaint;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.wjnocal.novelreader.data.*;
import com.wjnocal.novelreader.ui.*;
import java.util.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ReadingWindowTest {
    @Test public void pagesCoverEveryCharacterExactlyOnce() {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(47);
        String text = "第一章\n\n" + Collections.nCopies(100, "一行江水照人间。月色与江声，谁与共？🌊\n").toString() + "\n\n";
        for (int width : new int[]{640,1080,1260}) {
            List<PageInfo> pages = TextPaginator.paginate(text, p, width, 1360, 0, 1.55f);
            int next = 0;
            for (PageInfo page : pages) {
                assertEquals(next, page.start);
                assertFalse(text.substring(page.start,page.end).trim().isEmpty());
                assertFalse(Character.isLowSurrogate(text.charAt(page.start)));
                assertEquals(page.start, pages.get(TextPaginator.findPageByOffset(pages,page.start)).start);
                next = page.end;
            }
            assertEquals(text.length(), next);
        }
    }

    private static void waitFor(ActivityScenario<ReaderActivity> screen, java.util.function.Predicate<ReaderActivity> ready) {
        for (int n=0; n<70; n++) {
            final boolean[] ok = {false};
            screen.onActivity(a -> ok[0] = ready.test(a));
            if (ok[0]) return;
            SystemClock.sleep(80);
        }
        screen.onActivity(a -> {
            ScrollView sc=a.findViewById(R.id.readerScrollView);
            LinearLayout group=a.findViewById(R.id.readingStack);
            StringBuilder msg=new StringBuilder("Unsettled: y="+sc.getScrollY()+" stack="+group.getHeight());
            for(int i=0;i<group.getChildCount();i++){
                TextView t=(TextView)group.getChildAt(i);
                msg.append(" ").append(t.getId()).append(":").append(t.getText().toString().split("\\n")[0]).append("@").append(t.getTop());
            }
            android.util.Log.e("ReadingWindowTest",msg.toString());
        });
        fail("Reader did not settle at expected chapter or offset");
    }
    private static boolean chapter(ReaderActivity a, int number) {
        TextView view=a.findViewById(R.id.chapterContent);
        return view != null && view.getText().toString().startsWith("章节"+number) && view.getHeight()>0;
    }
    private static void step(ActivityScenario<ReaderActivity> screen, int direction, int target) {
        waitFor(screen,a->{
            LinearLayout group=a.findViewById(R.id.readingStack);
            int index=group.indexOfChild(a.findViewById(R.id.chapterContent));
            return group.getChildAt(index+direction)!=null && group.getChildAt(index+direction).getHeight()>0;
        });
        screen.onActivity(a->{
            LinearLayout group=a.findViewById(R.id.readingStack);
            int index=group.indexOfChild(a.findViewById(R.id.chapterContent));
            ScrollView scroll=a.findViewById(R.id.readerScrollView);
            int y=group.getChildAt(index+direction).getTop()+240;
            // Move in viewport-sized increments, like a series of swipes.
            while (Math.abs(scroll.getScrollY()-y)>scroll.getHeight()) {
                int current=scroll.getScrollY();
                scroll.scrollBy(0,Integer.signum(y-current)*scroll.getHeight()/2);
                if(current==scroll.getScrollY()) break;
            }
            scroll.scrollTo(0,y);
        });
        android.util.Log.i("ReadingWindowTest","Target "+target);
        waitFor(screen,a->chapter(a,target));
        SystemClock.sleep(640);
        waitFor(screen,a->chapter(a,target));
    }

    static void foreground() throws Exception {
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Context c=inst.getTargetContext();
        if (!c.getPackageName().endsWith(".preview"))return;
        // Some OEMs prevent an instrumentation process from launching the first Activity in background.
        try (android.os.ParcelFileDescriptor fd = inst.getUiAutomation().executeShellCommand(
                "am start -W -n "+c.getPackageName()+"/"+MainActivity.class.getName());
             InputStream stream=new android.os.ParcelFileDescriptor.AutoCloseInputStream(fd)) {
            byte[] buffer=new byte[512];
            while(stream.read(buffer)!=-1) { }
        }
        inst.waitForIdleSync();
    }

    @Test public void crossesBothWaysAndRestores() throws Exception {
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue(c.getPackageName().endsWith(".preview"));
        foreground();
        AppDatabase db=AppDatabase.getInstance(c);
        ReaderSettingsEntity before=db.readerSettingsDao().get();
        ReaderSettingsEntity settings=new ReaderSettingsEntity();
        settings.readMode=1;
        BookEntity b=new BookEntity();
        b.title="连续阅读测试"; b.syncId=UUID.randomUUID().toString(); b.totalChapters=10; b.fileType="txt";
        File folder=new File(c.getCacheDir(),b.syncId);
        assertTrue(folder.mkdir());
        b.storageDirPath=folder.getPath();
        b.id=db.bookDao().insert(b);
        boolean initialGuide=OnboardingManager.shouldShowReaderGuide(c);
        OnboardingManager.completeReaderGuide(c);
        try {
            db.readerSettingsDao().save(settings);
            List<ChapterEntity> rows=new ArrayList<>();
            for (int i=0;i<b.totalChapters;i++){
                ChapterEntity row=new ChapterEntity();
                row.title="章节"+i;row.chapterIndex=i;row.bookId=b.id;
                File f=new File(folder,i+".txt");row.contentPath=f.getPath();
                try (FileWriter w=new FileWriter(f)){
                    for (int j=0;j<(i==2 ? 3 : 60);j++) w.write("山色入帘青，溪声到枕边。第"+j+"行。\n");
                }
                rows.add(row);
            }
            db.chapterDao().insertAll(rows);
            try(ActivityScenario<ReaderActivity> screen=ActivityScenario.launch(ReaderActivity.createIntent(c,b.id))){
                waitFor(screen,a->chapter(a,0));
                for(int i=1;i<=7;i++) step(screen,1,i);
                for(int i=6;i>=3;i--) step(screen,-1,i);
                SystemClock.sleep(900);
                assertEquals(3,db.bookDao().getById(b.id).currentChapterIndex);
                assertTrue(db.bookDao().getById(b.id).scrollY>0);
            }
            try(ActivityScenario<ReaderActivity> screen=ActivityScenario.launch(ReaderActivity.createIntent(c,b.id))){
                waitFor(screen,a->chapter(a,3) && ((LinearLayout)a.findViewById(R.id.readingStack)).getChildCount()>=5);
                SystemClock.sleep(300);
                screen.onActivity(a->{
                    ScrollView scroll=a.findViewById(R.id.readerScrollView);
                    assertEquals(240,scroll.getScrollY()-a.findViewById(R.id.chapterContent).getTop(),3);
                    a.findViewById(R.id.pagedModeButton).performClick();
                });
                waitFor(screen,a->((LinearLayout)a.findViewById(R.id.readingStack)).getChildCount()==1);
                screen.onActivity(a->a.findViewById(R.id.scrollModeButton).performClick());
                waitFor(screen,a->chapter(a,3) && ((LinearLayout)a.findViewById(R.id.readingStack)).getChildCount()>=5);
            }
        } finally {
            db.readerSettingsDao().save(before==null?new ReaderSettingsEntity():before);
            db.bookDao().delete(b);
            if(initialGuide)c.getSharedPreferences("onboarding",0).edit().remove("readerDone").apply();
            for(File f:Objects.requireNonNull(folder.listFiles())) f.delete();
            folder.delete();
        }
    }
}
