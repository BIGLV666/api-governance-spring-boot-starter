package io.github.biglv666.apigovernance.filter.impl;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.biglv666.apigovernance.config.ApiGovernanceProperties;
import io.github.biglv666.apigovernance.filter.FilterContext;
import io.github.biglv666.apigovernance.log.AccessLogContext;
import io.github.biglv666.apigovernance.log.GovernanceAccessLogEnricher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.logging.LogLevel;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 日志过滤器测试：拒绝日志口径、结构化 MDC 字段、enricher 扩展点与异常隔离。
 *
 * @author API Governance Team
 * @since 0.5.1
 */
class LoggingFilterTest {

    private ListAppender<ILoggingEvent> appender;

    private Logger logger;

    private Level originalLevel;

    @BeforeEach
    void attachAppender() {
        logger = (Logger) LoggerFactory.getLogger(LoggingFilter.class);
        originalLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        MDC.clear();
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
        logger.setLevel(originalLevel);
        MDC.clear();
    }

    private static FilterContext context(String apiKey) {
        return new FilterContext(null, apiKey, null, Object.class, new Object[0]);
    }

    private List<ILoggingEvent> accessEvents() {
        return appender.list.stream()
                .filter(e -> e.getFormattedMessage().startsWith("[API]"))
                .toList();
    }

    @Test
    void rejectedRequestLogsWarnWithStatusAndReason() {
        FilterContext context = new FilterContext(null, "com.x.A#get", null, Object.class, new Object[0]);
        context.setRejected(true);
        context.setRejectStatus(429);
        context.setRejectReason("请求过于频繁，请稍后重试");

        new LoggingFilter(new ApiGovernanceProperties()).doFilter(context);

        List<ILoggingEvent> events = appender.list;
        assertThat(events).hasSize(1);
        ILoggingEvent event = events.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage())
                .contains("已拒绝")
                .contains("429")
                .contains("请求过于频繁，请稍后重试")
                .doesNotContain("REJECTED");
        assertThat(event.getMDCPropertyMap())
                .containsEntry("event", "access")
                .containsEntry("outcome", "reject")
                .containsEntry("rejectStatus", "429");
    }

    @Test
    void businessFailureStillLogsErrorByDefault() {
        FilterContext context = new FilterContext(null, "com.x.A#get", null, Object.class, new Object[0]);
        context.setError(new IllegalStateException("业务异常"));

        new LoggingFilter(new ApiGovernanceProperties()).doFilter(context);

        assertThat(accessEvents()).hasSize(1);
        ILoggingEvent event = accessEvents().get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getFormattedMessage()).contains("业务异常");
        assertThat(event.getMDCPropertyMap())
                .containsEntry("outcome", "error")
                .containsEntry("errorClass", IllegalStateException.class.getName())
                .containsEntry("errorMessage", "业务异常");
    }

    @Test
    void successLogsStructuredFieldsAndRestoresMdc() {
        MDC.put("traceId", "trace-123");
        FilterContext context = context("com.x.A#get");
        context.setHttpMethod("GET");
        context.setPath("/api/items");
        context.setClientIp("203.0.113.9");

        new LoggingFilter(new ApiGovernanceProperties()).doFilter(context);

        List<ILoggingEvent> events = accessEvents();
        assertThat(events).hasSize(1);
        ILoggingEvent event = events.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.INFO);
        assertThat(event.getMDCPropertyMap())
                .containsEntry("traceId", "trace-123")
                .containsEntry("event", "access")
                .containsEntry("api", "com.x.A#get")
                .containsEntry("httpMethod", "GET")
                .containsEntry("path", "/api/items")
                .containsEntry("clientIp", "203.0.113.9")
                .containsEntry("outcome", "success")
                .containsEntry("slow", "false")
                .containsKey("durationMs");
        // 不得把请求字段遗留给同线程的下一个任务；原有 traceId 必须恢复
        assertThat(MDC.get("api")).isNull();
        assertThat(MDC.get("path")).isNull();
        assertThat(MDC.get("traceId")).isEqualTo("trace-123");
    }

    @Test
    void enricherAddsBusinessFieldsAndLowersBusinessFailureLevel() {
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        GovernanceAccessLogEnricher enricher = (log, ctx) -> {
            log.put("userId", 42);
            if (ctx.getError() instanceof IllegalArgumentException) {
                log.put("outcome", "business_error")
                        .put("bizCode", 40101)
                        .level(LogLevel.WARN);
            }
        };
        FilterContext context = context("com.x.A#login");
        context.setError(new IllegalArgumentException("密码错误"));

        new LoggingFilter(properties, List.of(enricher)).doFilter(context);

        ILoggingEvent event = accessEvents().get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getMDCPropertyMap())
                .containsEntry("userId", "42")
                .containsEntry("outcome", "business_error")
                .containsEntry("bizCode", "40101")
                .containsEntry("errorMessage", "密码错误");
    }

    @Test
    void failingEnricherDoesNotBreakRequestLogging() {
        AtomicInteger calls = new AtomicInteger();
        GovernanceAccessLogEnricher bad = (log, ctx) -> {
            calls.incrementAndGet();
            throw new IllegalStateException("enricher boom");
        };
        GovernanceAccessLogEnricher good = (log, ctx) -> log.put("userId", 7);

        new LoggingFilter(new ApiGovernanceProperties(), List.of(bad, good))
                .doFilter(context("com.x.A#get"));

        assertThat(calls.get()).isEqualTo(1);
        List<ILoggingEvent> events = accessEvents();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getMDCPropertyMap()).containsEntry("userId", "7");
        assertThat(appender.list).anyMatch(e -> e.getLevel() == Level.WARN
                && e.getFormattedMessage().contains("访问日志增强器执行异常"));
    }

    @Test
    void oversizedFieldsAreTruncatedToBoundLogGrowth() {
        String huge = "x".repeat(200_000) + "\nline2";
        GovernanceAccessLogEnricher enricher = (log, ctx) -> log.put("detail", huge);
        FilterContext context = context("com.x.A#get");
        context.setError(new IllegalStateException(huge));

        new LoggingFilter(new ApiGovernanceProperties(), List.of(enricher)).doFilter(context);

        ILoggingEvent event = accessEvents().get(0);
        String detail = event.getMDCPropertyMap().get("detail");
        assertThat(detail).hasSizeLessThanOrEqualTo(1024 + "...(truncated)".length());
        assertThat(detail).endsWith("...(truncated)");
        assertThat(detail).doesNotContain("\n");
    }

    @Test
    void accessLogCanBeDisabledWhileSlowLogIsIndependent() {
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setAccessLogEnabled(false);
        new LoggingFilter(properties).doFilter(context("com.x.A#get"));
        assertThat(appender.list).isEmpty();
    }

    @Test
    void noLogContextSkipsOutput() {
        FilterContext context = context("com.x.A#get");
        context.setLogEnabled(false);
        new LoggingFilter(new ApiGovernanceProperties()).doFilter(context);
        assertThat(appender.list).isEmpty();
    }

    @Test
    void failureLevelDefaultsToErrorAndIsConfigurable() {
        ApiGovernanceProperties properties = new ApiGovernanceProperties();
        properties.getLog().setFailureLevel(LogLevel.WARN);
        FilterContext context = context("com.x.A#get");
        context.setError(new IllegalStateException("x"));
        new LoggingFilter(properties).doFilter(context);
        assertThat(accessEvents().get(0).getLevel()).isEqualTo(Level.WARN);
    }

    @Test
    void enricherCannotMakeMdcLeakWhenPutNullOrBlankKey() {
        GovernanceAccessLogEnricher enricher = (log, ctx) -> {
            log.put(null, "ignored").put("  ", "ignored").put("empty", null);
        };
        new LoggingFilter(new ApiGovernanceProperties(), List.of(enricher))
                .doFilter(context("com.x.A#get"));
        assertThat(accessEvents()).hasSize(1);
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
        Map<String, String> mdc = accessEvents().get(0).getMDCPropertyMap();
        assertThat(mdc).doesNotContainKeys("empty", "  ", "null");
    }
}
