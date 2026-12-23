package org.farm2.aiflow.app.agent;

/**
 * Agent 模型调用错误分类器：识别"该模型不支持工具调用"类失败。
 *
 * <p>这是组件参数 {@code tools_fallback} 的判定依据：命中 → 开关开则摘工具降级纯对话，
 * 开关关则抛中文明确异常。三厂商 400 措辞差异收敛在此一处。
 *
 * <p>识别策略保守：同一异常消息里须同时出现"工具语义词"与"否定语义词"才判定命中；
 * 否定词只用精确短语（not support/unsupported/does not support），<b>不用裸 invalid</b>——
 * 各厂商"工具参数/schema 非法"类 400 高频同含 tool+invalid（模型乱填参数），
 * 裸 invalid 会把参数错误误判成"模型不支持工具"（实审修复）。
 *
 * <p>设计见 docs/4-阶段档案/archive/第一期/详细设计/智能体Agent/M1-Agent节点方案设计.md 第四节。
 */
public final class AgentModelErrorClassifier {

    private static final String[] TOOL_WORDS = {
            "tool", "function_call", "function call"
    };
    private static final String[] NEGATIVE_WORDS = {
            "not support", "unsupported", "does not support", "doesn't support"
    };

    private AgentModelErrorClassifier() {
    }

    /**
     * 沿 cause 链判定是否为"模型不支持工具调用"类错误。
     */
    public static boolean isToolsNotSupported(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String msg = t.getMessage();
            if (msg == null) {
                continue;
            }
            String m = msg.toLowerCase();
            if (containsAny(m, TOOL_WORDS) && containsAny(m, NEGATIVE_WORDS)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String text, String[] words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }
}
