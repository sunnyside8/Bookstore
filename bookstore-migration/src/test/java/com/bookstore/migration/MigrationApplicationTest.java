package com.bookstore.migration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the migration application exactly as the pipeline does (start, migrate, stop), twice against
 * the same database, and checks the second run changes nothing. Skipped when Docker isn't available.
 */
@Testcontainers(disabledWithoutDocker = true)
class MigrationApplicationTest {

    @Container
    static MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @Test
    void appliesAllChangeUnitsOnce_andIsIdempotent() {
        String uri = mongo.getReplicaSetUrl("bookstore");

        try (ConfigurableApplicationContext first = run(uri)) {
            MongoTemplate database = first.getBean(MongoTemplate.class);

            assertThat(executed(database)).containsExactlyInAnyOrder("create-indexes", "seed-admin-user", "seed-categories",
                    "unique-book-edition");
            assertThat(database.count(Query.query(Criteria.where("role").is("ADMIN")), "users")).isEqualTo(1);
            assertThat(database.count(new Query(), "categories")).isEqualTo(10) /* V003 seeds 10 categories */;

            assertThat(indexNames(database, "users")).contains("email");
            assertThat(indexNames(database, "categories")).contains("normalizedName");
            assertThat(indexNames(database, "books")).contains("title", "author", "categoryId", "price",
                    "normalizedTitle_normalizedAuthor_releaseDate");
            assertThat(indexNames(database, "carts")).contains("userId");
            assertThat(indexNames(database, "orders")).contains("userId_createdAt", "status_createdAt", "createdAt");
            assertThat(database.indexOps("users").getIndexInfo().stream()
                    .filter(index -> index.getName().equals("email")).findFirst().orElseThrow().isUnique()).isTrue();
        }

        try (ConfigurableApplicationContext second = run(uri)) {
            MongoTemplate database = second.getBean(MongoTemplate.class);
            // still exactly one changelog entry per change unit and one admin
            assertThat(executed(database)).hasSize(4);
            assertThat(database.count(new Query(), "categories")).isEqualTo(10) /* V003 seeds 10 categories */;
            assertThat(database.count(Query.query(Criteria.where("role").is("ADMIN")), "users")).isEqualTo(1);
        }
    }

    private static ConfigurableApplicationContext run(String uri) {
        return SpringApplication.run(MigrationApplication.class,
                "--spring.data.mongodb.uri=" + uri,
                "--app.admin.email=admin@test.local",
                "--app.admin.password=AdminPass123");
    }

    private static List<String> executed(MongoTemplate database) {
        return database.find(Query.query(Criteria.where("author").is("bookstore").and("state").is("EXECUTED")),
                        org.bson.Document.class, "mongockChangeLog")
                .stream().map(entry -> entry.getString("changeId")).toList();
    }

    private static List<String> indexNames(MongoTemplate database, String collection) {
        return database.indexOps(collection).getIndexInfo().stream().map(IndexInfo::getName).toList();
    }
}
