package org.farm2.skc.domain;

import lombok.Data;

/**标签类别多对多 
 * @author cbtg自动生成  2025-9-4 19:18:19 
 */
@Data
public class SkcTagCategoryRel {
    private String id;
    private String ctime;
    private String cuserkey;
    private String state;
    private String note;
    private String tagid;
    private String categoryid;
}