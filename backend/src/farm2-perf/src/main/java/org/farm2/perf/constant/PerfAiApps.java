package org.farm2.perf.constant;

/**
 * P7-2 绩效域调用 AI 智能应用的 key 契约。
 *
 * <p>farm2-perf 不依赖 farm2-ai，应用 key 以字符串常量跨模块约定
 * （同 APP_FORM_COMPLETE 既有用法）；farm2-ai 侧 {@code AiAppKeyIdEnums}
 * 登记同名枚举，应用本体由管理员在后台画布手工创建，不写版本 SQL 种子。
 *
 * <p>命名防混淆：{@code PERF_INTERVIEW_RATER} 是富文本编辑器的本地草稿键
 * （farmDraftUtils），与本类的 AI 应用 key 无关。
 */
public final class PerfAiApps {

    private PerfAiApps() {
    }

    /** 点评面谈·智能点评：素材由后端拼装，前端以用户消息发送，应用内只配系统提示词。 */
    public static final String APP_PERF_INTERVIEW = "APP_PERF_INTERVIEW";
}
