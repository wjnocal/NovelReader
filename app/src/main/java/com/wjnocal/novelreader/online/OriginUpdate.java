package com.wjnocal.novelreader.online;

import android.content.Context;

import com.wjnocal.novelreader.data.AppDatabase;
import com.wjnocal.novelreader.data.BookDao;
import com.wjnocal.novelreader.data.BookEntity;
import com.wjnocal.novelreader.data.BookOrigin;
import com.wjnocal.novelreader.data.ChapterEntity;
import com.wjnocal.novelreader.online.OnlineBookClient.OnlineChapterRef;
import com.wjnocal.novelreader.sync.SyncRepository;

import org.jsoup.nodes.Document;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Look up only the saved book URL. Never call the multi-source search path. */
final class OriginUpdate {
    final BookEntity book;
    final BookOrigin origin;
    final OnlineBookSource source;
    final int count;
    private final String latest;
    private final OnlineBookClient client;
    private final List<OnlineChapterRef> catalog;

    private OriginUpdate(BookEntity book, BookOrigin origin, OnlineBookSource source,
                         OnlineBookClient client, List<OnlineChapterRef> catalog, List<OnlineChapterRef> extra) {
        this.book = book;
        this.origin = origin;
        this.source = source;
        this.client = client;
        this.catalog = catalog;
        this.count = extra.size();
        this.latest = extra.get(extra.size() - 1).title;
    }

    String latest() {
        return latest;
    }

    static void scan(Context context, OnlineDownloadCancelToken token, Set<Long> skip,
                     Consumer<OriginUpdate> found) throws Exception {
        AppDatabase db = AppDatabase.getInstance(context);
        List<BookEntity> books = db.bookDao().getOnlineBooks();
        if (books.isEmpty()) return;
        Map<String, OnlineBookSource> sources = new HashMap<>();
        for (OnlineBookSource source : new OnlineSourceRepository(context).loadEnabledSources()) {
            sources.put(source.id, source);
        }
        Map<String, OnlineBookClient> clients = new ConcurrentHashMap<>();
        OnlineWorkQueue.run(books.size(), 2, token, (index, child) -> {
            BookEntity book = books.get(index);
            if (skip.contains(book.id) || book.totalChapters <= 0
                    || book.originalFilePath == null || !new File(book.originalFilePath).isFile()
                    || OnlineDownloadState.isIncomplete(book)) return;
            try {
                BookOrigin origin = db.bookDao().getOrigin(book.id);
                if (origin == null) origin = recoverTxt(db.bookDao(), book, sources);
                if (origin == null) return;
                OnlineBookSource source = sources.get(origin.sourceId);
                if (source == null || !OnlineSourceRepository.matchesSourceUrl(origin.bookUrl, source.baseUrl)) return;
                OnlineBookClient client = clients.computeIfAbsent(source.id,
                        id -> new OnlineBookClient(context, OnlineHttpClient.forOrigin(source.baseUrl)));
                Document detail = client.previewDetail(source, origin.bookUrl, child);
                String title = OnlineChapterMatcher.title(client.detailTitle(source, detail));
                String author = OnlineChapterMatcher.author(client.detailAuthor(source, detail));
                String localAuthor = OnlineChapterMatcher.author(book.author);
                if (!title.isEmpty() && !title.equals(OnlineChapterMatcher.title(book.title))) return;
                if (!author.isEmpty() && !localAuthor.isEmpty() && !author.equals(localAuthor)) return;

                List<OnlineChapterRef> toc = client.parseToc(source, origin.bookUrl, detail, child);
                List<ChapterEntity> saved = db.chapterDao().getForBook(book.id);
                if (saved.size() != book.totalChapters) return;
                List<OnlineChapterRef> extra = OnlineChapterMatcher.additions(saved, toc);
                if (extra.isEmpty()) return;
                for (OnlineChapterRef chapter : extra) {
                    if (!OnlineSourceRepository.matchesSourceUrl(chapter.url, source.baseUrl)) return;
                }
                child.throwIfCancelled();
                found.accept(new OriginUpdate(book, origin, source, client, toc, extra));
            } catch (Exception unavailable) {
                // An unavailable source never causes a search elsewhere or stops other books.
                child.throwIfCancelled();
            }
        });
    }

    int apply(Context context, boolean remember) throws Exception {
        BookDao dao = AppDatabase.getInstance(context).bookDao();
        if (remember) {
            if (dao.setAutomatic(book.id, origin.sourceId, origin.bookUrl, true) != 1) return -1;
            origin.automatic = true;
        }
        int added = OnlineBookUpdates.append(context, client, book, source, origin.bookUrl, catalog,
                null, new OnlineDownloadCancelToken(), origin);
        if (added > 0) SyncRepository.requestAutomatic(context);
        return added;
    }

    // Previous online TXT exports include source= and url= in lines 3 and 4. A title alone
    // (including in a legacy EPUB) is not sufficient evidence of where a book came from.
    private static BookOrigin recoverTxt(BookDao dao, BookEntity book,
                                         Map<String, OnlineBookSource> sources) throws Exception {
        if (!"online-txt".equals(book.fileType)) return null;
        try (BufferedReader input = new BufferedReader(new InputStreamReader(
                new FileInputStream(book.originalFilePath), StandardCharsets.UTF_8))) {
            input.readLine();
            input.readLine();
            String name = input.readLine();
            String address = input.readLine();
            if (name == null || address == null || !address.startsWith("url=")) return null;
            String url = address.substring(4).trim();
            for (OnlineBookSource source : sources.values()) {
                if (!name.equals("source=" + source.name)) continue;
                // These are known domain migrations of the same source, not mirror sites.
                if ("xbiqugu".equals(source.id)) url = url.replaceFirst("^https?://(?:www\\.)?xbiqugu\\.la/", source.baseUrl);
                if ("tianxibook".equals(source.id)) url = url.replaceFirst("^https?://(?:www\\.)?tianxibook\\.com/", source.baseUrl);
                if ("sudugu".equals(source.id)) url = url.replaceFirst("^https?://(?:www\\.)?sudugu\\.org/", source.baseUrl);
                if (!OnlineSourceRepository.matchesSourceUrl(url, source.baseUrl)) return null;
                BookOrigin origin = new BookOrigin();
                origin.bookId = book.id;
                origin.sourceId = source.id;
                origin.bookUrl = url;
                dao.rememberOrigin(origin);
                return dao.getOrigin(book.id);
            }
        }
        return null;
    }
}
