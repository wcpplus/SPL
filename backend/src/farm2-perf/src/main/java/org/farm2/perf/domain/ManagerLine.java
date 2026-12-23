package org.farm2.perf.domain;

import lombok.Data;

/**
 * 现行直属上级投影（P4-F1-4）：HR_EMP_MANAGER 现行行（STATE=1/ENDDATE=NONE）
 * 且上级账号启用（非停用/接口账号）；MANAGERKEY=NONE 与上级停用均不产出本行，
 * 调用方据此落 MGRKEY='NONE'。一人多条现行行（脏数据）时 SQL 按 STARTDATE DESC,
 * ID 升序返回，调用方取首条（完全确定序）。
 *
 * @author farm2-perf
 */
@Data
public class ManagerLine {
    /** 下属登录名 */
    private String userkey;
    /** 直属上级登录名 */
    private String managerkey;
    /** 关系生效日 yyyyMMdd（多行裁决用） */
    private String startdate;
}
