package com.bookstore.repository;

import com.bookstore.constants.MongoFields;
import com.bookstore.dto.UserDtos.UpdateProfileRequest;
import com.bookstore.model.User;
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
public class UserRepository extends AbstractMongoRepository<User> {

    public UserRepository(MongoTemplate mongoTemplate) {
        super(mongoTemplate, User.class);
    }

    public Optional<User> findByEmail(String email) {
        return findOne(query(where("email").is(email)));
    }

    public boolean existsByEmail(String email) {
        return exists(query(where("email").is(email)));
    }

    /**
     * PATCH the profile fields only: name, phone and address present in {@code request} are written; the rest
     * of the user (email, password, role, ...) is never touched. A blank phone or address removes it.
     *
     * @return the updated user; empty if there is no user with this id
     */
    public Optional<User> updateProfile(ObjectId id, UpdateProfileRequest request) {
        Update changes = new Update();
        setTextIfPresent(request.fullName(), field(changes, MongoFields.FULL_NAME));
        setTextIfPresent(request.phone(), field(changes, MongoFields.PHONE));
        setTextIfPresent(request.address(), field(changes, MongoFields.ADDRESS));
        return updateFields(id, changes);
    }
}
