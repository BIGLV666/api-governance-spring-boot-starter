# 配置参考（application.yml）

> 本文档为[项目主页](../README.md)的拆分章节；索引与快速开始见主页。

```yaml
api:
  governance:
    enabled: true                     # 治理总开关（默认 true）
    include-packages: []              # 治理范围包前缀（0.4.0 新增，空=全部）
    exclude-packages: []              # 排除的包前缀（0.4.0 新增，优先于 include）
    log:
      enabled: true                   # 日志总开关（默认 true）
      access-log-enabled: true        # 1.1.0：是否输出普通访问日志（不影响慢日志/指标）
      log-request-params: false       # 是否输出入参（默认 false，避免敏感信息）
      log-response: false             # 是否输出响应体（默认 false）
      log-client-ip: true             # 1.1.0：访问/慢日志字段是否带 clientIp
      failure-level: ERROR            # 1.1.0：请求异常默认级别；enricher 可按业务异常降级
      slow-threshold-ms: 1000         # 慢方法阈值（毫秒，默认 1000）
      very-slow-threshold-ms: 0       # 1.1.0：非常慢阈值（毫秒，>0 时升级 ERROR 并标记 very_slow）
      slow-logger-name: io.github.biglv666.apigovernance.slow  # 1.1.0：慢请求专用 logger
    rate-limit:
      type: local                     # local=本机 / redis=分布式
      algorithm: token-bucket         # token-bucket / sliding-window / custom
      default-limit: -1               # 全局默认限流阈值（-1=不限制）
      default-window: 1               # 全局默认窗口（秒）
      max-entries: 10000              # 本机限流器最大键数量（SpEL 参数维度限流高基数时可调小）
      status-code: 429                # 限流拒绝的 HTTP 状态码
      message: "请求过于频繁，请稍后重试"  # 限流拒绝提示语
      fail-strategy: open             # 限流器故障降级：open=放行 / close=503 拒绝（作用于 Redis）
      dynamic-rules:                  # 0.7.0 新增：动态限流规则
        enabled: true                 # 总开关（默认开，无规则时零行为变化）
        refresh-interval-ms: 5000     # Redis 模式版本轮询间隔（集群传播延迟上界）
        max-rules: 1000               # 规则数上限（防止误操作灌爆存储）
        default-ttl-seconds: 0        # 0.8.0 新增：规则缺省有效期（0=永久；临时变更建议设正数）
        audit-capacity: 1000          # 0.8.0 新增：内存审计环形缓冲容量（0=关闭审计）
        seed-location: ""             # 0.8.0 新增：启动种子规则 YAML（classpath:/file:，空=不加载）
        seed-fail-fast: true          # 0.8.0 新增：种子规则非法时启动失败（false=跳过并 warn）
    concurrency-limit:                # 1.0.0 新增：并发上限（bulkhead）
      enabled: true                   # 总开关（注解/动态规则 maxConcurrent/全局默认 >0 时生效）
      default-permits: -1             # 全局默认并发上限（-1=不限制）
      max-entries: 10000              # 本地信号量 key 上限
      idle-timeout-ms: 600000         # 空闲桶淘汰阈值
      reject-status: 429              # 并发超限状态码
      message: "并发请求过多，请稍后重试"
    body-size-limit:                  # 1.0.0 新增：请求体大小限制（默认关闭）
      enabled: false
      max-bytes: 1048576              # 1 MiB
      reject-status: 413
      message: "请求体超过大小限制"
    problem-details:                  # 1.0.0 新增：RFC 9457 application/problem+json（默认关闭）
      enabled: false
    filters:                          # 内置过滤器开关（0.3.0 新增），也可注册同类型 Bean 覆盖
      metadata-collector: true
      traffic-statistics: true
      rate-limit: true
      slow-method: true
      logging: true
    metrics:
      window-size: 100                # 每个 API 保留的最近记录条数
      window-seconds: 300             # 记录保留时长（秒）
      max-apis: 1000                  # 最大统计 API 数量（超限 LRU 淘汰）
      micrometer-enabled: true        # 指标桥接到 Micrometer（存在 MeterRegistry 时生效）
      percentiles: [0.5, 0.95, 0.99]  # 1.1.0：管理接口返回的耗时分位数（空列表关闭）
    alert:
      enabled: true                   # 告警总开关
      suppress-interval-ms: 10000     # 同 (类型, apiKey) 告警最小间隔（防风暴）
      recovery-enabled: true          # 0.6.0 新增：状况解除后补发恢复通知（携带抑制计数）
      cluster-dedup-enabled: false    # 0.7.0 新增：多实例告警集群去重（需 Redis，SET NX 抢占）
      webhook:
        enabled: false                # 内置 Webhook 通知器
        url: ""                       # webhook 地址（钉钉/企微/飞书机器人）
        timeout-ms: 3000
        platform: generic             # generic / dingtalk / wecom / feishu（0.3.0 新增）
        sign-secret: ""               # 钉钉加签密钥（仅 dingtalk 生效，建议 ${DINGTALK_SECRET} 注入）
        secret-token: ""              # 可选，以 X-Governance-Token 头携带
    management:
      enabled: true                   # 管理接口开关（默认 true）
      base-path: /api-governance      # 管理接口基础路径
      mutations-enabled: true         # 写操作开关（0.4.0 新增，false 时 reset/delete 端点返回失败）
      auth-token: ""                  # 非空时启用管理接口鉴权（建议 ${GOVERNANCE_TOKEN} 注入）
      auth-header: X-Governance-Token # 鉴权令牌请求头名称
      health-enabled: true            # 0.8.0 新增：类路径存在 actuator 时注册 /actuator/health 指示器
      health-stale-multiplier: 3      # 0.8.0 新增：规则存储陈旧阈值 = refresh-interval-ms × 本值
    async:
      enabled: true                   # 异步方法生命周期插件开关
      core-pool-size: 2               # 独立线程池核心线程数
      max-pool-size: 8                # 独立线程池最大线程数
      queue-capacity: 1000            # 有界队列容量
      keep-alive-seconds: 60
      thread-name-prefix: api-governance-async-
      await-termination-seconds: 5
      ignore-unmatched-handlers: false # 0.5.0 新增：true 时 handler 引用未知 action 仅 warn（默认启动失败）
      web-context-enrichment: true     # 0.5.0 新增：事件 data 快照 requestUri/httpMethod/clientIp
```

> **说明**：默认 `default-limit: -1`（不限流），即「拦截但不限流」。若希望全局限流，
> 将 `default-limit` 设为正值即可；个别接口可用 `@RateLimit` 覆盖。

---
