package io.github.biglv666.apigovernance.filter.impl;

import io.github.biglv666.apigovernance.config.ApiGovernanceProperties;
import io.github.biglv666.apigovernance.filter.FilterContext;
import io.github.biglv666.apigovernance.filter.PostFilter;
import io.github.biglv666.apigovernance.log.AccessLogContext;
import io.github.biglv666.apigovernance.log.AccessLogEmitter;
import io.github.biglv666.apigovernance.log.GovernanceAccessLogEnricher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.logging.LogLevel;

import java.util.Arrays;
import java.util.List;

/**
 * 日志记录过滤器（后置，order = 500）。
 *
 * <p>负责输出「响应情况」访问日志：成功/失败/被拒绝、耗时、异常信息等。默认对所有被拦截请求开启，
 * 可通过 {@code @NoLog} 注解、{@code api.governance.log.enabled=false} 或
 * {@code api.governance.log.access-log-enabled=false} 关闭。
 * 前置过滤器短路拒绝的请求单独以 warn 级别记录状态码与拒绝原因，不与业务失败混淆。</p>
 *
 * <p>1.1.0 起：通用字段写入 MDC（便于 JSON encoder 结构化输出），并支持通过
 * {@link GovernanceAccessLogEnricher} 追加业务字段、调整日志级别（例如把可预期的
 * 业务异常降为 WARN），业务适配不再需要散落到各服务。日志消息文本保持向后兼容。</p>
 *
 * <p>入参与响应体的输出默认关闭（避免敏感信息与超大日志），可分别通过
 * {@code api.governance.log.log-request-params} 与 {@code api.governance.log.log-response} 开启。</p>
 *
 * @author API Governance Team
 * @since 1.0
 */
public class LoggingFilter implements PostFilter {

    private static final Logger log = LoggerFactory.getLogger(LoggingFilter.class);

    /** 入参/响应体日志的最大长度，防止超大对象撑爆日志。 */
    private static final int MAX_DUMP_LENGTH = 512;

    private final ApiGovernanceProperties properties;

    private final List<GovernanceAccessLogEnricher> enrichers;

    /**
     * 兼容 1.0.0 的构造器（无 enricher）。
     *
     * @param properties 全局配置
     * @deprecated 1.1.0 起请使用带 enricher 列表的构造器
     */
    @Deprecated
    public LoggingFilter(ApiGovernanceProperties properties) {
        this(properties, List.of());
    }

    /**
     * 构造日志过滤器。
     *
     * @param properties 全局配置
     * @param enrichers  访问日志增强器列表（可为空）
     */
    public LoggingFilter(ApiGovernanceProperties properties,
                         List<GovernanceAccessLogEnricher> enrichers) {
        this.properties = properties;
        this.enrichers = enrichers == null ? List.of() : List.copyOf(enrichers);
    }

    @Override
    public void doFilter(FilterContext context) {
        if (!context.isLogEnabled() || !properties.getLog().isAccessLogEnabled()) {
            return;
        }

        long elapsed = context.getElapsedTime();
        String apiKey = context.getApiKey();
        String httpMethod = context.getHttpMethod();
        String path = context.getPath();
        long slowThreshold = properties.getLog().getSlowThresholdMs();
        boolean slow = elapsed > slowThreshold;

        AccessLogContext accessLog = new AccessLogContext()
                .put("event", "access")
                .put("api", apiKey)
                .put("httpMethod", httpMethod)
                .put("path", path)
                .put("durationMs", elapsed)
                .put("thresholdMs", slowThreshold)
                .put("slow", slow);
        if (properties.getLog().isLogClientIp() && context.getClientIp() != null) {
            accessLog.put("clientIp", context.getClientIp());
        }

        if (context.isRejected()) {
            // 前置短路拒绝：独立于业务失败，warn 级别并输出真实拒绝原因与状态码
            // （此时 error 为框架 GovernanceException，message 是常量 "REJECTED"，不含原因）
            accessLog.put("outcome", "reject")
                    .put("rejectStatus", context.getRejectStatus())
                    .put("rejectReason", context.getRejectReason())
                    .level(LogLevel.WARN);
            enrich(accessLog, context);
            AccessLogEmitter.emit(log, accessLog.level(), accessLog.fields(),
                    "[API] {} {} - {} - 已拒绝 - 状态: {} - 原因: {} - 耗时: {}ms",
                    httpMethod, path, apiKey, context.getRejectStatus(),
                    context.getRejectReason(), elapsed);
            return;
        }

        if (context.getError() == null) {
            accessLog.put("outcome", "success").level(LogLevel.INFO);
            enrich(accessLog, context);
            AccessLogEmitter.emit(log, accessLog.level(), accessLog.fields(),
                    "[API] {} {} - {} - 成功 - 耗时: {}ms",
                    httpMethod, path, apiKey, elapsed);
            if (properties.getLog().isLogRequestParams()) {
                log.info("[API] {} 入参: {}", apiKey, truncate(Arrays.toString(context.getArgs())));
            }
            if (properties.getLog().isLogResponse()) {
                log.info("[API] {} 响应: {}", apiKey, truncate(String.valueOf(context.getResult())));
            }
        } else {
            Throwable error = context.getError();
            accessLog.put("outcome", "error")
                    .put("errorClass", error.getClass().getName())
                    .put("errorMessage", error.getMessage())
                    .level(properties.getLog().getFailureLevel());
            enrich(accessLog, context);
            AccessLogEmitter.emit(log, accessLog.level(), accessLog.fields(),
                    "[API] {} {} - {} - 失败 - 耗时: {}ms - 错误: {}",
                    httpMethod, path, apiKey, elapsed, error.getMessage());
        }
    }

    /**
     * 回调宿主 enricher；单个 enricher 异常只记 warn，不影响访问日志输出。
     */
    private void enrich(AccessLogContext accessLog, FilterContext context) {
        for (GovernanceAccessLogEnricher enricher : enrichers) {
            try {
                enricher.enrich(accessLog, context);
            } catch (Exception e) {
                log.warn("访问日志增强器执行异常 - enricher: {}, 错误: {}",
                        enricher.getClass().getName(), e.getMessage());
            }
        }
    }

    /**
     * 截断过长的字符串，避免日志膨胀。
     */
    private String truncate(String text) {
        if (text == null) {
            return "null";
        }
        if (text.length() <= MAX_DUMP_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_DUMP_LENGTH) + "...(截断)";
    }

    @Override
    public int getOrder() {
        return 500;
    }
}
