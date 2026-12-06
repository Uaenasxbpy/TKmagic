# 阶段 3 架构与代码导读

跟踪一张投保单时，先记下 `orderNo`。它贯穿核保、支付业务唯一键和承保。支付网关另外使用商户支付单号 `payNo` 和渠道流水号 `channelTradeNo`。同一投保单收到多次回调时，可以据此核对一笔支付、一张保单和多条回调审计。

## 从表单到保单

```mermaid
sequenceDiagram
    actor U as 四端客户端
    participant B as 终端适配与订单
    participant E as 配置中心与试算引擎
    participant P as 聚合支付
    participant G as 独立模拟网关
    U->>E: 获取生效表单
    E->>B: 提交已过滤的字段
    B-->>U: 组件、文案、单位和授权提示
    U->>B: 提交投保申请
    B->>E: 读取一个配置版本并重算
    B->>B: 保存保费及下游映射快照
    B->>G: 发送核保报文和 X-Order-No
    G-->>B: 核保结论和核保号
    B-->>U: 订单号、保费、WAIT_PAY
    U->>P: 选择渠道并支付
    P->>G: 渠道签名报文
    G-->>P: 回调或主动查单响应
    P->>P: 验签并提交 SUCCESS 与 PAID
    P-->>B: 提交后异步请求承保
    B->>G: 按下单快照组装保单报文
    G-->>B: 返回幂等保单号
    B->>B: PAID 条件更新为 ISSUED
```

## 1. 终端如何改变表单和入参

在 `GET /api/v1/insure/products/{productCode}/form` 上切换 `X-Terminal` 请求头，或传入 `terminal` 查询参数。两者同时提供时必须一致。未传时取 APP，历史编码 MINI 会解析为 MINI_APP。配置字段可以显式限制终端，四端呈现均采用元和 `yyyy-MM-dd`。[终端解析](../insure-common/src/main/java/com/insure/platform/common/Terminal.java) · [表单过滤](../insure-engine-kernel/src/main/java/com/insure/platform/engine/flow/FormFlow.java) · [展示适配](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/terminal/FourTerminalFormPresenter.java)

| 终端 | componentId 前缀 | 标准订单字段以外支持的入参 | 表单提示 |
| --- | --- | --- | --- |
| APP | native- | accountUserId 对应 userId | 原生组件 |
| H5 | html- | insuredFullName 对应 insuredName | 网页组件 |
| MINI_APP | wx- | coverageFen 为整数分，转换为 coverageAmount 的元数值 | 小程序授权提示、精简文案 |
| WECHAT_OFFICIAL | wechat- | insuredDocumentNo 对应 idCard | 公众号授权提示、精简文案 |

MapStruct 为四种请求 DTO 生成到相同 `InsureOrderBO` 的映射。金额或身份字段的别名与标准值冲突时会得到 400。生成文件位于模块的 `target/generated-sources/annotations`。[DTO](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/terminal/OrderInputs.java) · [终端策略](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/terminal/TerminalAdapter.java) · [编译期映射](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/terminal/OrderMapper.java)

## 2. 下单时哪个配置版本生效

`POST /api/v1/insure/orders` 接受二阶段试算字段，以及 `userId` 和 `insuredName`。订单服务一次读取已发布配置，把同一份对象传给试算主流程。家庭单最终保费包含二阶段钩子的折扣。版本号、最终保费和当时的下游映射一并落库。热发布另一个版本后，这笔订单仍使用原配置承保。[订单入口](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/order/OrderController.java) · [创建订单](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/order/InsureOrderService.java) · [复用试算](../insure-engine-kernel/src/main/java/com/insure/platform/engine/flow/QuoteFlow.java)

`downstreamMapping.underwriteSystem` 和 `policySystem` 的键是标准字段，值是下游所需的报文字段。只投影显式配置的字段。例如 `premium → collected_premium` 传递服务端重算金额，`underwriteNo → approval_ref` 在承保时填入真实核保号。同一个目标字段重复映射会导致下单前配置校验失败。历史映射名 UNDERWRITING 和 POLICY 也能读取。[快照与字段投影](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/acl/OrderSnapshot.java) · [核保](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/acl/UnderwriteAdapter.java) · [承保](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/acl/PolicyAdapter.java)

首次下单在短事务中写入 INIT 并转为 UNDERWRITING。随后调用核保，明确通过转 WAIT_PAY，明确拒绝转 UNDERWRITE_REJECTED；网关超时保留 UNDERWRITING，等待重试。通过 `GET /api/v1/insure/orders/{orderNo}` 查看订单状态、支付状态与保单号，支付流水建立前 `payStatus` 为空。[订单 SQL](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/order/OrderRepository.java) · [下游状态推进](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/order/OrderProcessor.java)

## 3. 一笔支付如何防重

| 防线 | 应核对的行为 | 源码 |
| --- | --- | --- |
| 分布式锁 | 按投保单号串行创建或复用流水；回调与主动查单按支付单号串行确认。锁覆盖短事务的提交。 | [锁切面](../insure-payment-hub/src/main/java/com/insure/platform/payment/PayLockAspect.java) · [渠道模板](../insure-payment-hub/src/main/java/com/insure/platform/payment/AbstractPayChannelTemplate.java) |
| 状态条件 | 只有 PAYING 可确认成功，支付单与主单在同一事务内推进。重复通知记录为 DUPLICATE。 | [支付事务与状态更新](../insure-payment-hub/src/main/java/com/insure/platform/payment/PaymentStore.java) |
| 唯一约束 | 数据库同时限制商户支付单号、业务订单号和渠道流水号。事务发生唯一键冲突后，退出该事务再核对已有记录。 | [建表与唯一索引](../docker/mysql/03-orders-payments.sql) · [支付确认](../insure-payment-hub/src/main/java/com/insure/platform/payment/PaymentSettlement.java) |
| 回调审计和异步签发 | 回调先写审计，再验签和检查订单金额；首次成功提交后才投递承保事件。Mock 依据订单号返回同一保单号。 | [回调处理](../insure-payment-hub/src/main/java/com/insure/platform/payment/CallbackProcessor.java) · [事件消费](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/order/OrderEvents.java) · [Mock 幂等记录](../insure-mock-downstream/src/main/java/com/insure/platform/mock/MockLedger.java) |

支付入口通过渠道工厂选择实现。银行绑卡协议归属用户，网关请求使用 RSA2，京东使用 HMAC-SHA256，传输金额为整数分。对外查询使用元数值。请求和回调的签名覆盖渠道约定的字段；本仓库内置的是演示用材料。[渠道工厂](../insure-payment-hub/src/main/java/com/insure/platform/payment/PayChannelFactory.java) · [银行渠道](../insure-payment-hub/src/main/java/com/insure/platform/payment/BankBindChannel.java) · [京东渠道](../insure-payment-hub/src/main/java/com/insure/platform/payment/JdPayChannel.java) · [签名工具](../insure-common/src/main/java/com/insure/platform/common/PaySignatures.java)

## 4. 两种补偿分别解决什么问题

- **支付仍处于 PAYING**。支付模板向 Redisson 延时队列投递原支付单号。到期后主动查询渠道并校验返回的结果，通过与回调相同的状态确认逻辑落库。定时扫表处理进程中断或队列暂不可用后留下的超时流水。[延时队列](../insure-payment-hub/src/main/java/com/insure/platform/payment/RecheckQueue.java) · [查单补偿](../insure-payment-hub/src/main/java/com/insure/platform/payment/PaymentRecovery.java)
- **核保仍在处理或主单已付未签发**。订单扫表从 UNDERWRITING 和 PAID 选取到期记录，使用 `bridge_retry_at` 领取 20 秒租约。独立线程处理网络调用，租约到期可重新领取。若下游已成功而本地提交中断，以原订单号再次调用下游，由其返回同一结果。[订单事件](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/order/OrderEvents.java) · [网络调用与请求头](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/acl/DownstreamClient.java)

## 5. 怎样对照验收结果

阶段 3 验收脚本验证四端字段、两渠道签发、同一订单并发支付、五次重复回调、错误签名与无回调查单。错误签名的审计结果为 FAIL，独立的后续查单仍可能依据渠道真实结果确认成功。观察短期拦截时应比较验签记录和当时的支付状态。[故障模式](../insure-mock-downstream/src/main/java/com/insure/platform/mock/FaultControl.java) · [验收脚本](../scripts/verify_phase3.sh)

Postman 集合可以重复执行产品发布、下单和支付请求。CI 在一次运行中编译测试并启动主服务和独立 Mock，执行集合断言后留存报告。启动命令、集合参数和报告位置见仓库说明。[回归集合用法](../ci-regression-tests/README.md) · [GitHub Actions](../../.github/workflows/ci-regression.yml) · [项目首页](../README.md)

## 其余源码与测试

| 文件 | 职责 |
| --- | --- |
| [InsureOrderBO.java](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/order/InsureOrderBO.java) | 四端请求归一后的投保数据，转换为引擎认识的试算请求。 |
| [OrderView.java](../insure-adaptor-bridge/src/main/java/com/insure/platform/bridge/order/OrderView.java) | 返回订单状态、保费和核保、支付、保单关联信息。 |
| [OrderProcessingTest.java](../insure-adaptor-bridge/src/test/java/com/insure/platform/bridge/order/OrderProcessingTest.java) | 验证下游映射快照、拒保、可重试失败与保单签发。 |
| [TerminalAdapterTest.java](../insure-adaptor-bridge/src/test/java/com/insure/platform/bridge/terminal/TerminalAdapterTest.java) | 验证四端裁剪、DTO 别名及分转元。 |
| [PayController.java](../insure-payment-hub/src/main/java/com/insure/platform/payment/PayController.java) | 统一绑卡、发起支付、接收回调和查询的 HTTP 入口。 |
| [PayGateway.java](../insure-payment-hub/src/main/java/com/insure/platform/payment/PayGateway.java) | 集中发送渠道请求和主动查单，设置 HTTP 超时。 |
| [PaymentData.java](../insure-payment-hub/src/main/java/com/insure/platform/payment/PaymentData.java) | 定义流水、回调、审计和签约响应的数据结构。 |
| [CallbackAudit.java](../insure-payment-hub/src/main/java/com/insure/platform/payment/CallbackAudit.java) | 独立落盘原始回调并保存验签结果，使后续处理失败仍可审计。 |
| [PaymentScheduling.java](../insure-payment-hub/src/main/java/com/insure/platform/payment/PaymentScheduling.java) | 为延时任务和扫表提供调度线程。 |
| [PaymentFlowTest.java](../insure-payment-hub/src/test/java/com/insure/platform/payment/PaymentFlowTest.java) | 验证锁与提交顺序、并发开单、重复回调、签名失败和掉单恢复。 |
| [MockDownstreamApplication.java](../insure-mock-downstream/src/main/java/com/insure/platform/mock/MockDownstreamApplication.java) | 启动独立的 8081 仿真服务。 |
| [GatewayEndpoints.java](../insure-mock-downstream/src/main/java/com/insure/platform/mock/GatewayEndpoints.java) | 校验渠道请求并接入交易账本，按渠道格式返回签名查单结果。 |
| [InsuranceEndpoints.java](../insure-mock-downstream/src/main/java/com/insure/platform/mock/InsuranceEndpoints.java) | 接收核保和签发映射，按原订单号返回幂等结果。 |
| [CallbackDelivery.java](../insure-mock-downstream/src/main/java/com/insure/platform/mock/CallbackDelivery.java) | 异步发送单次、重复或签名错误的模拟回调。 |
| [GatewayEndpointsTest.java](../insure-mock-downstream/src/test/java/com/insure/platform/mock/GatewayEndpointsTest.java) | 验证真实演示密钥验签、金额字段与同一支付单重放。 |
| [DistributedLock.java](../insure-common/src/main/java/com/insure/platform/common/DistributedLock.java) | 声明支付入口使用的业务锁前缀。 |
| [OrderStatus.java](../insure-common/src/main/java/com/insure/platform/common/OrderStatus.java) | 定义核保、待支付、已支付和签发等订单状态。 |
| [PayStatus.java](../insure-common/src/main/java/com/insure/platform/common/PayStatus.java) | 定义支付流水允许的单向状态迁移。 |
| [PaymentContractTest.java](../insure-common/src/test/java/com/insure/platform/common/PaymentContractTest.java) | 核对请求和回调签名域隔离、金额被修改后的验签，以及终态保护。 |
| [orders.css](../frontend/src/orders.css) | 定义订单表单、付款卡片、回调审计和窄屏布局。 |
