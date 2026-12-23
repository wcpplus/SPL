package org.farm2.external.controller.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.4.3 L：批量自动创建本地账号响应
 * <p>
 * 用于 {@code POST /api/externaluser/auto-create}。
 * 单条独立事务 + 错误隔离：本结构承载 N 条记录的处理结果，UI 据此显示报告弹窗。
 *
 * <p><b>状态语义</b>：
 * <ul>
 *     <li>{@code CREATED} —— 成功创建 LOCAL_USER + 写回 outer.loginname</li>
 *     <li>{@code SKIPPED} —— 跳过（不计入 failed），原因：已绑账密 / EXNAME 为空</li>
 *     <li>不在 results 中、仅出现在 errors 列表中 —— 真实失败（计入 failed）</li>
 * </ul>
 *
 * @author wecom-integration 2026-08-30
 */
@Data
public class WecomAutoCreateResultDto {

    /** 总条数（=outerIds.size()） */
    private int total;
    /** 成功数（status=CREATED） */
    private int success;
    /** 跳过数（status=SKIPPED，不算错） */
    private int skipped;
    /** 失败数（errors.size()） */
    private int failed;

    /** 每条处理明细（含成功 + 跳过） */
    private List<Item> results = new ArrayList<>();

    /** 失败明细（每条对应一个异常） */
    private List<ErrorItem> errors = new ArrayList<>();

    @Data
    public static class Item {
        /** LOCAL_OUTER 主键 */
        private String outerId;
        /** 外部姓名（用于显示） */
        private String exname;
        /** 生成的 LOCAL_USER.LOGINNAME（SKIPPED 时可能为 null） */
        private String loginname;
        /** LOCAL_USER 主键（SKIPPED 时为 null） */
        private String userId;
        /** 机构是否成功绑定（false 表示 LOCAL_ORG 未同步） */
        private boolean orgBound;
        /** 绑定的 LOCAL_ORG.ID（orgBound=false 时为 null） */
        private String orgId;
        /** 状态：CREATED / SKIPPED */
        private String status;
        /** 人类可读的附加说明（如 "已绑定，跳过"） */
        private String message;
    }

    @Data
    public static class ErrorItem {
        private String outerId;
        private String exname;
        /** 失败原因（异常 message） */
        private String reason;
    }
}
