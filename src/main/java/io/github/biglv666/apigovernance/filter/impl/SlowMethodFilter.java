package io.github.biglv666.apigovernance.filter.impl;

import io.github.biglv666.apigovernance.config.ApiGovernanceProperties;
import io.github.biglv666.apigovernance.filter.FilterContext;
import io.github.biglv666.apigovernance.filter.PostFilter;
import io.github.biglv666.apigovernance.log.AccessLogContext;
import io.github.biglv666.apigovernance.log.AccessLogEmitter;
import io.github.biglv666.apigovernance.log.GovernanceAccessLogEnricher;
import io.github.biglv666.apigovernance.metrics.MetricsRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.logging.LogLevel;

import java.util.List;

/**
 * 慢方法/指标统计过滤器（后置，order = 400）。
 *
 * <p>负责「记录耗时」与「更新统计」两件事：
 * <ul>
 *   <li>将本次请求的耗时、成功/失败、是否慢方法写入内存指标（{@link MetricsRegistry}）；</li>
 *   <li>当耗时超过阈值（{@code api.governance.log.slow-threshold-ms}）时输出慢方法日志。
 *       1.1.0 起写入独立 logger（默认 {@code io.github.biglv666.apigovernance.slow}），
 *       宿主可在 logback 中单独路由到慢请求文件；超过
 *       {@code api.governance.log.very-slow-threshold-ms}（&gt;0 时启用）升级为 ERROR 并标记
 *       {@code slowLevel=very_slow}。</li>
 * </ul>
 *
 * <p>被前置过滤器拒绝的请求（如限流）不会进入本过滤器，其指标已在拒绝处记录。
 * 慢请求日志同样会回调 {@link GovernanceAccessLogEnricher}，复用宿主提供的 userId/tenantId
 * 等业务字段，不要求业务代码重复拼装。</p>
 *
 * @author API Governance Team
 * @since 1.0
 */
public class SlowMethodFilter implements PostFilter {

    /** 默认慢请求专用 logger 名。 */
    public static final String DEFAULT_SLOW_LOGGER_NAME =
            "io.github.biglv666.apigovernance.slow";

    private static final Logger log = LoggerFactory.getLogger(SlowMethodFilter.class);

    private final MetricsRegistry metricsRegistry;
    private final ApiGovernanceProperties properties;
    private final List<GovernanceAccessLogEnricher> enrichers;
    private final Logger slowLogger;

    /**
     * 兼容 1.0.0 的构造器（无 enricher）。
     *
     * @param metricsRegistry 指标注册表
     * @param properties      全局配置
     * @deprecated 1.1.0 起请使用带 enricher 列表的构造器
     */
    @Deprecated
    public SlowMethodFilter(MetricsRegistry metricsRegistry, ApiGovernanceProperties properties) {
        this(metricsRegistry, properties, List.of());
    }

    /**
     * 构造慢方法过滤器。
     *
     * @param metricsRegistry 指标注册表
     * @param properties      全局配置
     * @param enrichers       访问日志增强器列表（可为空）
     */
    public SlowMethodFilter(MetricsRegistry metricsRegistry, ApiGovernanceProperties properties,
                            List<GovernanceAccessLogEnricher> enrichers) {
        this.metricsRegistry = metricsRegistry;
        this.properties = properties;
        this.enrichers = enrichers == null ? List.of() : List.copyOf(enrichers);
        String loggerName = properties.getLog().getSlowLoggerName();
        this.slowLogger = LoggerFactory.getLogger(
                loggerName == null || loggerName.isBlank() ? DEFAULT_SLOW_LOGGER_NAME : loggerName);
    }

    @Override
    public void doFilter(FilterContext context) {
        // 被拒绝的请求（限流等）已在其触发处记录，避免重复统计
        if (context.isRejected()) {
            return;
        }

        long elapsed = context.getElapsedTime();
        boolean success = context.getError() == null;
        long threshold = properties.getLog().getSlowThresholdMs();
        boolean slow = elapsed > threshold;
        String errorMsg = context.getError() == null ? null : context.getError().getMessage();

        metricsRegistry.recordResult(context.getApiKey(), elapsed, success, slow,
                context.getHttpMethod(), context.getPath(), errorMsg);

        if (slow) {
            emitSlowLog(context, elapsed, threshold, success);
        }
    }

    /**
     * 输出慢请求结构化日志（独立 logger；级别按 very-slow 阈值区分）。
     */
    private void emitSlowLog(FilterContext context, long elapsed, long threshold, boolean success) {
        long verySlowThreshold = properties.getLog().getVerySlowThresholdMs();
        boolean verySlow = verySlowThreshold > 0
                && elapsed > Math.max(verySlowThreshold, threshold);

        AccessLogContext accessLog = new AccessLogContext()
                .put("event", "slow_request")
                .put("api", context.getApiKey())
                .put("httpMethod", context.getHttpMethod())
                .put("path", context.getPath())
                .put("durationMs", elapsed)
                .put("thresholdMs", threshold)
                .put("slow", true)
                .put("slowLevel", verySlow ? "very_slow" : "slow")
                .put("outcome", success ? "success" : "error");
        if (properties.getLog().isLogClientIp() && context.getClientIp() != null) {
            accessLog.put("clientIp", context.getClientIp());
        }
        if (context.getError() != null) {
            accessLog.put("errorClass", context.getError().getClass().getName())
                    .put("errorMessage", context.getError().getMessage());
        }

        for (GovernanceAccessLogEnricher enricher : enrichers) {
            try {
                enricher.enrich(accessLog, context);
            } catch (Exception e) {
                log.warn("慢日志增强器执行异常 - enricher: {}, 错误: {}",
                        enricher.getClass().getName(), e.getMessage());
            }
        }
        // 慢日志级别由 very-slow 阈值决定，避免 enricher 把慢日志误降为 INFO 导致漏告警
        LogLevel level = verySlow ? LogLevel.ERROR : LogLevel.WARN;
        AccessLogEmitter.emit(slowLogger, level, accessLog.fields(),
                "慢方法 - API: {} ({}) 耗时: {}ms 阈值: {}ms{}",
                context.getApiKey(), context.getPath(), elapsed, threshold,
                verySlow ? " [very_slow]" : "");
    }

    @Override
    public int getOrder() {
        return 400;
    }
}
