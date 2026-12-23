package org.farm2.auth.domain;

import lombok.Data;

/**系统权限 
 * @author cbtg自动生成  2025-1-6 11:01:26 
 */
@Data
public class Actions {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    private String state;
    private String note;
    private String name;
    private Integer sortcode;
    private String parentid;
    private String treecode;
    private String type;
    private String actions;
    private String menukey;
    private String domain;
    /** 一级菜单的 Element Plus 图标组件名（仅 DOMAIN=FRAME 一级目录使用，空=默认 Menu） */
    private String icon;
}