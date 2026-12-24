package io.github.biglv666.apigovernance.log;

import io.github.biglv666.apigovernance.filter.FilterContext;

/**
 * 访问日志增强扩展点 —— 宿主只提供业务字段，不控制日志格式。
 *
 * <p>注册为 Spring Bean 即自动生效。访问日志与慢请求日志在真正输出前都会回调本接口：
 * 宿主可从中提取当前用户、租户、业务错误码等字段写入 {@link AccessLogContext}，
 * 或把可预期的业务异常级别从 ERROR 调整为 WARN。通用能力（结构化字段、MDC、
 * 慢日志路由、日志格式）全部留在 starter 内，业务适配不必散落到各服务代码。</p>
 *
 * <h3>约束</h3>
 * <ul>
 *   <li>回调在<b>请求线程上同步执行</b>，实现必须轻量、快速返回，不得执行远程调用或重查询；</li>
 *   <li>不得抛出异常；框架会隔离异常（记 warn 并继续输出日志），但会影响性能；</li>
 *   <li>不得写入密码、token、票据、请求体等敏感信息。</li>
 * </ul>
 *
 * @author API Governance Team
 * @since 1.1.0
 */
@FunctionalInterface
public interface GovernanceAccessLogEnricher {

    /**
     * 增强访问日志字段。
     *
     * @param log     访问日志上下文（可写入字段、调整级别）
     * @param context 本次请求的治理过滤器上下文（含 apiKey、HTTP 方法、路径、耗时、异常等）
     */
    void enrich(AccessLogContext log, FilterContext context);
}
