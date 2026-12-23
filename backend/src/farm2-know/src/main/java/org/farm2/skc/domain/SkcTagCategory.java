package org.farm2.skc.domain;

import lombok.Data;

/**标签类别 
 * @author cbtg自动生成  2025-9-4 19:15:40 
 */
@Data
public class SkcTagCategory {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    private String state;
    private String note;
    private String name;
    private Integer sortcode;
    private String appmodel;
    /**
     * 标签分级：DOMAIN(领域)/ENTITY(实体)/SCENE(场景)/MANAGE(管理)，为空表示该类别不设分级
     */
    private String taglevel;
}