package com.bookstore.migration.changes;

import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.bson.Document;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexDefinition;

import java.util.List;
import java.util.Map;

/**
 * Creates every index the application relies on. This is the single source of truth for indexes;
 * entity {@code @Indexed} annotations and {@code auto-index-creation} are deliberately not used.
 * <p>
 * Single-field index names match what Spring Data's {@code @Indexed} would have generated (the field
 * name), so this also runs cleanly against a database that was started with auto-index creation on.
 * Creating an index that already exists with the same name and spec is a no-op.
 * <p>
 * Add new indexes in a new change unit rather than editing this one: Mongock won't re-run it.
 */
@ChangeUnit(id = "create-indexes", order = "001", author = "bookstore", transactional = false)
public class V001_CreateIndexesChangeUnit {

    static final Map<String, List<IndexDefinition>> INDEXES = Map.of(
            "users", List.of(
                    // login lookup + one account per email
                    new Index().on("email", Direction.ASC).unique().named("email")),
            "categories", List.of(
                    // case-insensitive unique category names
                    new Index().on("normalizedName", Direction.ASC).unique().named("normalizedName")),
            "books", List.of(
                    new Index().on("title", Direction.ASC).named("title"),
                    new Index().on("author", Direction.ASC).named("author"),
                    new Index().on("categoryId", Direction.ASC).named("categoryId"),
                    new Index().on("price", Direction.ASC).named("price")),
            "carts", List.of(
                    // one cart per user
                    new Index().on("userId", Direction.ASC).unique().named("userId")),
            "orders", List.of(
                    // a user's order history, newest first
                    new CompoundIndexDefinition(new Document("userId", 1).append("createdAt", -1))
                            .named("userId_createdAt"),
                    // admin list filtered by status, newest first
                    new CompoundIndexDefinition(new Document("status", 1).append("createdAt", -1))
                            .named("status_createdAt"),
                    // admin list, unfiltered
                    new Index().on("createdAt", Direction.DESC).named("createdAt")));

    @Execution
    public void execution(MongoTemplate mongoTemplate) {
        INDEXES.forEach((collection, indexes) ->
                indexes.forEach(index -> mongoTemplate.indexOps(collection).ensureIndex(index)));
    }

    @RollbackExecution
    public void rollbackExecution(MongoTemplate mongoTemplate) {
        INDEXES.forEach((collection, indexes) -> indexes.forEach(index -> {
            String name = (String) index.getIndexOptions().get("name");
            if (mongoTemplate.collectionExists(collection) && mongoTemplate.indexOps(collection).getIndexInfo()
                    .stream().anyMatch(info -> info.getName().equals(name))) {
                mongoTemplate.indexOps(collection).dropIndex(name);
            }
        }));
    }
}
