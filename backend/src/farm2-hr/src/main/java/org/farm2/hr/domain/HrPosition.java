package org.farm2.hr.domain;

import lombok.Data;

/**
 * 岗位（挂在机构下，绑定序列/职级/职务；职等 GRADEID 为派生冗余，保存时由 LEVELID 反查强制写入）
 * 对应表 hr_position。
 *
 * @author farm2-hr
 */
@Data
public class HrPosition {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String name;
    private String code;
    private String orgid;
    private String seriesid;
    private String levelid;
    private String gradeid;
    private String dutyid;
    private Integer headcount;
    private Integer sortcode;
}
