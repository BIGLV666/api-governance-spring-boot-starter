package io.github.biglv666.apigovernance.stress;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import io.github.biglv666.apigovernance.annotation.NoLog;
import io.github.biglv666.apigovernance.config.ApiGovernanceProperties;
import io.github.biglv666.apigovernance.filter.impl.LoggingFilter;
import io.github.biglv666.apigovernance.log.GovernanceAccessLogEnricher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 可观测性热路径压测（手动触发：{@code -Dstress=true}）。
 *
 * <p>对比同一应用内两个等价端点：{@code /bench-nolog}（{@code @NoLog}，仅治理核心）
 * 与 {@code /bench-log}（开启访问日志 + enricher + MDC 结构化字段 + 指标），
 * 测量新增可观测性的吞吐与 P50/P99 开销。日志写入无输出 appender（测纯 CPU/格式化开销，
 * 排除磁盘 I/O 干扰）。验收门槛：访问日志路径吞吐退化 ≤ 35%（共享机器噪声宽容）。</p>
 *
 * @author API Governance Team
 * @since 1.1.0
 */
@SpringBootTest(classes = ObservabilityHotPathStressTest.BenchApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "api.governance.log.slow-threshold-ms=60000",
                "api.governance.metrics.micrometer-enabled=false",
                "api.governance.management.enabled=false"
        })
class ObservabilityHotPathStressTest {

    private static final int THREADS = 16;
    private static final long WARMUP_MS = 3_000;
    private static final long MEASURE_MS = 8_000;
    private static final int ROUNDS = 3;
    private static final int MAX_SAMPLES = 300_000;

    private static final AtomicLong LOGGED_EVENTS = new AtomicLong();

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class BenchApp {

        @Bean
        public GovernanceAccessLogEnricher benchEnricher() {
            return (log, ctx) -> {
                log.put("userId", 7);
                log.put("tenantId", 1);
                log.put("bizCode", 0);
            };
        }

        @RestController
        static class BenchController {
            @GetMapping("/bench-nolog")
            @NoLog
            public String nolog() {
                return "ok";
            }

            @GetMapping("/bench-log")
            public String log() {
                return "ok";
            }
        }
    }

    /** 丢弃事件的 appender：验证格式化和 MDC 开销，不产生磁盘 I/O。 */
    static final class CountingDiscardAppender extends AppenderBase<ILoggingEvent> {
        @Override
        protected void append(ILoggingEvent event) {
            LOGGED_EVENTS.incrementAndGet();
        }
    }

    @Autowired
    private ApiGovernanceProperties properties;

    @Value("${local.server.port}")
    private int port;

    private Logger accessLogger;

    private Level originalLevel;

    private boolean originalAdditive;

    private CountingDiscardAppender appender;

    @BeforeEach
    void attachDiscardAppender() {
        accessLogger = (Logger) LoggerFactory.getLogger(LoggingFilter.class);
        originalLevel = accessLogger.getLevel();
        originalAdditive = accessLogger.isAdditive();
        accessLogger.setLevel(Level.INFO);
        accessLogger.setAdditive(false);
        appender = new CountingDiscardAppender();
        appender.start();
        accessLogger.addAppender(appender);
        LOGGED_EVENTS.set(0);
    }

    @AfterEach
    void detachDiscardAppender() {
        accessLogger.detachAppender(appender);
        accessLogger.setLevel(originalLevel);
        accessLogger.setAdditive(originalAdditive);
    }

    record RoundResult(double reqPerSec, long p50Ms, long p99Ms) {
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private List<RoundResult> benchRounds(URI uri) throws InterruptedException {
        HttpClient client = newClient();
        LongAdder warmupErrors = new LongAdder();
        runRound(client, uri, WARMUP_MS, new LongAdder(), warmupErrors, null);
        assertThat(warmupErrors.sum()).as("预热阶段不应出现 5xx/请求异常").isZero();

        List<RoundResult> results = new ArrayList<>(ROUNDS);
        for (int round = 0; round < ROUNDS; round++) {
            LongAdder total = new LongAdder();
            LongAdder errors = new LongAdder();
            List<Long> latenciesMs = Collections.synchronizedList(new ArrayList<>(MAX_SAMPLES));
            runRound(client, uri, MEASURE_MS, total, errors, latenciesMs);
            assertThat(errors.sum()).as("测量阶段不应出现 5xx/请求异常").isZero();
            List<Long> sorted = new ArrayList<>(latenciesMs);
            Collections.sort(sorted);
            long p50 = sorted.isEmpty() ? 0 : sorted.get(sorted.size() / 2);
            long p99 = sorted.isEmpty() ? 0 : sorted.get((int) (sorted.size() * 0.99));
            results.add(new RoundResult(total.sum() / (MEASURE_MS / 1000.0), p50, p99));
        }
        return results;
    }

    private static HttpClient newClient() {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    private static void runRound(HttpClient client, URI uri, long durationMs,
                                 LongAdder total, LongAdder errors, List<Long> latencies)
            throws InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri).GET().build();
        CountDownLatch start = new CountDownLatch(1);
        Thread[] threads = new Thread[THREADS];
        for (int i = 0; i < THREADS; i++) {
            threads[i] = new Thread(() -> {
                try {
                    start.await();
                    long deadline = System.nanoTime() + durationMs * 1_000_000L;
                    while (System.nanoTime() < deadline) {
                        long t0 = System.nanoTime();
                        HttpResponse<Void> response = client.send(request,
                                HttpResponse.BodyHandlers.discarding());
                        long costMs = (System.nanoTime() - t0) / 1_000_000;
                        total.increment();
                        if (response.statusCode() >= 500) {
                            errors.increment();
                        }
                        if (latencies != null && latencies.size() < MAX_SAMPLES) {
                            latencies.add(costMs);
                        }
                    }
                } catch (Throwable ignored) {
                    errors.increment();
                }
            }, "obs-bench");
            threads[i].start();
        }
        start.countDown();
        for (Thread thread : threads) {
            thread.join();
        }
    }

    private static RoundResult medianRound(List<RoundResult> rounds) {
        return rounds.stream()
                .sorted(Comparator.comparingDouble(RoundResult::reqPerSec))
                .toList().get(rounds.size() / 2);
    }

    private static void printRounds(String label, List<RoundResult> rounds) {
        RoundResult median = medianRound(rounds);
        System.out.printf("[可观测性压测] %s 中位轮: %.0f req/s, P50=%dms, P99=%dms%n",
                label, median.reqPerSec(), median.p50Ms(), median.p99Ms());
    }

    @Test
    void accessLoggingAndEnricherOverhead() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(
                "true".equals(System.getProperty("stress")), "手动压测：-Dstress=true 触发");
        assertThat(properties.getLog().isAccessLogEnabled()).isTrue();

        List<RoundResult> baseline = benchRounds(uri("/bench-nolog"));
        printRounds("组1 无访问日志(@NoLog)", baseline);
        double baselineOps = medianRound(baseline).reqPerSec();

        LOGGED_EVENTS.set(0);
        List<RoundResult> logged = benchRounds(uri("/bench-log"));
        printRounds("组2 访问日志+Enricher+MDC", logged);
        double loggedOps = medianRound(logged).reqPerSec();
        System.out.printf("[可观测性压测] 吞吐变化: %.2f%%，记录日志事件: %d%n",
                (loggedOps - baselineOps) / baselineOps * 100, LOGGED_EVENTS.get());
        assertThat(LOGGED_EVENTS.get()).as("开启访问日志后必须实际产生日志事件").isPositive();

        // 预算：结构化访问日志 + enricher 相对无日志退化不超过 35%
        assertThat(loggedOps).as("访问日志路径吞吐退化超过 35%")
                .isGreaterThan(baselineOps * 0.65);
    }
}
