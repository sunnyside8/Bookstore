package com.bookstore.repository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import com.bookstore.constants.ErrorMessages;
import com.bookstore.constants.MongoFields;
import com.bookstore.exception.BadRequestException;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mapping.PropertyHandler;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.MongoPersistentEntity;
import org.springframework.data.mongodb.core.mapping.MongoPersistentProperty;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.support.PageableExecutionUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

/**
 * Common CRUD for repositories written directly against {@link MongoTemplate} instead of Spring Data
 * {@code MongoRepository} interfaces.
 * <p>
 * Why {@code MongoTemplate}: it leaves room for far more customisation than derived query methods do.
 * <ul>
 *   <li><b>Dynamic queries:</b> {@link Query}/{@code Criteria} build filters at runtime (see book search),
 *       with no long derived method names or {@code @Query} JSON strings.</li>
 *   <li><b>Atomic partial updates:</b> {@code Update} with {@code $inc}, {@code $set}, {@code $push},
 *       {@code $pull}, and conditional updates such as "decrement stock only if enough is left",
 *       instead of loading the document, changing it and saving it back.</li>
 *   <li><b>findAndModify / upsert</b> that return the old or new document in a single round trip.</li>
 *   <li><b>Projections:</b> fetch only the fields a use case needs ({@code query.fields().include(..)}).</li>
 *   <li><b>Aggregations:</b> {@code $lookup}, {@code $group}, {@code $facet} and so on for reports and
 *       joins, built with the typed {@code Aggregation} API.</li>
 *   <li><b>Bulk operations:</b> {@code bulkOps} batches many inserts, updates or deletes into one call.</li>
 *   <li><b>Per-query tuning:</b> collation (e.g. case-insensitive matching), index hints,
 *       {@code maxTime}, cursor batch size, and read preference or write concern per operation.</li>
 *   <li><b>Index and collection management:</b> {@code indexOps}, capped and time-series collections.</li>
 *   <li><b>One consistent style:</b> every query lives in plain code in one class, with no split between
 *       derived interfaces and {@code *Custom}/{@code *Impl} fragments.</li>
 * </ul>
 * {@code MongoTemplate.save} still honours {@code @Version} (optimistic locking) and the auditing
 * annotations ({@code @CreatedDate}, {@code @LastModifiedDate}), so the entities behave as before.
 */
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class AbstractMongoRepository<T> {

    protected final MongoTemplate mongoTemplate;
    private final Class<T> entityType;

    public Optional<T> findById(ObjectId id) {
        return Optional.ofNullable(mongoTemplate.findById(id, entityType));
    }

    public List<T> findAllById(Collection<ObjectId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return mongoTemplate.find(query(where("_id").in(ids)), entityType);
    }

    public List<T> findAll(Sort sort) {
        return mongoTemplate.find(new Query().with(sort), entityType);
    }

    public Page<T> findAll(Pageable pageable) {
        return page(new Query(), pageable);
    }

    /** Inserts or updates; throws {@code OptimisticLockingFailureException} on a stale {@code @Version}. */
    public T save(T entity) {
        return mongoTemplate.save(entity);
    }

    /**
     * Writes only the fields in {@code changes} ({@code $set}/{@code $unset}) in one atomic {@code findAndModify}
     * and returns the updated document; empty if no document has this id. Used by each repository's partial-update
     * method, e.g. {@code BookRepository.updateBook}.
     * <p>
     * Also increments {@code version} and sets {@code updatedAt}, because auditing annotations don't run for
     * {@code $set}. With no changes, nothing is written and the current document is returned.
     */
    protected Optional<T> updateFields(ObjectId id, Update changes) {
        if (changes.getUpdateObject().isEmpty()) {
            return findById(id);
        }
        changes.inc(MongoFields.VERSION, 1).currentDate(MongoFields.UPDATED_AT);
        return Optional.ofNullable(mongoTemplate.findAndModify(query(where(MongoFields.ID).is(id)), changes,
                FindAndModifyOptions.options().returnNew(true), entityType));
    }

    public void delete(T entity) {
        mongoTemplate.remove(entity);
    }

    protected Optional<T> findOne(Query query) {
        return Optional.ofNullable(mongoTemplate.findOne(query, entityType));
    }

    protected boolean exists(Query query) {
        return mongoTemplate.exists(query, entityType);
    }

    /**
     * Runs {@code query} for one page; the count query only runs when the total can't be inferred.
     * A sort on a field the entity doesn't have is a 400 instead of being silently ignored.
     */
    protected Page<T> page(Query query, Pageable pageable) {
        requireSortableProperties(pageable.getSort());
        Query countQuery = Query.of(query);
        List<T> content = mongoTemplate.find(Query.of(query).with(pageable), entityType);
        return PageableExecutionUtils.getPage(content, pageable, () -> mongoTemplate.count(countQuery, entityType));
    }

    private void requireSortableProperties(Sort sort) {
        if (sort.isUnsorted()) {
            return;
        }
        MongoPersistentEntity<?> entity = mongoTemplate.getConverter().getMappingContext()
                .getRequiredPersistentEntity(entityType);
        for (Sort.Order order : sort) {
            if (entity.getPersistentProperty(order.getProperty()) == null) {
                List<String> sortable = new ArrayList<>();
                entity.doWithProperties((PropertyHandler<MongoPersistentProperty>) property -> sortable.add(property.getName()));
                sortable.sort(null);
                throw new BadRequestException(String.format(ErrorMessages.UNKNOWN_SORT_PROPERTY,
                        order.getProperty(), String.join(", ", sortable)));
            }
        }
    }
}
