package com.bookstore.migration.changes;

import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.BulkOperations;
import org.springframework.data.mongodb.core.BulkOperations.BulkMode;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.IndexDefinition;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.springframework.data.mongodb.core.aggregation.Aggregation.group;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.match;
import static org.springframework.data.mongodb.core.query.Criteria.where;

/**
 * Stops the same edition of a book from being stored twice: one book per title + author + release date,
 * with title and author compared ignoring case and surrounding spaces.
 * <ol>
 *   <li>Fills in {@code normalizedTitle} and {@code normalizedAuthor} on every existing book.</li>
 *   <li>Fails, listing them, if some books already share a title, author and release date. Rename, re-date or
 *       delete those books, then run the migration again: Mongock records this change unit only once it
 *       succeeds.</li>
 *   <li>Creates a unique index on {@code normalizedTitle} + {@code normalizedAuthor} + {@code releaseDate}.
 *       A book with no release date counts as having one shared "no date" value.</li>
 * </ol>
 * Works on raw documents rather than the API's {@code Book} entity so the migration stays valid if the domain
 * class changes. The normalization in {@link #normalize} must match {@code Book.normalize}.
 */
@ChangeUnit(id = "unique-book-edition", order = "004", author = "bookstore", transactional = false)
@Slf4j
public class V004_UniqueBookEditionChangeUnit {

    static final String BOOKS = "books";
    static final String INDEX_NAME = "normalizedTitle_normalizedAuthor_releaseDate";
    static final IndexDefinition INDEX = new CompoundIndexDefinition(new Document("normalizedTitle", 1)
            .append("normalizedAuthor", 1).append("releaseDate", 1))
            .named(INDEX_NAME).unique();
    private static final int BATCH_SIZE = 500;

    @Execution
    public void execution(MongoTemplate mongoTemplate) {
        int updated = backfillNormalizedFields(mongoTemplate);
        log.info("Set normalizedTitle and normalizedAuthor on {} books", updated);
        failOnDuplicates(mongoTemplate);
        mongoTemplate.indexOps(BOOKS).ensureIndex(INDEX);
    }

    /** Mongock calls this only if {@link #execution} throws. The backfilled fields are harmless and stay. */
    @RollbackExecution
    public void rollbackExecution(MongoTemplate mongoTemplate) {
        if (mongoTemplate.collectionExists(BOOKS) && mongoTemplate.indexOps(BOOKS).getIndexInfo()
                .stream().anyMatch(info -> info.getName().equals(INDEX_NAME))) {
            mongoTemplate.indexOps(BOOKS).dropIndex(INDEX_NAME);
        }
    }

    /** Same as {@code Book.normalize} in the API. */
    static String normalize(String text) {
        return text == null ? null : text.trim().toLowerCase(Locale.ROOT);
    }

    private int backfillNormalizedFields(MongoTemplate mongoTemplate) {
        Query allBooks = new Query();
        allBooks.fields().include("title", "author");
        int count = 0;
        BulkOperations batch = null;
        try (Stream<Document> books = mongoTemplate.stream(allBooks, Document.class, BOOKS)) {
            for (Document book : (Iterable<Document>) books::iterator) {
                if (batch == null) {
                    batch = mongoTemplate.bulkOps(BulkMode.UNORDERED, BOOKS);
                }
                batch.updateOne(Query.query(where("_id").is(book.get("_id"))), new Update()
                        .set("normalizedTitle", normalize(book.getString("title")))
                        .set("normalizedAuthor", normalize(book.getString("author"))));
                if (++count % BATCH_SIZE == 0) {
                    batch.execute();
                    batch = null;
                }
            }
        }
        if (batch != null) {
            batch.execute();
        }
        return count;
    }

    private void failOnDuplicates(MongoTemplate mongoTemplate) {
        Aggregation duplicates = Aggregation.newAggregation(
                group("normalizedTitle", "normalizedAuthor", "releaseDate").count().as("count").push("_id").as("ids"),
                match(where("count").gt(1)));
        List<Document> groups = mongoTemplate.aggregate(duplicates, BOOKS, Document.class).getMappedResults();
        if (groups.isEmpty()) {
            return;
        }
        String details = groups.stream()
                .map(group -> {
                    Document key = group.get("_id", Document.class);
                    return "'%s' by %s released on %s: %s".formatted(key.getString("normalizedTitle"),
                            key.getString("normalizedAuthor"), key.get("releaseDate"), group.get("ids"));
                })
                .collect(Collectors.joining("; "));
        throw new IllegalStateException(("%d editions are stored more than once, so the unique index can't be "
                + "created. Rename, re-date or delete the extra copies, then run the migration again. Book ids: %s")
                .formatted(groups.size(), details));
    }
}
