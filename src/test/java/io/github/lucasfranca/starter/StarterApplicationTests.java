package io.github.lucasfranca.starter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest
class StarterApplicationTests {
    @Autowired SampleRecordRepository repo;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    @Test void connectionAndPersistence() {
        assertThat(jdbc.queryForObject("select 1", Integer.class)).isEqualTo(1);
        SampleRecord saved = repo.save(new SampleRecord("environment-check"));
        assertThat(saved.getId()).isNotNull();
        assertThat(repo.findById(saved.getId())).get().extracting(SampleRecord::getName).isEqualTo("environment-check");
    }
    @Test void updateAndDelete() {
        SampleRecord r = repo.save(new SampleRecord("before"));
        r.setName("after");
        repo.save(r);
        assertThat(repo.findById(r.getId())).get().extracting(SampleRecord::getName).isEqualTo("after");
        repo.deleteById(r.getId());
        assertThat(repo.findById(r.getId())).isEmpty();
    }
    @Test void rollbackDiscards() {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            repo.save(new SampleRecord("rollback-marker"));
            throw new IllegalStateException("force rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(repo.findAll()).extracting(SampleRecord::getName).doesNotContain("rollback-marker");
    }
    @Test void commitPersists() {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.executeWithoutResult(status -> repo.save(new SampleRecord("commit-marker")));
        assertThat(repo.findAll()).extracting(SampleRecord::getName).contains("commit-marker");
    }
    @Test void concurrentInserts() throws Exception {
        int n = 20;
        String prefix = "conc-" + System.nanoTime() + "-";
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<?>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            int idx = i;
            futures.add(pool.submit(() -> repo.save(new SampleRecord(prefix + idx))));
        }
        for (Future<?> f : futures) f.get(30, TimeUnit.SECONDS);
        pool.shutdown();
        assertThat(repo.findAll()).extracting(SampleRecord::getName)
            .filteredOn(name -> name.startsWith(prefix)).hasSize(n);
    }
    @Test void optimisticLockDetectsConflict() {
        SampleRecord r = repo.save(new SampleRecord("lock"));
        SampleRecord copy1 = repo.findById(r.getId()).orElseThrow();
        SampleRecord copy2 = repo.findById(r.getId()).orElseThrow();
        copy1.setName("first");
        repo.saveAndFlush(copy1);
        copy2.setName("second");
        assertThatThrownBy(() -> repo.saveAndFlush(copy2))
            .isInstanceOfAny(ObjectOptimisticLockingFailureException.class,
                jakarta.persistence.OptimisticLockException.class);
    }
    @Test void flywayAppliedMigration() {
        Integer applied = jdbc.queryForObject(
            "select count(*) from \"flyway_schema_history\" where \"success\" = true", Integer.class);
        assertThat(applied).isGreaterThanOrEqualTo(1);
    }
}
