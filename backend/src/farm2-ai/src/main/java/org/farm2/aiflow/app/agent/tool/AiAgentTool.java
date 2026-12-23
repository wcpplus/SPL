package org.farm2.aiflow.app.agent.tool;

/**
 * 一个可被 Agent（APPCOM-AGENT-TALK 组件）调用的确定性查询工具。
 *
 * <p><b>红线：工具 = 预定义查询，禁止让 LLM 生成 SQL。</b>模型只能按 name/description/schema
 * 决定调哪个工具、填什么入参，碰不到任何查询实现。
 *
 * <p><b>SPI 框架中立</b>：业务模块只依赖本接口（farm2-ai 提供），不碰 LangChain4j 类型；
 * JSON Schema 字符串 → LangChain4j ToolSpecification 的转换在 farm2-ai 内部完成
 * （{@link AgentToolSchemaConverter}），将来换框架业务模块零改动。
 *
 * <p>设计见 docs/4-阶段档案/archive/第一期/详细设计/智能体Agent/M1-Agent节点方案设计.md 第五节。
 */
public interface AiAgentTool {

    /**
     * 工具名（给模型看）。snake_case，须匹配 {@code ^[a-zA-Z0-9_-]{1,64}$}（OpenAI 硬约束），
     * 全局唯一（跨全部 Provider），注册期冲突即启动失败。
     */
    String name();

    /**
     * 能力描述（给模型看）。写清"什么问题该用这个工具"与数据口径（统计时点、范围、排除项），
     * 描述质量直接决定模型的工具选择准确率。
     */
    String description();

    /**
     * 入参 JSON Schema（白名单子集：type/description/properties/required/items/enum；
     * 支持 object 嵌套、string/integer/number/boolean/array、string 枚举；
     * 拒绝 $ref/anyOf/oneOf 等高级特性）。无参工具返回空 object schema（{@code {"type":"object","properties":{}}}）
     * 或 null/空串（视为无参）。
     */
    String parametersJsonSchema();

    /**
     * 工具可见所需权限点（M2）。null=公开；非空时组件用 ActionPermissionFace.has(key)
     * 判定当前用户是否可见，不可见则不下发给模型（如公司级聚合工具声明 "PORTAL_HR"）。
     * default 方法：M1 已注册工具源码/二进制均兼容。
     */
    default String visibleActionKey() {
        return null;
    }

    /**
     * 简短中文显示名（纯界面展示用，如 "在职人数"），用于节点配置面板的工具复选列表；
     * <b>不下发给模型</b>——模型选型仍只看 name/description。null=列表只显示工具名。
     * default 方法：存量工具源码/二进制均兼容。
     */
    default String displayName() {
        return null;
    }

    /**
     * 执行工具。
     *
     * @param argsJson 模型按 schema 填写的入参 JSON（原样透传，未做二次序列化；
     *                 解析时对缺失可选参数给默认值，不得 NPE——弱模型常漏参）
     * @param ctx      执行上下文（当前登录用户 + 运行上下文）
     * @return 回灌给模型的文本结果，<b>必须带数据口径说明</b>；长度受组件截断策略约束
     */
    String execute(String argsJson, AiAgentToolContext ctx);
}
