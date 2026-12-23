package org.farm2.aiflow.app.enums;

import lombok.Getter;
import org.farm2.aiflow.app.model.AiAppSysKey;

import java.util.Arrays;
import java.util.List;

/**
 * 约定系统智能应用KEYS
 */
@Getter
public enum AiAppKeyIdEnums {
    APP_QA_DEFAULT("全局智能问答", "通过问答对话模式与知识库进行交互"),
    APP_QA_KNOW("知识问答", "通过问答对话模式与一篇知识进行交互"),
    APP_QA_HR("HR智能助手", "面向人事政策制度与办事流程的问答助手"),
    APP_WORK_KNOW("知识创作", "知识创建与编辑时的智能生成"),
    APP_FORM_COMPLETE("通用表单生成", "表单内容生成"),
    APP_FORM_KNOWTAG("内容标签生成", "表单内容标签生成"),
    APP_FORM_KNOWTYPE("知识分类生成", "表单知识分类生成"),
    /** P7-2 点评面谈智能点评：定向业务应用，应用本体由管理员手工搭建，不进全局助手应用列表 */
    APP_PERF_INTERVIEW("绩效智能点评", "点评面谈窗口生成点评初稿"),
    ;


    private final String title;
    private final String describe;
    private final String key;

    AiAppKeyIdEnums(String title, String describe) {
        this.title = title;
        this.describe = describe;
        this.key = this.name();
    }

    public static List<AiAppSysKey> getSysKeys() {
        return Arrays.stream(AiAppKeyIdEnums.values()).map(AiAppSysKey::new).toList();
    }

}
