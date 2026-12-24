package io.github.biglv666.apigovernance.filter.impl;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.biglv666.apigovernance.config.ApiGovernanceProperties;
import io.github.biglv666.apigovernance.filter.FilterContext;
import io.github.biglv666.apigovernance.log.AccessLogContext;
import io.github.biglv666.apigovernance.log.GovernanceAccessLogEnricher;
import io.github.biglv666.apigovernance.metrics.MetricsRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 慢方法过滤器测试：独立 logger、慢/非常慢分级、enricher 复用与拒绝请求排除。
 *
 * @author API Governance Team
 * @since 1.1.0
 */
class SlowMethodFilterTest {

    private static final String SLOW_LOGGER = SlowMethodFilter.DEFAULT_SLOW_LOGGER_NAME;

    private ListAppender<ILoggingEvent> appender;

    private Logger slowLogger;

    private Level originalLevel;

    @BeforeEach
    void attach() {
        slowLogger = (Logger) LoggerFactory.getLogger(SLOW_LOGGER);
        originalLevel = slowLogger.getLevel();
        slowLogger.setLevel(Level.DEBUG);
        appender = new ListAppender<>();
        appender.start();
        slowLogger.addAppender(appender);
        MDC.clear();
    }

    @AfterEach
    void detach() {
        slowLogger.detachAppender(appender);
        slowLogger.setLevel(originalLevel);
        MDC.clear();
    }

    private static MetricsRegistry registry() {
        return new MetricsRegistry(100, 100, 300_000L);
    }

    private static FilterContext context(String apiKey) {
        return new FilterContext(null, apiKey, null, Object.class, new Object[0]);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    @Test
    void fastRequestDoesNotWriteSlowLogButUpdatesMetrics() {
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setSlowThresholdMs(60_000);
        MetricsRegistry metrics = registry();

        metrics.recordStart("com.x.A#fast");
        new SlowMethodFilter(metrics, properties).doFilter(context("com.x.A#fast"));

        assertThat(appender.list).isEmpty();
        assertThat(metrics.get("com.x.A#fast").getTotalRequests()).isEqualTo(1);
        assertThat(metrics.get("com.x.A#fast").getSlowRequests()).isZero();
    }

    @Test
    void slowRequestWritesToDedicatedLoggerWithStructuredFields() {
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setSlowThresholdMs(5);
        MetricsRegistry metrics = registry();
        GovernanceAccessLogEnricher enricher = (log, ctx) -> log.put("userId", 9);

        FilterContext context = context("com.x.A#slow");
        context.setHttpMethod("GET");
        context.setPath("/api/slow");
        context.setClientIp("198.51.100.7");
        sleep(10);

        new SlowMethodFilter(metrics, properties, List.of(enricher)).doFilter(context);

        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage()).contains("慢方法").contains("com.x.A#slow");
        assertThat(event.getMDCPropertyMap())
                .containsEntry("event", "slow_request")
                .containsEntry("api", "com.x.A#slow")
                .containsEntry("httpMethod", "GET")
                .containsEntry("path", "/api/slow")
                .containsEntry("clientIp", "198.51.100.7")
                .containsEntry("slowLevel", "slow")
                .containsEntry("slow", "true")
                .containsEntry("outcome", "success")
                .containsEntry("userId", "9");
        assertThat(MDC.get("api")).isNull();
    }

    @Test
    void verySlowRequestEscalatesToErrorAndMarksVerySlow() {
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setSlowThresholdMs(5);
        properties.getLog().setVerySlowThresholdMs(8);
        MetricsRegistry metrics = registry();

        FilterContext context = context("com.x.A#verySlow");
        sleep(15);

        new SlowMethodFilter(metrics, properties).doFilter(context);

        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getFormattedMessage()).contains("[very_slow]");
        assertThat(event.getMDCPropertyMap()).containsEntry("slowLevel", "very_slow");
    }

    @Test
    void slowThresholdBoundaryUsesStrictGreaterThan() {
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setSlowThresholdMs(100_000);
        new SlowMethodFilter(registry(), properties).doFilter(context("com.x.A#boundary"));
        assertThat(appender.list).isEmpty();
    }

    @Test
    void rejectedRequestsAreNotDoubleCountedOrLogged() {
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setSlowThresholdMs(0);
        MetricsRegistry metrics = registry();
        FilterContext context = context("com.x.A#rejected");
        context.setRejected(true);
        context.setRejectStatus(429);
        sleep(5);

        new SlowMethodFilter(metrics, properties).doFilter(context);

        assertThat(appender.list).isEmpty();
        assertThat(metrics.get("com.x.A#rejected")).isNull();
    }

    @Test
    void failingEnricherDoesNotBlockSlowLog() {
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setSlowThresholdMs(0);
        GovernanceAccessLogEnricher bad = (log, ctx) -> {
            throw new IllegalStateException("boom");
        };
        FilterContext context = context("com.x.A#slow-bad-enricher");
        sleep(5);

        new SlowMethodFilter(registry(), properties, List.of(bad)).doFilter(context);

        assertThat(appender.list).anyMatch(e -> e.getFormattedMessage().contains("慢方法"));
    }

    @Test
    void customSlowLoggerNameIsHonored() {
        String customName = "custom.slow.logger.for.test";
        Logger customLogger = (Logger) LoggerFactory.getLogger(customName);
        customLogger.setLevel(Level.DEBUG);
        ListAppender<ILoggingEvent> customAppender = new ListAppender<>();
        customAppender.start();
        customLogger.addAppender(customAppender);
        try {
            ApiGovernanceProperties properties = new ApiGovernanceProperties();
            properties.getLog().setSlowThresholdMs(0);
            properties.getLog().setSlowLoggerName(customName);
            FilterContext context = context("com.x.A#custom");
            sleep(5);
            new SlowMethodFilter(registry(), properties).doFilter(context);
            assertThat(customAppender.list).hasSize(1);
            assertThat(appender.list).isEmpty();
        } finally {
            customLogger.detachAppender(customAppender);
        }
    }

    @Test
    void slowDoesNotPolluteMdcAfterLogging() {
        MDC.put("traceId", "keep-me");
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setSlowThresholdMs(0);
        FilterContext context = context("com.x.A#mdc");
        sleep(5);
        new SlowMethodFilter(registry(), properties).doFilter(context);
        assertThat(MDC.getCopyOfContextMap()).containsOnlyKeys("traceId");
        assertThat(MDC.get("traceId")).isEqualTo("keep-me");
    }
}
