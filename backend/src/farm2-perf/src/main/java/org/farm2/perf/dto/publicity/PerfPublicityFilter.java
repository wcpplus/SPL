package org.farm2.perf.dto.publicity;

import lombok.Data;

/**
 * 考核结果工作台筛选条件（合并原公示管理筛选，详设 §11.2）。
 * orgId 按机构子树匹配考核表启动快照；grade 仅定档项目可用；keyword 匹配姓名/登录名。
 *
 * @author farm2-perf
 */
@Data
public class PerfPublicityFilter {
    /** 机构 ID（含全部下级），空=不限制 */
    private String orgId;
    /** 等次 key，空=不限制；不定档项目传值直接报错 */
    private String grade;
    /** 姓名/登录名关键字，空=不限制 */
    private String keyword;
}
