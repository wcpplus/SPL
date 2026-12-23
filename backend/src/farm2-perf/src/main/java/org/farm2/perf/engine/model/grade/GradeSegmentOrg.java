package org.farm2.perf.engine.model.grade;

import lombok.Data;

import java.util.Set;

/**
 * 分段机构（distScope=2/4 时用户显式多选的机构；R42）：
 * 勾选机构互为兄弟（保存闸禁止包含关系），段成员=该机构子树全部人员
 * （TREECODE 前缀匹配，与花名册按机构圈人同语义）。memberOrgIds 由 service 层
 * 按权威 treecode 展开填充（引擎零 DAO 纪律）。
 *
 * @author farm2-perf
 */
@Data
public class GradeSegmentOrg {
    private String id;
    private String name;
    /** 物化路径（保存闸做互斥初校；运行期以 DAO 权威值重算） */
    private String treecode;
    /** 子树（含自身）全部机构 ID——service 层展开，引擎据此归属 */
    private Set<String> memberOrgIds;
}
