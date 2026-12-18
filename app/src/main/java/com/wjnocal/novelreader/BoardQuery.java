package com.wjnocal.novelreader;

import java.util.*;
import java.text.SimpleDateFormat;
import org.json.*;

final class BoardQuery {
    final String host, slug;
    final boolean female;
    String category = "", period = "";

    BoardQuery(int channel, String slug) {
        this.slug = slug;
        female = channel == 1;
        host = female ? "www.qdmm.com" : "www.qidian.com";
    }

    String base() { return "/rank/" + slug + "/"; }

    String path() {
        String path = base();
        if (!category.isEmpty()) path += (female ? "chanId" : "chn") + category + "/";
        if (!period.isEmpty()) {
            if (slug.equals("yuepiao")) path += "year"+period.substring(0,4)+"-month"+period.substring(4)+"/";
            else path += (female ? "dateType" : "datetype") + period + "/";
        }
        return path;
    }

    String url() { return "https://" + host + path(); }

    String next(String link, int count) {
        String prefix = path();
        if (slug.equals("yuepiao") && !period.isEmpty()) prefix = prefix.substring(0,prefix.length()-1)+"-";
        if (count <= 0 || count % 20 != 0 || !link.startsWith(prefix) ||
            !link.matches("/rank/[a-zA-Z]+/(?:[a-zA-Z]+[0-9]+/)*(?:year[0-9]{4}-month[0-9]{2}-)?page[0-9]+/") ||
            !link.endsWith("page" + (count / 20 + 1) + "/")) return "";
        return "https://" + host + link;
    }

    static JSONArray months() {
        Calendar date = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        SimpleDateFormat fmt = new SimpleDateFormat("yyyyMM",Locale.US);
        fmt.setTimeZone(date.getTimeZone());
        JSONArray months = new JSONArray();
        try {
            for (int i=0; i<11; i++) {
                date.add(Calendar.MONTH,-1);
                String value = fmt.format(date.getTime());
                months.put(new JSONObject().put("value",value)
                        .put("name",value.substring(0,4)+"年"+value.substring(4)+"月"));
            }
        } catch (JSONException impossible) { throw new AssertionError(impossible); }
        return months;
    }
}
