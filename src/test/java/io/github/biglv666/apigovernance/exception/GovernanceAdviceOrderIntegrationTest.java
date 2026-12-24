package io.github.biglv666.apigovernance.exception;

import io.github.biglv666.apigovernance.annotation.RateLimit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 回归：宿主存在兜底 {@code @ExceptionHandler(Exception.class)} 时，治理拒绝
 * 必须仍由 {@link GovernanceExceptionHandler} 处理，不能被改写为 HTTP 200。
 *
 * @author API Governance Team
 * @since 1.1.0
 */
@SpringBootTest(classes = GovernanceAdviceOrderIntegrationTest.App.class,
        properties = {
                "api.governance.management.enabled=false",
                "api.governance.metrics.micrometer-enabled=false"
        })
@AutoConfigureMockMvc
class GovernanceAdviceOrderIntegrationTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({LimitedController.class, CatchAllAdvice.class})
    static class App {
    }

    @RestController
    @RequestMapping("/advice-order")
    static class LimitedController {
        @GetMapping("/limited")
        @RateLimit(limit = 0)
        public String limited() {
            return "ok";
        }
    }

    /**
     * 模拟宿主兜底异常处理器（例如 web-common 的 GlobalExceptionHandler）：
     * 没有 @Order 时默认最低优先级，容易抢占特定异常处理器。
     */
    @RestControllerAdvice
    static class CatchAllAdvice {
        @ExceptionHandler(Exception.class)
        public ResponseEntity<Map<String, Object>> catchAll(Exception e) {
            return ResponseEntity.ok(Map.of("code", "SYSTEM_ERROR", "message", "caught by app"));
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void governanceExceptionHandlerMustOutrankCatchAllAdvice() throws Exception {
        Order order = GovernanceExceptionHandler.class.getAnnotation(Order.class);
        assertThat(order).isNotNull();
        assertThat(order.value()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);

        mockMvc.perform(get("/advice-order/limited"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("REJECTED"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not("SYSTEM_ERROR")));
    }
}
