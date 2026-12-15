package com.wjnocal.novelreader.online;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okio.ByteString;

/** Static extractors for the shared 52bqg, snxsw and xbiquge.cc templates. */
final class OnlineSourceTemplates {
    private static final Pattern HIDDEN = Pattern.compile(
            "(?i)li:nth-(last-)?child\\(\\s*(\\d+)\\s*\\)\\s*\\{\\s*display\\s*:\\s*none");
    private static final Pattern READ_LINK = Pattern.compile(
            "\\bread_tz\\s*\\(\\s*['\"]?(\\d+)['\"]?\\s*\\)");
    private static final Pattern CHAPTER_PATH = Pattern.compile("/book[_/](\\d+)/");
    private static final Pattern WRITE = Pattern.compile(
            "\\bwriteln\\s*\\([^'\";\\r\\n]*['\"]([A-Za-z0-9+/_=-]+)['\"]");
    private static final Pattern RIGHT = Pattern.compile(
            "\\bkey\\s*={2,3}\\s*39\\s*\\)\\s*\\{?\\s*(?:window\\.)?location(?:\\.href)?\\s*=\\s*([\\w$]+)");

    private OnlineSourceTemplates() { }

    static Elements chapterLinks(Document document, OnlineBookSource.TocRule rule, String bookId) {
        // The shorter list on the same page contains recent chapters in a different order.
        Element catalog = null;
        for (Element candidate : document.select(rule.list)) {
            if (catalog == null || candidate.childrenSize() > catalog.childrenSize()) catalog = candidate;
        }
        if (catalog == null) return new Elements();
        int leading = 0;
        int trailing = 0;
        Matcher hidden = HIDDEN.matcher(document.select("style").html());
        while (hidden.find()) {
            int count = Integer.parseInt(hidden.group(2));
            if (hidden.group(1) == null) leading = Math.max(leading, count);
            else trailing = Math.max(trailing, count);
        }
        Elements rows = catalog.children();
        for (int i = 0; i < rows.size(); i++) {
            if (i < leading || i >= rows.size() - trailing) rows.get(i).remove();
        }
        Elements links = catalog.select(rule.item);
        // A site's chapter directory ID can differ from its book detail ID.
        Map<String, Integer> counts = new HashMap<>();
        int highest = 0;
        for (Element link : links) {
            Matcher path = CHAPTER_PATH.matcher(link.attr("href"));
            if (!path.find()) continue;
            String id = path.group(1);
            int count = counts.getOrDefault(id, 0) + 1;
            counts.put(id, count);
            if (count > highest) {
                bookId = id;
                highest = count;
            }
        }
        if (bookId.isEmpty()) return links;
        String base = String.format(Locale.ROOT, rule.baseUri, bookId);
        for (Element link : links) {
            Matcher click = READ_LINK.matcher(link.attr("onclick"));
            if (click.find()) link.attr("href", base + click.group(1) + ".html");
        }
        return links;
    }

    static String decodedBody(Elements containers) {
        // Decode each call separately: individual Base64 blocks can have their own padding.
        StringBuilder html = new StringBuilder();
        for (Element script : containers.select("script")) {
            Matcher write = WRITE.matcher(script.data());
            while (write.find()) {
                ByteString bytes = ByteString.decodeBase64(write.group(1));
                if (bytes == null || bytes.size() == 0) throw new IllegalStateException("章节正文解码失败");
                html.append(bytes.utf8()).append("<br>");
            }
        }
        return html.toString();
    }

    static String keyboardNextPage(Document document) {
        String scripts = document.select("script").html();
        Matcher key = RIGHT.matcher(scripts);
        if (!key.find()) return "";
        Matcher value = Pattern.compile("(?:^|[\\s,;])" + Pattern.quote(key.group(1))
                + "\\s*=\\s*['\"]([^'\"]+_\\d+\\.html)['\"]").matcher(scripts);
        return value.find() ? value.group(1) : "";
    }
}
