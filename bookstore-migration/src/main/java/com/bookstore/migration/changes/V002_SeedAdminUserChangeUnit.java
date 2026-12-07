package com.bookstore.migration.changes;

import com.bookstore.migration.config.AdminProperties;
import io.changock.migration.api.annotations.NonLockGuarded;
import io.changock.migration.api.annotations.NonLockGuardedType;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.StringUtils;

import java.util.Date;

/**
 * One-time seed of the initial ADMIN account. Self-registration only ever creates USER accounts,
 * so this is the only way to get the first admin.
 * <p>
 * Mongock records this change unit in {@code mongockChangeLog} and never runs it again on the same
 * database: changing {@code app.admin.*} afterwards has no effect. To change the admin's password
 * later, use {@code PATCH /api/users/me/password}.
 * <p>
 * Writes a raw document rather than the {@code User} entity so the migration stays valid if the
 * domain class changes. Field names must match what {@code User} reads. Runs after
 * {@link V001_CreateIndexesChangeUnit}, so the unique email index is already in place.
 */
@ChangeUnit(id = "seed-admin-user", order = "002", author = "bookstore", transactional = false)
@Slf4j
public class V002_SeedAdminUserChangeUnit {

    static final String USERS = "users";

    @Execution
    public void execution(MongoTemplate mongoTemplate,
            @NonLockGuarded(NonLockGuardedType.NONE) PasswordEncoder passwordEncoder,
            @NonLockGuarded(NonLockGuardedType.NONE) AdminProperties admin) {

        if (!StringUtils.hasText(admin.email()) || !StringUtils.hasText(admin.password())) {
            log.warn("app.admin.email/password not set: skipping admin seed. This migration will not run again; "
                    + "create an admin directly in the database if needed.");
            return;
        }

        String email = admin.email().trim().toLowerCase();
        if (mongoTemplate.exists(Query.query(Criteria.where("email").is(email)), USERS)) {
            log.info("User {} already exists: leaving it unchanged", email);
            return;
        }

        Date now = new Date();
        Document user = new Document()
                .append("email", email)
                .append("password", passwordEncoder.encode(admin.password()))
                .append("fullName", StringUtils.hasText(admin.fullName()) ? admin.fullName() : "Administrator")
                .append("role", "ADMIN")
                .append("version", 0L)
                .append("createdAt", now)
                .append("updatedAt", now);
        mongoTemplate.insert(user, USERS);
        log.info("Seeded admin account {}", email);
    }

    /**
     * Mongock calls this only if {@link #execution} throws. The insert is the last operation there, so a
     * failed execution has written nothing and there is nothing to undo. Deliberately does not delete by
     * email: that could remove an admin that existed before this migration.
     */
    @RollbackExecution
    public void rollbackExecution() {
        // no-op, see Javadoc
    }
}
