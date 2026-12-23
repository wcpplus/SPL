package org.farm2.perf.engine.model.grade;

import lombok.Data;

import java.util.List;

/**
 * 分档树节点（强类型）。两族：
 * <ul>
 *   <li>定档叶 type=leaf：gradeKey 终档，流入即定档；</li>
 *   <li>规则节点 type=score（分数区间分流）/rank（排序名额分配）/condition（条件首匹配），
 *       children=分支数组，同层类型唯一。</li>
 * </ul>
 * rank 节点可带 quotaBase：roster=分段 R0 人头（默认）/pool=入池人头。
 *
 * @author farm2-perf
 */
@Data
public class GradeNode {
    /** leaf/score/rank/condition */
    private String type;
    /** leaf：目标档 key */
    private String gradeKey;
    /** rank：roster（默认）/pool */
    private String quotaBase;
    /** 规则节点：分支 */
    private List<GradeBranch> children;

    public static GradeNode leaf(String gradeKey) {
        GradeNode n = new GradeNode();
        n.setType("leaf");
        n.setGradeKey(gradeKey);
        return n;
    }

    public static GradeNode rule(String type, List<GradeBranch> children) {
        GradeNode n = new GradeNode();
        n.setType(type);
        n.setChildren(children);
        return n;
    }

    public boolean isLeaf() {
        return "leaf".equals(type);
    }
}
