package io.github.biglv666.apigovernance.config;

import io.github.biglv666.apigovernance.alert.GovernanceAlertNotifier;
import io.github.biglv666.apigovernance.alert.dedup.AlertDeduplicationGate;
import io.github.biglv666.apigovernance.alert.dedup.RedisAlertDeduplicationGate;
import io.github.biglv666.apigovernance.alert.internal.AlertDispatcher;
import io.github.biglv666.apigovernance.alert.webhook.WebhookAlertNotifier;
import io.github.biglv666.apigovernance.async.aspect.AsyncActionAspect;
import io.github.biglv666.apigovernance.async.internal.AsyncDispatcher;
import io.github.biglv666.apigovernance.async.internal.AsyncEventFactory;
import io.github.biglv666.apigovernance.async.internal.AsyncHandlerRegistry;
import io.github.biglv666.apigovernance.async.internal.DefaultAsyncExecutorProvider;
import io.github.biglv666.apigovernance.async.internal.LoggingAsyncHandlerExceptionHandler;
import io.github.biglv666.apigovernance.async.internal.LoggingAsyncTaskRejectionHandler;
import io.github.biglv666.apigovernance.async.internal.NoopAsyncTaskContextPropagator;
import io.github.biglv666.apigovernance.async.internal.WebContextEnricher;
import io.github.biglv666.apigovernance.async.spi.AsyncEventEnricher;
import io.github.biglv666.apigovernance.async.spi.AsyncExecutionListener;
import io.github.biglv666.apigovernance.async.spi.AsyncExecutorProvider;
import io.github.biglv666.apigovernance.async.spi.AsyncHandlerExceptionHandler;
import io.github.biglv666.apigovernance.async.spi.AsyncTaskRejectionHandler;
import io.github.biglv666.apigovernance.async.spi.AsyncTaskContextPropagator;
import io.github.biglv666.apigovernance.aspect.GovernanceAspect;
import io.github.biglv666.apigovernance.concurrency.ConcurrencyLimiter;
import io.github.biglv666.apigovernance.concurrency.LocalConcurrencyLimiter;
import io.github.biglv666.apigovernance.exception.GovernanceExceptionHandler;
import io.github.biglv666.apigovernance.filter.FilterChain;
import io.github.biglv666.apigovernance.filter.PostFilter;
import io.github.biglv666.apigovernance.filter.PreFilter;
import io.github.biglv666.apigovernance.filter.impl.LoggingFilter;
import io.github.biglv666.apigovernance.filter.impl.MetadataCollectorFilter;
import io.github.biglv666.apigovernance.filter.impl.RateLimitFilter;
import io.github.biglv666.apigovernance.filter.impl.SlowMethodFilter;
import io.github.biglv666.apigovernance.filter.impl.TrafficStatisticsFilter;
import io.github.biglv666.apigovernance.health.ApiGovernanceHealthIndicator;
import io.github.biglv666.apigovernance.health.ApiGovernanceInfoContributor;
import io.github.biglv666.apigovernance.log.GovernanceAccessLogEnricher;
import io.github.biglv666.apigovernance.management.GovernanceManagementAuthFilter;
import io.github.biglv666.apigovernance.management.GovernanceManagementController;
import io.github.biglv666.apigovernance.metrics.MetricsEventListener;
import io.github.biglv666.apigovernance.metrics.MetricsRegistry;
import io.github.biglv666.apigovernance.metrics.micrometer.MicrometerAsyncExecutionListener;
import io.github.biglv666.apigovernance.metrics.micrometer.MicrometerMetricsEventListener;
import io.github.biglv666.apigovernance.web.BodySizeLimitFilter;
import io.github.biglv666.apigovernance.ratelimit.DefaultRateLimitKeyResolver;
import io.github.biglv666.apigovernance.ratelimit.RateLimitAlgorithm;
import io.github.biglv666.apigovernance.ratelimit.RateLimitKeyResolver;
import io.github.biglv666.apigovernance.ratelimit.RateLimitRejectHandler;
import io.github.biglv666.apigovernance.ratelimit.RateLimiter;
import io.github.biglv666.apigovernance.ratelimit.RateLimitStrategy;
import io.github.biglv666.apigovernance.ratelimit.StrategyRateLimiter;
import io.github.biglv666.apigovernance.ratelimit.FailSafeRateLimiter;
import io.github.biglv666.apigovernance.ratelimit.local.SlidingWindowRateLimiter;
import io.github.biglv666.apigovernance.ratelimit.local.TokenBucketRateLimiter;
import io.github.biglv666.apigovernance.ratelimit.redis.RedisSlidingWindowRateLimiter;
import io.github.biglv666.apigovernance.ratelimit.redis.RedisTokenBucketRateLimiter;
import io.github.biglv666.apigovernance.ratelimit.rules.InMemoryRateRuleStore;
import io.github.biglv666.apigovernance.ratelimit.rules.InMemoryRuleAuditLog;
import io.github.biglv666.apigovernance.ratelimit.rules.RateRuleStore;
import io.github.biglv666.apigovernance.ratelimit.rules.RedisRateRuleStore;
import io.github.biglv666.apigovernance.ratelimit.rules.RuleAuditLog;
import io.github.biglv666.apigovernance.ratelimit.rules.RuleSeedLoader;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.core.Ordered;
import org.springframework.core.io.ResourceLoader;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

/**
 * API 治理自动配置 —— 「一切皆插件」的装配中心。
 *
 * <p>通过 Spring Boot 自动装配（见 {@code META-INF/spring/...AutoConfiguration.imports}）加载，
 * 一次性注册默认全局配置、Controller 治理主切面、异步动作精确切面、过滤器管道、
 * 限流器插件与后台管理接口。
 *
 * <h3>「注册 Bean 配置」与「yml 配置」二选一</h3>
 * <ul>
 *   <li>限流器：注册自定义 {@code @Bean RateLimiter} 即可完全替换（{@code @ConditionalOnMissingBean}）；</li>
 *   <li>自定义算法策略：注册 {@code @Bean RateLimitStrategy} 并配置 {@code algorithm=custom}；</li>
 *   <li>其余全局配置：通过 yml（{@code api.governance.*}）覆盖默认值。</li>
 * </ul>
 *
 * @author API Governance Team
 * @since 1.0
 */
@Configuration(proxyBeanMethods = false)
@EnableAspectJAutoProxy(proxyTargetClass = true)
@EnableConfigurationProperties(ApiGovernanceProperties.class)
@ConditionalOnProperty(prefix = "api.governance", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ApiGovernanceAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ApiGovernanceAutoConfiguration.class);

    // ==================== 内存指标与事件监听 ====================

    /**
     * 内存指标注册表（有界滑动窗口，保证内存不膨胀）。
     *
     * <p>创建时自动收集容器内所有 {@link MetricsEventListener} Bean（内置的 Micrometer
     * 桥接、告警分发器，以及用户自定义监听器），注册为事件监听器。
     */
    @Bean
    @ConditionalOnMissingBean
    public MetricsRegistry metricsRegistry(ApiGovernanceProperties properties,
                                           ObjectProvider<MetricsEventListener> eventListeners) {
        ApiGovernanceProperties.Metrics m = properties.getMetrics();
        MetricsRegistry registry = new MetricsRegistry(m.getMaxApis(), m.getWindowSize(),
                m.getWindowSeconds() * 1000L);
        eventListeners.orderedStream().forEach(registry::addListener);
        return registry;
    }

    // ==================== Micrometer 指标桥接 ====================

    /**
     * Micrometer 指标桥接监听器：把治理事件同步为标准 Micrometer Counter / Timer，
     * 供 /actuator/prometheus 等标准生态采集。容器中没有 MeterRegistry 时本 Bean 为空转实现。
     *
     * <p>{@code spring-boot-starter-actuator} 为可选依赖：类路径无 Micrometer 时
     * 整组桥接 Bean 不装配（治理核心能力不受影响）。
     */
    @Bean
    @ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
    @ConditionalOnProperty(prefix = "api.governance.metrics", name = "micrometer-enabled",
            havingValue = "true", matchIfMissing = true)
    public MicrometerMetricsEventListener micrometerMetricsEventListener(
            ObjectProvider<MeterRegistry> meterRegistry) {
        return new MicrometerMetricsEventListener(meterRegistry.getIfAvailable());
    }

    /**
     * 「统计 API 数量」Gauge：直接从内存注册表读取，随 /actuator/metrics 暴露。
     * 容器中没有 MeterRegistry 时不注册（返回 NullBean）。
     */
    @Bean(name = "apiGovernanceTrackedApisGauge")
    @ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
    @ConditionalOnProperty(prefix = "api.governance.metrics", name = "micrometer-enabled",
            havingValue = "true", matchIfMissing = true)
    public Gauge apiGovernanceTrackedApisGauge(ObjectProvider<MeterRegistry> meterRegistry,
                                               MetricsRegistry metricsRegistry) {
        MeterRegistry registry = meterRegistry.getIfAvailable();
        if (registry == null) {
            return null;
        }
        return Gauge.builder(MicrometerMetricsEventListener.METRIC_APIS_TRACKED,
                        metricsRegistry, MetricsRegistry::size)
                .description("Number of APIs currently tracked by api-governance")
                .register(registry);
    }

    // ==================== 异步执行 Micrometer 桥接（0.5.0 新增） ====================

    /**
     * 异步执行 Micrometer 桥接：异步 Handler 的执行结果与线程池水位同步为标准指标。
     * 容器中没有 MeterRegistry 时不创建（异步链路零指标开销）。
     */
    @Bean
    @ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
    @ConditionalOnProperty(prefix = "api.governance.metrics", name = "micrometer-enabled",
            havingValue = "true", matchIfMissing = true)
    public MicrometerAsyncExecutionListener micrometerAsyncExecutionListener(
            ObjectProvider<MeterRegistry> meterRegistry,
            ObjectProvider<AsyncExecutorProvider> executorProvider) {
        MeterRegistry registry = meterRegistry.getIfAvailable();
        if (registry == null) {
            return null;
        }
        AsyncExecutorProvider provider = executorProvider.getIfAvailable();
        return new MicrometerAsyncExecutionListener(registry,
                provider == null ? null : provider.getExecutor());
    }

    // ==================== 告警 ====================

    /**
     * 内置 Webhook 告警通知器：仅在显式启用且配置了 URL 时创建。
     */
    @Bean
    @ConditionalOnProperty(prefix = "api.governance.alert.webhook", name = "enabled",
            havingValue = "true")
    public GovernanceAlertNotifier webhookAlertNotifier(ApiGovernanceProperties properties) {
        ApiGovernanceProperties.Webhook webhook = properties.getAlert().getWebhook();
        if (webhook.getUrl() == null || webhook.getUrl().trim().isEmpty()) {
            throw new IllegalStateException(
                    "api.governance.alert.webhook.enabled=true 但未配置 webhook.url，请补充目标地址");
        }
        log.info("启用 Webhook 告警通知器 - platform: {}", webhook.getPlatform());
        return new WebhookAlertNotifier(webhook.getUrl().trim(), webhook.getTimeoutMs(),
                webhook.getSecretToken(), webhook.getPlatform(), webhook.getSignSecret());
    }

    /**
     * 告警分发器：把指标事件转换为告警并分发给所有通知器（含告警风暴抑制）。
     * 告警关闭或无通知器时为空转实现（零开销）。开启 {@code cluster-dedup-enabled}
     * 且容器中存在去重闸门时，同一告警全集群只分发一条（0.7.0 新增）。
     */
    @Bean
    @ConditionalOnProperty(prefix = "api.governance.alert", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public AlertDispatcher alertDispatcher(ApiGovernanceProperties properties,
                                           ObjectProvider<GovernanceAlertNotifier> notifiers,
                                           ObjectProvider<AlertDeduplicationGate> dedupGate) {
        List<GovernanceAlertNotifier> notifierList = notifiers.orderedStream().toList();
        AlertDeduplicationGate gate = properties.getAlert().isClusterDedupEnabled()
                ? dedupGate.getIfAvailable()
                : null;
        log.info("配置告警分发器 - 通知器数量: {}, 抑制窗口: {}ms, 恢复通知: {}, 集群去重: {}",
                notifierList.size(), properties.getAlert().getSuppressIntervalMs(),
                properties.getAlert().isRecoveryEnabled() ? "开" : "关",
                gate != null ? "开(" + gate.getName() + ")" : "关");
        return new AlertDispatcher(notifierList, properties.getAlert().getSuppressIntervalMs(),
                properties.getLog().getSlowThresholdMs(), properties.getAlert().isRecoveryEnabled(),
                gate);
    }

    // ==================== 限流器插件 ====================

    /**
     * 本机限流器（默认）。
     *
     * <p>根据 {@code algorithm} 选择令牌桶/滑动窗口；当 {@code algorithm=custom} 时，
     * 包装用户注册的 {@link RateLimitStrategy} Bean。
     */
    @Bean
    @ConditionalOnMissingBean(RateLimiter.class)
    @ConditionalOnProperty(prefix = "api.governance.rate-limit", name = "type",
            havingValue = "local", matchIfMissing = true)
    public RateLimiter localRateLimiter(ApiGovernanceProperties properties,
                                        ObjectProvider<RateLimitStrategy> strategies) {
        RateLimitAlgorithm algorithm = RateLimitAlgorithm.fromCode(properties.getRateLimit().getAlgorithm());
        if (algorithm == RateLimitAlgorithm.CUSTOM) {
            RateLimitStrategy strategy = strategies.getIfAvailable();
            if (strategy == null) {
                throw new IllegalStateException(
                        "限流算法配置为 custom，但未找到 RateLimitStrategy Bean，请注册一个自定义策略");
            }
            log.info("配置限流器: 自定义算法策略 ({})", strategy.getClass().getSimpleName());
            return new StrategyRateLimiter("custom-strategy", strategy);
        }
        if (algorithm == RateLimitAlgorithm.SLIDING_WINDOW) {
            log.info("配置限流器: 本机滑动窗口 (maxEntries: {})", properties.getRateLimit().getMaxEntries());
            return new SlidingWindowRateLimiter(properties.getRateLimit().getMaxEntries());
        }
        log.info("配置限流器: 本机令牌桶 (maxEntries: {})", properties.getRateLimit().getMaxEntries());
        return new TokenBucketRateLimiter(properties.getRateLimit().getMaxEntries());
    }

    // ==================== 动态限流规则存储（0.7.0 新增） ====================

    /**
     * 动态限流规则存储装配：类级 {@code dynamic-rules.enabled} 开关 + 方法级
     * {@code rate-limit.type} 联动选择实现 —— local 用进程内存（单节点生效），
     * redis 用 Redis Hash + 版本号（全集群一致）。注册自定义
     * {@code RateRuleStore} Bean 可完全替换。
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "api.governance.rate-limit.dynamic-rules", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    static class DynamicRateRulesConfiguration {

        @Bean
        @ConditionalOnMissingBean(RateRuleStore.class)
        @ConditionalOnProperty(prefix = "api.governance.rate-limit", name = "type",
                havingValue = "local", matchIfMissing = true)
        public RateRuleStore inMemoryRateRuleStore(ApiGovernanceProperties properties) {
            log.info("配置动态限流规则存储: in-memory（单节点生效）");
            return new InMemoryRateRuleStore(
                    properties.getRateLimit().getDynamicRules().getMaxRules());
        }

        @Bean(destroyMethod = "close")
        @ConditionalOnMissingBean(RateRuleStore.class)
        @ConditionalOnProperty(prefix = "api.governance.rate-limit", name = "type",
                havingValue = "redis")
        public RateRuleStore redisRateRuleStore(ApiGovernanceProperties properties,
                                                StringRedisTemplate redisTemplate) {
            ApiGovernanceProperties.RateLimit.DynamicRules dynamicRules =
                    properties.getRateLimit().getDynamicRules();
            log.info("配置动态限流规则存储: redis（全集群一致，刷新间隔 {}ms）",
                    dynamicRules.getRefreshIntervalMs());
            return new RedisRateRuleStore(redisTemplate, dynamicRules.getRefreshIntervalMs(),
                    dynamicRules.getMaxRules());
        }

        /**
         * 规则变更审计日志（0.8.0 新增）：进程内有界环形缓冲，容量可配（0 = 关闭）。
         * 注册自定义 {@link RuleAuditLog} Bean 可替换为持久化 / 跨实例实现。
         */
        @Bean
        @ConditionalOnMissingBean
        public RuleAuditLog ruleAuditLog(ApiGovernanceProperties properties) {
            int capacity = properties.getRateLimit().getDynamicRules().getAuditCapacity();
            log.info("配置动态规则审计日志: capacity={}", capacity);
            return new InMemoryRuleAuditLog(capacity);
        }

        /**
         * 启动种子规则加载器（0.8.0 新增）：所有单例就绪后读取
         * {@code dynamic-rules.seed-location} 并写入存储。
         */
        @Bean
        public SmartInitializingSingleton rateRuleSeedLoader(
                ApiGovernanceProperties properties,
                ObjectProvider<RateRuleStore> storeProvider,
                ObjectProvider<RuleAuditLog> auditLogProvider,
                ResourceLoader resourceLoader) {
            return () -> {
                ApiGovernanceProperties.RateLimit.DynamicRules config =
                        properties.getRateLimit().getDynamicRules();
                String location = config.getSeedLocation();
                if (location == null || location.isBlank()) {
                    return;
                }
                RateRuleStore store = storeProvider.getIfAvailable();
                if (store == null) {
                    log.warn("已配置动态规则种子文件，但规则存储未启用，跳过加载: {}", location);
                    return;
                }
                try {
                    var seeds = RuleSeedLoader.load(location.trim(), resourceLoader);
                    int applied = RuleSeedLoader.apply(seeds,
                            properties.getRateLimit().getDefaultWindow(),
                            config.getDefaultTtlSeconds(), store,
                            auditLogProvider.getIfAvailable(), config.isSeedFailFast());
                    log.info("动态规则种子加载完成 - location: {}, 文件规则数: {}, 成功: {}",
                            location, seeds.size(), applied);
                } catch (RuntimeException e) {
                    if (config.isSeedFailFast()) {
                        throw e;
                    }
                    log.warn("动态规则种子加载失败（seed-fail-fast=false，继续启动）: {}",
                            e.getMessage());
                }
            };
        }
    }

    /**
     * 限流器装配完整性守卫：{@code type=redis} 但容器中不存在任何 {@link RateLimiter} 时
     * 启动失败（fail-fast 防呆）。
     *
     * <p>背景：Redis 限流器装配嵌套在 {@code @ConditionalOnClass(StringRedisTemplate)} 的
     * 内部配置里，宿主配置了 {@code type=redis} 却忘记引入（可选的）Redis 依赖时，Redis
     * 配置类被整体跳过、本机限流器也因 type 不匹配不创建，容器里没有任何限流器——
     * 此前只会产生一条运行时 warn，所有 {@code @RateLimit} 静默失效。本守卫把该配置错误
     * 提前到启动期暴露。用户自定义 {@code RateLimiter} Bean 同样能让守卫通过。
     */
    @Bean
    public SmartInitializingSingleton rateLimiterPresenceGuard(ApiGovernanceProperties properties,
                                                               ConfigurableListableBeanFactory beanFactory) {
        return () -> {
            if (!properties.getFilters().isRateLimit()) {
                // 限流过滤器被关闭时限流器本就不会被使用，不校验
                return;
            }
            if (!"redis".equalsIgnoreCase(properties.getRateLimit().getType())) {
                return;
            }
            if (beanFactory.getBeanNamesForType(RateLimiter.class).length == 0) {
                throw new IllegalStateException(
                        "api.governance.rate-limit.type=redis 但容器中不存在任何 RateLimiter："
                                + "请引入 org.springframework.boot:spring-boot-starter-data-redis 依赖，"
                                + "或将 type 改为 local");
            }
        };
    }

    // ==================== 内置过滤器 ====================

    // 每个内置过滤器均支持两种替换方式：
    // 1. 注册同类型 Bean 覆盖（@ConditionalOnMissingBean 自动让位）；
    // 2. 通过 api.governance.filters.* 开关关闭（@ConditionalOnProperty，Bean 不创建）。

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.filters", name = "metadata-collector",
            havingValue = "true", matchIfMissing = true)
    public MetadataCollectorFilter metadataCollectorFilter() {
        return new MetadataCollectorFilter();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.filters", name = "traffic-statistics",
            havingValue = "true", matchIfMissing = true)
    public TrafficStatisticsFilter trafficStatisticsFilter(MetricsRegistry metricsRegistry) {
        return new TrafficStatisticsFilter(metricsRegistry);
    }

    /**
     * 限流键解析器（默认接口级限流；用户可注册自定义 Bean 切换为用户级等颗粒度）。
     */
    @Bean
    @ConditionalOnMissingBean
    public RateLimitKeyResolver rateLimitKeyResolver() {
        return new DefaultRateLimitKeyResolver();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.filters", name = "rate-limit",
            havingValue = "true", matchIfMissing = true)
    public RateLimitFilter rateLimitFilter(ObjectProvider<RateLimiter> rateLimiter,
                                           MetricsRegistry metricsRegistry,
                                           ApiGovernanceProperties properties,
                                           RateLimitKeyResolver keyResolver,
                                           ObjectProvider<RateLimitRejectHandler> rejectHandlers) {
        return new RateLimitFilter(rateLimiter.getIfAvailable(), metricsRegistry, properties,
                keyResolver, rejectHandlers.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.filters", name = "slow-method",
            havingValue = "true", matchIfMissing = true)
    public SlowMethodFilter slowMethodFilter(MetricsRegistry metricsRegistry,
                                             ApiGovernanceProperties properties,
                                             ObjectProvider<GovernanceAccessLogEnricher> enrichers) {
        return new SlowMethodFilter(metricsRegistry, properties,
                enrichers.orderedStream().toList());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.filters", name = "logging",
            havingValue = "true", matchIfMissing = true)
    public LoggingFilter loggingFilter(ApiGovernanceProperties properties,
                                       ObjectProvider<GovernanceAccessLogEnricher> enrichers) {
        return new LoggingFilter(properties, enrichers.orderedStream().toList());
    }

    /**
     * 过滤器链：自动收集容器内所有 {@link PreFilter} / {@link PostFilter} Bean
     * （含内置与用户自定义），按 order 排序执行。
     */
    @Bean
    public FilterChain filterChain(List<PreFilter> preFilters, List<PostFilter> postFilters) {
        return new FilterChain(preFilters, postFilters);
    }

    // ==================== 切面与异常处理 ====================

    /**
     * Controller 治理管道的唯一 AOP 切面入口。
     * 注册自定义 {@code GovernanceAspect} Bean 可完全替换（0.4.0 起）。
     */
    /**
     * 本地并发限制器（1.0.0 新增）：按 API 分桶的信号量，进程内生效。
     * 注册自定义 {@link ConcurrencyLimiter} Bean 可替换（如 Redis 分布式信号量）。
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.concurrency-limit", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public ConcurrencyLimiter concurrencyLimiter(ApiGovernanceProperties properties) {
        return new LocalConcurrencyLimiter(
                properties.getConcurrencyLimit().getMaxEntries(),
                properties.getConcurrencyLimit().getIdleTimeoutMs());
    }

    @Bean
    @ConditionalOnMissingBean
    public GovernanceAspect governanceAspect(FilterChain filterChain,
                                             ApiGovernanceProperties properties,
                                             ObjectProvider<RateRuleStore> rateRuleStores,
                                             ObjectProvider<ConcurrencyLimiter> concurrencyLimiters) {
        return new GovernanceAspect(filterChain, properties, rateRuleStores.getIfAvailable(),
                concurrencyLimiters.getIfAvailable());
    }

    /**
     * 治理拒绝异常的全局处理器。
     */
    @Bean
    @ConditionalOnMissingBean
    public GovernanceExceptionHandler governanceExceptionHandler(
            ApiGovernanceProperties properties) {
        return new GovernanceExceptionHandler(properties);
    }

    // ==================== 方法生命周期异步插件 ====================

    /**
     * Default isolated and bounded executor. Registering an
     * {@link AsyncExecutorProvider} Bean replaces it completely.
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.async", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public AsyncExecutorProvider asyncExecutorProvider(ApiGovernanceProperties properties) {
        return new DefaultAsyncExecutorProvider(properties.getAsync());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.async", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public AsyncHandlerExceptionHandler asyncHandlerExceptionHandler() {
        return new LoggingAsyncHandlerExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.async", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public AsyncTaskRejectionHandler asyncTaskRejectionHandler(
            ObjectProvider<AlertDispatcher> alertDispatcher) {
        // 告警启用时，异步任务被队列拒绝会触发 ASYNC_TASK_REJECTED 告警（复用风暴抑制）
        return new LoggingAsyncTaskRejectionHandler(alertDispatcher.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "api.governance.async", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public AsyncTaskContextPropagator asyncTaskContextPropagator() {
        return new NoopAsyncTaskContextPropagator();
    }

    @Bean
    @ConditionalOnProperty(prefix = "api.governance.async", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public AsyncHandlerRegistry asyncHandlerRegistry(ConfigurableListableBeanFactory beanFactory,
                                                     ApiGovernanceProperties properties) {
        // 0.5.0 起启动期交叉校验 @AsyncHandler → @AsyncAction（fail-fast，可配置放行）
        return new AsyncHandlerRegistry(beanFactory,
                properties.getAsync().isIgnoreUnmatchedHandlers());
    }

    @Bean
    @ConditionalOnProperty(prefix = "api.governance.async", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public AsyncEventFactory asyncEventFactory(ObjectProvider<AsyncEventEnricher> enrichers) {
        return new AsyncEventFactory(enrichers.orderedStream().toList());
    }

    /**
     * 内置 HTTP 上下文 enricher：把当前请求 URI/方法/客户端 IP 快照进异步事件 data
     * （可通过 {@code api.governance.async.web-context-enrichment=false} 关闭）。
     */
    @Bean
    @ConditionalOnProperty(prefix = "api.governance.async", name = "web-context-enrichment",
            havingValue = "true", matchIfMissing = true)
    public AsyncEventEnricher webContextEnricher() {
        return new WebContextEnricher();
    }

    @Bean
    @ConditionalOnProperty(prefix = "api.governance.async", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public AsyncDispatcher asyncDispatcher(AsyncHandlerRegistry registry,
                                           AsyncEventFactory eventFactory,
                                            AsyncExecutorProvider executorProvider,
                                            AsyncHandlerExceptionHandler exceptionHandler,
                                            AsyncTaskRejectionHandler rejectionHandler,
                                            AsyncTaskContextPropagator contextPropagator,
                                            ObjectProvider<AsyncExecutionListener> executionListeners) {
        return new AsyncDispatcher(registry, eventFactory, executorProvider,
                exceptionHandler, rejectionHandler, contextPropagator,
                executionListeners.orderedStream().toList());
    }

    @Bean
    @ConditionalOnProperty(prefix = "api.governance.async", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public AsyncActionAspect asyncActionAspect(AsyncDispatcher dispatcher) {
        return new AsyncActionAspect(dispatcher);
    }

    // ==================== 后台管理接口 ====================

    /**
     * 后台管理接口（供管理工具调用），默认启用。
     */
    @Bean
    @ConditionalOnProperty(prefix = "api.governance.management", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public GovernanceManagementController governanceManagementController(
            ApiGovernanceProperties properties,
            ObjectProvider<RateLimiter> rateLimiter,
            FilterChain filterChain,
            MetricsRegistry metricsRegistry,
            ObjectProvider<AsyncHandlerRegistry> asyncHandlerRegistry,
            ObjectProvider<AsyncExecutorProvider> asyncExecutorProvider,
            ObjectProvider<RateRuleStore> rateRuleStore,
            ObjectProvider<RuleAuditLog> ruleAuditLog) {
        return new GovernanceManagementController(properties, rateLimiter.getIfAvailable(),
                filterChain, metricsRegistry, asyncHandlerRegistry.getIfAvailable(),
                asyncExecutorProvider.getIfAvailable(), rateRuleStore.getIfAvailable(),
                ruleAuditLog.getIfAvailable());
    }

    /**
     * 请求体大小限制过滤器（1.0.0 新增，默认关闭）：在反序列化前拒绝超大 body。
     */
    @Bean
    @ConditionalOnProperty(prefix = "api.governance.body-size-limit", name = "enabled",
            havingValue = "true")
    public FilterRegistrationBean<BodySizeLimitFilter> bodySizeLimitFilter(
            ApiGovernanceProperties properties) {
        ApiGovernanceProperties.BodySizeLimit config = properties.getBodySizeLimit();
        FilterRegistrationBean<BodySizeLimitFilter> registration = new FilterRegistrationBean<>(
                new BodySizeLimitFilter(config.getMaxBytes(), config.getRejectStatus(),
                        config.getMessage()));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 250);
        registration.setName("apiGovernanceBodySizeLimitFilter");
        log.info("启用请求体大小限制 - maxBytes: {}, status: {}",
                config.getMaxBytes(), config.getRejectStatus());
        return registration;
    }

    /**
     * 管理接口轻量鉴权过滤器：仅当配置了 {@code management.auth-token} 时启用拦截；
     * 未配置令牌时注册但禁用（行为与未注册一致，保持向后兼容）。
     */
    @Bean
    @ConditionalOnProperty(prefix = "api.governance.management", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public FilterRegistrationBean<GovernanceManagementAuthFilter> governanceManagementAuthFilter(
            ApiGovernanceProperties properties) {
        ApiGovernanceProperties.Management management = properties.getManagement();
        String basePath = management.getBasePath();
        // Servlet URL pattern 必须以 / 开头：校验前置给出指向配置项的明确报错，
        // 避免落到容器深处抛出难懂的 Invalid URL pattern
        if (basePath == null || !basePath.startsWith("/")) {
            throw new IllegalStateException(
                    "api.governance.management.base-path 必须以 / 开头，当前值: " + basePath);
        }
        GovernanceManagementAuthFilter filter = new GovernanceManagementAuthFilter(properties);
        FilterRegistrationBean<GovernanceManagementAuthFilter> registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns(basePath + "/*");
        registration.setEnabled(management.isAuthEnabled());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 200);
        if (management.isAuthEnabled()) {
            log.info("管理接口鉴权已启用 - header: {}", management.getAuthHeader());
        }
        return registration;
    }

    // ==================== 集群告警去重（0.7.0 新增，可选依赖） ====================

    /**
     * Redis 集群告警去重闸门：{@code alert.cluster-dedup-enabled=true} 且类路径存在
     * Spring Data Redis 时装配。独立于限流 type —— 本机限流的应用也可用自有 Redis
     * 做告警去重。注册自定义 {@code AlertDeduplicationGate} Bean 可替换。
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.data.redis.core.StringRedisTemplate")
    static class AlertClusterDedupConfiguration {

        @Bean
        @ConditionalOnMissingBean(AlertDeduplicationGate.class)
        @ConditionalOnProperty(prefix = "api.governance.alert", name = "cluster-dedup-enabled",
                havingValue = "true")
        public AlertDeduplicationGate redisAlertDeduplicationGate(StringRedisTemplate redisTemplate) {
            log.info("配置集群告警去重闸门: redis");
            return new RedisAlertDeduplicationGate(redisTemplate);
        }
    }

    // ==================== Redis 限流（可选依赖） ====================
    /**
     * Redis 限流器装配：仅当 {@code StringRedisTemplate} 在类路径且配置 type=redis 时生效。
     * 「Redis 只封装」—— 内部实现仅为 Redis + Lua 脚本的封装，不掺杂业务逻辑。
     *
     * <p>统一包装 {@link FailSafeRateLimiter}：Redis 故障时按
     * {@code api.governance.rate-limit.fail-strategy}（open=放行 / close=拒绝）降级，
     * 并触发 {@code RATE_LIMITER_FAILURE} 告警（若告警已启用）。
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.data.redis.core.StringRedisTemplate")
    static class RedisRateLimitConfiguration {

        @Bean
        @ConditionalOnMissingBean(RateLimiter.class)
        @ConditionalOnProperty(prefix = "api.governance.rate-limit", name = "type",
                havingValue = "redis")
        public RateLimiter redisRateLimiter(ApiGovernanceProperties properties,
                                            StringRedisTemplate redisTemplate,
                                            ObjectProvider<AlertDispatcher> alertDispatcher) {
            RateLimitAlgorithm algorithm = RateLimitAlgorithm.fromCode(properties.getRateLimit().getAlgorithm());
            RateLimiter delegate;
            if (algorithm == RateLimitAlgorithm.SLIDING_WINDOW) {
                log.info("配置限流器: Redis 滑动窗口");
                delegate = new RedisSlidingWindowRateLimiter(redisTemplate);
            } else {
                log.info("配置限流器: Redis 令牌桶");
                delegate = new RedisTokenBucketRateLimiter(redisTemplate);
            }
            boolean failClose = "close".equals(properties.getRateLimit().getFailStrategy());
            return new FailSafeRateLimiter(delegate, failClose, alertDispatcher.getIfAvailable());
        }

        /**
         * Redis 版动态规则存储已迁移至 {@link DynamicRateRulesConfiguration}
         * （类级 dynamic-rules.enabled 开关统一管理，0.7.0）。
         */
    }

    // ==================== Actuator 健康检查 / Info（0.8.0 新增，可选依赖） ====================

    /**
     * Actuator 集成：类路径存在 actuator 时注册 {@code apiGovernance} 健康指示器与
     * info 贡献器。未引入 actuator 的宿主完全不装配，治理核心能力不受影响。
     *
     * <p>用 {@code @ConditionalOnClass(name = ...)} 字符串形式，避免 actuator 缺失时
     * 加载本配置类即触发类加载错误。
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.boot.health.contributor.HealthIndicator")
    @ConditionalOnProperty(prefix = "api.governance.management", name = "health-enabled",
            havingValue = "true", matchIfMissing = true)
    static class GovernanceActuatorConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public ApiGovernanceHealthIndicator apiGovernanceHealthIndicator(
                ApiGovernanceProperties properties,
                ObjectProvider<RateLimiter> rateLimiter,
                ObjectProvider<RateRuleStore> rateRuleStore,
                ObjectProvider<AsyncExecutorProvider> asyncExecutorProvider) {
            log.info("启用 API 治理 Actuator 健康指示器");
            return new ApiGovernanceHealthIndicator(properties, rateLimiter.getIfAvailable(),
                    rateRuleStore.getIfAvailable(), asyncExecutorProvider.getIfAvailable());
        }

        @Bean
        @ConditionalOnMissingBean
        public ApiGovernanceInfoContributor apiGovernanceInfoContributor(
                ApiGovernanceProperties properties) {
            return new ApiGovernanceInfoContributor(properties);
        }
    }
}
