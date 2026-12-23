package org.farm2.perf.dto.rater;

import lombok.Data;

import java.util.List;

/**
 * 圈定工作台筛选条件快照（F2b）：查询分页与「选中全部匹配项」批量模式共用同一谓词集合，
 * 保证批量作用域与界面所见一致。全部字段可空/可缺省=该维度不限制。
 *
 * @author farm2-perf
 */
@Data
public class RaterMatch {

    /** 限定单个被评人（考核表 ID） */
    private String sheetid;

    /** 名单态 1候选/2选中/3回避 */
    private String lstate;

    /** 候选人姓名/登录名或被评人姓名模糊 */
    private String keyword;

    /**
     * 账号状态码集合：0未入职/1试用/2正式/3离职/4退休，特殊码 X=不在启用账号全集（停用/删除）。
     * 多码之间为「或」。
     */
    private List<String> hrstatuses;

    /** 评价人当前机构 ID（含子树；在任主兼岗任一命中即算） */
    private String orgid;

    /** 操作来源：system=AUDITKEY=NONE 系统行（中签/未中签），manual=人工处置行 */
    private String auditsource;

    /** 按操作人登录名精确过滤 */
    private String auditkey;

    /** true=只看选中数低于最少有效票 M 的被评人（M 为空时该过滤不生效） */
    private Boolean underMin;

    /** 所属周期（必填；其余字段均可空=不限制） */
    private String cycleid;

    /** 360 评价人组 ID（必填） */
    private String groupid;

    /** 分页页码（1 起） */
    private Integer page;

    /** 每页行数 */
    private Integer pagesize;
}
