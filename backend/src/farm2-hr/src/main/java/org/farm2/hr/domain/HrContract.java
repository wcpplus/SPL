package org.farm2.hr.domain;

import lombok.Data;

/**
 * 劳动合同台账（一行一合同，续签=追加新行）。
 * 对应表 hr_contract。
 * 空值口径：CTEND/CTTERMINATE/SRCKEY 一律 'NONE' 占位（照 hr_emp_position.ENDDATE 先例）。
 *
 * @author farm2-hr
 */
@Data
public class HrContract {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String userkey;
    private String cttype;
    private String ctno;
    private String ctstart;
    private String ctend;
    private String ctterminate;
    private String ctfiles;
    private String ctnote;
    private String srckey;
}
