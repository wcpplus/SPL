package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.engine.aggr.InstAggrs;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.utils.PerfSha256Utils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * P5 正式外部实例解析器：把 CONFJSON 的引用声明解析成逐人、可留痕的事实包。
 * 评价期可实时解析；CSTATE≥5 后只读 RESULTEXTJSON，禁止后发布实例反向污染本场。
 */
@Component
public class PerfExternalFactResolver {

    private static final Set<String> FROZEN_STATES = Set.of("5", "6", "7", "8");
    private final PerfSheetMapper sheetMapper;

    public PerfExternalFactResolver(PerfSheetMapper sheetMapper) {
        this.sheetMapper = sheetMapper;
    }

    /** 正式 Provider 的统一入口：基线前实时取数，基线后读取冻结事实。 */
    public PerfResultExternalFacts resolveForRuntime(PerfCycle cycle, Scheme scheme, List<PerfSheet> sheets) {
        if (!hasExternalDefinitions(scheme)) {
            return PerfResultExternalFacts.empty();
        }
        if (FROZEN_STATES.contains(cycle.getCstate())) {
            if (StringUtils.isBlank(cycle.getResultextjson())) {
                throw new RuntimeException("周期已进入结果阶段，但外部引用事实快照缺失，无法重算");
            }
            return parse(cycle.getResultextjson());
        }
        return resolveFresh(cycle, scheme, sheets);
    }

    /** 评价收口基线调用：从已发布历史解析一份全新事实，随后由 R1b 冻结进 RESULTEXTJSON。 */
    public PerfResultExternalFacts resolveFresh(PerfCycle cycle, Scheme scheme, List<PerfSheet> sheets) {
        PerfResultExternalFacts facts = PerfResultExternalFacts.empty();
        Map<String, List<PerfResultExternalFacts.Instance>> queryCache = new HashMap<>();
        for (PerfSheet sheet : sheets == null ? List.<PerfSheet>of() : sheets) {
            if (sheet == null || !"1".equals(sheet.getState()) || StringUtils.isBlank(sheet.getObjkey())) {
                continue;
            }
            PerfResultExternalFacts.PersonFacts person = new PerfResultExternalFacts.PersonFacts();
            for (Scheme.RefLine line : scheme.getRefs() == null ? List.<Scheme.RefLine>of() : scheme.getRefs()) {
                String projectId = requireProjectId(line.getRefProjectId(), line.getProkey());
                List<PerfResultExternalFacts.Instance> instances = instances(cycle, projectId,
                        sheet.getObjkey(), false, queryCache);
                PerfResultExternalFacts.RefFact ref = new PerfResultExternalFacts.RefFact();
                ref.setGroupId(line.getGroupId());
                ref.setProkey(line.getProkey());
                ref.setInstaggr(line.getInstaggr());
                ref.setMissingPolicy(line.getMissingpolicy());
                ref.setInstances(instances);
                ref.setMissing(instances.isEmpty());
                ref.setAggregatedValue(InstAggrs.apply(line.getInstaggr(), scoresOf(instances)));
                person.getRefs().add(ref);
            }
            for (Scheme.ParamDef def : scheme.getParamDefs() == null ? List.<Scheme.ParamDef>of() : scheme.getParamDefs()) {
                String projectId = requireProjectId(def.getRefProjectId(), def.getKey());
                boolean history = projectId.equals(cycle.getProjectid());
                List<PerfResultExternalFacts.Instance> instances = instances(cycle, projectId,
                        sheet.getObjkey(), history, queryCache);
                PerfResultExternalFacts.ParamFact param = new PerfResultExternalFacts.ParamFact();
                param.setKey(def.getKey());
                param.setRefProjectId(projectId);
                param.setInstaggr(def.getInstaggr());
                param.setMissingPolicy(def.getMissingpolicy());
                param.setInstances(instances);
                param.setMissing(instances.isEmpty());
                param.setValue(InstAggrs.apply(def.getInstaggr(), scoresOf(instances)));
                person.getParams().add(param);
            }
            facts.getPersons().put(sheet.getObjkey(), person);
        }
        return facts;
    }

    public String toJson(PerfResultExternalFacts facts) {
        return JSON.toJSONString(facts);
    }

    public PerfResultExternalFacts parse(String json) {
        try {
            PerfResultExternalFacts facts = JSON.parseObject(json, PerfResultExternalFacts.class);
            if (facts == null || facts.getVersion() != 1 || facts.getPersons() == null) {
                throw new RuntimeException("外部引用事实快照版本或结构非法");
            }
            return facts;
        } catch (RuntimeException e) {
            throw new RuntimeException("外部引用事实快照（RESULTEXTJSON）解析失败", e);
        }
    }

    /** block 缺失明细；zero/skip 允许按既定策略继续。 */
    public List<String> blockedDetails(PerfResultExternalFacts facts) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, PerfResultExternalFacts.PersonFacts> entry : facts.getPersons().entrySet()) {
            for (PerfResultExternalFacts.RefFact ref : entry.getValue().getRefs()) {
                if (ref.isMissing() && "block".equals(ref.getMissingPolicy())) {
                    out.add(entry.getKey() + " / 引用组 " + ref.getProkey());
                }
            }
            for (PerfResultExternalFacts.ParamFact param : entry.getValue().getParams()) {
                if (param.isMissing() && "block".equals(param.getMissingPolicy())) {
                    out.add(entry.getKey() + " / 引用参数 " + param.getKey());
                }
            }
        }
        return out;
    }

    /** EXTHASH：Map 键排序、实例 List 保序，异序 Map 得到同一指纹。 */
    public String hash(PerfResultExternalFacts facts) {
        return PerfSha256Utils.sha256OfCanonical(facts);
    }

    private List<PerfResultExternalFacts.Instance> instances(
            PerfCycle cycle, String projectId, String objkey, boolean historyOnly,
            Map<String, List<PerfResultExternalFacts.Instance>> cache) {
        String cacheKey = (historyOnly ? "H|" : "W|") + projectId + "|" + objkey;
        return cache.computeIfAbsent(cacheKey, key -> {
            List<Map<String, Object>> rows = sheetMapper.listPublishedScores(projectId, cycle.getId(),
                    objkey, cycle.getBegindate(), cycle.getEnddate(), historyOnly);
            List<PerfResultExternalFacts.Instance> out = new ArrayList<>();
            for (Map<String, Object> row : rows == null ? List.<Map<String, Object>>of() : rows) {
                PerfResultExternalFacts.Instance instance = new PerfResultExternalFacts.Instance();
                instance.setCycleId(text(row.get("CYCLEID")));
                instance.setCycleName(text(row.get("CYCLENAME")));
                instance.setEndDate(text(row.get("ENDDATE")));
                instance.setPublishTime(text(row.get("PUBLISHTIME")));
                instance.setTotalScore(decimal(row.get("TOTALSCORE")));
                out.add(instance);
            }
            return List.copyOf(out);
        });
    }

    private static List<BigDecimal> scoresOf(List<PerfResultExternalFacts.Instance> instances) {
        return instances.stream().map(PerfResultExternalFacts.Instance::getTotalScore).toList();
    }

    private static boolean hasExternalDefinitions(Scheme scheme) {
        return scheme != null && ((scheme.getRefs() != null && !scheme.getRefs().isEmpty())
                || (scheme.getParamDefs() != null && !scheme.getParamDefs().isEmpty()));
    }

    private static String requireProjectId(String projectId, String key) {
        if (StringUtils.isBlank(projectId)) {
            throw new RuntimeException("周期快照中的引用「" + key + "」缺少被引项目 ID，请重建周期后再计算");
        }
        return projectId;
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        return new BigDecimal(String.valueOf(value));
    }
}
