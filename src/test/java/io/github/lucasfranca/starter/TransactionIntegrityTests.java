package io.github.lucasfranca.starter;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Transaction integrity beyond the basics: read-committed visibility
 * (uncommitted data is invisible to other transactions, visible after
 * commit, never visible after rollback) and atomic batch rollback.
 * Runs identically on H2 and real PostgreSQL (pgtest).
 */
@SpringBootTest
class TransactionIntegrityTests {

    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    private int count(String name) {
        return jdbc.queryForObject(
                "select count(*) from sample_record where name = ?", Integer.class, name);
    }

    @Test
    void uncommittedDataInvisibleUntilCommit() throws Exception {
        String name = "visibility-" + System.nanoTime();
        TransactionTemplate tx = new TransactionTemplate(txManager);
        CountDownLatch inserted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<?> writer = executor.submit(() -> tx.executeWithoutResult(status -> {
            jdbc.update("insert into sample_record (name) values (?)", name);
            inserted.countDown();
            try {
                if (!release.await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("release timeout");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }));
        assertThat(inserted.await(15, TimeUnit.SECONDS)).isTrue();
        // Other transaction/connection must not see the uncommitted row.
        assertThat(count(name)).isZero();
        release.countDown();
        writer.get(30, TimeUnit.SECONDS);
        executor.shutdown();
        assertThat(count(name)).isEqualTo(1);
    }

    @Test
    void batchRollbackIsAtomic() {
        String prefix = "batch-" + System.nanoTime() + "-";
        TransactionTemplate tx = new TransactionTemplate(txManager);
        try {
            tx.executeWithoutResult(status -> {
                for (int i = 0; i < 50; i++) {
                    jdbc.update("insert into sample_record (name) values (?)", prefix + i);
                }
                throw new IllegalStateException("force rollback after batch");
            });
        } catch (IllegalStateException expected) {
            // expected: whole batch must disappear
        }
        Integer stored = jdbc.queryForObject(
                "select count(*) from sample_record where name like ?",
                Integer.class, prefix + "%");
        assertThat(stored).isZero();
    }
}
