package io.github.lucasfranca.starter;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Graceful shutdown proven with a request genuinely in flight: the slow
 * test endpoint (test sources only, never shipped) blocks on a latch, the
 * application context is closed (same lifecycle as SIGTERM), the in-flight
 * request must still complete with HTTP 200, new requests must be refused,
 * and the measured shutdown time must stay well inside the phase timeout.
 * The request is made with a curl subprocess (real TCP).
 */
class GracefulShutdownTests {

    @TestConfiguration
    static class SlowConfig {
        @Bean SlowTestController slowTestController() { return new SlowTestController(); }
    }

    @RestController
    static class SlowTestController {
        static final CountDownLatch ENTERED = new CountDownLatch(1);
        static final CountDownLatch RELEASE = new CountDownLatch(1);

        @GetMapping("/test-only/slow")
        String slow() throws InterruptedException {
            ENTERED.countDown();
            if (!RELEASE.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("release latch timeout");
            }
            return "completed";
        }
    }


    @Test
    void inFlightRequestCompletesAndNewRequestsAreRefusedOnShutdown() throws Exception {
        // Own application instance (not the test-managed context) so closing
        // it exercises the real SIGTERM lifecycle without fighting the
        // test framework's context cache.
        ConfigurableApplicationContext context = new SpringApplicationBuilder(
                StarterApplication.class, SlowConfig.class)
                .properties("server.port=0")
                .run();
        int port = ((ServletWebServerApplicationContext) context)
                .getWebServer().getPort();
        String slow = "http://127.0.0.1:" + port + "/test-only/slow";
        File body = File.createTempFile("graceful-body", ".txt");
        Process curl = new ProcessBuilder("curl", "-s", "-o", body.getAbsolutePath(),
                "-w", "%{http_code}", "--max-time", "30", slow)
                .redirectErrorStream(true).start();
        CompletableFuture<String> inFlight = CompletableFuture.supplyAsync(() -> {
            try {
                String code = new String(curl.getInputStream().readAllBytes()).trim();
                curl.waitFor(35, TimeUnit.SECONDS);
                return code;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(SlowTestController.ENTERED.await(15, TimeUnit.SECONDS))
                .as("slow request must be in flight before shutdown").isTrue();

        long start = System.nanoTime();
        Thread closer = new Thread(context::close, "context-closer");
        closer.start();
        // Let shutdown begin (server stops accepting), then release the
        // in-flight request: it must be allowed to finish.
        Thread.sleep(1000);
        SlowTestController.RELEASE.countDown();

        String code = inFlight.get(35, TimeUnit.SECONDS);
        closer.join(TimeUnit.SECONDS.toMillis(35));
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        assertThat(code).isEqualTo("200");
        assertThat(Files.readString(body.toPath())).isEqualTo("completed");
        assertThat(closer.isAlive()).as("context close must finish").isFalse();
        assertThat(elapsedMs).as("shutdown duration ms").isLessThan(30_000);
        System.out.println("GRACEFUL_SHUTDOWN_MS=" + elapsedMs);

        // New requests are refused after shutdown.
        Process refused = new ProcessBuilder("curl", "-s", "-o", "/dev/null",
                "--max-time", "5", slow).redirectErrorStream(true).start();
        assertThat(refused.waitFor(10, TimeUnit.SECONDS)).isTrue();
        assertThat(refused.exitValue()).isNotZero();
    }
}
