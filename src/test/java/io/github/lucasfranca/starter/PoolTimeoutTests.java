package io.github.lucasfranca.starter;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Limite e timeout do pool (HikariCP) configurados de forma segura, só no
 * escopo deste teste: pool pequeno (2), timeout de conexão curto (1s) e
 * tempos de vida coerentes entre si. Com o pool esgotado, pedir conexão
 * falha com timeout (não trava para sempre) e, ao liberar, o pool volta a
 * atender. Nenhuma configuração de produção é alterada por este teste.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.minimum-idle=1",
        "spring.datasource.hikari.connection-timeout=1000",
        "spring.datasource.hikari.validation-timeout=500",
        "spring.datasource.hikari.idle-timeout=30000",
        "spring.datasource.hikari.max-lifetime=60000"
})
class PoolTimeoutTests {

    @Autowired DataSource dataSource;

    @Test
    void exhaustedPoolTimesOutAndRecovers() throws Exception {
        HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
        assertThat(hikari.getMaximumPoolSize()).isEqualTo(2);
        assertThat(hikari.getMinimumIdle()).isEqualTo(1);
        assertThat(hikari.getConnectionTimeout()).isEqualTo(1000L);
        assertThat(hikari.getValidationTimeout()).isEqualTo(500L);
        assertThat(hikari.getIdleTimeout()).isEqualTo(30000L);
        assertThat(hikari.getMaxLifetime()).isEqualTo(60000L);

        // Esgota o pool segurando as 2 conexões.
        try (Connection c1 = dataSource.getConnection();
             Connection c2 = dataSource.getConnection()) {
            assertThat(c1.isValid(2)).isTrue();
            assertThat(c2.isValid(2)).isTrue();

            long start = System.nanoTime();
            assertThatThrownBy(() -> dataSource.getConnection())
                    .isInstanceOf(SQLTransientConnectionException.class);
            long waitMs = (System.nanoTime() - start) / 1_000_000;
            // Esperou aproximadamente o timeout configurado, sem travar.
            assertThat(waitMs).isBetween(800L, 15_000L);
        }

        // Liberadas as conexões, o pool volta a atender normalmente.
        try (Connection c = dataSource.getConnection();
             Statement st = c.createStatement()) {
            assertThat(st.executeQuery("select 1").next()).isTrue();
        }
    }
}
