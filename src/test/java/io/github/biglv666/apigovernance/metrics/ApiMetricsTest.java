package io.github.biglv666.apigovernance.metrics;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * 单 API 指标测试：验证平均耗时的统计口径。
 *
 * @author API Governance Team
 * @since 0.5.1
 */
class ApiMetricsTest {

    @Test
    void avgElapsedUsesExecutedRequestsAsDenominator() {
        // 回归：平均耗时曾以 totalRequests（含被拒绝请求）为分母，
        // 拒绝请求耗时为 0，会稀释平均值误导观测
        ApiMetrics metrics = new ApiMetrics("com.x.A#get", 10, 300_000L);
        metrics.recordStart();
        metrics.recordResult(100, true, false, "GET", "/a", null);
        metrics.recordStart();
        metrics.recordResult(200, false, false, "GET", "/a", "err");
        // 一次拒绝：计入 totalRequests 但不产生耗时
        metrics.recordStart();
        metrics.recordReject("GET", "/a", "too many");

        assertThat(metrics.getTotalRequests()).isEqualTo(3);
        assertThat(metrics.getRejectRequests()).isEqualTo(1);
        // 分母 = success(1) + fail(1) = 2，avg = (100+200)/2 = 150
        assertThat(metrics.getAvgElapsedMs()).isCloseTo(150.0, within(0.001));
    }

    @Test
    void avgElapsedIsZeroWhenOnlyRejectedRequests() {
        ApiMetrics metrics = new ApiMetrics("com.x.A#get", 10, 300_000L);
        metrics.recordStart();
        metrics.recordReject("GET", "/a", "too many");

        assertThat(metrics.getAvgElapsedMs()).isEqualTo(0.0);
    }

    @Test
    void percentilesUseNearestRankAndExcludeRejectedRequests() {
        ApiMetrics metrics = new ApiMetrics("com.x.A#p", 200, 300_000L);
        metrics.recordStart();
        metrics.recordReject("GET", "/a", "too many");
        for (int i = 1; i <= 100; i++) {
            metrics.recordStart();
            metrics.recordResult(i, true, false, "GET", "/a", null);
        }
        Map<Double, Long> p = metrics.percentileElapsedMs(List.of(0.5, 0.95, 0.99));
        assertThat(p).containsEntry(0.5, 50L)
                .containsEntry(0.95, 95L)
                .containsEntry(0.99, 99L);
    }

    @Test
    void percentilesHandleEmptySingleCustomAndInvalidInputs() {
        ApiMetrics metrics = new ApiMetrics("com.x.A#p", 10, 300_000L);
        assertThat(metrics.percentileElapsedMs(List.of(0.5, 0.95))).isEmpty();
        assertThat(metrics.percentileElapsedMs(null)).isEmpty();
        assertThat(metrics.percentileElapsedMs(List.of())).isEmpty();

        metrics.recordStart();
        metrics.recordResult(37, true, false, "GET", "/a", null);
        assertThat(metrics.percentileElapsedMs(List.of(0.99)))
                .containsEntry(0.99, 37L);
        assertThat(metrics.percentileElapsedMs(List.of(0.5, 0.0, -0.1, 1.1, 0.995)))
                .containsEntry(0.5, 37L)
                .containsEntry(0.995, 37L)
                .hasSize(2);
    }

    @Test
    void percentilesStayBoundedAndSafeUnderConcurrentRecording() throws Exception {
        ApiMetrics metrics = new ApiMetrics("com.x.A#stress", 500, 300_000L);
        int threads = 16;
        int perThread = 5_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        for (int t = 0; t < threads; t++) {
            pool.submit(() -> {
                try {
                    start.await();
                    for (int i = 0; i < perThread; i++) {
                        metrics.recordStart();
                        metrics.recordResult(i % 1000, true, false, "GET", "/stress", null);
                        if (i % 500 == 0) {
                            Map<Double, Long> p = metrics.percentileElapsedMs(List.of(0.5, 0.95, 0.99));
                            assertThat(p.values()).allMatch(v -> v >= 0 && v <= 1000);
                        }
                    }
                } catch (Throwable e) {
                    failure.compareAndSet(null, e);
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        assertThat(failure.get()).isNull();
        assertThat(metrics.getRecentRecords()).hasSizeLessThanOrEqualTo(500);
        Map<Double, Long> finalP = metrics.percentileElapsedMs(List.of(0.5, 0.95, 0.99));
        assertThat(finalP.values()).allMatch(v -> v >= 0 && v <= 1000);
    }
}
