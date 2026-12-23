package org.farm2.perf.treview.domain;

import lombok.Data;

/**
 * 盘点项目成员（perf_treview_member，P6-1）：唯一人员边界（TR-7）。
 * 锚定人员 KEY + 入册信息冗余兜底（TR-29 双轨）；移出名单走 STATE='0' 软删，
 * 联合唯一索引 (TREVIEWID,MEMBERKEY) 内重新加入时复活该位，不物理删。
 *
 * @author farm2-perf
 */
@Data
public class PerfTreviewMember {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1在名单、0移出（软删留痕，TR-32） */
    private String state;
    private String note;
    private String treviewid;
    /** 人员登录名 */
    private String memberkey;
    /** 入册姓名冗余（账号注销兜底） */
    private String namesnap;
    /** 入册机构名冗余 */
    private String orgnamesnap;
    /** 入册主岗名冗余 */
    private String postnamesnap;
    /** 末次入册方式：org/post/manager/manual/import */
    private String joinsource;
}
