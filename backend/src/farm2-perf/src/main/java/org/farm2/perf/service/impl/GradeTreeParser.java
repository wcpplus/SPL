package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.engine.model.grade.GradeBranch;
import org.farm2.perf.engine.model.grade.GradeDef;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.engine.model.grade.GradeNode;
import org.farm2.perf.engine.model.grade.GradeSlot;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;

/**
 * GRADEJSON → 分档树强类型模型（F4）。fastjson2 依赖隔离在 service 层：
 * engine/grade 只吃 {@link GradeEnvelope} 强类型对象，保持引擎零 JSON 依赖纪律。
 * 入参应已过 {@link org.farm2.perf.utils.PerfGradeUtils#normalize}（保存闸），
 * 本解析器对缺字段仍做防御性报错（gradeOverride 草稿可能半成形态——调用方先过 normalize）。
 *
 * @author farm2-perf
 */
public final class GradeTreeParser {

    private GradeTreeParser() {
    }

    public static GradeEnvelope parse(String gradeJson) {
        if (gradeJson == null || gradeJson.isBlank()) {
            throw new RuntimeException("等次配置为空，无法定档");
        }
        JSONObject raw;
        try {
            raw = JSON.parseObject(gradeJson);
        } catch (Exception e) {
            throw new RuntimeException("等次配置不是合法 JSON");
        }
        if (raw == null) {
            throw new RuntimeException("等次配置为空");
        }
        GradeEnvelope env = new GradeEnvelope();
        env.setDistScope(raw.getString("distScope"));
        Map<String, GradeDef> grades = new LinkedHashMap<>();
        JSONArray arr = raw.getJSONArray("grades");
        if (arr != null) {
            for (Object o : arr) {
                if (!(o instanceof JSONObject g)) {
                    continue;
                }
                GradeDef def = new GradeDef();
                def.setKey(g.getString("key"));
                def.setName(g.getString("name"));
                def.setColor(g.getString("color"));
                Integer sort = g.getInteger("sort");
                def.setSort(sort == null ? 0 : sort);
                if (def.getKey() != null) {
                    grades.put(def.getKey(), def);
                }
            }
        }
        env.setGrades(grades);
        JSONArray tree = raw.getJSONArray("gradeTree");
        List<GradeNode> roots = new ArrayList<>();
        if (tree != null) {
            for (int i = 0; i < tree.size(); i++) {
                roots.add(parseNode(tree.getJSONObject(i), "根[" + (i + 1) + "]"));
            }
        }
        env.setRoots(roots);
        JSONArray segOrgs = raw.getJSONArray("segmentOrgs");
        List<org.farm2.perf.engine.model.grade.GradeSegmentOrg> segments = new ArrayList<>();
        if (segOrgs != null) {
            for (Object o : segOrgs) {
                if (!(o instanceof JSONObject s)) {
                    continue;
                }
                org.farm2.perf.engine.model.grade.GradeSegmentOrg seg =
                        new org.farm2.perf.engine.model.grade.GradeSegmentOrg();
                seg.setId(s.getString("id"));
                seg.setName(s.getString("name"));
                seg.setTreecode(s.getString("treecode"));
                JSONArray members = s.getJSONArray("memberOrgIds");
                if (members != null) {
                    seg.setMemberOrgIds(new LinkedHashSet<>(members.toJavaList(String.class)));
                }
                if (seg.getId() != null) {
                    segments.add(seg);
                }
            }
        }
        env.setSegmentOrgs(segments);
        //名额取整（保存闸保证枚举；缺省四舍五入）
        JSONObject rounding = raw.getJSONObject("rounding");
        if (rounding != null && rounding.getString("quota") != null) {
            env.setQuotaRounding(rounding.getString("quota"));
        }
        return env;
    }

    private static GradeNode parseNode(JSONObject n, String path) {
        if (n == null) {
            throw new RuntimeException("分档树节点缺失:" + path);
        }
        String type = n.getString("type");
        if ("leaf".equals(type)) {
            return GradeNode.leaf(n.getString("gradeKey"));
        }
        if (!"score".equals(type) && !"rank".equals(type) && !"condition".equals(type)) {
            throw new RuntimeException("分档树节点类型非法:" + type + "（" + path + "）");
        }
        List<GradeBranch> children = new ArrayList<>();
        JSONArray branches = n.getJSONArray("children");
        if (branches != null) {
            for (int i = 0; i < branches.size(); i++) {
                children.add(parseBranch(branches.getJSONObject(i), path + "分支" + (i + 1)));
            }
        }
        GradeNode node = GradeNode.rule(type, children);
        if ("rank".equals(type)) {
            String quotaBase = n.getString("quotaBase");
            node.setQuotaBase("pool".equals(quotaBase) ? "pool" : "roster");
        }
        return node;
    }

    private static GradeBranch parseBranch(JSONObject b, String path) {
        if (b == null) {
            throw new RuntimeException("分档树分支缺失:" + path);
        }
        GradeBranch branch = new GradeBranch();
        JSONArray range = b.getJSONArray("range");
        if (range != null && range.size() == 2) {
            branch.setLo(range.getBigDecimal(0));
            branch.setHi(range.getBigDecimal(1));
        }
        JSONObject slot = b.getJSONObject("slot");
        if (slot != null) {
            branch.setSlot(parseSlot(slot, path));
        }
        String expr = b.getString("expr");
        if (expr != null && !expr.isBlank()) {
            branch.setExpr(expr.trim());
        }
        String qualExpr = b.getString("qualExpr");
        if (qualExpr != null && !qualExpr.isBlank()) {
            branch.setQualExpr(qualExpr.trim());
        }
        branch.setNode(parseNode(b.getJSONObject("node"), path));
        return branch;
    }

    private static GradeSlot parseSlot(JSONObject slot, String path) {
        GradeSlot s = new GradeSlot();
        String type = slot.getString("type");
        if (!"ratio".equals(type) && !"last".equals(type) && !"rest".equals(type)) {
            throw new RuntimeException("槽位类型非法:" + type + "（" + path + "）");
        }
        s.setType(type);
        if ("ratio".equals(type)) {
            if (slot.get("maxRatio") == null) {
                if (slot.containsKey("ratioByParam")) {
                    throw new RuntimeException("组织等次驱动比例已移出第二期，请改用固定比例 maxRatio（" + path + "）");
                }
                throw new RuntimeException("比例名额缺少固定比例 maxRatio（" + path + "）");
            }
            s.setMaxRatio(slot.getBigDecimal("maxRatio"));
        } else if ("last".equals(type)) {
            s.setN(slot.getInteger("n"));
        }
        return s;
    }
}
