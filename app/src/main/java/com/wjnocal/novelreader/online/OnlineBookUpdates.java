package com.wjnocal.novelreader.online;

import android.content.Context;

import com.wjnocal.novelreader.data.AppDatabase;
import com.wjnocal.novelreader.data.BookEntity;
import com.wjnocal.novelreader.data.BookOrigin;
import com.wjnocal.novelreader.data.ChapterEntity;
import com.wjnocal.novelreader.online.OnlineBookClient.OnlineChapterRef;
import com.wjnocal.novelreader.sync.SyncRepository;

import org.jsoup.nodes.Document;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;

/** One shelf snapshot per search. Only matching titles require network requests. */
public final class OnlineBookUpdates {
    public static final int DIFFERENT_BOOK = -2;
    public static final int UNALIGNED = -1;

    private final Map<String, List<BookEntity>> shelf = new HashMap<>();
    private final Context context;
    private final OnlineBookClient client;

    public OnlineBookUpdates(Context context, OnlineBookClient client) {
        this.context = context.getApplicationContext();
        AppDatabase database = AppDatabase.getInstance(context);
        this.client = client;
        for (BookEntity book : database.bookDao().getAll()) {
            String title = OnlineChapterMatcher.title(book.title);
            if ("epub-comic".equals(book.fileType) || title.isEmpty() || OnlineChapterMatcher.author(book.author).isEmpty()
                    || book.totalChapters <= 0 || OnlineDownloadState.isIncomplete(book)) continue;
            shelf.computeIfAbsent(title, ignored -> new ArrayList<>()).add(book);
        }
    }

    public boolean mayMatch(OnlineBookResult result) {
        List<BookEntity> books = shelf.get(OnlineChapterMatcher.title(result.bookName));
        if (books == null) return false;
        String author = OnlineChapterMatcher.author(result.author);
        if (author.isEmpty()) return true; // Need the detail page before deciding.
        for (BookEntity book : books) {
            if (author.equals(OnlineChapterMatcher.author(book.author))) return true;
        }
        return false;
    }

    public int check(OnlineBookSource source, String title, String searchAuthor, String url,
                     OnlineDownloadCancelToken token) throws Exception {
        token.throwIfCancelled();
        Document detail = client.previewDetail(source, url, token);
        String detailTitle = client.detailTitle(source, detail);
        if (!detailTitle.isEmpty() && !OnlineChapterMatcher.title(title).equals(OnlineChapterMatcher.title(detailTitle))) {
            return DIFFERENT_BOOK;
        }
        String author = OnlineChapterMatcher.author(client.detailAuthor(source, detail));
        String listedAuthor = OnlineChapterMatcher.author(searchAuthor);
        if (author.isEmpty()) author = listedAuthor;
        else if (!listedAuthor.isEmpty() && !author.equals(listedAuthor)) return DIFFERENT_BOOK;
        if (author.isEmpty()) return DIFFERENT_BOOK;

        List<OnlineChapterRef> toc = null;
        int total = DIFFERENT_BOOK;
        for (BookEntity book : shelf.get(OnlineChapterMatcher.title(title))) {
            if (!OnlineChapterMatcher.matches(book.title, book.author, title, author)) continue;
            if (toc == null) toc = client.parseToc(source, url, detail, token);
            int added = append(context, client, book, source, url, toc, null, token);
            if (added >= 0) total = Math.max(0, total) + added;
            else if (total == DIFFERENT_BOOK) total = UNALIGNED;
        }
        if (total > 0) SyncRepository.requestAutomatic(context);
        return total;
    }

    // Sources can check their catalogs concurrently. Re-read the latest local tail before
    // downloading any bodies, so two sources reporting the same update cannot duplicate it.
    static int append(Context context, OnlineBookClient client, BookEntity expected,
                      OnlineBookSource source, String url, List<OnlineChapterRef> toc,
                      OnlineDownloadProgress progress, OnlineDownloadCancelToken token) throws Exception {
        return append(context, client, expected, source, url, toc, progress, token, null);
    }

    private static boolean stillBound(AppDatabase database, BookEntity book, BookOrigin expected) {
        if (expected == null) return true;
        BookOrigin current = database.bookDao().getOrigin(book.id);
        return ("online-txt".equals(book.fileType) || "online-epub".equals(book.fileType))
                && current != null && expected.sourceId.equals(current.sourceId)
                && expected.bookUrl.equals(current.bookUrl) && (!expected.automatic || current.automatic);
    }

    static synchronized int append(Context context, OnlineBookClient client, BookEntity expected,
                                   OnlineBookSource source, String url, List<OnlineChapterRef> toc,
                                   OnlineDownloadProgress progress, OnlineDownloadCancelToken token,
                                   BookOrigin origin) throws Exception {
        OnlineHttpClient.checkCancelled(token);
        AppDatabase database = AppDatabase.getInstance(context);
        BookEntity book = database.bookDao().getById(expected.id);
        if (book == null || "epub-comic".equals(book.fileType) || !stillBound(database, book, origin)
                || !java.util.Objects.equals(book.title, expected.title)
                || !java.util.Objects.equals(book.author, expected.author)
                || (origin == null && OnlineChapterMatcher.author(book.author).isEmpty())
                || (origin != null && (!source.id.equals(origin.sourceId) || !url.equals(origin.bookUrl)))
                || book.storageDirPath == null || book.originalFilePath == null
                || !new File(book.originalFilePath).isFile() || OnlineDownloadState.isIncomplete(book)) {
            throw new IllegalStateException("本地书籍信息已变化、原文件缺失或下载未完成");
        }
        List<ChapterEntity> saved = database.chapterDao().getForBook(book.id);
        if (saved.size() != book.totalChapters) throw new IllegalStateException("本地目录不完整：" + saved.size() + "/" + book.totalChapters);
        List<OnlineChapterRef> extra = OnlineChapterMatcher.additions(saved, toc);
        int count = extra.size();
        if (count == 0) return 0;
        List<File> contents = new ArrayList<>();
        List<OnlineChapterRef> combined = new ArrayList<>();
        for (ChapterEntity chapter : saved) {
            if (chapter.chapterIndex != contents.size() || chapter.contentPath == null
                    || !new File(chapter.contentPath).isFile()) {
                throw new IllegalStateException("本地章节文件或序号异常：" + chapter.title);
            }
            OnlineChapterRef ref = new OnlineChapterRef();
            ref.title = chapter.title;
            combined.add(ref);
            contents.add(new File(chapter.contentPath));
        }
        File folder = new File(book.storageDirPath, "update_" + UUID.randomUUID());
        if (!folder.mkdir()) throw new IOException("无法创建更新目录");
        boolean committed = false;
        try {
            File cacheRoot = new File(context.getCacheDir(), "online_chapters");
            OnlineChapterCache cache = new OnlineChapterCache(origin == null ? cacheRoot : new File(cacheRoot, "origin"));
            // Supply the full URL set for chapter pagination, but schedule only the new suffix.
            List<File> downloaded = client.downloadChapterContents(source, extra, folder, cache, progress,
                    token, 0, null, toc);
            List<ChapterEntity> added = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                ChapterEntity chapter = new ChapterEntity();
                chapter.bookId = book.id;
                chapter.chapterIndex = saved.size() + i;
                chapter.title = extra.get(i).title;
                chapter.contentPath = downloaded.get(i).getAbsolutePath();
                added.add(chapter);
            }
            combined.addAll(extra);
            contents.addAll(downloaded);
            OnlineBookClient.OnlineBookInfo info = new OnlineBookClient.OnlineBookInfo();
            info.title = book.title;
            info.author = book.author;
            boolean epub = "epub".equals(book.fileType) || "online-epub".equals(book.fileType);
            File export = new File(folder, epub ? "complete.epub" : "complete.txt");
            if (epub) client.writeEpub(export, info, combined, contents, token);
            else if ("online-txt".equals(book.fileType)) {
                client.appendTxt(new File(book.originalFilePath), export, downloaded, token);
            } else {
                client.writeTxt(export, info, source, url, combined, contents, token);
            }

            // All new files are private to this generation until this transaction succeeds.
            SyncRepository.publishBookUpdate(() -> database.runInTransaction(() -> {
                OnlineHttpClient.checkCancelled(token);
                BookEntity live = database.bookDao().getById(book.id);
                ChapterEntity last = database.chapterDao().getByIndex(book.id, saved.size() - 1);
                if (live == null || last == null || last.id != saved.get(saved.size() - 1).id
                        || !book.originalFilePath.equals(live.originalFilePath)
                        || !java.util.Objects.equals(book.title, live.title)
                        || !java.util.Objects.equals(book.author, live.author)
                        || !stillBound(database, live, origin)
                        || OnlineDownloadState.isIncomplete(live)) {
                    throw new CancellationException("书架内容已变化");
                }
                database.chapterDao().insertAll(added);
                if (database.bookDao().publishNewChapters(book.id, saved.size(), combined.size(),
                        export.getAbsolutePath(), System.currentTimeMillis()) != 1) {
                    throw new CancellationException("目录已变化");
                }
            }));
            committed = true;
            // Retain the imported original and all chapter files. Only discard a previous
            // generated export from our own update folder after the new one is published.
            File old = new File(book.originalFilePath);
            File parent = old.getParentFile();
            if (parent != null && new File(book.storageDirPath).equals(parent.getParentFile())
                    && parent.getName().startsWith("update_") && old.getName().equals(export.getName())) {
                old.delete();
            }
            return count;
        } finally {
            if (!committed) client.deleteRecursively(folder);
        }
    }
}
