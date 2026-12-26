package io.github.lucasfranca.starter;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Recuperação de falha e concorrência de atualização no mesmo sample_record.
 * Roda igual no H2 (perfil padrão) e no PostgreSQL real (perfil pgtest):
 * nenhuma SQL específica de fornecedor além do DDL já criado pelo Flyway.
 */
@SpringBootTest
class RecoveryAndConcurrencyTests {

    @Autowired SampleRecordRepository repo;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;
    @Autowired DataSource dataSource;

    /**
     * Transação que grava dois sample_records e falha no meio (violação de NOT NULL)
     * não pode deixar dado parcial; after do erro, pool e novas transações
     * têm de funcionar normalmente.
     */
    @Test
    void midTransactionFailureLeavesNoPartialDataAndPoolRecovers() {
        String prefix = "parcial-" + System.nanoTime() + "-";
        TransactionTemplate tx = new TransactionTemplate(txManager);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            repo.saveAndFlush(new SampleRecord(prefix + "a"));
            repo.saveAndFlush(new SampleRecord(prefix + "b"));
            // Falha no meio da transação: name é NOT NULL (migração V1).
            jdbc.update("insert into sample_record (name) values (null)");
        })).isInstanceOf(DataAccessException.class);

        Integer stored = jdbc.queryForObject(
                "select count(*) from sample_record where name like ?",
                Integer.class, prefix + "%");
        assertThat(stored).isZero();

        // Recuperação: nova gravação e leitura funcionam após o erro.
        SampleRecord after = repo.save(new SampleRecord(prefix + "after"));
        assertThat(repo.findById(after.getId()))
                .get().extracting(SampleRecord::getName).isEqualTo(prefix + "after");
        assertThat(jdbc.queryForObject("select 1", Integer.class)).isEqualTo(1);
    }

    /**
     * Erro de SQL fora de transação não envenena o pool: operações seguintes
     * funcionam e nenhuma conexão fica presa (ativas voltam a zero).
     */
    @Test
    void sqlErrorDoesNotPoisonPool() throws Exception {
        assertThatThrownBy(() -> jdbc.queryForObject(
                "select * from tabela_inexistente_xyz", Integer.class))
                .isInstanceOf(DataAccessException.class);

        String prefix = "pos-erro-" + System.nanoTime() + "-";
        for (int i = 0; i < 10; i++) {
            SampleRecord saved = repo.save(new SampleRecord(prefix + i));
            assertThat(repo.findById(saved.getId())).isPresent();
        }

        HikariPoolMXBean pool = dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (pool.getActiveConnections() > 0 && System.nanoTime() < deadline) {
            Thread.sleep(100);
        }
        assertThat(pool.getActiveConnections()).isZero();
        assertThat(pool.getThreadsAwaitingConnection()).isZero();
    }

    /**
     * 16 threads leem o MESMO sample_record (mesma versão) e tentam atualizar ao
     * mesmo tempo: exatamente uma vence, as demais recebem conflito de lock
     * otimista, e a versão final sobe uma única vez.
     */
    @Test
    void atualizacaoConcorrenteNoMesmoSampleRecordSoUmVence() throws Exception {
        String prefix = "conc-update-" + System.nanoTime() + "-";
        SampleRecord base = repo.saveAndFlush(new SampleRecord(prefix + "base"));
        Long id = base.getId();
        Long initialVersion = base.getVersion();

        int n = 16;
        ExecutorService executor = Executors.newFixedThreadPool(n);
        CountDownLatch readLatch = new CountDownLatch(n);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        AtomicReference<String> nameVencedor = new AtomicReference<>();
        ConcurrentLinkedQueue<Throwable> unexpected = new ConcurrentLinkedQueue<>();
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            int idx = i;
            futures.add(executor.submit(() -> {
                try {
                    // Todas as cópias são lidas ANTES da startLatch: mesma versão.
                    SampleRecord copy = repo.findById(id).orElseThrow();
                    readLatch.countDown();
                    if (!startLatch.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("startLatch não liberada");
                    }
                    copy.setName(prefix + idx);
                    try {
                        repo.saveAndFlush(copy);
                        successes.incrementAndGet();
                        nameVencedor.set(prefix + idx);
                    } catch (OptimisticLockingFailureException
                             | jakarta.persistence.OptimisticLockException e) {
                        conflicts.incrementAndGet();
                    }
                } catch (Throwable t) {
                    unexpected.add(t);
                }
            }));
        }

        assertThat(readLatch.await(30, TimeUnit.SECONDS)).isTrue();
        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get(60, TimeUnit.SECONDS);
        }
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        assertThat(unexpected).isEmpty();
        assertThat(successes.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(n - 1);

        SampleRecord fim = repo.findById(id).orElseThrow();
        assertThat(fim.getName()).isEqualTo(nameVencedor.get());
        assertThat(fim.getVersion()).isEqualTo(initialVersion + 1);
    }
}
