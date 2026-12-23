package org.farm2.perf.dto.interview;

import lombok.Data;

/**
 * 点评面谈记录只读白名单视图（管理端详情与参与记录共用）。
 *
 * <p>不直接返回实体，不暴露骨架审计列和内容哈希；参与分页不返回富文本正文。
 * P6-8 单方版：只有点评人一份点评正文；被点评人在完成后只读可见，未完成时参与详情正文为 null。
 * 记录未创建时 id 为 null，周期/考核表展示字段仍有值，业务内容为空。
 *
 * @author farm2-perf
 */
@Data
public class PerfInterviewView {
    private String id;
    private String cycleId;
    private String cycleName;
    private String sheetId;
    private String objKey;
    private String objName;
    private String orgName;
    private String sheetState;
    private String exemptType;
    private String intvDate;
    private String interviewerKey;
    private String interviewerName;
    /** 详情才返回；参与分页摘要恒null；被点评人在点评面谈完成前也恒null（草稿不外露） */
    private String raterContent;
    private Integer contentRev;
    private String raterSign;
    private Integer raterRev;
    private String raterTime;
    private String finishTime;
    /** 正常 sheet=8 或 FINISHTIME 非空；特殊处理 sheet=9 仍以 FINISHTIME 判定 */
    private Boolean readOnly;
}
