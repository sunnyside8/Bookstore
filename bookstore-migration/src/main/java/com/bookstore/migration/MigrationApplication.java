package com.bookstore.migration;

import io.mongock.runner.springboot.EnableMongock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Applies every pending Mongock change unit in {@code com.bookstore.migration.changes} and exits.
 * <ul>
 *   <li>Exit code 0: database is up to date (including "nothing to do").</li>
 *   <li>Non-zero: a change unit failed; the pipeline must not deploy the API.</li>
 * </ul>
 * Safe to run repeatedly: Mongock records applied change units in {@code mongockChangeLog} and skips
 * them, and holds a lock in {@code mongockLock} so two concurrent runs can't apply the same change.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableMongock
public class MigrationApplication {

    public static void main(String[] args) {
        // An exception during startup (i.e. a failed migration) propagates out of main -> exit code 1
        System.exit(SpringApplication.exit(SpringApplication.run(MigrationApplication.class, args)));
    }
}
