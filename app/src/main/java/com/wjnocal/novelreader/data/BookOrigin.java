package com.wjnocal.novelreader.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.PrimaryKey;

/** Local to this device. Neither a cross-source append nor a progress sync changes consent. */
@Entity(tableName = "book_origins", foreignKeys = @ForeignKey(
        entity = BookEntity.class, parentColumns = "id", childColumns = "bookId",
        onDelete = ForeignKey.CASCADE))
public class BookOrigin {
    @PrimaryKey public long bookId;
    @NonNull public String sourceId = "";
    @NonNull public String bookUrl = "";
    public boolean automatic;
}
