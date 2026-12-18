package com.wjnocal.novelreader.ui;

import com.wjnocal.novelreader.ShelfArt;
import com.wjnocal.novelreader.Ink;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.wjnocal.novelreader.R;
import com.wjnocal.novelreader.data.BookEntity;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class BooksAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    public static final int DISPLAY_GRID = 0;
    public static final int DISPLAY_LIST = 1;
    private static final int TYPE_BOOK_GRID = 0;
    private static final int TYPE_BOOK_LIST = 1;
    private static final int TYPE_FOLDER_LIST = 2;
    private static final int TYPE_ADD_BOOK = 3;
    private static final int TYPE_FOLDER_GRID = 4;

    private static final LruCache<String, Bitmap> COVER_CACHE = new LruCache<String, Bitmap>(8 << 20) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };

    public interface Listener {
        void onBookClick(BookEntity book);

        void onBookLongClick(BookEntity book, View anchor);

        void onFolderClick(String folderName);

        void onFolderLongClick(String folderName, View anchor);

        void onAddToFolderClick(String folderName);
    }

    public static class FolderItem {
        public final String name;
        public final List<BookEntity> books;
        public final long pinnedAt;
        public final long updatedAt;

        public FolderItem(String name, List<BookEntity> books, long pinnedAt, long updatedAt) {
            this.name = name;
            this.books = books;
            this.pinnedAt = pinnedAt;
            this.updatedAt = updatedAt;
        }
    }

    public static class AddBookItem {
        public final String folderName;

        public AddBookItem(String folderName) {
            this.folderName = folderName;
        }
    }

    private final Listener listener;
    private final List<Object> items = new ArrayList<>();
    private final Set<Long> selectedBookIds = new HashSet<>();
    private boolean selectionMode;
    private int displayMode = DISPLAY_GRID;
    private long highlightedBookId = -1L;
    private boolean highlightOn;

    public BooksAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submitBooks(List<BookEntity> books) {
        items.clear();
        items.addAll(books);
        selectedBookIds.retainAll(getBookIds(books));
        notifyDataSetChanged();
    }

    public void submitShelfItems(List<Object> newItems) {
        items.clear();
        items.addAll(newItems);
        selectedBookIds.retainAll(getVisibleBookIds(newItems));
        notifyDataSetChanged();
    }

    public void setDisplayMode(int displayMode) {
        this.displayMode = displayMode;
        notifyDataSetChanged();
    }

    public void setSelectionMode(boolean selectionMode) {
        this.selectionMode = selectionMode;
        if (!selectionMode) {
            selectedBookIds.clear();
        }
        notifyDataSetChanged();
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public void setBookSelected(BookEntity book, boolean selected) {
        if (selected) {
            selectedBookIds.add(book.id);
        } else {
            selectedBookIds.remove(book.id);
        }
        notifyDataSetChanged();
    }

    public void toggleBookSelected(BookEntity book) {
        if (selectedBookIds.contains(book.id)) {
            selectedBookIds.remove(book.id);
        } else {
            selectedBookIds.add(book.id);
        }
        notifyDataSetChanged();
    }

    public int getSelectedCount() {
        return selectedBookIds.size();
    }

    public List<BookEntity> getSelectedBooks() {
        List<BookEntity> selectedBooks = new ArrayList<>();
        for (Object item : items) {
            if (item instanceof BookEntity) {
                BookEntity book = (BookEntity) item;
                if (selectedBookIds.contains(book.id)) {
                    selectedBooks.add(book);
                }
            }
        }
        return selectedBooks;
    }

    public int findPositionById(long bookId) {
        for (int i = 0; i < items.size(); i++) {
            Object item = items.get(i);
            if (item instanceof BookEntity && ((BookEntity) item).id == bookId) {
                return i;
            }
        }
        return RecyclerView.NO_POSITION;
    }

    public boolean isFolderPosition(int position) {
        return position >= 0 && position < items.size() && items.get(position) instanceof FolderItem;
    }

    public void setHighlight(long bookId, boolean highlightOn) {
        highlightedBookId = bookId;
        this.highlightOn = highlightOn;
        notifyDataSetChanged();
    }

    public void clearHighlight() {
        highlightedBookId = -1L;
        highlightOn = false;
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        Object item = items.get(position);
        if (item instanceof FolderItem) {
            return displayMode == DISPLAY_LIST ? TYPE_FOLDER_LIST : TYPE_FOLDER_GRID;
        }
        if (item instanceof AddBookItem) {
            return TYPE_ADD_BOOK;
        }
        return displayMode == DISPLAY_LIST ? TYPE_BOOK_LIST : TYPE_BOOK_GRID;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_FOLDER_GRID) {
            View view = inflater.inflate(R.layout.item_folder_grid, parent, false);
            return new FolderGridViewHolder(view);
        }
        if (viewType == TYPE_FOLDER_LIST) {
            View view = inflater.inflate(R.layout.item_folder, parent, false);
            return new FolderViewHolder(view);
        }
        if (viewType == TYPE_ADD_BOOK) {
            View view = inflater.inflate(R.layout.item_add_book, parent, false);
            return new AddBookViewHolder(view);
        }
        int layoutRes = viewType == TYPE_BOOK_LIST ? R.layout.item_book_list : R.layout.item_book;
        View view = inflater.inflate(layoutRes, parent, false);
        return new BookViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object item = items.get(position);
        if (item instanceof FolderItem) {
            if (holder instanceof FolderGridViewHolder) {
                bindFolderGrid((FolderGridViewHolder) holder, (FolderItem) item);
            } else {
                bindFolder((FolderViewHolder) holder, (FolderItem) item);
            }
        } else if (item instanceof AddBookItem) {
            bindAddBook((AddBookViewHolder) holder, (AddBookItem) item);
        } else {
            bindBook((BookViewHolder) holder, (BookEntity) item);
        }
    }

    private void bindFolderGrid(FolderGridViewHolder holder, FolderItem folder) {
        holder.title.setText(folder.name);
        holder.count.setText(folder.books.size() + "本");
        holder.pinnedIndicator.setVisibility(folder.pinnedAt > 0 ? View.VISIBLE : View.GONE);
        holder.card.setCardBackgroundColor(0x00000000);
        holder.card.setStrokeColor(0x80FFFFFF);
        holder.card.setStrokeWidth(1);
        holder.coverBox.setBackground(ShelfArt.folderBack(holder.itemView.getContext()));
        holder.coverBox.setClipToOutline(true);
        holder.pocketFlap.setBackground(ShelfArt.folderPocket(holder.itemView.getContext()));

        bindFolderStackSlot(holder.stackFront, holder.stackFrontImage, holder.stackFrontTitle, folder.books, 0, 6);
        bindFolderStackSlot(holder.stackMid, holder.stackMidImage, null, folder.books, 1, 5);
        bindFolderStackSlot(holder.stackBack, holder.stackBackImage, null, folder.books, 2, 5);

        holder.itemView.setOnClickListener(v -> listener.onFolderClick(folder.name));
        holder.itemView.setOnLongClickListener(v -> {
            listener.onFolderLongClick(folder.name, holder.itemView);
            return true;
        });
        if (holder.moreButton != null) {
            holder.moreButton.setOnClickListener(v -> listener.onFolderLongClick(folder.name, holder.itemView));
        }
    }

    private void bindFolder(FolderViewHolder holder, FolderItem folder) {
        holder.title.setText(folder.name);
        holder.count.setText(folder.books.size() + "本");
        String rel = formatRelativeTime(folder.updatedAt);
        String summary = folderSummary(folder.books);
        holder.summary.setText(rel.isEmpty() ? summary : (rel + " · " + summary));
        holder.pinnedIndicator.setVisibility(folder.pinnedAt > 0 ? View.VISIBLE : View.GONE);
        holder.card.setCardBackgroundColor(0x00000000);
        holder.card.setStrokeWidth(0);
        holder.coverBox.setBackground(ShelfArt.folderBack(holder.itemView.getContext(), 6f));
        holder.coverBox.setClipToOutline(true);
        holder.pocketFlap.setBackground(ShelfArt.folderPocket(holder.itemView.getContext(), false));

        bindFolderStackSlot(holder.stackFront, holder.stackFrontImage, holder.stackFrontTitle, folder.books, 0, 4);
        bindFolderStackSlot(holder.stackMid, holder.stackMidImage, null, folder.books, 1, 4);
        bindFolderStackSlot(holder.stackBack, holder.stackBackImage, null, folder.books, 2, 4);

        holder.itemView.setOnClickListener(v -> listener.onFolderClick(folder.name));
        holder.itemView.setOnLongClickListener(v -> {
            listener.onFolderLongClick(folder.name, holder.itemView);
            return true;
        });
        if (holder.moreButton != null) {
            holder.moreButton.setBackground(ShelfArt.moreDots(holder.itemView.getContext()));
            holder.moreButton.setOnClickListener(v -> listener.onFolderLongClick(folder.name, holder.itemView));
        }
    }

    private void bindAddBook(AddBookViewHolder holder, AddBookItem item) {
        boolean isList = displayMode == DISPLAY_LIST;
        holder.card.setCardBackgroundColor(Ink.SOFT);
        holder.card.setStrokeColor(0x80FFFFFF);
        holder.card.setStrokeWidth(1);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) holder.card.getLayoutParams();
        if (lp != null) {
            int side = Ink.dp(holder.itemView.getContext(), 6);
            int bottom = Ink.dp(holder.itemView.getContext(), isList ? 12 : 17);
            lp.setMarginStart(side);
            lp.setMarginEnd(side);
            lp.bottomMargin = bottom;
            holder.card.setLayoutParams(lp);
        }
        if (holder.box != null) {
            ViewGroup.LayoutParams boxLp = holder.box.getLayoutParams();
            boxLp.height = Ink.dp(holder.itemView.getContext(), isList ? 76 : 142);
            holder.box.setLayoutParams(boxLp);
        }
        if (holder.plus != null) {
            holder.plus.setTextColor(Ink.MUTED);
        }
        holder.itemView.setOnClickListener(v -> listener.onAddToFolderClick(item.folderName));
        holder.itemView.setOnLongClickListener(v -> true);
    }

    private void bindBook(BookViewHolder holder, BookEntity book) {
        holder.title.setText(book.title);
        int chapterNumber = book.totalChapters == 0 ? 0 : Math.min(book.currentChapterIndex + 1, book.totalChapters);
        int progressPercent = book.totalChapters == 0 ? 0 : Math.min(99, Math.round(Math.max(0, chapterNumber - 1) * 100f / book.totalChapters));
        boolean missing = isFileMissing(book);
        holder.statusBadge.setText(missing ? "缺失" : (book.finishedAt > 0 ? "已读" : "在读"));
        holder.statusBadge.setBackgroundColor(missing ? 0xDD777777 : Ink.FILL);
        holder.statusBadge.setVisibility(missing ? View.VISIBLE : View.GONE);
        boolean isList = displayMode == DISPLAY_LIST;
        if (isList) {
            bindBookCover(holder, book, true);
            holder.meta.setText(buildListMeta(book, chapterNumber, progressPercent));
            holder.progress.setText(buildListDescription(book, chapterNumber));
            if (holder.moreButton != null) {
                holder.moreButton.setBackground(ShelfArt.moreDots(holder.itemView.getContext()));
                holder.moreButton.setVisibility(selectionMode ? View.INVISIBLE : View.VISIBLE);
                holder.moreButton.setOnClickListener(v -> {
                    if (selectionMode) {
                        listener.onBookClick(book);
                    } else {
                        listener.onBookLongClick(book, holder.itemView);
                    }
                });
            }
        } else {
            bindBookCover(holder, book, false);
            holder.meta.setText("");
            holder.progress.setText(book.finishedAt > 0 ? "已读完" : "已读 " + progressPercent + "%");
        }
        boolean selected = selectedBookIds.contains(book.id);
        boolean highlighted = highlightedBookId == book.id && highlightOn;
        holder.pinnedIndicator.setVisibility(book.pinnedAt > 0 ? View.VISIBLE : View.GONE);
        holder.card.setCardBackgroundColor(highlighted ? 0xE0D6C8BF : (selected ? Ink.SOFT : 0x00000000));
        if (isList) {
            holder.card.setStrokeColor(highlighted ? 0xFF111111 : (selected ? Ink.ACCENT : 0x00000000));
            holder.card.setStrokeWidth(highlighted ? 5 : (selected ? 3 : 0));
        } else {
            holder.card.setStrokeColor(highlighted ? 0xFF111111 : (selected ? Ink.ACCENT : 0x80FFFFFF));
            holder.card.setStrokeWidth(highlighted ? 5 : (selected ? 4 : 1));
        }
        holder.itemView.setOnClickListener(v -> listener.onBookClick(book));
        holder.itemView.setOnLongClickListener(v -> {
            listener.onBookLongClick(book, holder.itemView);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static Set<Long> getVisibleBookIds(List<Object> items) {
        Set<Long> ids = new HashSet<>();
        for (Object item : items) {
            if (item instanceof BookEntity) {
                ids.add(((BookEntity) item).id);
            }
        }
        return ids;
    }

    private static Set<Long> getBookIds(List<BookEntity> books) {
        Set<Long> ids = new HashSet<>();
        for (BookEntity book : books) {
            ids.add(book.id);
        }
        return ids;
    }

    private static String folderSummary(List<BookEntity> books) {
        if (books.isEmpty()) {
            return "暂无书籍";
        }
        StringBuilder builder = new StringBuilder();
        int count = Math.min(3, books.size());
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                builder.append("、");
            }
            builder.append(books.get(i).title);
        }
        if (books.size() > count) {
            builder.append("等");
        }
        return builder.toString();
    }

    private static String shortFolderName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "分组";
        }
        String clean = name.trim();
        return clean.length() <= 3 ? clean : clean.substring(0, 3);
    }

    private static Bitmap decodeCoverBitmap(File coverFile, int maxPx) {
        if (coverFile == null || !coverFile.exists()) {
            return null;
        }
        String key = coverFile.getAbsolutePath() + ":" + coverFile.lastModified() + ":" + maxPx;
        Bitmap cached = COVER_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(coverFile.getAbsolutePath(), options);
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > maxPx) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        Bitmap decoded = BitmapFactory.decodeFile(coverFile.getAbsolutePath(), options);
        if (decoded != null) {
            COVER_CACHE.put(key, decoded);
        }
        return decoded;
    }

    private static String buildListMeta(BookEntity book, int chapterNumber, int progressPercent) {
        String author = book.author == null ? "" : book.author.trim();
        String progressPart;
        if (book.finishedAt > 0) {
            progressPart = "已读完";
        } else if (book.totalChapters > 0) {
            boolean untouched = book.currentChapterIndex == 0 && book.scrollY == 0 && book.currentPageIndex == 0;
            if (untouched) {
                progressPart = book.totalChapters + "章未读";
            } else {
                int unread = Math.max(0, book.totalChapters - chapterNumber);
                progressPart = unread > 0
                        ? (unread + "章未读 · 已读" + progressPercent + "%")
                        : ("已读 " + progressPercent + "%");
            }
        } else {
            progressPart = safeUpper(book.fileType);
        }
        return author.isEmpty() ? progressPart : (author + " · " + progressPart);
    }

    private static String buildListDescription(BookEntity book, int chapterNumber) {
        String desc = cleanDescription(book.description);
        if (!desc.isEmpty()) {
            return desc;
        }
        String rel = formatRelativeTime(book.updatedAt);
        String progressInfo;
        if (book.totalChapters > 0) {
            boolean untouched = book.currentChapterIndex == 0 && book.scrollY == 0 && book.currentPageIndex == 0;
            progressInfo = untouched
                    ? ("共 " + book.totalChapters + " 章")
                    : ("读至第 " + chapterNumber + "/" + book.totalChapters + " 章");
        } else {
            String type = safeUpper(book.fileType);
            progressInfo = type.isEmpty() ? "本地书籍" : (type + " 书籍");
        }
        return rel.isEmpty() ? progressInfo : (rel + " · " + progressInfo);
    }

    private static String cleanDescription(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        return raw.replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String formatRelativeTime(long timestamp) {
        if (timestamp <= 0L) {
            return "";
        }
        long diff = Math.max(0L, System.currentTimeMillis() - timestamp);
        long minutes = diff / 60_000L;
        if (minutes < 1L) {
            return "刚刚";
        }
        if (minutes < 60L) {
            return minutes + "分钟前";
        }
        long hours = minutes / 60L;
        if (hours < 24L) {
            return hours + "小时前";
        }
        long days = hours / 24L;
        if (days < 30L) {
            return days + "天前";
        }
        long months = days / 30L;
        if (months < 12L) {
            return months + "个月前";
        }
        return (days / 365L) + "年前";
    }

    private static void bindBookCover(BookViewHolder holder, BookEntity book, boolean compact) {
        View coverBox = holder.itemView.findViewById(R.id.bookCover);
        if (coverBox != null) {
            ShelfArt.round(coverBox, compact ? 6 : 8);
        }
        File coverFile = book.coverPath == null || book.coverPath.trim().isEmpty() ? null : new File(book.coverPath);
        Bitmap bitmap = decodeCoverBitmap(coverFile, compact ? 512 : 768);
        if (bitmap != null && holder.coverImage != null) {
            holder.coverImage.setImageBitmap(bitmap);
            holder.coverImage.setVisibility(View.VISIBLE);
            holder.coverTitle.setText("");
        } else {
            if (holder.coverImage != null) {
                holder.coverImage.setImageBitmap(ShelfArt.jacket(holder.itemView.getContext(), book.title));
                holder.coverImage.setVisibility(View.VISIBLE);
                holder.coverTitle.setTextColor("记承天寺夜游".equals(book.title) ? Ink.WHITE : 0xff202027);
                if (compact) {
                    Ink.pad(holder.coverTitle, 4, 7, 4, 0);
                } else {
                    Ink.pad(holder.coverTitle, 6, 12, 6, 0);
                }
            }
            holder.coverTitle.setText(buildCoverTitle(book.title));
        }
    }

    private static void bindFolderStackSlot(
            View slot,
            ImageView image,
            TextView titleView,
            List<BookEntity> books,
            int index,
            int radiusDp
    ) {
        if (slot == null || image == null) {
            return;
        }
        if (books == null || index >= books.size()) {
            slot.setVisibility(View.GONE);
            image.setImageDrawable(null);
            if (titleView != null) {
                titleView.setText("");
            }
            return;
        }
        BookEntity book = books.get(index);
        slot.setVisibility(View.VISIBLE);
        slot.setBackground(Ink.shape(slot.getContext(), 0xFFF7F4EC, radiusDp));
        slot.setClipToOutline(true);
        File coverFile = book.coverPath == null || book.coverPath.trim().isEmpty() ? null : new File(book.coverPath);
        Bitmap bitmap = decodeCoverBitmap(coverFile, 512);
        if (bitmap != null) {
            image.setImageBitmap(bitmap);
            if (titleView != null) {
                titleView.setText("");
            }
        } else {
            image.setImageBitmap(ShelfArt.jacket(slot.getContext(), book.title));
            if (titleView != null) {
                titleView.setTextColor("记承天寺夜游".equals(book.title) ? Ink.WHITE : 0xff202027);
                titleView.setText(buildCoverTitle(book.title));
            }
        }
    }

    private static boolean isFileMissing(BookEntity book) {
        if (book.storageDirPath == null || book.storageDirPath.trim().isEmpty()) {
            return false;
        }
        return !new File(book.storageDirPath).exists();
    }

    private static String buildCoverTitle(String title) {
        String clean = title == null ? "未命名" : title.trim();
        if (clean.isEmpty()) {
            clean = "未命名";
        }
        return clean.length() <= 18 ? clean : clean.substring(0, 18);
    }

    private static String safeUpper(String value) {
        return value == null ? "" : value.toUpperCase(Locale.US);
    }

    static class BookViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final TextView coverTitle;
        final TextView title;
        final TextView meta;
        final TextView progress;
        final View pinnedIndicator;
        final ImageView coverImage;
        final TextView statusBadge;
        final View moreButton;

        BookViewHolder(@NonNull View itemView) {
            super(itemView);
            card = (MaterialCardView) itemView;
            coverTitle = itemView.findViewById(R.id.bookCoverTitle);
            title = itemView.findViewById(R.id.bookTitle);
            meta = itemView.findViewById(R.id.bookMeta);
            progress = itemView.findViewById(R.id.bookProgress);
            pinnedIndicator = itemView.findViewById(R.id.pinnedIndicator);
            coverImage = itemView.findViewById(R.id.bookCoverImage);
            statusBadge = itemView.findViewById(R.id.bookStatusBadge);
            moreButton = itemView.findViewById(R.id.bookMore);
        }
    }

    static class FolderViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final View coverBox;
        final View pocketFlap;
        final View moreButton;
        final View stackFront;
        final ImageView stackFrontImage;
        final TextView stackFrontTitle;
        final View stackMid;
        final ImageView stackMidImage;
        final View stackBack;
        final ImageView stackBackImage;
        final TextView title;
        final TextView count;
        final TextView summary;
        final ImageView pinnedIndicator;

        FolderViewHolder(@NonNull View itemView) {
            super(itemView);
            card = (MaterialCardView) itemView;
            coverBox = itemView.findViewById(R.id.folderCoverBox);
            pocketFlap = itemView.findViewById(R.id.folderPocketFlap);
            moreButton = itemView.findViewById(R.id.folderMore);
            stackFront = itemView.findViewById(R.id.folderStackFront);
            stackFrontImage = itemView.findViewById(R.id.folderStackFrontImage);
            stackFrontTitle = itemView.findViewById(R.id.folderStackFrontTitle);
            stackMid = itemView.findViewById(R.id.folderStackMid);
            stackMidImage = itemView.findViewById(R.id.folderStackMidImage);
            stackBack = itemView.findViewById(R.id.folderStackBack);
            stackBackImage = itemView.findViewById(R.id.folderStackBackImage);
            title = itemView.findViewById(R.id.folderTitle);
            count = itemView.findViewById(R.id.folderCount);
            summary = itemView.findViewById(R.id.folderSummary);
            pinnedIndicator = itemView.findViewById(R.id.folderPinnedIndicator);
        }
    }

    static class FolderGridViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final View coverBox;
        final View pocketFlap;
        final View moreButton;
        final View stackFront;
        final ImageView stackFrontImage;
        final TextView stackFrontTitle;
        final View stackMid;
        final ImageView stackMidImage;
        final View stackBack;
        final ImageView stackBackImage;
        final TextView title;
        final TextView count;
        final ImageView pinnedIndicator;

        FolderGridViewHolder(@NonNull View itemView) {
            super(itemView);
            card = (MaterialCardView) itemView;
            coverBox = itemView.findViewById(R.id.folderCoverBox);
            pocketFlap = itemView.findViewById(R.id.folderPocketFlap);
            moreButton = itemView.findViewById(R.id.folderMore);
            stackFront = itemView.findViewById(R.id.folderStackFront);
            stackFrontImage = itemView.findViewById(R.id.folderStackFrontImage);
            stackFrontTitle = itemView.findViewById(R.id.folderStackFrontTitle);
            stackMid = itemView.findViewById(R.id.folderStackMid);
            stackMidImage = itemView.findViewById(R.id.folderStackMidImage);
            stackBack = itemView.findViewById(R.id.folderStackBack);
            stackBackImage = itemView.findViewById(R.id.folderStackBackImage);
            title = itemView.findViewById(R.id.folderTitle);
            count = itemView.findViewById(R.id.folderCount);
            pinnedIndicator = itemView.findViewById(R.id.folderPinnedIndicator);
        }
    }

    static class AddBookViewHolder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final View box;
        final TextView plus;

        AddBookViewHolder(@NonNull View itemView) {
            super(itemView);
            card = (MaterialCardView) itemView;
            box = itemView.findViewById(R.id.addBookBox);
            plus = itemView.findViewById(R.id.addBookPlus);
        }
    }
}
