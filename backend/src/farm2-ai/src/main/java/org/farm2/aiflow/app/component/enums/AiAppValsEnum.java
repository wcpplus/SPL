package org.farm2.aiflow.app.component.enums;

import org.farm2.aiflow.app.paras.model.JsonParamOption;

import java.util.List;

/**
 * 系统内置的智能应用变量
 */
public enum AiAppValsEnum {
    MSG_FROM_USER("用户原始消息(string)"),
    BG_INFO_FROM_USER("问题背景信息(string)"),
    SEARCH_NEED_IS("是否需要使用知识库(boolean)"),
    SEARCH_USE_IS("是否尝试使用知识库(boolean)"),//如果不尝试使用，就不判断是否需要使用知识库
    SEARCH_WORD_INDEX("全文检索关键字(string)"),
    MSG_BACK_MSG("模型返回消息(string)"),
    DOCS_CONTEXT_SYS("系统参考资料列表(list<chunk>)"),//List<SkcChunkIndexDoc> docs
    DOCS_QUOTE_FIELDS("参考资料装载字段(list<string>)"),//List<String> 装载到prompt的字段名（SkcChunkFieldEnum 名）
    SEARCH_LIMIT_APP_IDS("检索条件-知识IDS(string)"),//字符串，逗号分隔
    SEARCH_LIMIT_TAG_KEYS("检索条件-标签KEYS(string)"),//字符串，逗号分隔
    SEARCH_LIMIT_TYPE_IDS("检索条件-分类IDS(string)"),//字符串，逗号分隔

    HISTORY_MSG_LIST("历史消息-列表(list<msg>)"),//List<SkcAiHistoryMsg>，多轮对话的问答对列表

    HISTORY_MSG_SIZE("历史消息-条数(int)"),//Integer，历史问答对数量
    ;

    private final String description;

    AiAppValsEnum(String description) {
        this.description = description;
    }

    /**
     * 生成前端可直接展示的帮助文本（纯字符串）
     */
    public static String getHelpText() {
        StringBuilder sb = new StringBuilder();
        for (AiAppValsEnum item : values()) {
            sb.append(" {{{").append(item.getKey()).append("}}}：")
                    .append(item.getDescription()).append(" - ");
        }
        return sb.toString().trim();
    }

    public String getDescription() {
        return description;
    }

    // 如果需要获取枚举对应的字符串Key (即枚举名本身)
    public String getKey() {
        return this.name();
    }
}
