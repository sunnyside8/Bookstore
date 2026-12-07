package com.bookstore.migration.changes;

import com.mongodb.client.MongoClients;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;
import org.springframework.data.mongodb.core.query.Query;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.data.mongodb.core.query.Criteria.where;

/** Runs the change unit against a real MongoDB. Skipped when Docker isn't available. */
@Testcontainers(disabledWithoutDocker = true)
class V004_UniqueBookEditionChangeUnitTest {

    @Container
    static MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    MongoTemplate mongoTemplate;
    V004_UniqueBookEditionChangeUnit changeUnit = new V004_UniqueBookEditionChangeUnit();

    @BeforeEach
    void cleanDatabase() {
        mongoTemplate = new MongoTemplate(MongoClients.create(mongo.getReplicaSetUrl()), "v004-test");
        mongoTemplate.dropCollection("books");
    }

    @Test
    void backfillsNormalizedFields_andAddsUniqueIndex() {
        mongoTemplate.insert(book("  Dune ", "Frank HERBERT", "1965-08-01"), "books");
        mongoTemplate.insert(book("Dune", "Frank Herbert", "2019-10-01"), "books");
        mongoTemplate.insert(book("Dune Messiah", "Frank Herbert", null), "books");

        changeUnit.execution(mongoTemplate);

        Document dune = mongoTemplate.findOne(Query.query(where("title").is("  Dune ")), Document.class, "books");
        assertThat(dune).containsEntry("normalizedTitle", "dune").containsEntry("normalizedAuthor", "frank herbert");
        IndexInfo index = mongoTemplate.indexOps("books").getIndexInfo().stream()
                .filter(info -> info.getName().equals("normalizedTitle_normalizedAuthor_releaseDate"))
                .findFirst().orElseThrow();
        assertThat(index.isUnique()).isTrue();
        assertThatThrownBy(() -> mongoTemplate.insert(normalized("dune", "1965-08-01"), "books"))
                .isInstanceOf(DuplicateKeyException.class);
        // another release date is another edition
        mongoTemplate.insert(normalized("dune", "2024-01-01"), "books");
        // a book without a release date has only one copy
        assertThatThrownBy(() -> mongoTemplate.insert(normalized("dune messiah", null), "books"))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void failsAndListsDuplicates_withoutCreatingTheIndex() {
        mongoTemplate.insert(book("Dune", "Frank Herbert", "1965-08-01"), "books");
        mongoTemplate.insert(book("DUNE ", "frank herbert", "1965-08-01"), "books");
        mongoTemplate.insert(book("Dune", "Frank Herbert", "2019-10-01"), "books");

        assertThatThrownBy(() -> changeUnit.execution(mongoTemplate))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("1 editions")
                .hasMessageContaining("'dune' by frank herbert");
        assertThat(mongoTemplate.indexOps("books").getIndexInfo())
                .extracting(IndexInfo::getName).doesNotContain("normalizedTitle_normalizedAuthor_releaseDate");
    }

    @Test
    void emptyDatabase_justCreatesTheIndex() {
        changeUnit.execution(mongoTemplate);

        assertThat(mongoTemplate.indexOps("books").getIndexInfo())
                .extracting(IndexInfo::getName).contains("normalizedTitle_normalizedAuthor_releaseDate");
    }

    private static Document book(String title, String author, String releaseDate) {
        Document book = new Document("title", title).append("author", author);
        if (releaseDate != null) {
            book.append("releaseDate", Date.from(Instant.parse(releaseDate + "T00:00:00Z")));
        }
        return book;
    }

    /** A book as the API writes it, with the normalized fields already set. */
    private static Document normalized(String title, String releaseDate) {
        return book(title, "Frank Herbert", releaseDate)
                .append("normalizedTitle", title).append("normalizedAuthor", "frank herbert");
    }
}
