package io.github.biglv666.apigovernance.log;

import org.springframework.boot.logging.LogLevel;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 访问日志字段载体 —— 在日志过滤器与宿主扩展点之间传递结构化字段。
 *
 * <p>框架会预先写入通用字段（{@code event}/{@code api}/{@code httpMethod}/{@code path}/
 * {@code durationMs}/{@code outcome}/{@code slow} 等）。宿主通过
 * {@link GovernanceAccessLogEnricher} 追加业务字段（如 {@code userId}/{@code tenantId}/
 * {@code bizCode}），也可调整日志级别（例如把可预期的业务异常从 ERROR 降为 WARN）。</p>
 *
 * <p>字段最终写入 MDC，宿主使用 Logback JSON encoder 时可作为结构化字段输出；
 * 使用文本 pattern 时保持原有日志消息不变，不会破坏既有日志检索。</p>
 *
 * @author API Governance Team
 * @since 1.1.0
 */
public final class AccessLogContext {

    /** 结构化字段（保持写入顺序）。 */
    private final Map<String, Object> fields = new LinkedHashMap<>();

    /** 日志级别（默认 INFO，由过滤器或 enricher 调整）。 */
    private LogLevel level = LogLevel.INFO;

    /**
     * 写入一个字段；值不为 null。key 为空白时忽略。
     *
     * @param key   字段名
     * @param value 字段值；为 null 时移除同名旧字段
     * @return 当前上下文，便于链式调用
     */
    public AccessLogContext put(String key, Object value) {
        if (key == null || key.isBlank()) {
            return this;
        }
        if (value == null) {
            fields.remove(key);
        } else {
            fields.put(key, value);
        }
        return this;
    }

    /**
     * 仅当字段不存在时写入。
     *
     * @param key   字段名
     * @param value 字段值；为 null 时不做任何事
     * @return 当前上下文
     */
    public AccessLogContext putIfAbsent(String key, Object value) {
        if (key != null && !key.isBlank() && value != null) {
            fields.putIfAbsent(key, value);
        }
        return this;
    }

    /**
     * 读取字段值。
     *
     * @param key 字段名
     * @return 字段值；不存在时返回 null
     */
    public Object get(String key) {
        return fields.get(key);
    }

    /**
     * 当前字段的只读视图。
     *
     * @return 字段快照（不可变）
     */
    public Map<String, Object> fields() {
        return Collections.unmodifiableMap(fields);
    }

    /**
     * 当前日志级别。
     *
     * @return 日志级别，不为 null
     */
    public LogLevel level() {
        return level;
    }

    /**
     * 设置日志级别；传 null 时忽略。
     *
     * @param level 目标级别
     * @return 当前上下文
     */
    public AccessLogContext level(LogLevel level) {
        if (level != null) {
            this.level = level;
        }
        return this;
    }
}
