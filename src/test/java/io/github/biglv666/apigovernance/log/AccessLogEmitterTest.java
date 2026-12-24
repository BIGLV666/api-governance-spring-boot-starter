package io.github.biglv666.apigovernance.log;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.logging.LogLevel;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 访问日志输出器测试：MDC 生命周期、级别短路、字段清洗与截断。
 *
 * @author API Governance Team
 * @since 1.1.0
 */
class AccessLogEmitterTest {

    private static final String NAME = "io.github.biglv666.apigovernance.log.AccessLogEmitterTest";

    private Logger logger;

    private ListAppender<ILoggingEvent> appender;

    private Level originalLevel;

    @BeforeEach
    void setUp() {
        logger = (Logger) LoggerFactory.getLogger(NAME);
        originalLevel = logger.getLevel();
        logger.setLevel(Level.TRACE);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        logger.setLevel(originalLevel);
        MDC.clear();
    }

    @Test
    void mdcFieldsAreRestoredEvenWhenSameKeyAlreadyExists() {
        MDC.put("api", "outer");
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("api", "inner");
        fields.put("n", 12);
        fields.put("skipNull", null);
        fields.put(" ", "ignored");

        AccessLogEmitter.emit(logger, LogLevel.WARN, fields, "hello {}", "world");

        assertThat(MDC.get("api")).isEqualTo("outer");
        assertThat(MDC.get("n")).isNull();
        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage()).isEqualTo("hello world");
        assertThat(event.getMDCPropertyMap())
                .containsEntry("api", "inner")
                .containsEntry("n", "12")
                .doesNotContainKeys("skipNull", " ");
    }

    @Test
    void disabledLevelSkipsMdcWorkAndLogging() {
        logger.setLevel(Level.ERROR);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("api", "x");
        AccessLogEmitter.emit(logger, LogLevel.INFO, fields, "ignored");
        assertThat(appender.list).isEmpty();
        assertThat(MDC.get("api")).isNull();
    }

    @Test
    void newlinesAndOversizedValuesAreSanitized() {
        String huge = "a".repeat(5000) + "\\r\\nsecond";
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("errorMessage", huge);
        AccessLogEmitter.emit(logger, LogLevel.ERROR, fields, "boom");
        String value = appender.list.get(0).getMDCPropertyMap().get("errorMessage");
        assertThat(value).doesNotContain("\\n").doesNotContain("\\r");
        assertThat(value).endsWith("...(truncated)");
        assertThat(value.length()).isLessThanOrEqualTo(1024 + "...(truncated)".length());
    }

    @Test
    void nullLevelFallsBackToInfoAndNullFieldsAreAllowed() {
        AccessLogEmitter.emit(logger, null, null, "ok");
        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.INFO);
    }
}
