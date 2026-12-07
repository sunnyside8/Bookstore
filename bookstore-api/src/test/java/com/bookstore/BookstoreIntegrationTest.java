package com.bookstore;

import com.bookstore.constants.ErrorMessages;

import com.bookstore.model.Role;
import com.bookstore.model.User;
import com.bookstore.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.utility.DockerImageName;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.bookstore.security.JwtProperties;
import com.bookstore.security.JwtService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end flow over HTTP against a real MongoDB. Skipped automatically when Docker isn't available. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class BookstoreIntegrationTest {

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redisServer = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired org.springframework.data.mongodb.core.MongoTemplate mongoTemplate;
    @Autowired StringRedisTemplate redis;
    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired JwtProperties jwtProperties;

    /**
     * In production bookstore-migration creates the unique indexes; this app never does. The races below
     * depend on them (two registrations of one email, two first carts of one user), so the test database
     * gets the same ones.
     */
    @BeforeEach
    void ensureUniqueIndexes() {
        mongoTemplate.indexOps("users").ensureIndex(new Index().on("email", Sort.Direction.ASC).unique().named("email"));
        mongoTemplate.indexOps("carts").ensureIndex(new Index().on("userId", Sort.Direction.ASC).unique().named("userId"));
        mongoTemplate.indexOps("books").ensureIndex(new CompoundIndexDefinition(new org.bson.Document("normalizedTitle", 1)
                .append("normalizedAuthor", 1).append("releaseDate", 1)).named("normalizedTitle_normalizedAuthor_releaseDate").unique());
    }

    /** In production the admin comes from bookstore-migration; this app doesn't seed it. */
    @BeforeEach
    void ensureAdmin() {
        if (!userRepository.existsByEmail("admin@test.local")) {
            User admin = new User();
            admin.setEmail("admin@test.local");
            admin.setPassword(passwordEncoder.encode("AdminPass123"));
            admin.setFullName("Test Admin");
            admin.setRole(Role.ADMIN);
            userRepository.save(admin);
        }
    }



    @Test
    void fullShoppingFlow() throws Exception {
        String admin = login("admin@test.local", "AdminPass123");
        String user = register("reader-" + UUID.randomUUID() + "@test.local");

        // --- catalogue management is admin-only ---
        String categoryBody = "{\"name\":\"Sci-Fi " + UUID.randomUUID() + "\"}";
        call(post("/api/categories"), user, categoryBody).andExpect(status().isForbidden());
        call(post("/api/categories"), null, categoryBody).andExpect(status().isUnauthorized());
        String categoryId = read(call(post("/api/categories"), admin, categoryBody).andExpect(status().isCreated()))
                .get("id").asText();
        call(post("/api/categories"), admin, categoryBody).andExpect(status().isConflict());

        String bookId = createBook(admin, "Dune", "Frank Herbert", "12.99", 5, categoryId);
        // PATCH changes only the fields sent
        call(patch("/api/books/" + bookId), admin, "{\"price\":11.50,\"description\":\"  Spice  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(11.50))
                .andExpect(jsonPath("$.description").value("Spice"))
                .andExpect(jsonPath("$.title").value("Dune"))
                .andExpect(jsonPath("$.stock").value(5))
                .andExpect(jsonPath("$.category.id").value(categoryId));
        call(patch("/api/books/" + bookId), admin, "{\"description\":\"\",\"price\":12.99}")
                .andExpect(jsonPath("$.description").doesNotExist());
        // only the sent fields were written: description removed from the document, version and updatedAt bumped
        org.bson.Document stored = mongoTemplate.findById(new org.bson.types.ObjectId(bookId), org.bson.Document.class, "books");
        assertThat(stored).doesNotContainKey("description").containsEntry("title", "Dune").containsEntry("stock", 5);
        assertThat(stored.get("price")).isEqualTo(new org.bson.types.Decimal128(new java.math.BigDecimal("12.99")));
        assertThat(stored.getLong("version")).isEqualTo(2L);
        assertThat(stored.getDate("updatedAt")).isAfter(stored.getDate("createdAt"));
        call(patch("/api/books/" + bookId), admin, "{\"title\":\" \"}").andExpect(status().isBadRequest());
        call(patch("/api/books/" + bookId), user, "{\"price\":1}").andExpect(status().isForbidden());
        call(patch("/api/books/" + bookId), admin, "{\"categoryId\":\"" + new org.bson.types.ObjectId() + "\"}")
                .andExpect(status().isNotFound());
        call(patch("/api/categories/" + categoryId), admin, "{\"description\":\"Space operas\"}")
                .andExpect(jsonPath("$.description").value("Space operas"))
                .andExpect(jsonPath("$.name", containsString("Sci-Fi")));
        String hyperionId = createBook(admin, "Hyperion", "Dan Simmons", "8.50", 0, categoryId);

        // --- the same edition (title + author + release date) can't be stored twice; case and spaces don't count ---
        String duneBody = """
                {"title":"  dune ","author":"FRANK HERBERT","price":1,"stock":1,"categoryId":"%s","releaseDate":"%s"}""";
        call(post("/api/books"), admin, duneBody.formatted(categoryId, "2000-01-01"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("'Dune' by Frank Herbert released on 2000-01-01 already exists"));
        // the release date is optional; books without one count as one edition
        String noDateBody = "{\"title\":\"Dune\",\"author\":\"Frank Herbert\",\"price\":1,\"stock\":1,"
                + "\"categoryId\":\"" + categoryId + "\"}";
        String noDateId = read(call(post("/api/books"), admin, noDateBody)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.releaseDate").doesNotExist())).get("id").asText();
        call(post("/api/books"), admin, noDateBody)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("'Dune' by Frank Herbert with no release date already exists"));
        call(delete("/api/books/" + noDateId), admin, null).andExpect(status().isNoContent());
        // another release date is another edition; moving it onto an existing edition's date is a clash
        String secondEditionId = read(call(post("/api/books"), admin, duneBody.formatted(categoryId, "2019-10-01"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.releaseDate").value("2019-10-01"))).get("id").asText();
        assertThat(mongoTemplate.findById(new org.bson.types.ObjectId(secondEditionId), org.bson.Document.class, "books")
                .getDate("releaseDate")).isEqualTo(java.util.Date.from(java.time.Instant.parse("2019-10-01T00:00:00Z")));
        call(patch("/api/books/" + secondEditionId), admin, "{\"releaseDate\":\"2000-01-01\"}")
                .andExpect(status().isConflict());
        call(delete("/api/books/" + secondEditionId), admin, null).andExpect(status().isNoContent());
        call(patch("/api/books/" + hyperionId), admin, "{\"title\":\"DUNE\",\"author\":\"frank herbert\"}")
                .andExpect(status().isConflict());
        // changing only the case of a book's own author is not a clash with itself
        call(patch("/api/books/" + bookId), admin, "{\"author\":\"frank herbert\"}").andExpect(status().isOk());
        call(patch("/api/books/" + bookId), admin, "{\"author\":\"Frank Herbert\"}").andExpect(status().isOk());
        assertThat(mongoTemplate.findById(new org.bson.types.ObjectId(bookId), org.bson.Document.class, "books"))
                .containsEntry("normalizedTitle", "dune").containsEntry("normalizedAuthor", "frank herbert");

        // --- public browsing, search, filters, pagination ---
        mvc.perform(get("/api/books").param("categoryIds", categoryId).param("sort", "price,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Hyperion"));
        mvc.perform(get("/api/books").param("categoryIds", categoryId).param("keyword", "herbert"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].category.id").value(categoryId));
        mvc.perform(get("/api/books").param("categoryIds", categoryId).param("inStock", "true").param("maxPrice", "20"))
                .andExpect(jsonPath("$.content", hasSize(1)));
        mvc.perform(get("/api/books").param("categoryIds", categoryId).param("inStock", "false"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].title").value("Hyperion"));
        // sorting by a field books don't have is an error, not silently ignored
        mvc.perform(get("/api/books").param("sort", "nope,desc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("Cannot sort by 'nope'")));
        mvc.perform(get("/api/books").param("categoryIds", categoryId).param("size", "1"))
                .andExpect(jsonPath("$.totalPages").value(2));
        // several categories: books in any of them
        String otherCategoryId = read(call(post("/api/categories"), admin, "{\"name\":\"Other " + UUID.randomUUID() + "\"}")
                .andExpect(status().isCreated())).get("id").asText();
        createBook(admin, "Persuasion", "Jane Austen", "7.00", 2, otherCategoryId);
        mvc.perform(get("/api/books").param("categoryIds", otherCategoryId))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/books").param("categoryIds", categoryId, otherCategoryId))
                .andExpect(jsonPath("$.totalElements").value(3));
        mvc.perform(get("/api/books").param("categoryIds", categoryId + "," + otherCategoryId))
                .andExpect(jsonPath("$.totalElements").value(3));

        // --- cart ---
        call(post("/api/cart/items"), user, "{\"bookId\":\"" + bookId + "\",\"quantity\":6}")
                .andExpect(status().isConflict());
        call(post("/api/cart/items"), user, "{\"bookId\":\"" + bookId + "\",\"quantity\":1}")
                .andExpect(status().isOk());
        call(patch("/api/cart/items/" + bookId), user, "{\"quantity\":3}")
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalAmount").value(38.97));

        // --- order placement deducts stock and empties cart ---
        JsonNode order = read(call(post("/api/orders"), user, "{\"shippingAddress\":\"1 Test Road\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING")));
        String orderId = order.get("id").asText();
        mvc.perform(get("/api/books/" + bookId)).andExpect(jsonPath("$.stock").value(2));
        call(get("/api/cart"), user, null).andExpect(jsonPath("$.items", hasSize(0)));
        call(post("/api/orders"), user, null).andExpect(status().isBadRequest());

        // --- order history & admin visibility ---
        call(get("/api/orders"), user, null).andExpect(jsonPath("$.content", hasSize(1)));
        call(get("/api/admin/orders"), user, null).andExpect(status().isForbidden());
        call(get("/api/admin/orders").param("status", "PENDING"), admin, null).andExpect(status().isOk());

        // --- status workflow ---
        call(patch("/api/admin/orders/" + orderId + "/status"), admin, "{\"status\":\"DELIVERED\"}")
                .andExpect(status().isConflict());
        call(patch("/api/admin/orders/" + orderId + "/status"), admin, "{\"status\":\"SHIPPED\"}")
                .andExpect(jsonPath("$.status").value("SHIPPED"));
        call(post("/api/orders/" + orderId + "/cancel"), user, null).andExpect(status().isConflict());
        call(patch("/api/admin/orders/" + orderId + "/status"), admin, "{\"status\":\"CANCELLED\"}")
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(get("/api/books/" + bookId)).andExpect(jsonPath("$.stock").value(5));

        // --- category with books cannot be deleted ---
        call(delete("/api/categories/" + categoryId), admin, null).andExpect(status().isConflict());
    }

    @Test
    void profileAndPasswordChange_invalidatesOldTokens() throws Exception {
        String email = "profile-" + UUID.randomUUID() + "@test.local";
        String token = register(email);

        // at registration, blank optional fields are not stored and the rest are trimmed, as with PATCH
        String padded = read(call(post("/api/auth/register"), null, "{\"email\":\"padded-" + UUID.randomUUID()
                + "@test.local\",\"password\":\"Password123\",\"fullName\":\"P\",\"phone\":\"   \",\"address\":\" 1 Road \"}")
                .andExpect(status().isCreated())).get("accessToken").asText();
        call(get("/api/users/me"), padded, null)
                .andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.address").value("1 Road"));

        call(patch("/api/users/me"), token, "{\"fullName\":\"New Name\",\"address\":\"42 Road\",\"phone\":\"555\"}")
                .andExpect(jsonPath("$.fullName").value("New Name"))
                .andExpect(jsonPath("$.role").value("USER"));
        // only the fields sent change; an empty string clears a field
        call(patch("/api/users/me"), token, "{\"address\":\"  7 Lane  \",\"phone\":\"\"}")
                .andExpect(jsonPath("$.fullName").value("New Name"))
                .andExpect(jsonPath("$.address").value("7 Lane"))
                .andExpect(jsonPath("$.phone").doesNotExist());
        call(patch("/api/users/me"), token, "{\"fullName\":\"   \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.fullName").exists());

        call(patch("/api/users/me/password"), token,
                "{\"currentPassword\":\"wrong-pass\",\"newPassword\":\"NewPass456\"}")
                .andExpect(status().isBadRequest());

        // the password changes within the same second the old token was issued: it must still be revoked
        String newToken = read(call(patch("/api/users/me/password"), token,
                "{\"currentPassword\":\"Password123\",\"newPassword\":\"NewPass456\"}").andExpect(status().isOk()))
                .get("accessToken").asText();

        assertThat(newToken).isNotEqualTo(token);
        call(get("/api/users/me"), token, null).andExpect(status().isUnauthorized());
        call(get("/api/users/me"), newToken, null).andExpect(status().isOk());
        String loginToken = login(email, "NewPass456");
        call(get("/api/users/me"), loginToken, null).andExpect(status().isOk());

        // a second change revokes the token from the first change and the login after it
        String thirdToken = read(call(patch("/api/users/me/password"), newToken,
                "{\"currentPassword\":\"NewPass456\",\"newPassword\":\"NewPass789\"}").andExpect(status().isOk()))
                .get("accessToken").asText();
        call(get("/api/users/me"), newToken, null).andExpect(status().isUnauthorized());
        call(get("/api/users/me"), loginToken, null).andExpect(status().isUnauthorized());
        call(get("/api/users/me"), thirdToken, null).andExpect(status().isOk());
    }

    @Test
    void validationErrors_areReportedPerField() throws Exception {
        call(post("/api/auth/register"), null, "{\"email\":\"not-an-email\",\"password\":\"short\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists())
                .andExpect(jsonPath("$.errors.fullName").exists());
        call(post("/api/auth/login"), null, "{\"email\":\"nobody@test.local\",\"password\":\"whatever1\"}")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail", containsString("Invalid")));
    }

    @Test
    void cartIsCachedInRedisPerUser_staysInStepWithMongo_andNoSessionIsCreated() throws Exception {
        String admin = login("admin@test.local", "AdminPass123");
        String user = register("cache-" + UUID.randomUUID() + "@test.local");
        String userId = read(call(get("/api/users/me"), user, null)).get("id").asText();
        String categoryId = read(call(post("/api/categories"), admin, "{\"name\":\"Cache " + UUID.randomUUID() + "\"}")
                .andExpect(status().isCreated())).get("id").asText();
        String dune = createBook(admin, "Dune Messiah", "Frank Herbert", "10.00", 5, categoryId);
        String emma = createBook(admin, "Emma", "Jane Austen", "7.00", 5, categoryId);
        String key = "cart:" + userId;

        call(post("/api/cart/items"), user, "{\"bookId\":\"" + dune + "\",\"quantity\":1}").andExpect(status().isOk());
        var result = call(post("/api/cart/items"), user, "{\"bookId\":\"" + emma + "\",\"quantity\":1}")
                .andExpect(jsonPath("$.items", hasSize(2))).andReturn();
        // cached under the user, with an expiry; the API stays stateless
        assertThat(redis.opsForValue().get(key)).contains(dune, emma);
        assertThat(redis.getExpire(key)).isPositive();
        assertThat(result.getRequest().getSession(false)).isNull();
        assertThat(result.getResponse().getCookie("JSESSIONID")).isNull();

        // deleting a book changes the cart in MongoDB behind the cache: the cached copy is now stale
        call(delete("/api/books/" + emma), admin, null).andExpect(status().isNoContent());
        call(post("/api/cart/items"), user, "{\"bookId\":\"" + dune + "\",\"quantity\":1}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].quantity").value(2));
        assertThat(redis.opsForValue().get(key)).doesNotContain(emma);

        // an unreadable cache entry is ignored: the cart is read from MongoDB
        redis.opsForValue().set(key, "{not json");
        call(get("/api/cart"), user, null).andExpect(jsonPath("$.totalItems").value(2));
    }

    @Test
    void malformedObjectIds_areBadRequests() throws Exception {
        mvc.perform(get("/api/books/not-an-object-id")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/books").param("categoryIds", "xyz"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.categoryIds").value(ErrorMessages.INVALID_ID));
        mvc.perform(get("/api/books").param("minPrice", "cheap"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.minPrice").value("must be a valid bigdecimal"));
        String admin = login("admin@test.local", "AdminPass123");
        call(get("/api/admin/orders").param("sort", "nope"), admin, null).andExpect(status().isBadRequest());
        String user = register("ids-" + System.nanoTime() + "@test.local");
        call(post("/api/cart/items"), user, "{\"bookId\":\"xyz\",\"quantity\":1}")
                .andExpect(status().isBadRequest());
        // well-formed but unknown id
        mvc.perform(get("/api/books/" + new org.bson.types.ObjectId())).andExpect(status().isNotFound());
    }

    @Test
    void openApiSpecAndSwaggerUi_arePublic() throws Exception {
        JsonNode spec = read(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()));

        assertThat(spec.at("/components/securitySchemes/bearerAuth/scheme").asText()).isEqualTo("bearer");
        // public endpoints need no token; everything else does
        assertThat(spec.at("/paths/~1api~1auth~1login/post/security").isArray()).isTrue();
        assertThat(spec.at("/paths/~1api~1auth~1login/post/security")).isEmpty();
        assertThat(spec.at("/paths/~1api~1books/post/security").isMissingNode()).isTrue(); // inherits the global token requirement
        // ObjectIds are documented as plain strings
        assertThat(spec.at("/components/schemas/BookResponse/properties/id/type").asText()).isEqualTo("string");
        // search filters and paging appear as separate query parameters
        assertThat(spec.at("/paths/~1api~1books/get/parameters").findValuesAsText("name"))
                .containsExactly("keyword", "title", "author", "categoryIds", "minPrice", "maxPrice",
                        "inStock", "page", "size", "sort");

        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void orderStatusEventsFromKafka_updateTheOrder() throws Exception {
        String admin = login("admin@test.local", "AdminPass123");
        String user = register("kafka-" + UUID.randomUUID() + "@test.local");
        String categoryId = read(call(post("/api/categories"), admin, "{\"name\":\"Kafka " + UUID.randomUUID() + "\"}")
                .andExpect(status().isCreated())).get("id").asText();
        String bookId = createBook(admin, "Children of Dune", "Frank Herbert", "10.00", 5, categoryId);
        call(post("/api/cart/items"), user, "{\"bookId\":\"" + bookId + "\",\"quantity\":1}").andExpect(status().isOk());
        String orderId = read(call(post("/api/orders"), user, "{\"shippingAddress\":\"1 Test Road\"}")
                .andExpect(status().isCreated())).get("id").asText();

        sendOrderEvent(orderId, """
                {"eventId":"%s","orderId":"%s","status":"SHIPPED","occurredAt":"2026-12-08T09:30:00Z",
                 "trackingNumber":"1Z999AA10123456784","carrier":"DHL","note":"Left the warehouse","source":"warehouse"}"""
                .formatted(UUID.randomUUID(), orderId));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> call(get("/api/orders/" + orderId), user, null)
                .andExpect(jsonPath("$.status").value("SHIPPED"))
                .andExpect(jsonPath("$.trackingNumber").value("1Z999AA10123456784"))
                .andExpect(jsonPath("$.carrier").value("DHL"))
                .andExpect(jsonPath("$.statusHistory", hasSize(2)))
                .andExpect(jsonPath("$.statusHistory[1].occurredAt").value("2026-12-08T09:30:00Z"))
                .andExpect(jsonPath("$.statusHistory[1].source").value("warehouse")));

        // a message that can't be read goes to the dead-letter topic and doesn't block the ones after it
        sendOrderEvent(orderId, "{not json");
        sendOrderEvent(orderId, """
                {"eventId":"%s","orderId":"%s","status":"DELIVERED","occurredAt":"2026-12-09T14:00:00Z"}"""
                .formatted(UUID.randomUUID(), orderId));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> call(get("/api/orders/" + orderId), user, null)
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.trackingNumber").value("1Z999AA10123456784"))
                .andExpect(jsonPath("$.statusHistory", hasSize(3)))
                .andExpect(jsonPath("$.statusHistory[2].source").value("kafka"))
                .andExpect(jsonPath("$.statusOccurredAt").value("2026-12-09T14:00:00Z"))
                .andExpect(jsonPath("$.statusHistory[2].note").doesNotExist()));

        try (var consumer = new org.apache.kafka.clients.consumer.KafkaConsumer<>(java.util.Map.<String, Object>of(
                "bootstrap.servers", kafka.getBootstrapServers(), "group.id", "test-dlt-" + UUID.randomUUID(),
                "auto.offset.reset", "earliest"),
                new org.apache.kafka.common.serialization.StringDeserializer(),
                new org.apache.kafka.common.serialization.StringDeserializer())) {
            consumer.subscribe(java.util.List.of("order-status-changes.DLT"));
            java.util.List<String> deadLetters = new java.util.ArrayList<>();
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
                consumer.poll(Duration.ofMillis(500)).forEach(record -> deadLetters.add(record.value()));
                assertThat(deadLetters).contains("{not json");
            });
        }
    }

    /**
     * Two customers order the last copies at the same moment: 4 in stock, each orders 3. Exactly one order is
     * placed; the other gets 409, keeps its cart, and the stock never goes below zero.
     */
    @Test
    void concurrentOrdersForTheLastCopies_onlyOneSucceeds() throws Exception {
        String admin = login("admin@test.local", "AdminPass123");
        String categoryId = read(call(post("/api/categories"), admin, "{\"name\":\"Race " + UUID.randomUUID() + "\"}")
                .andExpect(status().isCreated())).get("id").asText();
        String title = "Last Copies " + UUID.randomUUID();
        String bookId = createBook(admin, title, "Race Author", "10.00", 4, categoryId);
        List<String> customers = List.of(register("race-a-" + UUID.randomUUID() + "@test.local"),
                register("race-b-" + UUID.randomUUID() + "@test.local"));
        for (String customer : customers) {
            call(post("/api/cart/items"), customer, "{\"bookId\":\"" + bookId + "\",\"quantity\":3}")
                    .andExpect(status().isOk());
        }

        List<MvcResult> results = atTheSameMoment(customers.stream().<Callable<MvcResult>>map(customer -> () ->
                call(post("/api/orders"), customer, "{\"shippingAddress\":\"1 Race Road\"}").andReturn()).toList());

        assertThat(statuses(results)).containsExactlyInAnyOrder(201, 409);
        MvcResult rejected = results.stream()
                .filter(result -> result.getResponse().getStatus() == 409).findFirst().orElseThrow();
        assertThat(json.readTree(rejected.getResponse().getContentAsString()).get("detail").asText())
                .isEqualTo("Insufficient stock for '" + title + "'");

        mvc.perform(get("/api/books/" + bookId)).andExpect(jsonPath("$.stock").value(1));
        int placedOrders = 0;
        for (String customer : customers) {
            JsonNode orders = read(call(get("/api/orders"), customer, null));
            JsonNode cart = read(call(get("/api/cart"), customer, null));
            if (orders.get("totalElements").asInt() == 1) {
                placedOrders++;
                assertThat(cart.get("items")).isEmpty();
            } else {
                // the customer who missed out still has the books in the cart
                assertThat(cart.get("items")).hasSize(1);
                assertThat(cart.get("items").get(0).get("quantity").asInt()).isEqualTo(3);
            }
        }
        assertThat(placedOrders).isEqualTo(1);
    }

    // ---------------------------------------------------------------------------------------------------------
    // Situations that can't be produced by hand: simultaneous requests, outages, forged or expired tokens
    // ---------------------------------------------------------------------------------------------------------

    /** Double-click on "Place order", or two tabs: one order, stock taken once. */
    @Test
    void sameCartCheckedOutTwiceAtOnce_placesOneOrder() throws Exception {
        String admin = login("admin@test.local", "AdminPass123");
        String customer = register("double-checkout-" + UUID.randomUUID() + "@test.local");
        String bookId = createBook(admin, "Double Checkout " + UUID.randomUUID(), "Race Author", "10.00", 5, newCategory(admin));
        call(post("/api/cart/items"), customer, "{\"bookId\":\"" + bookId + "\",\"quantity\":2}").andExpect(status().isOk());

        Callable<MvcResult> checkout = () -> call(post("/api/orders"), customer, "{\"shippingAddress\":\"1 Road\"}").andReturn();
        List<Integer> statuses = statuses(atTheSameMoment(List.of(checkout, checkout)));

        // the second sees either the cart the first already claimed (409) or the emptied cart (400)
        assertThat(statuses).containsOnlyOnce(201);
        assertThat(statuses).allMatch(status -> status == 201 || status == 400 || status == 409);
        mvc.perform(get("/api/books/" + bookId)).andExpect(jsonPath("$.stock").value(3));
        call(get("/api/orders"), customer, null).andExpect(jsonPath("$.totalElements").value(1));
        call(get("/api/cart"), customer, null).andExpect(jsonPath("$.items", hasSize(0)));
    }

    /** Two tabs cancelling the same order: the copies go back to stock once. */
    @Test
    void sameOrderCancelledTwiceAtOnce_restoresStockOnce() throws Exception {
        String admin = login("admin@test.local", "AdminPass123");
        String customer = register("double-cancel-" + UUID.randomUUID() + "@test.local");
        String bookId = createBook(admin, "Double Cancel " + UUID.randomUUID(), "Race Author", "10.00", 5, newCategory(admin));
        call(post("/api/cart/items"), customer, "{\"bookId\":\"" + bookId + "\",\"quantity\":2}").andExpect(status().isOk());
        String orderId = read(call(post("/api/orders"), customer, "{\"shippingAddress\":\"1 Road\"}")
                .andExpect(status().isCreated())).get("id").asText();
        mvc.perform(get("/api/books/" + bookId)).andExpect(jsonPath("$.stock").value(3));

        Callable<MvcResult> cancel = () -> call(post("/api/orders/" + orderId + "/cancel"), customer, null).andReturn();
        assertThat(statuses(atTheSameMoment(List.of(cancel, cancel)))).containsExactlyInAnyOrder(200, 409);

        mvc.perform(get("/api/books/" + bookId)).andExpect(jsonPath("$.stock").value(5));
        call(get("/api/orders/" + orderId), customer, null)
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.statusHistory", hasSize(2)));
    }

    /**
     * A new customer adds two books from two tabs before they have a cart: both requests try to create the cart,
     * and both change it from the same starting point. Both books must end up in the one cart.
     */
    @Test
    void twoBooksAddedAtOnceToABrandNewCart_bothEndUpInIt() throws Exception {
        String admin = login("admin@test.local", "AdminPass123");
        String categoryId = newCategory(admin);
        String first = createBook(admin, "Tab One " + UUID.randomUUID(), "Race Author", "10.00", 5, categoryId);
        String second = createBook(admin, "Tab Two " + UUID.randomUUID(), "Race Author", "10.00", 5, categoryId);

        for (int round = 0; round < 5; round++) {
            String customer = register("two-tabs-" + UUID.randomUUID() + "@test.local");
            String userId = read(call(get("/api/users/me"), customer, null)).get("id").asText();

            List<MvcResult> results = atTheSameMoment(Stream.of(first, second).<Callable<MvcResult>>map(bookId -> () ->
                    call(post("/api/cart/items"), customer, "{\"bookId\":\"" + bookId + "\",\"quantity\":1}").andReturn())
                    .toList());

            assertThat(statuses(results)).as("round %d", round).containsOnly(200);
            call(get("/api/cart"), customer, null).andExpect(jsonPath("$.items", hasSize(2)));
            assertThat(mongoTemplate.count(Query.query(Criteria.where("userId").is(new ObjectId(userId))), "carts"))
                    .as("round %d", round).isEqualTo(1);
        }
    }

    /** Two sign-up requests for the same email at once (double-click on "Register"): one account. */
    @Test
    void sameEmailRegisteredSeveralTimesAtOnce_createsOneAccount() throws Exception {
        String email = "double-register-" + UUID.randomUUID() + "@test.local";
        String body = "{\"email\":\"" + email + "\",\"password\":\"Password123\",\"fullName\":\"Racer\"}";
        Callable<MvcResult> register = () -> call(post("/api/auth/register"), null, body).andReturn();

        List<Integer> statuses = statuses(atTheSameMoment(Collections.nCopies(5, register)));

        assertThat(statuses).containsOnlyOnce(201);
        assertThat(statuses).filteredOn(status -> status != 201).containsOnly(409);
        assertThat(mongoTemplate.count(Query.query(Criteria.where("email").is(email)), "users")).isEqualTo(1);
    }

    /** Tokens that must never get in: expired, forged, unsigned, or for a user who no longer exists. */
    @Test
    void invalidTokens_areRejected() throws Exception {
        String email = "tokens-" + UUID.randomUUID() + "@test.local";
        String token = register(email);
        JsonNode me = read(call(get("/api/users/me"), token, null).andExpect(status().isOk()));
        String userId = me.get("id").asText();
        String adminId = userRepository.findByEmail("admin@test.local").orElseThrow().getId().toHexString();
        SecretKey key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtProperties.secret()));
        Instant now = Instant.now();

        // expired a minute ago
        String expired = Jwts.builder().subject(userId).claim(JwtService.TOKEN_VERSION_CLAIM, 0)
                .issuedAt(Date.from(now.minus(Duration.ofDays(1)))).expiration(Date.from(now.minusSeconds(60)))
                .signWith(key).compact();
        call(get("/api/users/me"), expired, null).andExpect(status().isUnauthorized());

        // signed with a key the server doesn't know
        String otherKey = Jwts.builder().subject(userId).claim(JwtService.TOKEN_VERSION_CLAIM, 0)
                .expiration(Date.from(now.plusSeconds(3600))).signWith(Jwts.SIG.HS256.key().build()).compact();
        call(get("/api/users/me"), otherKey, null).andExpect(status().isUnauthorized());

        // a real token with the subject switched to the admin, signature kept
        String[] parts = token.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8).replace(userId, adminId);
        String forged = parts[0] + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + parts[2];
        call(get("/api/admin/orders"), forged, null).andExpect(status().isUnauthorized());

        // unsigned ("alg":"none") token claiming to be the admin
        String unsigned = Jwts.builder().subject(adminId).claim(JwtService.TOKEN_VERSION_CLAIM, 0)
                .expiration(Date.from(now.plusSeconds(3600))).compact();
        call(get("/api/admin/orders"), unsigned, null).andExpect(status().isUnauthorized());

        // correctly signed, but without the token version claim
        String noVersion = Jwts.builder().subject(userId).expiration(Date.from(now.plusSeconds(3600))).signWith(key).compact();
        call(get("/api/users/me"), noVersion, null).andExpect(status().isUnauthorized());

        // the original token stops working once the account is gone
        call(get("/api/users/me"), token, null).andExpect(status().isOk());
        mongoTemplate.remove(Query.query(Criteria.where("_id").is(new ObjectId(userId))), "users");
        call(get("/api/users/me"), token, null).andExpect(status().isUnauthorized());
    }

    /** Redis goes down mid-session: the cart and checkout keep working from MongoDB, and nothing stale is left. */
    @Test
    void redisOutage_cartAndCheckoutKeepWorking() throws Exception {
        String admin = login("admin@test.local", "AdminPass123");
        String customer = register("redis-down-" + UUID.randomUUID() + "@test.local");
        String bookId = createBook(admin, "Redis Down " + UUID.randomUUID(), "Outage Author", "10.00", 5, newCategory(admin));
        call(post("/api/cart/items"), customer, "{\"bookId\":\"" + bookId + "\",\"quantity\":1}").andExpect(status().isOk());

        var docker = redisServer.getDockerClient();
        docker.pauseContainerCmd(redisServer.getContainerId()).exec();
        try {
            call(patch("/api/cart/items/" + bookId), customer, "{\"quantity\":2}")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2));
            call(get("/api/cart"), customer, null).andExpect(jsonPath("$.totalItems").value(2));
            call(post("/api/orders"), customer, "{\"shippingAddress\":\"1 Road\"}").andExpect(status().isCreated());
        } finally {
            docker.unpauseContainerCmd(redisServer.getContainerId()).exec();
        }

        mvc.perform(get("/api/books/" + bookId)).andExpect(jsonPath("$.stock").value(3));
        // back online: the cart must show what MongoDB holds (empty after the order), not a copy cached before the outage
        call(get("/api/cart"), customer, null).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(0)));
    }

    /**
     * An admin deletes a book that is in a customer's cart. MongoDB drops it from the cart, but the customer's
     * cart is still cached in Redis with that book. Checkout must go ahead with the books that are left.
     */
    @Test
    void bookDeletedWhileInACachedCart_checkoutGoesAheadWithTheRest() throws Exception {
        String admin = login("admin@test.local", "AdminPass123");
        String customer = register("deleted-book-" + UUID.randomUUID() + "@test.local");
        String categoryId = newCategory(admin);
        String kept = createBook(admin, "Kept " + UUID.randomUUID(), "Some Author", "10.00", 5, categoryId);
        String deleted = createBook(admin, "Deleted " + UUID.randomUUID(), "Some Author", "10.00", 5, categoryId);
        call(post("/api/cart/items"), customer, "{\"bookId\":\"" + kept + "\",\"quantity\":1}").andExpect(status().isOk());
        call(post("/api/cart/items"), customer, "{\"bookId\":\"" + deleted + "\",\"quantity\":1}").andExpect(status().isOk());

        call(delete("/api/books/" + deleted), admin, null).andExpect(status().isNoContent());

        call(get("/api/cart"), customer, null).andExpect(jsonPath("$.items", hasSize(1)));
        call(post("/api/orders"), customer, "{\"shippingAddress\":\"1 Road\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].bookId").value(kept));
    }

    /** Runs every request at the same moment: each waits at a gate that opens once all are ready. */
    private List<MvcResult> atTheSameMoment(List<Callable<MvcResult>> requests) throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests.size());
        try {
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (Callable<MvcResult> request : requests) {
                futures.add(pool.submit(() -> {
                    gate.await();
                    return request.call();
                }));
            }
            gate.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static List<Integer> statuses(List<MvcResult> results) {
        return results.stream().map(result -> result.getResponse().getStatus()).toList();
    }

    private String newCategory(String admin) throws Exception {
        return read(call(post("/api/categories"), admin, "{\"name\":\"Category " + UUID.randomUUID() + "\"}")
                .andExpect(status().isCreated())).get("id").asText();
    }

    private void sendOrderEvent(String orderId, String json) throws Exception {
        kafkaTemplate.send("order-status-changes", orderId, json).get();
    }

    // --- helpers ---

    private String register(String email) throws Exception {
        String body = "{\"email\":\"" + email + "\",\"password\":\"Password123\",\"fullName\":\"Test Reader\"}";
        return read(call(post("/api/auth/register"), null, body).andExpect(status().isCreated()))
                .get("accessToken").asText();
    }

    private String login(String email, String password) throws Exception {
        String body = "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
        return read(call(post("/api/auth/login"), null, body).andExpect(status().isOk())).get("accessToken").asText();
    }

    private String createBook(String admin, String title, String author, String price, int stock, String categoryId)
            throws Exception {
        String body = """
                {"title":"%s","author":"%s","price":%s,"stock":%d,"categoryId":"%s",
                 "releaseDate":"2000-01-01","coverImageUrl":"https://example.com/cover.jpg"}""".formatted(title, author, price, stock, categoryId);
        return read(call(post("/api/books"), admin, body).andExpect(status().isCreated())).get("id").asText();
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(request);
    }

    private JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
