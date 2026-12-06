# 阶段 2 架构与代码导读

在试算工作台选择综合意外险，输入 8 周岁、保额 20 万元、1 类职业、家庭人数 2。发布仓库中的意外险样本并采用预置因子数据后，这笔试算的原始保费为 **100.00 元**，折后为 **90.00 元**。从这个例子可以连起产品版本、通用规则、因子查询和特品折扣。

如果想先了解版本表、事务、缓存失效和快照，请从第一阶段导读开始。这里从同一个生效版本进入表单和试算两个新入口。[第一阶段架构与代码导读](架构与代码导读.md)

## 一张图看清依赖与调用

```mermaid
flowchart TD
    UI["React 配置管理与试算工作台"] -->|发布或回滚| Write["配置中心 · 产品版本事务"]
    Write --> Versions[("MySQL 产品版本")]
    Write -->|提交后| Invalidate["删除 L2 / 广播清 L1"]
    UI -->|请求表单或提交试算| Entry["InsureController"]
    Entry --> Template["InsureFlowTemplate"]
    Template -->|加载一次| Provider["insure-common · ProductConfigProvider"]
    Provider -->|Spring 注入实现| Adapter["配置中心 · ActiveProductConfigProvider"]
    Adapter --> Active["ActiveConfigService · 复用 L1、L2、数据库、快照"]
    Active --> Versions
    Template --> Form["FormFlow · 过滤终端字段，再执行展示扩展"]
    Template --> Quote["QuoteFlow · 按固定顺序试算"]
    Quote --> V["通用校验 → 承保扩展"]
    V --> R["匹配因子区间 → 读取基础费率 → 执行公式"]
    R -->|按表编码和因子键查询| Factors[("MySQL 费率因子 / Caffeine")]
    R --> D["费率扩展 → 返回原始保费、最终保费与轨迹"]
```

`product-config-center` 是 Spring Boot 启动模块，将 `insure-engine-kernel` 装入同一个进程并复用同一数据源。内核的业务代码只依赖 `insure-common` 声明的配置读取接口。调用方一次拿到 `config` 和 `source`，因此配置中心从快照回退时，试算也能带回实际版本及来源。

## 从发布到试算

1. **发布产品。** 配置管理页面把样本或编辑后的 JSON 提交到 `POST /api/v1/products/configs/publish`。第一阶段服务校验核心结构，按产品加锁，分配版本，在事务内归档旧版本、激活新版本。提交成功后清除该产品的 L2 并广播使 L1 失效。
2. **打开试算工作台。** 页面调用 `GET /api/v1/insure/products/{productCode}/form?terminal=APP`。模板从配置中心读取生效版本，创建本次请求的 `InsureContext`。表单流程从 `uiFields` 取出适用于该终端的字段，在新的字段列表上运行展示扩展，再返回选项、规则、配置版本和来源。社保选项保留布尔值，职业类别保留数字值。
3. **提交试算。** 页面再次核对表单版本，并向 `POST /api/v1/insure/quote` 发送 `productCode`、`insuredAge`、`coverageAmount` 等主干字段，以及放在 `extFields` 中的 `occupationClass`、`familyCount`。后端为这次 POST 重新装载生效配置。相同名称的扩展字段无法覆盖主干字段，即使主干值为 null。
4. **运行校验。** 内核按 `validators` 数组顺序执行原子校验，读取统一字段值。全部通过才执行当前产品声明的承保扩展。意外险样本中，5 类及以上职业在这一步被拒保。8 周岁、50 万元身故保额也在算费前被拦截。
5. **算费和折扣。** 根据费率区间选出因子键，用表编码和因子键获取 `baseRate`，执行公式得到 `rawPremium`。先将 `finalPremium` 设为原始保费，再按顺序执行费率扩展。响应的 `configVersion`、`configSource`、`rateDegraded` 和 `traceId` 分别说明使用的版本、配置来源、因子降级状态和本次请求标识。

### 发布后何时用上新规则

假设医疗险当前允许 0 至 60 岁。发布下一版，将年龄上限改为 55，并修改费率公式。发布提交后发起的试算会重新通过配置提供者取配置，58 岁在新版本的 `RANGE` 步骤结束，30 岁使用新版本公式。公式缓存按公式内容查找，所以新公式有独立的编译结果。已经开始的一次试算始终使用进入流程时取得的配置，响应中的版本可以解释两笔同时发生的报价为何不同。

费率因子使用另一份按 `(tableCode, factorKey)` 索引的本地缓存，成功查询最多缓存 2,048 项，写入后 5 分钟过期。直接更新同一行基础费率时，各节点已缓存的旧值可能持续至过期。如果一版配置必须和一套新费率同时切换，可以先插入新表编码下的因子，再发布指向新编码的产品配置。

## 用样本复算保费

医疗险的 `rateConfig.baseFactorTable` 采用以下结构。表编码对应 SQL 的 `table_code`，区间的 `key` 对应 `factor_key`。区间的两个端点都包含在内。裁定区间前会检查端点为整数、上下限有序且区间彼此不重叠。

```json
{
  "tableCode": "RATE_TABLE_MED_2025",
  "factorField": "insuredAge",
  "bands": [
    {"min": 0,  "max": 17, "key": "AGE_0_17"},
    {"min": 18, "max": 40, "key": "AGE_18_40"},
    {"min": 41, "max": 60, "key": "AGE_41_60"}
  ]
}
```

| 输入及匹配 | 代入样本公式 | 接口结果 |
| --- | --- | --- |
| 医疗险，30 岁，有社保，100 万元，命中 `AGE_18_40` | `220 × 1.0 × (1000000 ÷ 1000000)` | `rawPremium = finalPremium = 220.00` |
| 同一投保条件，选择无社保 | `220 × 1.8 × (1000000 ÷ 1000000)` | `rawPremium = finalPremium = 396.00` |
| 意外险，8 岁，1 类职业，20 万元，家庭人数 2，命中 `JOB_CLASS_1` | `50 × (200000 ÷ 100000) = 100.00`，家庭单再乘 `0.90` | `rawPremium = 100.00`，`finalPremium = 90.00`，减免 `10.00` |

意外险的 `factorField` 为 `occupationClass`，从 `extFields` 读取。六种职业各映射到一个单点整数区间。上述算例使用样本的原始版本和预置示例年费率。[医疗险样本](../scripts/samples/prod_med_std_001.json) · [意外险样本](../scripts/samples/prod_acc_spc_002.json) · [费率因子初始化 SQL](../docker/mysql/02-rate-factors.sql)

### 怎么看执行轨迹

| 响应字段 | 记录时机 | 意外险示例 |
| --- | --- | --- |
| 表单的 `customExtHooks` | 复制当前版本声明的全部扩展编码 | 声明高危职业、未成年保额和家庭折扣三个编码。 |
| 表单的 `appliedHooks` | 只记录本次实际运行的展示扩展 | 上述三个扩展均属于试算阶段，表单返回空数组。 |
| 试算的 `executedValidators` | 一项配置校验通过后按顺序追加 `字段:规则` | `insuredAge:REQUIRED`、`insuredAge:RANGE` 等。 |
| 试算的 `appliedHooks` | 对应阶段的扩展实现执行成功后记录编码 | 单人和家庭单都可能出现 `FAMILY_DISCOUNT_EXT`，说明已调用该扩展。 |
| 试算的 `discounts` | 实际减免时才写入明细 | 2 人示例的 `hook` 为 `FAMILY_DISCOUNT_EXT`，`multiplier = 0.90`，`amount = 10.00`。1 人时为空。 |

### 公式允许什么，失败时怎样处理

`PremiumFormula` 使用独立的 Aviator 实例。词元检查只放行十进制数、布尔值、白名单变量、基本算术、比较、逻辑和三元运算。可读变量为 `baseRate`、`insuredAge`、`coverageAmount`、`hasSocialSecurity`、`occupationClass`、`familyCount`。执行环境只注入该公式用到的数字与布尔值，沙箱关闭扩展语言特性和属性访问，仅允许白名单表达式通过编译。公式缓存上限为 256，输入长度上限为 512 个字符，最多 96 个词元、16 层括号。金额以十进制运算，输出保留两位小数并按 `HALF_UP` 舍入。

| 遇到的情况 | 对外表现 |
| --- | --- |
| 已匹配合法区间、因子查询成功但缺行，且配置了合法正 `defaultRate` | 使用默认基础费率继续计算，成功结果带 `rateDegraded=true`，日志记录 `[RATE_CALC_ERROR]`。缺行结果不进因子缓存，补行后可重新查询。 |
| 缺行且 `defaultRate` 缺失、为零、为负或超出可用精度 | 返回算费业务错误。配置中心为缺失字段补的 0 无法用于报价。 |
| 输入未命中区间、因子数据库故障、公式语法不受支持、运算失败或得出负保费 | 返回算费业务错误，日志通过 traceId 关联原因。区间配置本身错误时返回引擎配置错误。 |
| 校验规则或扩展编码未注册 | 返回引擎配置错误，消息含编码，日志分别记录 `[UNKNOWN_RULE_TYPE]` 或 `[UNKNOWN_EXT_HOOK]`。 |

`configSource=FALLBACK_SNAPSHOT` 说明读取产品配置时采用了本节点保存的快照。`rateDegraded=true` 说明基础费率查询采用了该配置的默认值。两项分别对应配置中心和费率引擎，可以独立出现。

## 如何增加规则或特品微调

- **新增规则。** 实现 `FieldRuleValidator`，用 `@Component` 注册，并为 `ruleType()` 提供唯一编码。在 `validate(...)` 中区分配置参数错误和投保值不符合规则，后者使用配置中的 `errorMsg`。为边界值添加用例后部署包含该实现的版本，再把 `fieldKey`、`ruleType`、`params` 和 `errorMsg` 写入产品的 `validators` 后发布。已有规则只需改配置，例如调整年龄上限时修改 `RANGE.params.max`。
- **新增特品钩子。** 按执行位置实现 `UiFieldExtPoint`、`ValidateExtPoint` 或 `RateAdjustExtPoint`，使用 `@Component` 和 `@ProductExt(extCode = "...", priority = 100)` 注册。费率扩展从当前 `finalPremium` 继续计算，成功给予优惠时同时登记减免明细。部署后把编码写进对应产品的 `customExtHooks`。不同编码依据配置中出现的顺序执行，同阶段同编码的多个实现按 `priority` 从小到大执行。标品使用空数组即可跳过微调。

## 按文件阅读

### 公共契约与装配

| 文件 | 阅读时关注什么 |
| --- | --- |
| [ProductConfigProvider.java](../insure-common/src/main/java/com/insure/platform/common/ProductConfigProvider.java) | 声明引擎所需的生效配置读取接口，返回配置和来源。 |
| [InsureQuoteRequest.java](../insure-common/src/main/java/com/insure/platform/common/InsureQuoteRequest.java) | 把公共投保信息放在强类型字段，产品差异放入 extFields。 |
| [InsureContext.java](../insure-common/src/main/java/com/insure/platform/common/InsureContext.java) | 保存一次请求的配置、中间金额、折扣和轨迹。统一取值时，主干字段具有优先权。 |
| [ProductMetaConfig.java](../insure-common/src/main/java/com/insure/platform/common/ProductMetaConfig.java) | 沿用第一阶段配置结构，UiField.options 使 SELECT 的值、类型和显示标签能随配置下发。 |
| [ProductExt.java](../insure-common/src/main/java/com/insure/platform/common/ProductExt.java) | 为实现类声明扩展编码和优先级。 |
| [UiFieldExtPoint.java](../insure-common/src/main/java/com/insure/platform/common/UiFieldExtPoint.java) | 在下发表单前调整本次请求的字段列表。 |
| [ValidateExtPoint.java](../insure-common/src/main/java/com/insure/platform/common/ValidateExtPoint.java) | 通用校验结束后检查特品联动条件。 |
| [RateAdjustExtPoint.java](../insure-common/src/main/java/com/insure/platform/common/RateAdjustExtPoint.java) | 基础算费成功后调整当前保费。 |
| [ErrorCode.java](../insure-common/src/main/java/com/insure/platform/common/ErrorCode.java) | HTTP 422 下用 42201–42204 分别标识字段校验、拒保、引擎配置和算费错误。 |

| 文件 | 阅读时关注什么 |
| --- | --- |
| [ActiveProductConfigProvider.java](../product-config-center/src/main/java/com/insure/platform/config/service/ActiveProductConfigProvider.java) | 把一期 ActiveConfigService 的结果适配成引擎需要的 Loaded。 |
| [ConfigSanitizer.java](../product-config-center/src/main/java/com/insure/platform/config/service/ConfigSanitizer.java) | 为旧配置补齐 terminals 时继续携带 options，保留表单选项。 |
| [ProductConfigApplication.java](../product-config-center/src/main/java/com/insure/platform/config/ProductConfigApplication.java) | 统一扫描三模块的 Bean，在同一应用中提供配置和投保接口。 |

父 POM 汇总模块，内核 POM 引入 Aviator、Caffeine 和 JDBC，启动模块 POM 将内核加入运行时依赖。Docker 将模块一起构建，并在初始化 MySQL 时载入因子数据。[父 POM](../pom.xml) · [内核 POM](../insure-engine-kernel/pom.xml) · [启动模块 POM](../product-config-center/pom.xml) · [Dockerfile](../Dockerfile) · [Compose 配置](../docker-compose.yml)

### 入口与流程

| 文件 | 阅读时关注什么 |
| --- | --- |
| [InsureController.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/controller/InsureController.java) | 两个 HTTP 入口统一返回 ApiResponse。 |
| [InsureFlowTemplate.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/flow/InsureFlowTemplate.java) | 模板方法固定装载配置、创建上下文的时机。 |
| [FormFlow.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/flow/FormFlow.java) | 按终端筛选字段，执行展示微调，返回控件、校验参数和版本。 |
| [QuoteFlow.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/flow/QuoteFlow.java) | 固定通用校验、特殊核验、基础算费、特殊折扣的执行顺序。 |

### 原子校验与扩展

| 文件 | 阅读时关注什么 |
| --- | --- |
| [FieldRuleValidator.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/validate/FieldRuleValidator.java) | 单字段策略契约，以及校验失败和配置错误的构造方法。 |
| [ConfigDrivenValidateEngine.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/validate/ConfigDrivenValidateEngine.java) | 通过 Spring 收集策略，按当前规则数组逐项分派，记录成功轨迹。 |
| [RequiredValidator.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/validate/RequiredValidator.java) | 识别 null、空串和空白，false 与 0 仍是有效输入。 |
| [RangeValidator.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/validate/RangeValidator.java) | 十进制比较 min 和 max，可使用单边或双边闭区间。 |
| [RegexValidator.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/validate/RegexValidator.java) | 读取 params.pattern，缓存编译后的 Pattern，进行全串匹配。 |
| [EnumInValidator.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/validate/EnumInValidator.java) | 按 params.allowed 校验白名单，数值使用十进制比较。 |
| [IdCardFormatValidator.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/validate/IdCardFormatValidator.java) | 检查身份证号码长度和字符、出生日期及加权校验位。 |
| [ExtensionRouter.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/extension/ExtensionRouter.java) | 按扩展阶段和编码注册实现、检查编码并记录调用轨迹。 |
| [ExtensionFields.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/extension/ExtensionFields.java) | 将职业类别、家庭人数等扩展值校验为正整数。 |
| [HighRiskJobCheck.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/extension/HighRiskJobCheck.java) | 对启用该钩子的产品拦截 5 类及以上职业。 |
| [MinorAmountLimit.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/extension/MinorAmountLimit.java) | 检查 10 岁以下 20 万、10 至 17 岁 50 万的样例限额。 |
| [FamilyDiscount.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/extension/FamilyDiscount.java) | 家庭人数达到 2 时将当前保费乘 0.90，并登记折扣金额。 |

### 因子与算费

| 文件 | 阅读时关注什么 |
| --- | --- |
| [FactorBandSelector.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/rate/FactorBandSelector.java) | 读取 tableCode、factorField 和 bands，校验区间后取得数据库复合键。 |
| [RateFactorRepository.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/rate/RateFactorRepository.java) | 通过参数化 SQL 查询基础费率，将命中行放入本地缓存。 |
| [PremiumFormula.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/rate/PremiumFormula.java) | 限制公式词元和执行环境，编译并缓存表达式，产出两位小数的金额。 |
| [RateCalculateEngine.java](../insure-engine-kernel/src/main/java/com/insure/platform/engine/rate/RateCalculateEngine.java) | 组合区间匹配、因子查询、降级和公式计算，写入上下文。 |

### 浏览器和测试

| 文件 | 阅读时关注什么 |
| --- | --- |
| [App.tsx](../frontend/src/App.tsx) | 试算工作台的导航入口，关联当前选中的产品。 |
| [data.ts](../frontend/src/data.ts) | 定义表单和试算契约，调用后端接口，处理统一错误响应。 |
| [QuoteWorkspace.tsx](../frontend/src/QuoteWorkspace.tsx) | 根据 uiFields 渲染控件，将输入转回正确类型，提交试算并展示轨迹及折扣。 |
| [quote.css](../frontend/src/quote.css) | 定义试算输入、结果和窄屏布局。 |

| 文件 | 阅读时关注什么 |
| --- | --- |
| [ConfigDrivenValidateEngineTest.java](../insure-engine-kernel/src/test/java/com/insure/platform/engine/validate/ConfigDrivenValidateEngineTest.java) | 验证五种规则、执行顺序、未知指令和错误配置。 |
| [ExtensionRouterTest.java](../insure-engine-kernel/src/test/java/com/insure/platform/engine/extension/ExtensionRouterTest.java) | 覆盖高危职业、年龄边界、折扣舍入、展示扩展优先级和表单列表隔离。 |
| [QuoteFlowTest.java](../insure-engine-kernel/src/test/java/com/insure/platform/engine/flow/QuoteFlowTest.java) | 验证一次请求只加载一次配置，主干字段优先，校验先于算费、折扣后于算费。 |
| [RateCalculateEngineTest.java](../insure-engine-kernel/src/test/java/com/insure/platform/engine/rate/RateCalculateEngineTest.java) | 覆盖十进制精度、表达式限制、费率缺行与区间配置异常。 |
| [RateFactorRepositoryTest.java](../insure-engine-kernel/src/test/java/com/insure/platform/engine/rate/RateFactorRepositoryTest.java) | 验证因子命中缓存，缺行补录后能够重新读到。 |

内核模块的 Mockito 配置用于模拟流程依赖。HTTP 回归测试检查一期入口与统一错误响应，服务测试覆盖发布、回滚和缓存降级。[Mockito 配置](../insure-engine-kernel/src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker) · [HTTP 回归测试](../product-config-center/src/test/java/com/insure/platform/config/api/ProductConfigHttpTest.java) · [产品服务回归测试](../product-config-center/src/test/java/com/insure/platform/config/service/ProductConfigServiceTest.java) · [第一阶段验收脚本](../scripts/verify_phase1.sh)

第二阶段验收脚本通过实际 HTTP 请求检查两份样本的表单、试算、拦截和热发布。启动命令与验收记录见项目首页。[第二阶段验收脚本](../scripts/verify_phase2.sh) · [README](../README.md)
