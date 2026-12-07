package com.bookstore.constants;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Document field names used in queries, updates and sort defaults. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MongoFields {

    public static final String ID = "_id";
    public static final String VERSION = "version";
    public static final String CREATED_AT = "createdAt";
    public static final String UPDATED_AT = "updatedAt";

    public static final String EMAIL = "email";
    public static final String FULL_NAME = "fullName";
    public static final String PHONE = "phone";
    public static final String ADDRESS = "address";

    public static final String NAME = "name";
    public static final String NORMALIZED_NAME = "normalizedName";
    public static final String DESCRIPTION = "description";

    public static final String TITLE = "title";
    public static final String AUTHOR = "author";
    public static final String NORMALIZED_TITLE = "normalizedTitle";
    public static final String NORMALIZED_AUTHOR = "normalizedAuthor";
    public static final String RELEASE_DATE = "releaseDate";
    public static final String CATEGORY_ID = "categoryId";
    public static final String PRICE = "price";
    public static final String STOCK = "stock";
    public static final String COVER_IMAGE_URL = "coverImageUrl";

    public static final String USER_ID = "userId";
    public static final String STATUS = "status";
    public static final String ITEMS = "items";
    public static final String BOOK_ID = "bookId";
    public static final String ITEMS_BOOK_ID = ITEMS + "." + BOOK_ID;
}
