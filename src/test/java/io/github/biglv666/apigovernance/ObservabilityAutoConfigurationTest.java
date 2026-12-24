package io.github.biglv666.apigovernance;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import io.github.biglv666.apigovernance.config.ApiGovernanceAutoConfiguration;
import io.github.biglv666.apigovernance.filter.FilterContext;
import io.github.biglv666.apigovernance.filter.impl.LoggingFilter;
import io.github.biglv666.apigovernance.filter.impl.SlowMethodFilter;
import io.github.biglv666.apigovernance.log.AccessLogContext;
import io.github.biglv666.apigovernance.log.GovernanceAccessLogEnricher;
import io.github.biglv666.apigovernance.metrics.MetricsRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 自动装配测试：宿主的 {@link GovernanceAccessLogEnricher} Bean 应自动注入
 * 日志过滤器与慢方法过滤器，无需手工装配。
 *
 * @author API Governance Team
 * @since 1.1.0
 */
class ObservabilityAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ApiGovernanceAutoConfiguration.class));

    private static GovernanceAccessLogEnricher enricher() {
        return (AccessLogContext log, FilterContext ctx) -> log.put("bizTrace", "biz-1");
    }

    @Test
    void enricherBeanIsInjectedIntoAccessLogFilter() {
        Logger logger = (Logger) LoggerFactory.getLogger(LoggingFilter.class);
        Level originalLevel = logger.getLevel();
        boolean originalAdditive = logger.isAdditive();
        CapturingAppender appender = new CapturingAppender();
        appender.start();
        logger.setLevel(Level.INFO);
        logger.setAdditive(false);
        logger.addAppender(appender);
        try {
            runner.withBean(GovernanceAccessLogEnricher.class, ObservabilityAutoConfigurationTest::enricher)
                    .run(ctx -> {
                        assertThat(ctx).hasSingleBean(LoggingFilter.class);
                        assertThat(ctx).hasSingleBean(SlowMethodFilter.class);
                        FilterContext filterContext = new FilterContext(null, "com.x.A#get",
                                null, Object.class, new Object[0]);
                        filterContext.setHttpMethod("GET");
                        filterContext.setPath("/x");
                        ctx.getBean(LoggingFilter.class).doFilter(filterContext);
                        assertThat(appender.events).hasSize(1);
                        assertThat(appender.events.get(0).mdc())
                                .containsEntry("bizTrace", "biz-1")
                                .containsEntry("api", "com.x.A#get");
                    });
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(originalLevel);
            logger.setAdditive(originalAdditive);
        }
    }

    @Test
    void enricherBeanIsInjectedIntoSlowMethodFilter() {
        Logger logger = (Logger) LoggerFactory.getLogger(SlowMethodFilter.DEFAULT_SLOW_LOGGER_NAME);
        Level originalLevel = logger.getLevel();
        boolean originalAdditive = logger.isAdditive();
        CapturingAppender appender = new CapturingAppender();
        appender.start();
        logger.setLevel(Level.WARN);
        logger.setAdditive(false);
        logger.addAppender(appender);
        try {
            runner.withPropertyValues("api.governance.log.slow-threshold-ms=0")
                    .withBean(GovernanceAccessLogEnricher.class, ObservabilityAutoConfigurationTest::enricher)
                    .run(ctx -> {
                        MetricsRegistry metrics = ctx.getBean(MetricsRegistry.class);
                        metrics.recordStart("com.x.A#slow");
                        FilterContext filterContext = new FilterContext(null, "com.x.A#slow",
                                null, Object.class, new Object[0]);
                        filterContext.setHttpMethod("GET");
                        filterContext.setPath("/slow");
                        try {
                            Thread.sleep(3);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        ctx.getBean(SlowMethodFilter.class).doFilter(filterContext);
                        assertThat(appender.events).isNotEmpty();
                        assertThat(appender.events.get(0).mdc())
                                .containsEntry("bizTrace", "biz-1");
                    });
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(originalLevel);
            logger.setAdditive(originalAdditive);
        }
    }

    /** 在 append 同步阶段快照 MDC，避免 Logback 懒加载读到恢复后的 MDC。 */
    static final class CapturingAppender extends AppenderBase<ILoggingEvent> {
        record Snapshot(ch.qos.logback.classic.Level level, String message, Map<String, String> mdc) {
        }

        final List<Snapshot> events = new CopyOnWriteArrayList<>();

        @Override
        protected void append(ILoggingEvent event) {
            events.add(new Snapshot(event.getLevel(), event.getFormattedMessage(),
                    Map.copyOf(event.getMDCPropertyMap())));
        }
    }

    @Test
    void newLogPropertiesBindFromYml() {
        runner.withPropertyValues(
                        "api.governance.log.access-log-enabled=false",
                        "api.governance.log.log-client-ip=false",
                        "api.governance.log.very-slow-threshold-ms=3000",
                        "api.governance.log.slow-logger-name=my.slow.logger",
                        "api.governance.log.failure-level=WARN",
                        "api.governance.metrics.percentiles=0.5,0.9,0.99")
                .run(ctx -> {
                    var props = ctx.getBean(io.github.biglv666.apigovernance.config.ApiGovernanceProperties.class);
                    assertThat(props.getLog().isAccessLogEnabled()).isFalse();
                    assertThat(props.getLog().isLogClientIp()).isFalse();
                    assertThat(props.getLog().getVerySlowThresholdMs()).isEqualTo(3000);
                    assertThat(props.getLog().getSlowLoggerName()).isEqualTo("my.slow.logger");
                    assertThat(props.getLog().getFailureLevel())
                            .isEqualTo(org.springframework.boot.logging.LogLevel.WARN);
                    assertThat(props.getMetrics().getPercentiles()).containsExactly(0.5, 0.9, 0.99);
                });
    }
}
