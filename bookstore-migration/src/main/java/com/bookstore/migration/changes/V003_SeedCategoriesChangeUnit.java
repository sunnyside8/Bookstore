package com.bookstore.migration.changes;

import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.Date;
import java.util.List;

/**
 * Pre-loads a starter set of common book categories, so a new store can add books straight away.
 * Admins manage categories afterwards through the API ({@code POST/PATCH/DELETE /api/categories}).
 * <p>
 * A category whose name already exists (ignoring case) is skipped, so this never duplicates or changes
 * one an admin created. Like every change unit it runs once per database: editing {@link #CATEGORIES}
 * later won't reach existing databases; add a new change unit instead.
 * <p>
 * Writes raw documents rather than the API's {@code Category} entity so the migration stays valid if the
 * domain class changes. Field names, and the lower-casing of {@code normalizedName}, must match what
 * {@code Category} uses. Runs after {@link V001_CreateIndexesChangeUnit}, so the unique
 * {@code normalizedName} index is already in place.
 */
@ChangeUnit(id = "seed-categories", order = "003", author = "bookstore", transactional = false)
@Slf4j
public class V003_SeedCategoriesChangeUnit {

    static final String CATEGORIES_COLLECTION = "categories";

    record SeedCategory(String name, String description) {
    }

    static final List<SeedCategory> CATEGORIES = List.of(
            new SeedCategory("Fiction", "Novels and short stories"),
            new SeedCategory("Science Fiction", "Space, time travel and other possible futures"),
            new SeedCategory("Fantasy", "Magic, myths and invented worlds"),
            new SeedCategory("Mystery & Thriller", "Crime, detectives and suspense"),
            new SeedCategory("Romance", "Love stories"),
            new SeedCategory("Biography", "Lives of real people, including memoirs"),
            new SeedCategory("History", "Past events, people and civilisations"),
            new SeedCategory("Science", "Popular science and nature"),
            new SeedCategory("Self-Help", "Personal development, health and wellbeing"),
            new SeedCategory("Children's Books", "Picture books and stories for young readers"));

    @Execution
    public void execution(MongoTemplate mongoTemplate) {
        Date now = new Date();
        int inserted = 0;
        for (SeedCategory category : CATEGORIES) {
            String normalizedName = category.name().trim().toLowerCase();
            if (mongoTemplate.exists(Query.query(Criteria.where("normalizedName").is(normalizedName)),
                    CATEGORIES_COLLECTION)) {
                log.info("Category '{}' already exists: leaving it unchanged", category.name());
                continue;
            }
            mongoTemplate.insert(new Document()
                    .append("name", category.name())
                    .append("normalizedName", normalizedName)
                    .append("description", category.description())
                    .append("version", 0L)
                    .append("createdAt", now)
                    .append("updatedAt", now), CATEGORIES_COLLECTION);
            inserted++;
        }
        log.info("Seeded {} of {} categories", inserted, CATEGORIES.size());
    }

    /**
     * Mongock calls this only if {@link #execution} throws. Deliberately deletes nothing: by then admins may
     * already use a seeded category, and the change unit is retried on the next run, where categories that
     * were inserted are simply skipped.
     */
    @RollbackExecution
    public void rollbackExecution() {
        // no-op, see Javadoc
    }
}
