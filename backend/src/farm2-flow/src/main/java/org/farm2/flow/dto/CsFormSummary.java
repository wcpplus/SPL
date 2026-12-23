package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 办理窗会签进度（v0.11.0；TaskFormDto.countersign；仅会签节点返回）。
 *
 * @author SPL
 */
@Data
public class CsFormSummary {
    /** 完成条件模式 VETO/ALL/ANY/RATIO/CUSTOM */
    private String mode;
    /** 本批总票（排除 TRANSFER 原票） */
    private long total;
    private long approveCount;
    private long rejectCount;
    /** 当前待办数 */
    private long pending;
    /** 投票清单（含已办/作废/转交离开票） */
    private List<CsVoteRow> votes;
}
