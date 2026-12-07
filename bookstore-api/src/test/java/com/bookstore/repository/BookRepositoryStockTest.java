package com.bookstore.repository;

import com.bookstore.model.Book;
import com.mongodb.client.MongoClients;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link BookRepository#decrementStock} against a real MongoDB, with many threads released at the same moment.
 * Stock is only taken while enough is left, in one atomic update, so concurrent buyers can never oversell.
 * Skipped when Docker isn't available.
 */
@Testcontainers(disabledWithoutDocker = true)
class BookRepositoryStockTest {

    @Container
    static MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    static ExecutorService pool;
    BookRepository bookRepository;

    @BeforeAll
    static void startPool() {
        pool = Executors.newFixedThreadPool(10);
    }

    @AfterAll
    static void stopPool() {
        pool.shutdownNow();
    }

    @Test
    void twoBuyersOfThreeWithFourInStock_exactlyOneGetsThem_everyTime() throws Exception {
        bookRepository = new BookRepository(new MongoTemplate(MongoClients.create(mongo.getReplicaSetUrl()), "stock-test"));

        for (int round = 0; round < 200; round++) {
            Book book = bookRepository.save(book(4));

            List<Boolean> results = race(2, () -> bookRepository.decrementStock(book.getId(), 3));

            assertThat(results).as("round %d", round).containsExactlyInAnyOrder(true, false);
            assertThat(stockOf(book)).as("round %d", round).isEqualTo(1);
        }
    }

    @Test
    void tenBuyersOfOneWithFourInStock_exactlyFourGetOne() throws Exception {
        bookRepository = new BookRepository(new MongoTemplate(MongoClients.create(mongo.getReplicaSetUrl()), "stock-test"));

        for (int round = 0; round < 50; round++) {
            Book book = bookRepository.save(book(4));

            List<Boolean> results = race(10, () -> bookRepository.decrementStock(book.getId(), 1));

            assertThat(results).as("round %d", round).filteredOn(Boolean::booleanValue).hasSize(4);
            assertThat(stockOf(book)).as("round %d", round).isZero();
        }
    }

    /** Runs {@code buyers} copies of {@code purchase} at the same moment and returns their results. */
    private static List<Boolean> race(int buyers, Callable<Boolean> purchase) throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < buyers; i++) {
            futures.add(pool.submit(() -> {
                gate.await();
                return purchase.call();
            }));
        }
        gate.countDown();
        List<Boolean> results = new ArrayList<>();
        for (Future<Boolean> future : futures) {
            results.add(future.get(10, TimeUnit.SECONDS));
        }
        return results;
    }

    private int stockOf(Book book) {
        return bookRepository.findById(book.getId()).orElseThrow().getStock();
    }

    private static Book book(int stock) {
        return new Book().setTitle("Race").setAuthor("Tester").setReleaseDate(LocalDate.of(2000, 1, 1))
                .setPrice(new BigDecimal("10.00")).setStock(stock);
    }
}
