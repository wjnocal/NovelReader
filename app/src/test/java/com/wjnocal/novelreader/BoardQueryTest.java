package com.wjnocal.novelreader;

import org.junit.Test;
import org.json.*;
import java.nio.file.*;
import java.util.HashSet;
import static org.junit.Assert.*;

public class BoardQueryTest {
    @Test public void catalogAndLinks() throws Exception {
        JSONObject catalog = new JSONObject(new String(Files.readAllBytes(
                Paths.get("src/main/assets/QidianBoards.json")), java.nio.charset.StandardCharsets.UTF_8));
        for (int i=0;i<2;i++) {
            JSONArray list=catalog.getJSONArray(i==0?"male":"female");
            assertEquals(14,list.length());
            HashSet<String> slugs=new HashSet<>();
            for (int j=0;j<list.length();j++) {
                String slug=list.getJSONObject(j).getString("slug");
                assertTrue(slug.matches("[a-zA-Z]+"));
                assertTrue(slugs.add(slug));
            }
            BoardQuery q=new BoardQuery(i,"recom");
            q.category="21";q.period="2";
            assertEquals(i==0?"/rank/recom/chn21/datetype2/":"/rank/recom/chanId21/dateType2/",q.path());
            assertEquals(q.url()+"page2/",q.next(q.path()+"page2/",20));
            assertEquals("",q.next(q.path()+"page3/",20));
            assertEquals("",q.next("/rank/recom/page2/",20));
            assertEquals("",q.next("/rank/hotsales/page2/",20));
            assertEquals("",q.next("https://example.org/rank/recom/page2/",20));
            q=new BoardQuery(i,"yuepiao");
            q.period="202611";
            assertEquals("/rank/yuepiao/year2026-month11/",q.path());
            assertFalse(q.next("/rank/yuepiao/year2026-month11-page2/",20).isEmpty());
        }
    }

    @Test public void refusesDuplicateAndMissingRanks() throws Exception {
        JSONArray previous=new JSONArray("[{id:'123',rank:1,title:'甲'}]");
        for (String invalid:new String[]{"[{id:'123',rank:2,title:'乙'}]",
                "[{id:'124',rank:3,title:'丙'}]","[{id:'124',rank:1,title:'甲'}]"}) {
            assertEquals(1,PlazaActivity.merge(previous,new JSONArray(invalid),false).length());
        }
        assertEquals(2,PlazaActivity.merge(previous,new JSONArray("[{id:'124',rank:2,title:'乙'}]"),false).length());
    }
}
