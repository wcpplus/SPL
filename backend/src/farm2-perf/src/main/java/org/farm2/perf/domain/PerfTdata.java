package org.farm2.perf.domain;

import lombok.Data;

/**
 * 测试数据套（P3-F6a 编辑现场测试体系，详设 §2.3/R15）：一套一行。
 * 一个项目可建多套测试数据（如"正常场景/缺值场景"），项目内至多一套 ISACTIVE=1
 * （Service 事务切换，不建库级唯一索引——flow_segment_job.ACTIVEGUARD 先例）。
 * 测试数据不进任何正式成绩表、不发事件；删除级联 perf_tdata_group。
 *
 * @author farm2-perf
 */
@Data
public class PerfTdata {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属项目（套作用域；删项目级联） */
    private String projectid;
    /** 套名（如：正常场景/缺值场景） */
    private String setname;
    /** 位次（作用域=PROJECTID 套排序，新建落末位） */
    private Integer sortcode;
    /** 当前启用套：1启用、0未启用（项目内至多一套启用；切换=先全置0再置1，事务内） */
    private String isactive;
    /**
     * 套级被评人档案 JSON：{persons:[{objkey,orgid,postid,coef,exempttype,resigned,
     * events:[{type,key,level,date}]}]}。
     * objkey=任意标签名（各组数据归组键，不要求真人）；属性全可选（orgid/postid 仅
     * DISTSCOPE=2/3/4 分段方案需要）；删人=Service 级联清该人全部票与引用分。
     */
    private String personjson;
    /** 套级引用参数值 JSON {paramKey:分}（声明在各组 PARAMJSON、引擎入参在项目顶层，故值必须套级） */
    private String paramvals;
}
