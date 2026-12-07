package com.bookstore.repository;

import com.bookstore.constants.MongoFields;
import com.bookstore.dto.BookDtos.BookUpdateRequest;
import com.bookstore.dto.BookSearchCriteria;
import com.bookstore.model.Book;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import static com.bookstore.util.PartialUpdate.field;
import static com.bookstore.util.PartialUpdate.setIfPresent;
import static com.bookstore.util.PartialUpdate.setTextIfPresent;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

@Repository
public class BookRepository extends AbstractMongoRepository<Book> {

    public BookRepository(MongoTemplate mongoTemplate) {
        super(mongoTemplate, Book.class);
    }

    /**
     * PATCH a book: writes only the fields present in {@code request}; the rest of the document is untouched.
     * A new title or author also rewrites {@code normalizedTitle} or {@code normalizedAuthor}, which carry the
     * unique title + author + release date index. A blank description or cover URL removes that field. {@code categoryId} must already be checked to exist.
     *
     * @return the updated book; empty if there is no book with this id
     */
    public Optional<Book> updateBook(ObjectId id, BookUpdateRequest request) {
        Update changes = new Update();
        setTextIfPresent(request.title(), title -> changes
                .set(MongoFields.TITLE, title)
                .set(MongoFields.NORMALIZED_TITLE, Book.normalize(title)));
        setTextIfPresent(request.author(), author -> changes
                .set(MongoFields.AUTHOR, author)
                .set(MongoFields.NORMALIZED_AUTHOR, Book.normalize(author)));
        setTextIfPresent(request.description(), field(changes, MongoFields.DESCRIPTION));
        setIfPresent(request.releaseDate(), field(changes, MongoFields.RELEASE_DATE));
        // Decimal128, as Book stores price (see @Field on Book.price)
        setIfPresent(request.price(), price -> changes.set(MongoFields.PRICE, new Decimal128(price)));
        setIfPresent(request.stock(), field(changes, MongoFields.STOCK));
        setIfPresent(request.categoryId(), field(changes, MongoFields.CATEGORY_ID));
        setTextIfPresent(request.coverImageUrl(), field(changes, MongoFields.COVER_IMAGE_URL));
        return updateFields(id, changes);
    }

    /** Title and author are in the {@link Book#normalize} form. A {@code null} release date matches books without one. */
    public Optional<Book> findEdition(String normalizedTitle, String normalizedAuthor, LocalDate releaseDate) {
        return findOne(query(where(MongoFields.NORMALIZED_TITLE).is(normalizedTitle)
                .and(MongoFields.NORMALIZED_AUTHOR).is(normalizedAuthor)
                .and(MongoFields.RELEASE_DATE).is(releaseDate)));
    }

    public boolean existsByCategoryId(ObjectId categoryId) {
        return exists(query(where("categoryId").is(categoryId)));
    }

    public Page<Book> search(BookSearchCriteria criteria, Pageable pageable) {
        // Each supplier yields its condition only when the matching search parameter is set.
        List<Supplier<Optional<Criteria>>> filters = List.of(
                // free text matched against title OR author
                () -> Optional.ofNullable(criteria.keyword())
                        .filter(StringUtils::hasText)
                        .map(BookRepository::containsIgnoreCase)
                        .map(pattern -> new Criteria().orOperator(
                                where("title").regex(pattern),
                                where("author").regex(pattern))),
                () -> Optional.ofNullable(criteria.title())
                        .filter(StringUtils::hasText)
                        .map(title -> where("title").regex(containsIgnoreCase(title))),
                () -> Optional.ofNullable(criteria.author())
                        .filter(StringUtils::hasText)
                        .map(author -> where("author").regex(containsIgnoreCase(author))),
                () -> Optional.ofNullable(criteria.categoryIds())
                        .filter(ids -> !ids.isEmpty())
                        .map(ids -> where("categoryId").in(ids)),
                () -> {
                    if (criteria.minPrice() == null && criteria.maxPrice() == null) {
                        return Optional.empty();
                    }
                    Criteria priceRange = where("price");
                    if (criteria.minPrice() != null) priceRange = priceRange.gte(new Decimal128(criteria.minPrice()));
                    if (criteria.maxPrice() != null) priceRange = priceRange.lte(new Decimal128(criteria.maxPrice()));
                    return Optional.of(priceRange);
                },
                // true: only books with copies left; false: only sold-out books
                () -> Optional.ofNullable(criteria.inStock())
                        .map(inStock -> inStock ? where("stock").gt(0) : where("stock").lte(0)));

        List<Criteria> applied = filters.stream()
                .map(Supplier::get)
                .flatMap(Optional::stream)
                .toList();

        Query query = new Query();
        if (!applied.isEmpty()) {
            query.addCriteria(new Criteria().andOperator(applied));
        }
        return page(query, pageable);
    }

    /**
     * Atomically decrements stock only if enough is available.
     * @return true if the stock was decremented, false if the book is missing or has insufficient stock
     */
    public boolean decrementStock(ObjectId bookId, int quantity) {
        Query query = query(where("_id").is(bookId).and("stock").gte(quantity));
        // Bump version too, so a concurrent admin edit based on a stale read fails with an optimistic-lock error
        Update update = new Update().inc("stock", -quantity).inc("version", 1);
        return mongoTemplate.updateFirst(query, update, Book.class).getModifiedCount() == 1;
    }

    /** Atomically increments stock (used for compensation and cancellations). No-op if the book was deleted. */
    public void incrementStock(ObjectId bookId, int quantity) {
        mongoTemplate.updateFirst(query(where("_id").is(bookId)),
                new Update().inc("stock", quantity).inc("version", 1), Book.class);
    }

    private static Pattern containsIgnoreCase(String text) {
        return Pattern.compile(Pattern.quote(text.trim()), Pattern.CASE_INSENSITIVE);
    }
}
