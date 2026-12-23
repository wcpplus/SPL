package org.farm2.aiflow.app.utils;

import com.farm2.llm.client.msg.AiTextPrompt;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.llm.dto.AiMsgDto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class AiAppRunnerUtils {
    /**
     * 根据指定的最大 token 长度限制，裁剪给定的提示（prompt）以适配上下文窗口。
     * <p>
     * 本方法优先保留系统提示（sysTip）和当前用户消息（userMsg），然后按时间顺序从旧到新
     * 移除历史对话轮次（hisMsgs），直至总 token 数不超过 {@code maxLength}。
     * 若移除所有历史后仍超出限制，则进一步裁剪最后一轮的 AI 回复（backMsg），
     * 必要时甚至丢弃最后一轮完整对话。
     * </p>
     * <p>
     * Token 估算采用简化的中文字符计数（每个汉字 = 1 token）与英文/符号四舍五入（每4字符 ≈ 1 token）策略。
     * </p>
     *
     * @param prompt    原始提示对象，包含系统提示、当前用户消息、历史对话及命令模型。
     * @param maxLength 允许的最大 token 数量（必须 > 0，否则原样返回）。
     * @return 裁剪后的 {@link AiTextPrompt} 实例，保证其总 token 数 ≤ {@code maxLength}；
     * 若输入为 null 或 {@code maxLength <= 0}，则直接返回原 prompt。
     */
    public static AiTextPrompt trimPromptToFitContext(AiTextPrompt prompt, int maxLength) {
        if (prompt == null || maxLength <= 0) {
            return prompt;
        }

        String sysTip = Objects.requireNonNullElse(prompt.getSysTip(), "");
        String userMsg = Objects.requireNonNullElse(prompt.getMsg(), "");
        List<AiMsgDto> hisMsgs = Objects.requireNonNullElse(prompt.getHisMsgs(), Collections.emptyList());

        int sysTokens = estimateTokenCount(sysTip);
        int currentUserTokens = estimateTokenCount(userMsg);

        // Case 1: sys + current user already exceeds limit
        if (sysTokens + currentUserTokens > maxLength) {
            int available = Math.max(0, maxLength - sysTokens);
            String trimmedUserMsg = truncateToTokenCount(userMsg, available);
            return new AiTextPrompt(trimmedUserMsg, new ArrayList<>(), sysTip, prompt.getCommandModel());
        }

        // Build full history and compute total tokens
        List<AiMsgDto> keptHisMsgs = new ArrayList<>(hisMsgs);
        int totalHisTokens = 0;
        List<String> historyTexts = new ArrayList<>();
        for (AiMsgDto msg : hisMsgs) {
            String text = buildRoundText(msg);
            historyTexts.add(text);
            totalHisTokens += estimateTokenCount(text);
        }

        int currentTotal = sysTokens + currentUserTokens + totalHisTokens;
        if (currentTotal <= maxLength) {
            return prompt;
        }

        // 优化策略：渐进式裁剪，优先保留用户消息
        // 第1阶段：从最旧开始，尝试只删除AI回复，保留用户消息
        int idx = 0;
        while (currentTotal > maxLength && idx < keptHisMsgs.size()) {
            AiMsgDto msg = keptHisMsgs.get(idx);
            String backMsg = Objects.requireNonNullElse(msg.getBackMsg(), "");
            int backTokens = estimateTokenCount(backMsg);
            
            if (backTokens > 0) {
                // 有AI回复，尝试只删除回复部分
                if (currentTotal - backTokens <= maxLength) {
                    // 只删除AI回复即可满足要求
                    msg.setBackMsg(null);
                    currentTotal -= backTokens;
                    historyTexts.set(idx, Objects.requireNonNullElse(msg.getUserMsg(), ""));
                    break; // 已满足要求，退出
                } else {
                    // 只删除AI回复还不够，继续下一轮判断
                    idx++;
                }
            } else {
                // 没有AI回复，直接跳过
                idx++;
            }
        }
        
        // 第2阶段：如果仍然超限，整轮删除（从最旧开始）
        if (currentTotal > maxLength) {
            int removeStartIdx = 0;
            while (currentTotal > maxLength && removeStartIdx < keptHisMsgs.size()) {
                String removedText = buildRoundText(keptHisMsgs.get(removeStartIdx));
                currentTotal -= estimateTokenCount(removedText);
                removeStartIdx++;
            }
            
            // 更新列表
            if (removeStartIdx > 0) {
                keptHisMsgs = new ArrayList<>(keptHisMsgs.subList(removeStartIdx, keptHisMsgs.size()));
                historyTexts = new ArrayList<>(historyTexts.subList(removeStartIdx, historyTexts.size()));
            }
        }

        // Recompute after removal (optional, but safe)
        // 由于已同步更新，这里的重新计算是多余的，可以安全地移除
        // int keptHisTokens = 0;
        // for (int i = idx; i < historyTexts.size(); i++) {
        //     keptHisTokens += estimateTokenCount(historyTexts.get(i));
        // }
        // currentTotal = sysTokens + currentUserTokens + keptHisTokens;

        // Final fallback: if still over, trim the last round's backMsg or drop it
        if (currentTotal > maxLength && !keptHisMsgs.isEmpty()) {
            int remaining = maxLength - sysTokens - currentUserTokens;
            if (remaining <= 0) {
                keptHisMsgs.clear();
            } else {
                // --- 修正后：现在 keptHisMsgs 和 historyTexts 的大小是一致的 ---
                // 从 keptHisMsgs 获取最后一个对象
                AiMsgDto last = keptHisMsgs.get(keptHisMsgs.size() - 1);

                // 从 historyTexts 构建或获取其组成部分
                String lastHistoryText = historyTexts.get(historyTexts.size() - 1);
                String userPart = Objects.requireNonNullElse(last.getUserMsg(), "");
                // 这里有一个细微的不一致性风险：buildRoundText 可能导致 "msg\nmsg"，
                // 但 last.getBackMsg() 是精确的。为确保绝对正确，应直接从 last 对象取值。
                // 因此，我们继续使用 last 对象的字段，但需要确保我们的判断逻辑准确。

                String backPart = Objects.requireNonNullElse(last.getBackMsg(), "");
                int userTokens = estimateTokenCount(userPart);

                if (userTokens >= remaining) {
                    // Not enough space even for user message → drop entire last round
                    keptHisMsgs.remove(keptHisMsgs.size() - 1);
                } else {
                    int backAllowed = remaining - userTokens;
                    String trimmedBack = truncateToTokenCount(backPart, backAllowed);
                    // 创建新对象以保持不变性（如果AiMsgDto是不可变的）或安全修改（如果可变）
                    AiMsgDto newLast = new AiMsgDto(userPart, prompt.getCommandModel().name());
                    newLast.setBackMsg(trimmedBack);
                    keptHisMsgs.set(keptHisMsgs.size() - 1, newLast);
                }
            }
        }

        return new AiTextPrompt(userMsg, keptHisMsgs, sysTip, prompt.getCommandModel());
    }

    private static String buildRoundText(AiMsgDto round) {
        StringBuilder sb = new StringBuilder();
        if (round.getUserMsg() != null) sb.append(round.getUserMsg()).append("\n");
        if (round.getBackMsg() != null) sb.append(round.getBackMsg());
        return sb.toString();
    }

    // ========== 保留原始 token 估算逻辑（按要求不修改） ==========

    private static int estimateTokenCount(String text) {
        if (text == null || text.isEmpty()) return 0;
        int chinese = 0, other = 0;
        for (char c : text.toCharArray()) {
            if (c >= '\u4e00' && c <= '\u9fff') chinese++;
            else other++;
        }
        return chinese + (other + 3) / 4;
    }

    private static String truncateToTokenCount(String text, int maxTokens) {
        if (text == null || text.isEmpty() || maxTokens <= 0) return "";
        if (estimateTokenCount(text) <= maxTokens) return text;

        // 快速粗略截断：避免逐字符回退太多次
        int len = Math.min(text.length(), maxTokens * 4); // 英文最坏情况
        while (len > 0 && estimateTokenCount(text.substring(0, len)) > maxTokens) {
            len--;
        }

        // 向前找自然断点（最多回溯50字符）
        int best = len;
        int start = Math.max(0, len - 50);
        for (int i = len - 1; i >= start; i--) {
            char c = text.charAt(i);
            if (c == '.' || c == '。' || c == '\n' || c == '!' || c == '?' || c == ' ') {
                best = i + 1;
                break;
            }
        }
        return text.substring(0, best);
    }

    public static AiAppRunnerContext getAiAppRunnerContext(AiMsgDto msg) {
        String aiAppkey = msg.getAiFlowAppKey();//先找appkey再找commandmode
        if (aiAppkey == null || aiAppkey.isEmpty()) {
            aiAppkey = msg.getCommandMode();
        }
        AiAppRunnerContext context = new AiAppRunnerContext(aiAppkey);
        context.setLogLevel(StringUtils.isNotBlank(msg.getLogLevel()) ? msg.getLogLevel() : AiAppLogEnums.None.name());
        context.setHistoryMsgs(msg.getHistoryIds());
        context.setCurrentUser(FarmUserContextLoader.getCurrentUser());
        context.setParas(AiAppValsEnum.MSG_FROM_USER.getKey(), msg.getUserMsg());
        context.log("收到用户消息", msg.getUserMsg(), AiAppLogEnums.Debug);
        return context;
    }
}