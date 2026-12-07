package com.bookstore.repository;

import com.bookstore.constants.MongoFields;
import com.bookstore.dto.CategoryDtos.CategoryUpdateRequest;
import com.bookstore.model.Category;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.util.Optional;

import static com.bookstore.util.PartialUpdate.field;
import static com.bookstore.util.PartialUpdate.setTextIfPresent;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

@Repository
public class CategoryRepository extends AbstractMongoRepository<Category> {

    public CategoryRepository(MongoTemplate mongoTemplate) {
        super(mongoTemplate, Category.class);
    }

    /**
     * PATCH a category: writes only the fields present in {@code request}. A new name also rewrites
     * {@code normalizedName}, which carries the case-insensitive unique index. A blank description removes it.
     *
     * @return the updated category; empty if there is no category with this id
     */
    public Optional<Category> updateCategory(ObjectId id, CategoryUpdateRequest request) {
        Update changes = new Update();
        setTextIfPresent(request.name(), name -> changes
                .set(MongoFields.NAME, name)
                .set(MongoFields.NORMALIZED_NAME, Category.normalize(name)));
        setTextIfPresent(request.description(), field(changes, MongoFields.DESCRIPTION));
        return updateFields(id, changes);
    }

    public Optional<Category> findByNormalizedName(String normalizedName) {
        return findOne(query(where("normalizedName").is(normalizedName)));
    }
}
