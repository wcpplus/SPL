package org.farm2.perf.domain;

import lombok.Data;

/**
 * 人员启动快照投影（P4-F1-4）：loginname → 姓名/主岗/机构。
 * 仅用于周期启动期批量查询，不落库；一个人可能查出多条主岗（脏数据），
 * SQL 按 STARTDATE DESC, ID 升序返回，调用方取首条（完全确定序）。
 * 无主岗人员（向导加人）不会出现在本投影中，其机构/岗位由调用方落 NONE。
 *
 * @author farm2-perf
 */
@Data
public class PersonProfile {
    /** 登录名 */
    private String userkey;
    /** 姓名（FARM2_LOCAL_USER.NAME） */
    private String name;
    /** 主岗任职机构 ID（HR_EMP_POSITION.ORGID） */
    private String orgid;
    /** 机构名快照（机构停用时为空） */
    private String orgname;
    /** 主岗 ID */
    private String postid;
    /** 主岗名快照（岗位停用时为空） */
    private String postname;
    /** 任职开始日 yyyyMMdd（多主岗裁决用） */
    private String startdate;
}
