package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import lombok.Builder;
import lombok.Data;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineOutput;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 结果完整性纯判定（P5-R3c 内核重构第一步；P5-R4a 下沉 DB 装配为第三装配口）。
 *
 * <p>不读库、不算分：调用方负责把每张考核表的「冻结期望」（是否应出分/是否要求等次/是否纯记录项目，
 * 来自 perf_sheet.RESULTJSON 快照或其冻结映射）与「实际输出」（落库快照或内存正式计算批次）装配成
 * {@link SheetOutcome}，本组件只做同一份判定并汇总中文错误。
 *
 * <p>三个装配口：①{@link #assertCompleteByCycle} 落库 DB 适配器（校准 complete/公示/发布三入口共用，
 * 期望与输出都取自落库 RESULTJSON，R4a 从 PerfCalibrationServiceImpl 下沉到本组件，只注 DAO 无服务依赖，
 * 避开构造器循环）；②申诉办结的内存全场闸 {@link #assertBatchComplete}（期望取冻结快照、输出取当次
 * 重算批次，R3c 功能笔接线）；③调用方自行装配 outcomes 后调 {@link #assertComplete}/{@link #collectErrors}。
 * 判定分支与原 PerfCalibrationServiceImpl.assertResultComplete 逐行等价，错误文案一字不改。
 *
 * <p>DAO 走字段注入而非构造器：本类的纯判定核心（assertComplete/collectError）保持无参可实例化，
 * 纯判定单测 {@code new PerfResultCompleteness()} 零改动；DB 装配测试用 ReflectionTestUtils 注入 mock DAO。
 */
@Component
public class PerfResultCompleteness {

    /**
     * R4a 第三装配口的落库读取依赖（只注 DAO，不注任何 Service，规避构造器循环）。
     * 字段注入：纯判定路径不触碰该依赖，保持无参构造可用。
     */
    @Autowired
    private PerfSheetDao sheetDao;

    /** 单张考核表的完整性判定输入。 */
    @Data
    @Builder
    public static class SheetOutcome {
        /** 考核对象名称，仅用于错误文案 */
        private String objname;
        /** false=连冻结结果快照都没有（原 RESULTJSON 为空分支） */
        private boolean snapshotPresent;
        /** 冻结期望：该对象是否应有正式结果（特殊处理/冻结离职为 false） */
        private boolean expectedResult;
        /** 冻结期望：本方案是否要求最终等次 */
        private boolean gradeRequired;
        /** 冻结期望：纯记录项目（无总分也合法） */
        private boolean pureRecordProject;
        /** 实际输出；落库快照或内存批次均可，允许为 null */
        private EngineOutput output;
    }

    /**
     * 申诉办结内存全场闸（R3c 功能笔接线，重构注释承诺的第二装配口）：
     * 冻结期望逐表取自 perf_sheet.RESULTJSON 落库快照，实际输出取自当次内存重算批次
     * （不是落库值——办结写库前就要拦住把联动人挤出等次的草稿）。任一表不过即抛异常，
     * 此时内核尚未写任何库，事务零写入回滚。
     */
    public void assertBatchComplete(List<PerfSheet> currentSheets, PerfFormalResultBatch batch) {
        List<SheetOutcome> outcomes = new ArrayList<>(currentSheets.size());
        for (PerfSheet sheet : currentSheets) {
            if (sheet.getResultjson() == null || sheet.getResultjson().isBlank()) {
                outcomes.add(SheetOutcome.builder()
                        .objname(sheet.getObjname()).snapshotPresent(false).build());
                continue;
            }
            PerfSheetResultSnapshot frozen = JSON.parseObject(
                    sheet.getResultjson(), PerfSheetResultSnapshot.class);
            RosterGradeContext.Member member =
                    PerfResultChangeKernel.targetMember(batch, sheet.getObjkey());
            outcomes.add(SheetOutcome.builder()
                    .objname(sheet.getObjname())
                    .snapshotPresent(true)
                    .expectedResult(frozen.isExpectedResult())
                    .gradeRequired(frozen.isGradeRequired())
                    .pureRecordProject(frozen.isPureRecordProject())
                    .output(member.getOutput())
                    .build());
        }
        assertComplete(outcomes);
    }

    /**
     * 全场完整性硬闸：任一表不满足即抛运行时异常整笔回滚；全部满足静默返回。
     */
    public void assertComplete(List<SheetOutcome> outcomes) {
        List<String> errors = collectErrors(outcomes);
        if (!errors.isEmpty()) {
            throw new RuntimeException("结果完整性检查未通过：" + String.join("；", errors));
        }
    }

    /**
     * 只收集逐人错误明细、不抛异常（R4a 发布闸第④道只读视图用：要逐人点名谁卡住，不能一抛了之）。
     * 返回空集合即全场完整。错误文案与 {@link #assertComplete} 同源（都走 collectError）。
     */
    public List<String> collectErrors(List<SheetOutcome> outcomes) {
        List<String> errors = new ArrayList<>();
        for (SheetOutcome outcome : outcomes) {
            collectError(outcome, errors);
        }
        return errors;
    }

    /**
     * R4a 第三装配口（落库 DB 适配器）：读周期内全量考核表，把每张表落库 RESULTJSON 里的
     * 「冻结期望 + 实际输出」装配成 {@link SheetOutcome}。分支与原
     * PerfCalibrationServiceImpl.assertResultComplete 逐行等价（含 RESULTJSON 空白的 snapshotPresent=false）。
     * 不做判定、不抛异常，供硬闸与只读视图复用同一份装配结果。
     */
    public List<SheetOutcome> loadCycleOutcomes(String cycleId) {
        List<PerfSheet> sheets = sheetDao.listByCycle(cycleId);
        List<SheetOutcome> outcomes = new ArrayList<>(sheets.size());
        for (PerfSheet sheet : sheets) {
            if (sheet.getResultjson() == null || sheet.getResultjson().isBlank()) {
                outcomes.add(SheetOutcome.builder()
                        .objname(sheet.getObjname()).snapshotPresent(false).build());
                continue;
            }
            PerfSheetResultSnapshot snapshot = JSON.parseObject(
                    sheet.getResultjson(), PerfSheetResultSnapshot.class);
            outcomes.add(SheetOutcome.builder()
                    .objname(sheet.getObjname())
                    .snapshotPresent(true)
                    .expectedResult(snapshot.isExpectedResult())
                    .gradeRequired(snapshot.isGradeRequired())
                    .pureRecordProject(snapshot.isPureRecordProject())
                    .output(snapshot.getOutput())
                    .build());
        }
        return outcomes;
    }

    /**
     * R4a 落库硬闸：校准 complete、开始公示、正式发布三入口共用。
     * 装配 + 判定一步到位，任一表不过即抛异常整笔回滚。
     */
    public void assertCompleteByCycle(String cycleId) {
        assertComplete(loadCycleOutcomes(cycleId));
    }

    /** 单表判定，错误追加进 errors，分支顺序与原 DB 版完全一致（含纯记录项目的穿透行为）。 */
    private static void collectError(SheetOutcome outcome, List<String> errors) {
        if (!outcome.isSnapshotPresent()) {
            errors.add(outcome.getObjname() + "：缺少冻结结果判定");
            return;
        }
        if (!outcome.isExpectedResult()) {
            return;
        }
        EngineOutput output = outcome.getOutput();
        if (output == null || !output.isComputable()) {
            if (!outcome.isPureRecordProject()) {
                errors.add(outcome.getObjname() + "："
                        + (output == null ? "无计算结果" : "暂不能出分 " + output.getPendingReason()));
                return;
            }
        }
        if (output != null && output.getTotalScore() == null && !outcome.isPureRecordProject()) {
            errors.add(outcome.getObjname() + "：缺少总分");
        }
        if (outcome.isGradeRequired()) {
            EngineOutput.GradeResult grade = output == null ? null : output.getGrade();
            if (grade == null || grade.isNotEntered() || grade.getFinalGrade() == null
                    || grade.getFinalGrade().isBlank()) {
                errors.add(outcome.getObjname() + "：未进入最终等次");
            }
        }
    }
}
