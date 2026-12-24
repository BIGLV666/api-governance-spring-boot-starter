package io.github.biglv666.apigovernance.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.logging.LogLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * API 治理全局配置属性（前缀 {@code api.governance}）。
 *
 * <p>「在项目注册一次默认全局配置」的落地：本类在自动配置中通过
 * {@code @EnableConfigurationProperties} 一次性注册为 Bean，所有全局默认值在此集中定义，
 * 既可通过 yml 覆盖，也可通过注册自定义 Bean 覆盖。
 *
 * <h3>配置示例（application.yml）</h3>
 * <pre>
 * api:
 *   governance:
 *     enabled: true                 # 总开关
 *     log:
 *       enabled: true               # 日志总开关
 *       slow-threshold-ms: 1000     # 慢方法阈值
 *     rate-limit:
 *       type: local                 # local / redis
 *       algorithm: token-bucket     # token-bucket / sliding-window / custom
 *       default-limit: 100          # 全局默认限流阈值（-1 表示不限制）
 *       default-window: 1           # 全局默认窗口（秒）
 *       fail-strategy: open         # 限流器故障降级：open=放行 / close=503 拒绝（作用于 Redis）
 *     metrics:
 *       window-size: 100            # 每个 API 保留的最近记录条数
 *       window-seconds: 300         # 记录保留时长（秒）
 *       max-apis: 1000              # 最大统计的 API 数量
 *       micrometer-enabled: true    # 指标桥接到 Micrometer
 *     alert:
 *       enabled: true               # 告警总开关
 *       suppress-interval-ms: 10000 # 告警抑制窗口（毫秒）
 *       webhook:
 *         enabled: false            # 内置 Webhook 通知器
 *         url: ""                   # webhook 目标地址
 *     management:
 *       enabled: true               # 管理接口开关
 *       auth-token: ""              # 非空时启用管理接口令牌鉴权
 *     async:
 *       enabled: true               # 方法生命周期异步钩子开关
 *       core-pool-size: 2           # 独立线程池核心线程数
 *       max-pool-size: 8            # 独立线程池最大线程数
 *       queue-capacity: 1000         # 有界队列容量
 *     tracing:
 *       enabled: true                # OpenTelemetry 链路追踪总开关
 *       kafka: true                  # 自动启用 Kafka Observation
 *       rabbit: true                 # 自动启用 RabbitMQ Observation
 * </pre>
 *
 * @author API Governance Team
 * @since 1.0
 */
@ConfigurationProperties(prefix = "api.governance")
public class ApiGovernanceProperties {

    /** 治理总开关。 */
    private boolean enabled = true;

    /** 日志配置。 */
    private Log log = new Log();

    /** 限流配置。 */
    private RateLimit rateLimit = new RateLimit();

    /** 指标统计配置。 */
    private Metrics metrics = new Metrics();

    /** 管理接口配置。 */
    private Management management = new Management();

    /** 方法生命周期异步钩子配置。 */
    private Async async = new Async();

    /** 告警配置。 */
    private Alert alert = new Alert();

    /** 分布式链路追踪配置。 */
    private Tracing tracing = new Tracing();

    /** 内置过滤器开关配置。 */
    private Filters filters = new Filters();

    /** 并发上限（bulkhead）配置（1.0.0 新增）。 */
    private Concurrency concurrencyLimit = new Concurrency();

    /** 请求体大小限制配置（1.0.0 新增）。 */
    private BodySizeLimit bodySizeLimit = new BodySizeLimit();

    /** RFC 9457 标准错误体配置（1.0.0 新增）。 */
    private ProblemDetails problemDetails = new ProblemDetails();

    /**
     * 治理范围包前缀（0.4.0 新增）：非空时<b>仅治理</b>命中这些前缀的包，
     * 其余包中的 Controller 完全放行（与 @Skip 等价语义）。空列表 = 治理全部。
     */
    private List<String> includePackages = new ArrayList<>();

    /**
     * 排除包前缀（0.4.0 新增）：命中前缀的包不参与治理，优先级高于 {@link #includePackages}。
     * 常用于排除健康检查、内部调试控制器等。
     */
    private List<String> excludePackages = new ArrayList<>();

    // ==================== getters / setters ====================

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Log getLog() {
        return log;
    }

    public void setLog(Log log) {
        this.log = log;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public void setRateLimit(RateLimit rateLimit) {
        this.rateLimit = rateLimit;
    }

    public Metrics getMetrics() {
        return metrics;
    }

    public void setMetrics(Metrics metrics) {
        this.metrics = metrics;
    }

    public Management getManagement() {
        return management;
    }

    public void setManagement(Management management) {
        this.management = management;
    }

    public Async getAsync() {
        return async;
    }

    public void setAsync(Async async) {
        this.async = async;
    }

    public Alert getAlert() {
        return alert;
    }

    public void setAlert(Alert alert) {
        this.alert = alert;
    }

    public Tracing getTracing() {
        return tracing;
    }

    public void setTracing(Tracing tracing) {
        this.tracing = tracing;
    }

    public Filters getFilters() {
        return filters;
    }

    public void setFilters(Filters filters) {
        this.filters = filters;
    }

    public Concurrency getConcurrencyLimit() {
        return concurrencyLimit;
    }

    public void setConcurrencyLimit(Concurrency concurrencyLimit) {
        this.concurrencyLimit = concurrencyLimit;
    }

    public BodySizeLimit getBodySizeLimit() {
        return bodySizeLimit;
    }

    public void setBodySizeLimit(BodySizeLimit bodySizeLimit) {
        this.bodySizeLimit = bodySizeLimit;
    }

    public ProblemDetails getProblemDetails() {
        return problemDetails;
    }

    public void setProblemDetails(ProblemDetails problemDetails) {
        this.problemDetails = problemDetails;
    }

    public List<String> getIncludePackages() {
        return includePackages;
    }

    public void setIncludePackages(List<String> includePackages) {
        this.includePackages = includePackages == null ? new ArrayList<>() : includePackages;
    }

    public List<String> getExcludePackages() {
        return excludePackages;
    }

    public void setExcludePackages(List<String> excludePackages) {
        this.excludePackages = excludePackages == null ? new ArrayList<>() : excludePackages;
    }

    // ==================== 嵌套配置类 ====================

    /**
     * 日志配置。
     */
    public static class Log {

        /** 日志总开关（默认开启）。 */
        private boolean enabled = true;

        /** 是否输出请求入参（默认关闭，避免敏感信息与超大日志）。 */
        private boolean logRequestParams = false;

        /** 是否输出响应体（默认关闭）。 */
        private boolean logResponse = false;

        /** 慢方法阈值（毫秒），超过即记录慢方法并告警。 */
        private long slowThresholdMs = 1000L;

        /**
         * 非常慢阈值（毫秒，1.1.0 新增）：大于 0 且耗时超过该值（且不低于慢阈值）时，
         * 慢请求日志升级为 ERROR 并标记 {@code slowLevel=very_slow}。0 表示关闭。
         */
        private long verySlowThresholdMs = 0L;

        /**
         * 慢请求专用 logger 名（1.1.0 新增），宿主可在 logback 中单独路由到慢请求文件。
         */
        private String slowLoggerName = "io.github.biglv666.apigovernance.slow";

        /**
         * 是否输出访问日志（1.1.0 新增，默认开启）。关闭后只跳过普通访问日志，
         * 不影响慢请求日志与指标统计。
         */
        private boolean accessLogEnabled = true;

        /**
         * 访问日志/慢日志是否输出客户端 IP（1.1.0 新增，默认开启）。
         * 仅用于观测展示，可被请求头伪造，不能作为安全决策依据。
         */
        private boolean logClientIp = true;

        /**
         * 请求异常时的默认日志级别（1.1.0 新增，默认 ERROR）。
         * Enricher 可针对业务异常（如可预期的校验失败）把级别降为 WARN/INFO。
         */
        private LogLevel failureLevel = LogLevel.ERROR;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isLogRequestParams() {
            return logRequestParams;
        }

        public void setLogRequestParams(boolean logRequestParams) {
            this.logRequestParams = logRequestParams;
        }

        public boolean isLogResponse() {
            return logResponse;
        }

        public void setLogResponse(boolean logResponse) {
            this.logResponse = logResponse;
        }

        public long getSlowThresholdMs() {
            return slowThresholdMs;
        }

        public void setSlowThresholdMs(long slowThresholdMs) {
            this.slowThresholdMs = slowThresholdMs;
        }

        public long getVerySlowThresholdMs() {
            return verySlowThresholdMs;
        }

        public void setVerySlowThresholdMs(long verySlowThresholdMs) {
            this.verySlowThresholdMs = Math.max(0L, verySlowThresholdMs);
        }

        public String getSlowLoggerName() {
            return slowLoggerName;
        }

        public void setSlowLoggerName(String slowLoggerName) {
            this.slowLoggerName = slowLoggerName == null ? "" : slowLoggerName.trim();
        }

        public boolean isAccessLogEnabled() {
            return accessLogEnabled;
        }

        public void setAccessLogEnabled(boolean accessLogEnabled) {
            this.accessLogEnabled = accessLogEnabled;
        }

        public boolean isLogClientIp() {
            return logClientIp;
        }

        public void setLogClientIp(boolean logClientIp) {
            this.logClientIp = logClientIp;
        }

        public LogLevel getFailureLevel() {
            return failureLevel;
        }

        public void setFailureLevel(LogLevel failureLevel) {
            this.failureLevel = failureLevel == null ? LogLevel.ERROR : failureLevel;
        }
    }

    /**
     * 限流配置。
     */
    public static class RateLimit {

        /** 限流器类型：local（本机）/ redis（分布式）。 */
        private String type = "local";

        /** 限流算法：token-bucket / sliding-window / custom。 */
        private String algorithm = "token-bucket";

        /** 全局默认限流阈值（-1 表示不限制）。 */
        private int defaultLimit = -1;

        /** 全局默认时间窗口（秒）。 */
        private int defaultWindow = 1;

        /** 限流拒绝时的 HTTP 状态码。 */
        private int statusCode = 429;

        /** 限流拒绝提示语。 */
        private String message = "请求过于频繁，请稍后重试";

        /**
         * 限流器故障降级策略（当前作用于 Redis 分布式限流）：
         * {@code open} = 故障时放行（默认，可用性优先）；{@code close} = 故障时拒绝（503，配额优先）。
         */
        private String failStrategy = "open";

        /**
         * 本机限流器的最大键数量上限（超出后淘汰已过期的键，不足再淘汰最久未使用的键）。
         * SpEL 参数维度限流（按 userId 等）会产生高基数键，内存敏感场景可调小。
         */
        private int maxEntries = 10_000;

        /**
         * 动态限流规则配置（0.7.0 新增）：运行期经管理接口提交的规则热更新限流参数。
         */
        private DynamicRules dynamicRules = new DynamicRules();

        /**
         * 获取限流器故障降级策略（归一化为小写，非法值回退 open）。
         *
         * @return "open" 或 "close"
         */
        public String getFailStrategy() {
            return failStrategy == null ? "open" : failStrategy.trim().toLowerCase();
        }

        public void setFailStrategy(String failStrategy) {
            this.failStrategy = failStrategy;
        }

        public int getMaxEntries() {
            return maxEntries;
        }

        public void setMaxEntries(int maxEntries) {
            this.maxEntries = maxEntries;
        }

        public DynamicRules getDynamicRules() {
            return dynamicRules;
        }

        public void setDynamicRules(DynamicRules dynamicRules) {
            this.dynamicRules = dynamicRules == null ? new DynamicRules() : dynamicRules;
        }

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public String getAlgorithm() {
            return algorithm;
        }

        public void setAlgorithm(String algorithm) {
            this.algorithm = algorithm;
        }

        public int getDefaultLimit() {
            return defaultLimit;
        }

        public void setDefaultLimit(int defaultLimit) {
            this.defaultLimit = defaultLimit;
        }

        public int getDefaultWindow() {
            return defaultWindow;
        }

        public void setDefaultWindow(int defaultWindow) {
            this.defaultWindow = defaultWindow;
        }

        public int getStatusCode() {
            return statusCode;
        }

        public void setStatusCode(int statusCode) {
            this.statusCode = statusCode;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }

        /**
         * 动态限流规则配置（0.7.0 新增）。
         *
         * <p>规则经管理接口（{@code PUT /api-governance/rate-limiter/rules}）运行期提交，
         * 优先级高于注解与全局默认；内存存储随 {@code rate-limit.type} 联动
         * （local=本节点生效 / redis=全集群一致）。
         */
        public static class DynamicRules {

            /** 动态规则总开关：关闭后不装配规则存储，切面行为与 0.6.0 完全一致。 */
            private boolean enabled = true;

            /** Redis 模式版本号轮询间隔（毫秒），即集群内规则传播延迟上界。 */
            private long refreshIntervalMs = 5000L;

            /** 规则数上限（精确 + 前缀），防止误操作灌爆存储。 */
            private int maxRules = 1000;

            /**
             * 新建规则的默认有效期（秒，0.8.0 新增）：管理接口未显式传 {@code ttlSeconds}
             * 时使用；0 表示永久有效。
             */
            private long defaultTtlSeconds = 0L;

            /** 审计日志容量（0.8.0 新增）：0 表示关闭审计记录。 */
            private int auditCapacity = 1000;

            /**
             * 启动种子规则文件位置（0.8.0 新增）：支持 {@code classpath:} / {@code file:}
             * 前缀，YAML 格式 {@code rules: [...]}；空白表示不加载。
             */
            private String seedLocation = "";

            /**
             * 种子加载失败是否阻止启动（0.8.0 新增，默认 true）：
             * false 时仅记录 warn，应用继续启动。
             */
            private boolean seedFailFast = true;

            public boolean isEnabled() {
                return enabled;
            }

            public void setEnabled(boolean enabled) {
                this.enabled = enabled;
            }

            public long getRefreshIntervalMs() {
                return refreshIntervalMs;
            }

            public void setRefreshIntervalMs(long refreshIntervalMs) {
                this.refreshIntervalMs = refreshIntervalMs;
            }

            public int getMaxRules() {
                return maxRules;
            }

            public void setMaxRules(int maxRules) {
                this.maxRules = maxRules;
            }

            public long getDefaultTtlSeconds() {
                return defaultTtlSeconds;
            }

            public void setDefaultTtlSeconds(long defaultTtlSeconds) {
                this.defaultTtlSeconds = defaultTtlSeconds <= 0 ? 0L : defaultTtlSeconds;
            }

            public int getAuditCapacity() {
                return auditCapacity;
            }

            public void setAuditCapacity(int auditCapacity) {
                this.auditCapacity = Math.max(0, auditCapacity);
            }

            public String getSeedLocation() {
                return seedLocation;
            }

            public void setSeedLocation(String seedLocation) {
                this.seedLocation = seedLocation == null ? "" : seedLocation;
            }

            public boolean isSeedFailFast() {
                return seedFailFast;
            }

            public void setSeedFailFast(boolean seedFailFast) {
                this.seedFailFast = seedFailFast;
            }
        }
    }

    /**
     * 内存指标统计配置。
     */
    public static class Metrics {

        /** 每个 API 保留的最近请求记录条数（有界滑动窗口的硬性上限）。 */
        private int windowSize = 100;

        /** 每个 API 最近记录的时间窗口（秒），超过时长的记录被淘汰。 */
        private int windowSeconds = 300;

        /** 最大统计的 API 数量（超限按 LRU 淘汰）。 */
        private int maxApis = 1000;

        /** 是否将治理指标桥接到 Micrometer（存在 MeterRegistry Bean 时生效，默认开启）。 */
        private boolean micrometerEnabled = true;

        /**
         * 内存指标分位数（1.1.0 新增）：管理接口按最近请求窗口计算并返回，
         * 例如 [0.5, 0.95, 0.99]。取值需在 (0, 1] 内，非法值忽略；空列表表示不计算。
         * 注意：窗口样本有限（受 window-size / window-seconds 限制），生产 p99 以
         * Micrometer/Prometheus histogram 为准。
         */
        private List<Double> percentiles = new ArrayList<>(List.of(0.5, 0.95, 0.99));

        public boolean isMicrometerEnabled() {
            return micrometerEnabled;
        }

        public void setMicrometerEnabled(boolean micrometerEnabled) {
            this.micrometerEnabled = micrometerEnabled;
        }

        public int getWindowSize() {
            return windowSize;
        }

        public void setWindowSize(int windowSize) {
            this.windowSize = windowSize;
        }

        public int getWindowSeconds() {
            return windowSeconds;
        }

        public void setWindowSeconds(int windowSeconds) {
            this.windowSeconds = windowSeconds;
        }

        public int getMaxApis() {
            return maxApis;
        }

        public void setMaxApis(int maxApis) {
            this.maxApis = maxApis;
        }

        public List<Double> getPercentiles() {
            return percentiles;
        }

        public void setPercentiles(List<Double> percentiles) {
            if (percentiles == null) {
                this.percentiles = new ArrayList<>();
                return;
            }
            List<Double> cleaned = new ArrayList<>();
            for (Double p : percentiles) {
                if (p != null && p > 0.0 && p <= 1.0) {
                    cleaned.add(p);
                }
            }
            this.percentiles = cleaned;
        }
    }

    /**
     * 后台管理接口配置。
     */
    public static class Management {

        /** 管理接口开关。 */
        private boolean enabled = true;

        /** 管理接口基础路径。 */
        private String basePath = "/api-governance";

        /**
         * 管理接口鉴权令牌。非空时启用鉴权：请求必须携带 {@link #authHeader} 指定的
         * header 且值与令牌一致，否则返回 401。为空（默认）表示不启用鉴权。
         * <p>生产环境建议通过环境变量注入，如 {@code auth-token: ${GOVERNANCE_TOKEN}}。
         */
        private String authToken = "";

        /** 管理接口鉴权令牌的请求头名称（仅 {@link #authToken} 非空时生效）。 */
        private String authHeader = "X-Governance-Token";

        /**
         * 管理端点写操作开关（0.4.0 新增）：控制 {@code POST /rate-limiter/reset*}、
         * {@code DELETE /metrics*} 等变更类端点是否可用。关闭时写端点返回失败提示，只读端点不受影响。
         * 默认开启，保持 0.3.0 行为。
         */
        private boolean mutationsEnabled = true;

        /**
         * Actuator 健康检查开关（0.8.0 新增）：类路径存在 actuator 时注册
         * {@code apiGovernance} 健康指示器，反映限流器 / 规则存储 / 异步线程池状态。
         * 未引入 actuator 时本开关无效果。
         */
        private boolean healthEnabled = true;

        /**
         * 规则存储过期阈值倍数（0.8.0 新增）：Redis 模式下最近一次成功刷新距今超过
         * {@code refresh-interval-ms × multiplier} 视为陈旧。默认 3 倍。
         */
        private int healthStaleMultiplier = 3;

        public boolean isMutationsEnabled() {
            return mutationsEnabled;
        }

        public void setMutationsEnabled(boolean mutationsEnabled) {
            this.mutationsEnabled = mutationsEnabled;
        }

        public boolean isHealthEnabled() {
            return healthEnabled;
        }

        public void setHealthEnabled(boolean healthEnabled) {
            this.healthEnabled = healthEnabled;
        }

        public int getHealthStaleMultiplier() {
            return healthStaleMultiplier;
        }

        public void setHealthStaleMultiplier(int healthStaleMultiplier) {
            this.healthStaleMultiplier = healthStaleMultiplier <= 0
                    ? 3 : healthStaleMultiplier;
        }

        public String getAuthToken() {
            return authToken;
        }

        public void setAuthToken(String authToken) {
            this.authToken = authToken;
        }

        /** 判断管理接口鉴权是否启用（令牌非空白即启用）。 */
        public boolean isAuthEnabled() {
            return authToken != null && !authToken.trim().isEmpty();
        }

        public String getAuthHeader() {
            return authHeader;
        }

        public void setAuthHeader(String authHeader) {
            this.authHeader = authHeader;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getBasePath() {
            return basePath;
        }

        public void setBasePath(String basePath) {
            this.basePath = basePath;
        }
    }

    /**
     * 告警配置（慢方法 / 限流拒绝 / 限流器故障三类事件）。
     */
    public static class Alert {

        /** 告警总开关（关闭时不创建告警分发器，已注册的通知器不会收到事件）。 */
        private boolean enabled = true;

        /**
         * 告警抑制窗口（毫秒）：同一 {@code (告警类型, apiKey)} 在窗口内只分发一次，
         * 防止告警风暴。0 表示不抑制（不推荐，慢接口会被每个慢请求触发一次）。
         */
        private long suppressIntervalMs = 10000L;

        /**
         * 告警恢复通知（0.6.0 新增）：异常状况解除后（如限流器故障后首次成功、
         * 慢方法安静超过一个抑制窗口）补发携带抑制计数的恢复事件。
         */
        private boolean recoveryEnabled = true;

        /**
         * 集群告警去重（0.7.0 新增，默认关闭）：多实例部署时同一 {@code (告警类型, apiKey)}
         * 在抑制窗口内全集群只分发一条告警（含恢复通知），避免 N 个实例发出 N 条相同通知。
         * 依赖 Redis（{@code SET NX EX} 抢占），要求类路径存在 Spring Data Redis；
         * 闸门故障时自动回退单机行为（fail-open），不影响业务请求。
         */
        private boolean clusterDedupEnabled = false;

        /** 内置 Webhook 通知器配置。 */
        private Webhook webhook = new Webhook();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public long getSuppressIntervalMs() {
            return suppressIntervalMs;
        }

        public void setSuppressIntervalMs(long suppressIntervalMs) {
            this.suppressIntervalMs = suppressIntervalMs;
        }

        public boolean isRecoveryEnabled() {
            return recoveryEnabled;
        }

        public void setRecoveryEnabled(boolean recoveryEnabled) {
            this.recoveryEnabled = recoveryEnabled;
        }

        public boolean isClusterDedupEnabled() {
            return clusterDedupEnabled;
        }

        public void setClusterDedupEnabled(boolean clusterDedupEnabled) {
            this.clusterDedupEnabled = clusterDedupEnabled;
        }

        public Webhook getWebhook() {
            return webhook;
        }

        public void setWebhook(Webhook webhook) {
            this.webhook = webhook;
        }
    }

    /**
     * 内置 Webhook 告警通知器配置（基于 JDK HttpClient，零额外依赖）。
     */
    public static class Webhook {

        /** 是否启用 Webhook 通知器。 */
        private boolean enabled = false;

        /** Webhook 目标地址（POST JSON）。 */
        private String url = "";

        /** 单次请求超时（毫秒）。 */
        private long timeoutMs = 3000L;

        /**
         * 可选的鉴权令牌：非空时以 {@code X-Governance-Token} 请求头携带，
         * 供接收端校验来源。请勿把令牌写入日志。
         */
        private String secretToken = "";

        /**
         * 通知平台格式：{@code generic}（默认，框架自有 JSON 格式）/
         * {@code dingtalk}（钉钉机器人）/ {@code wecom}（企业微信机器人）/
         * {@code feishu}（飞书机器人）。非 generic 平台按对应机器人的原生消息格式构造请求体。
         */
        private String platform = "generic";

        /**
         * 加签密钥：仅 {@code platform=dingtalk} 时生效。非空时按钉钉「加签」安全设置，
         * 在 URL 上追加 {@code &timestamp=...&sign=...}（HMAC-SHA256 + Base64）。
         * 建议通过环境变量注入，如 {@code sign-secret: ${DINGTALK_SECRET}}。
         */
        private String signSecret = "";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }

        public String getSecretToken() {
            return secretToken;
        }

        public void setSecretToken(String secretToken) {
            this.secretToken = secretToken;
        }

        public String getPlatform() {
            return platform;
        }

        public void setPlatform(String platform) {
            this.platform = platform;
        }

        public String getSignSecret() {
            return signSecret;
        }

        public void setSignSecret(String signSecret) {
            this.signSecret = signSecret;
        }
    }

    /**
     * 内置过滤器开关：按过滤器粒度控制装配。关闭后对应过滤器 Bean 不再创建；
     * 注册同名类型的自定义 Bean 也可替换内置实现（内置 Bean 带 {@code ConditionalOnMissingBean}）。
     *
     * <p>注意 {@code logging} 与 {@code log.enabled} 的区别：前者是「不装配日志过滤器」，
     * 后者是「装配但全局不输出日志」（指标统计仍保留）。
     */
    public static class Filters {

        /** 信息采集过滤器（元数据采集，order=1）。 */
        private boolean metadataCollector = true;

        /** 流量统计过滤器（order=100）。 */
        private boolean trafficStatistics = true;

        /** 限流判断过滤器（order=200）。 */
        private boolean rateLimit = true;

        /** 慢方法/耗时统计过滤器（order=400）。 */
        private boolean slowMethod = true;

        /** 日志记录过滤器（order=500）。 */
        private boolean logging = true;

        public boolean isMetadataCollector() {
            return metadataCollector;
        }

        public void setMetadataCollector(boolean metadataCollector) {
            this.metadataCollector = metadataCollector;
        }

        public boolean isTrafficStatistics() {
            return trafficStatistics;
        }

        public void setTrafficStatistics(boolean trafficStatistics) {
            this.trafficStatistics = trafficStatistics;
        }

        public boolean isRateLimit() {
            return rateLimit;
        }

        public void setRateLimit(boolean rateLimit) {
            this.rateLimit = rateLimit;
        }

        public boolean isSlowMethod() {
            return slowMethod;
        }

        public void setSlowMethod(boolean slowMethod) {
            this.slowMethod = slowMethod;
        }

        public boolean isLogging() {
            return logging;
        }

        public void setLogging(boolean logging) {
            this.logging = logging;
        }
    }

    /**
     * 并发上限（bulkhead）配置（1.0.0 新增）。
     *
     * <p>总开关默认开启，但只有接口标注 {@code @ConcurrencyLimit} 或动态规则设置
     * {@code maxConcurrent} 时才真正生效 —— 未配置时零行为变化。
     */
    public static class Concurrency {

        /** 并发治理总开关。 */
        private boolean enabled = true;

        /** 全局默认并发上限（-1 = 不限制；>0 时对未标注接口也生效）。 */
        private int defaultPermits = -1;

        /** 本地信号量维护的 key 数量上限。 */
        private int maxEntries = 10000;

        /** 空闲桶淘汰阈值（毫秒，至少 1000）。 */
        private long idleTimeoutMs = 600_000L;

        /** 并发超限拒绝的状态码（默认 429）。 */
        private int rejectStatus = 429;

        /** 并发超限拒绝提示语。 */
        private String message = "并发请求过多，请稍后重试";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getDefaultPermits() {
            return defaultPermits;
        }

        public void setDefaultPermits(int defaultPermits) {
            this.defaultPermits = defaultPermits < -1 ? -1 : defaultPermits;
        }

        public int getMaxEntries() {
            return maxEntries;
        }

        public void setMaxEntries(int maxEntries) {
            this.maxEntries = Math.max(1, maxEntries);
        }

        public long getIdleTimeoutMs() {
            return idleTimeoutMs;
        }

        public void setIdleTimeoutMs(long idleTimeoutMs) {
            this.idleTimeoutMs = Math.max(1000L, idleTimeoutMs);
        }

        public int getRejectStatus() {
            return rejectStatus;
        }

        public void setRejectStatus(int rejectStatus) {
            this.rejectStatus = rejectStatus > 0 ? rejectStatus : 429;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message == null || message.isBlank()
                    ? "并发请求过多，请稍后重试" : message;
        }
    }

    /**
     * 请求体大小限制配置（1.0.0 新增，默认关闭）。
     */
    public static class BodySizeLimit {

        /** 是否启用请求体大小限制。 */
        private boolean enabled = false;

        /** 允许的最大请求体字节数（默认 1 MiB）。 */
        private long maxBytes = 1_048_576L;

        /** 超限拒绝状态码（默认 413）。 */
        private int rejectStatus = 413;

        /** 超限拒绝提示语。 */
        private String message = "请求体超过大小限制";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public long getMaxBytes() {
            return maxBytes;
        }

        public void setMaxBytes(long maxBytes) {
            this.maxBytes = maxBytes > 0 ? maxBytes : 1_048_576L;
        }

        public int getRejectStatus() {
            return rejectStatus;
        }

        public void setRejectStatus(int rejectStatus) {
            this.rejectStatus = rejectStatus > 0 ? rejectStatus : 413;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message == null || message.isBlank()
                    ? "请求体超过大小限制" : message;
        }
    }

    /**
     * RFC 9457（Problem Details for HTTP APIs）错误体配置（1.0.0 新增）。
     *
     * <p>默认关闭：关闭时保持 {@code {success, code, message, status, timestamp}}
     * 的现有响应结构，开启后治理拒绝响应使用 {@code application/problem+json}。
     */
    public static class ProblemDetails {

        /** 是否启用 RFC 9457 错误体。 */
        private boolean enabled = false;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    /**
     * Method lifecycle asynchronous hook configuration.
     */
    public static class Async {

        /** Whether annotation-driven asynchronous actions are enabled. */
        private boolean enabled = true;

        /** Core size of the isolated framework thread pool. */
        private int corePoolSize = 2;

        /** Maximum size of the isolated framework thread pool. */
        private int maxPoolSize = 8;

        /** Capacity of the bounded work queue. */
        private int queueCapacity = 1000;

        /** Idle timeout for non-core threads, in seconds. */
        private int keepAliveSeconds = 60;

        /** Worker thread name prefix. */
        private String threadNamePrefix = "api-governance-async-";

        /** Maximum shutdown wait for queued work, in seconds. */
        private int awaitTerminationSeconds = 5;

        /**
         * 启动期交叉校验放行开关（0.5.0 新增）：默认 {@code false}（fail-fast）——
         * {@code @AsyncHandler} 引用不存在的 {@code @AsyncAction} 时启动失败；
         * 设为 {@code true} 仅记 warn 日志（兼容先写 handler 后补 action 的场景）。
         */
        private boolean ignoreUnmatchedHandlers = false;

        /**
         * 内置 HTTP 上下文 enricher 开关（0.5.0 新增）：开启后异步事件的 {@code data}
         * 会携带当前请求的 {@code requestUri} / {@code httpMethod} / {@code clientIp} 快照。
         */
        private boolean webContextEnrichment = true;

        public boolean isIgnoreUnmatchedHandlers() {
            return ignoreUnmatchedHandlers;
        }

        public void setIgnoreUnmatchedHandlers(boolean ignoreUnmatchedHandlers) {
            this.ignoreUnmatchedHandlers = ignoreUnmatchedHandlers;
        }

        public boolean isWebContextEnrichment() {
            return webContextEnrichment;
        }

        public void setWebContextEnrichment(boolean webContextEnrichment) {
            this.webContextEnrichment = webContextEnrichment;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getCorePoolSize() {
            return corePoolSize;
        }

        public void setCorePoolSize(int corePoolSize) {
            this.corePoolSize = corePoolSize;
        }

        public int getMaxPoolSize() {
            return maxPoolSize;
        }

        public void setMaxPoolSize(int maxPoolSize) {
            this.maxPoolSize = maxPoolSize;
        }

        public int getQueueCapacity() {
            return queueCapacity;
        }

        public void setQueueCapacity(int queueCapacity) {
            this.queueCapacity = queueCapacity;
        }

        public int getKeepAliveSeconds() {
            return keepAliveSeconds;
        }

        public void setKeepAliveSeconds(int keepAliveSeconds) {
            this.keepAliveSeconds = keepAliveSeconds;
        }

        public String getThreadNamePrefix() {
            return threadNamePrefix;
        }

        public void setThreadNamePrefix(String threadNamePrefix) {
            this.threadNamePrefix = threadNamePrefix;
        }

        public int getAwaitTerminationSeconds() {
            return awaitTerminationSeconds;
        }

        public void setAwaitTerminationSeconds(int awaitTerminationSeconds) {
            this.awaitTerminationSeconds = awaitTerminationSeconds;
        }
    }

    /**
     * Micrometer Tracing integration. Messaging integrations activate only
     * when the corresponding client library is present in the application.
     */
    public static class Tracing {

        /** Whether automatic trace integration is enabled. */
        private boolean enabled = true;

        /** Whether framework asynchronous tasks inherit the submitting trace. */
        private boolean asyncContextPropagation = true;

        /** Whether Spring Kafka templates and listener containers enable Observation. */
        private boolean kafka = true;

        /** Whether Spring AMQP templates and listener containers enable Observation. */
        private boolean rabbit = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isAsyncContextPropagation() {
            return asyncContextPropagation;
        }

        public void setAsyncContextPropagation(boolean asyncContextPropagation) {
            this.asyncContextPropagation = asyncContextPropagation;
        }

        public boolean isKafka() {
            return kafka;
        }

        public void setKafka(boolean kafka) {
            this.kafka = kafka;
        }

        public boolean isRabbit() {
            return rabbit;
        }

        public void setRabbit(boolean rabbit) {
            this.rabbit = rabbit;
        }
    }
}
