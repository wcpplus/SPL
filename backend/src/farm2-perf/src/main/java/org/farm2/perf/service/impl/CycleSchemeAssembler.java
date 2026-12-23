package org.farm2.perf.service.impl;

import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 周期快照→引擎 Scheme 薄装配器（F3-1 M2，P4-详设 §20.8-1）。
 *
 * <p>与 {@link SchemeSnapshotLoader} 的分工：Loader 读活配置表（试算链路，方案保存后即变）；
 * 本装配器读周期冻结的 CONFJSON（运行期重算链路，启动后改方案不影响本场考核）。
 * ConfSnapshot 的 groups/units/gitems/refs/paramDefs 五段本就是 Scheme.* 类型，
 * fastjson2 反序列化即可，无需重写 Loader 的三百行字段映射；本类只做三件事：
 * 顶层项目段搬运、{@link Scheme#ensureIndexes()} 便捷索引填充、skippedUnitIds 物化。
 *
 * <p>当前格式为 v4。P4 历史数据解析不做版本分派；P5 评价收口及后续结果入口
 * 必须显式校验 version=4，旧周期重建，不提供结果阶段兼容层。
 *
 * @author farm2-perf
 */
@Component
public class CycleSchemeAssembler {

    private final ConfSnapshotParser confSnapshotParser;

    public CycleSchemeAssembler(ConfSnapshotParser confSnapshotParser) {
        this.confSnapshotParser = confSnapshotParser;
    }

    /**
     * 主入口：周期实体+废弃单元集 → 可算分 Scheme。
     *
     * @param cycle           运行期周期（CONFJSON 必须存在且可解析，否则 Parser 抛结构化异常）
     * @param skippedUnitIds  废弃单元 ID 集（etask TSTATE=3 ∪ resolve_fail FSTATE=3，允许空集）
     */
    public Scheme assemble(PerfCycle cycle, Set<String> skippedUnitIds) {
        return assemble(confSnapshotParser.parse(cycle), skippedUnitIds);
    }

    /**
     * 纯函数核心：快照 DTO → Scheme（单测直接构造 ConfSnapshot 驱动，不依赖 DAO）。
     */
    public Scheme assemble(ConfSnapshot snapshot, Set<String> skippedUnitIds) {
        if (snapshot == null) {
            throw new RuntimeException("周期结构快照为空，数据异常请联系管理员");
        }
        Scheme scheme = new Scheme();
        ConfSnapshot.Project project = snapshot.getProject();
        if (project != null) {
            scheme.setProjectId(project.getId());
            scheme.setProkey(project.getProkey());
            scheme.setNoGrade(project.isNoGrade());
            scheme.setGradeJson(project.getGradeJson());
        }
        scheme.setGroups(snapshot.getGroups());
        scheme.setUnits(snapshot.getUnits());
        scheme.setGitems(snapshot.getGitems());
        scheme.setRefs(snapshot.getRefs());
        scheme.setParamDefs(snapshot.getParamDefs());
        //反序列化后便捷索引 Map 为 null，必须显式建（TicketNormalizer 与引擎都依赖）
        scheme.ensureIndexes();
        //skipped 是纯运行期字段（@JSONField(serialize=false)，不进快照），在此物化
        Set<String> skipped = skippedUnitIds == null ? Set.of() : skippedUnitIds;
        if (scheme.getUnits() != null && !skipped.isEmpty()) {
            for (Scheme.Unit unit : scheme.getUnits()) {
                unit.setSkipped(skipped.contains(unit.getId()));
            }
        }
        return scheme;
    }
}
