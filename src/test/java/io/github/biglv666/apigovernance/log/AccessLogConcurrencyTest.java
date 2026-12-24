package io.github.biglv666.apigovernance.log;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import io.github.biglv666.apigovernance.config.ApiGovernanceProperties;
import io.github.biglv666.apigovernance.filter.FilterContext;
import io.github.biglv666.apigovernance.filter.impl.LoggingFilter;
import io.github.biglv666.apigovernance.metrics.MetricsRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 极端并发测试：多线程同时写访问日志/慢日志与查询分位数，验证 MDC 不串号、
 * 不遗留、不抛异常、窗口内存有界。
 *
 * @author API Governance Team
 * @since 1.1.0
 */
class AccessLogConcurrencyTest {

    private Logger accessLogger;

    private Logger slowLogger;

    private Level originalAccessLevel;

    private Level originalSlowLevel;

    private boolean originalAccessAdditivity;

    private boolean originalSlowAdditivity;

    private ValidatingAppender accessAppender;

    private AtomicLong slowCount;

    private AppenderBase<ILoggingEvent> slowAppender;

    @BeforeEach
    void setUp() {
        accessLogger = (Logger) LoggerFactory.getLogger(LoggingFilter.class);
        slowLogger = (Logger) LoggerFactory.getLogger("io.github.biglv666.apigovernance.slow");
        originalAccessLevel = accessLogger.getLevel();
        originalSlowLevel = slowLogger.getLevel();
        originalAccessAdditivity = accessLogger.isAdditive();
        originalSlowAdditivity = slowLogger.isAdditive();
        accessLogger.setLevel(Level.INFO);
        slowLogger.setLevel(Level.WARN);
        accessLogger.setAdditive(false);
        slowLogger.setAdditive(false);

        accessAppender = new ValidatingAppender();
        accessAppender.start();
        accessLogger.addAppender(accessAppender);

        slowCount = new AtomicLong();
        slowAppender = new AppenderBase<>() {
            @Override
            protected void append(ILoggingEvent event) {
                slowCount.incrementAndGet();
            }
        };
        slowAppender.start();
        slowLogger.addAppender(slowAppender);
    }

    @AfterEach
    void tearDown() {
        accessLogger.detachAppender(accessAppender);
        slowLogger.detachAppender(slowAppender);
        accessLogger.setLevel(originalAccessLevel);
        slowLogger.setLevel(originalSlowLevel);
        accessLogger.setAdditive(originalAccessAdditivity);
        slowLogger.setAdditive(originalSlowAdditivity);
        MDC.clear();
    }

    /**
     * 每条日志到达 appender 时校验 MDC 字段与本条消息的 apiKey 一致，
     * 不一致即计数；同时确认线程结束时 MDC 已清理。
     */
    static final class ValidatingAppender extends AppenderBase<ILoggingEvent> {
        final AtomicLong total = new AtomicLong();
        final AtomicLong mismatches = new AtomicLong();

        @Override
        protected void append(ILoggingEvent event) {
            String message = event.getFormattedMessage();
            String mdcApi = event.getMDCPropertyMap().get("api");
            String mdcPath = event.getMDCPropertyMap().get("path");
            long n = total.incrementAndGet();
            if (message == null || mdcApi == null || !message.contains(mdcApi)
                    || mdcPath == null || !message.contains(mdcPath)) {
                mismatches.incrementAndGet();
            }
        }
    }

    @Test
    void concurrentAccessAndSlowLoggingNeverMixMdcFields() throws Exception {
        int threads = 16;
        int iterations = 2_000;
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setSlowThresholdMs(0);
        properties.getLog().setVerySlowThresholdMs(1_000_000);
        MetricsRegistry metrics = new MetricsRegistry(100, 500, 300_000L);
        List<GovernanceAccessLogEnricher> enrichers = List.of(
                (log, ctx) -> log.put("userId", ctx.getApiKey().hashCode()));
        LoggingFilter loggingFilter = new LoggingFilter(properties, enrichers);
        io.github.biglv666.apigovernance.filter.impl.SlowMethodFilter slowFilter =
                new io.github.biglv666.apigovernance.filter.impl.SlowMethodFilter(
                        metrics, properties, enrichers);

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        long t0 = System.nanoTime();
        for (int t = 0; t < threads; t++) {
            final int threadId = t;
            pool.submit(() -> {
                try {
                    start.await();
                    for (int i = 0; i < iterations; i++) {
                        FilterContext context = new FilterContext(null,
                                "com.x.Api#m" + threadId, null, Object.class, new Object[0]);
                        context.setHttpMethod("GET");
                        context.setPath("/api/t" + threadId);
                        context.setClientIp("10.0.0." + threadId);
                        if (i % 50 == 0) {
                            context.setError(new IllegalStateException("err-" + threadId));
                        }
                        loggingFilter.doFilter(context);
                        if (i % 100 == 0) {
                            try {
                                Thread.sleep(1);
                            } catch (InterruptedException ie) {
                                Thread.currentThread().interrupt();
                                throw new RuntimeException(ie);
                            }
                            slowFilter.doFilter(context);
                        }
                        Map<String, String> mdc = MDC.getCopyOfContextMap();
                        assertThat(mdc == null || mdc.isEmpty()).isTrue();
                    }
                } catch (Throwable e) {
                    failure.compareAndSet(null, e);
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        assertThat(failure.get()).isNull();
        assertThat(accessAppender.total.get()).isEqualTo((long) threads * iterations);
        assertThat(accessAppender.mismatches.get()).isZero();
        assertThat(slowCount.get()).isEqualTo((long) threads * (iterations / 100));
        assertThat(metrics.get("com.x.Api#m0").getRecentRecords()).hasSizeLessThanOrEqualTo(500);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        System.out.printf("[并发测试] %d 线程 × %d 次访问日志 + 慢日志，耗时 %d ms，字段错配 %d%n",
                threads, iterations, ms, accessAppender.mismatches.get());
    }
}
