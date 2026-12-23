package org.farm2.perf.domain;

import lombok.Data;

/**
 * 点评面谈记录（perf_interview，P6-8 单方版）。
 *
 * <p>每张考核表至多一条。点评人单方填写点评、确认提交后自动完成，
 * 被点评人不填不确认，仅在完成后只读查看；完成后可由考核结果管理端重开。
 * 系统不承载改进跟踪与验收流程。
 * 字段名小驼峰转大写即为物理列名，框架不做驼峰转下划线；业务常量不得放进本实体。
 *
 * @author farm2-perf
 */
@Data
public class PerfInterview {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态恒 1；完成与否看 FINISHTIME，不做逻辑删除 */
    private String state;
    private String note;
    private String cycleid;
    private String sheetid;
    /** 点评面谈日期 yyyyMMdd，由点评人维护自己的正文时一并保存 */
    private String intvdate;
    private String interviewerkey;
    private String interviewername;
    /** 点评人富文本正文（后端白名单消毒后落库） */
    private String ratercontent;
    /** 页面并发版本；保存正文或显式重开时递增 */
    private Integer contentrev;
    private String ratersign;
    private Integer raterrev;
    private String raterhash;
    private String ratertime;
    /** 点评人确认提交后自动写入；正常表 7→8，特殊处理表保持 9；重开清空 */
    private String finishtime;
}
