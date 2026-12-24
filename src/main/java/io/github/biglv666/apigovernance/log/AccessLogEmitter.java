package io.github.biglv666.apigovernance.log;

import org.slf4j.Logger;
import org.slf4j.MDC;
import org.springframework.boot.logging.LogLevel;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 访问日志输出器 —— 把结构化字段临时写入 MDC 后输出日志，并在 finally 中精确恢复。
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li><b>线程池安全</b>：只修改本次要写入的 key，输出后恢复原值（原先不存在则移除），
 *       不会把本次请求的字段遗留给同一线程的下一个请求；</li>
 *   <li><b>日志级别短路</b>：级别未开启时直接返回，不做 MDC 写入与字符串格式化；</li>
 *   <li><b>字段长度上限</b>：单字段最多 {@value #MAX_FIELD_VALUE_LENGTH} 字符，
 *       并替换 CR/LF，防止超大异常消息或恶意输入把日志文件撑爆；</li>
 *   <li><b>向后兼容</b>：日志消息文本保持既有格式，文本 pattern 的使用方不受影响。</li>
 * </ul>
 *
 * @author API Governance Team
 * @since 1.1.0
 */
public final class AccessLogEmitter {

    /** 单个结构化字段值的最大字符数。 */
    static final int MAX_FIELD_VALUE_LENGTH = 1024;

    private AccessLogEmitter() {
    }

    /**
     * 输出一条携带结构化字段的日志。
     *
     * @param logger 目标 logger
     * @param level  日志级别（null 按 INFO）
     * @param fields 结构化字段（key 为空白或 value 为 null 时跳过）
     * @param format 日志消息格式（SLF4J 占位符）
     * @param args   消息参数
     */
    public static void emit(Logger logger, LogLevel level, Map<String, Object> fields,
                            String format, Object... args) {
        LogLevel effectiveLevel = level == null ? LogLevel.INFO : level;
        if (!isEnabled(logger, effectiveLevel)) {
            return;
        }

        Map<String, String> previous = null;
        if (fields != null && !fields.isEmpty()) {
            previous = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : fields.entrySet()) {
                String key = entry.getKey();
                if (key == null || key.isBlank() || entry.getValue() == null) {
                    continue;
                }
                String value = sanitize(entry.getValue());
                previous.putIfAbsent(key, MDC.get(key));
                MDC.put(key, value);
            }
        }

        try {
            switch (effectiveLevel) {
                case ERROR -> logger.error(format, args);
                case WARN -> logger.warn(format, args);
                case DEBUG -> logger.debug(format, args);
                case TRACE -> logger.trace(format, args);
                default -> logger.info(format, args);
            }
        } finally {
            if (previous != null) {
                for (Map.Entry<String, String> entry : previous.entrySet()) {
                    if (entry.getValue() == null) {
                        MDC.remove(entry.getKey());
                    } else {
                        MDC.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        }
    }

    /**
     * 判断 logger 对应级别是否开启。
     */
    static boolean isEnabled(Logger logger, LogLevel level) {
        return switch (level) {
            case ERROR -> logger.isErrorEnabled();
            case WARN -> logger.isWarnEnabled();
            case DEBUG -> logger.isDebugEnabled();
            case TRACE -> logger.isTraceEnabled();
            default -> logger.isInfoEnabled();
        };
    }

    /**
     * 字段值字符串化、去除换行并截断超长值。
     */
    static String sanitize(Object value) {
        String text = String.valueOf(value)
                .replace('\r', ' ')
                .replace('\n', ' ');
        if (text.length() <= MAX_FIELD_VALUE_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_FIELD_VALUE_LENGTH) + "...(truncated)";
    }
}
