package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.dto.tdata.PerfTdataExtractDto;
import org.farm2.perf.dto.tdata.PerfTdataExtractResult;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * F7-S4 试算模拟取数：测试抽屉「从数据池取数」的不落库取数服务。
 *
 * <p>与生产运行期（开窗/刷新/重采）共用 {@link ExtractionValueCollector} 同一份取数口径，
 * 从活表（perf_eunit/perf_gitem/perf_indicator/perf_ivalue）轻量装配最小 Scheme，
 * 以试算指定的日期范围构造虚拟 cycle/sheet 调 collector，结果只回传不落库；
 * 人工确认后才随试算「存入测试数据」写 DATAJSON。
 *
 * <p>试算花名册无 orgid：注册行主体=机构时取不到上溯数据，按零行 block/defval 收口（UI 已标注）。
 *
 * @author farm2-perf
 */
@Service
public class PerfTdataExtractService {

    private static final String EXTRACT_EVALTYPE = "7";

    private final ExtractionValueCollector collector;
    private final PerfEunitDao eunitDao;
    private final PerfGitemDao gitemDao;
    private final PerfIndicatorDao indicatorDao;
    private final PerfIvalueDao ivalueDao;
    private final org.farm2.perf.dao.PerfDataRegisterDao registerDao;

    public PerfTdataExtractService(ExtractionValueCollector collector,
                                   PerfEunitDao eunitDao,
                                   PerfGitemDao gitemDao,
                                   PerfIndicatorDao indicatorDao,
                                   PerfIvalueDao ivalueDao,
                                   org.farm2.perf.dao.PerfDataRegisterDao registerDao) {
        this.collector = collector;
        this.eunitDao = eunitDao;
        this.gitemDao = gitemDao;
        this.indicatorDao = indicatorDao;
        this.ivalueDao = ivalueDao;
        this.registerDao = registerDao;
    }

    public PerfTdataExtractResult extract(PerfTdataExtractDto dto) {
        if (dto == null || isBlank(dto.getUnitId())) {
            throw new RuntimeException("数据提取单元 ID 不能为空");
        }
        if (isBlank(dto.getObjkey())) {
            throw new RuntimeException("缺少被评人（objkey），无法按主体取数");
        }
        if (isBlank(dto.getBeginDate()) || isBlank(dto.getEndDate())) {
            throw new RuntimeException("取数日期范围不能为空（yyyyMMdd）");
        }
        if (dto.getBeginDate().compareTo(dto.getEndDate()) > 0) {
            throw new RuntimeException("取数起始日期不能晚于截止日期");
        }
        PerfEunit unitEntity = eunitDao.findById(dto.getUnitId());
        if (unitEntity == null || "9".equals(unitEntity.getState())) {
            throw new RuntimeException("数据提取单元不存在或已删除：" + dto.getUnitId());
        }
        if (!EXTRACT_EVALTYPE.equals(unitEntity.getEvaltype())) {
            throw new RuntimeException("单元「" + unitEntity.getName() + "」不是数据提取类型，无法模拟取数");
        }
        PerfExtractConfig config = PerfEvalRefUtils.parseExtractQuietly(unitEntity.getEvalref());
        if (config == null) {
            throw new RuntimeException("数据提取单元的 EVALREF 配置无法解析，请先在设计器保存提取规则");
        }

        Scheme scheme = assembleScheme(unitEntity, config);

        //虚拟周期/考核表：周期边界=试算选定的日期范围；sheet 只给 objkey（无 orgid，机构主体按零行收口）
        PerfCycle cycle = new PerfCycle();
        cycle.setBegindate(dto.getBeginDate());
        cycle.setEnddate(dto.getEndDate());
        PerfSheet sheet = new PerfSheet();
        sheet.setObjkey(dto.getObjkey());

        Scheme.Unit schemeUnit = scheme.getUnits().get(0);
        ExtractionValueCollector.CollectedUnit collected = collector.collect(cycle, sheet, schemeUnit, scheme);

        PerfTdataExtractResult result = new PerfTdataExtractResult();
        result.setUnitId(unitEntity.getId());
        result.setSkipped(collected.skipped());
        result.setObjkey(dto.getObjkey());
        result.setBeginDate(dto.getBeginDate());
        result.setEndDate(dto.getEndDate());
        for (ExtractionValueCollector.GitemOutcome outcome : collected.outcomes()) {
            Scheme.Gitem gitem = outcome.gitem();
            PerfTdataExtractResult.Item item = new PerfTdataExtractResult.Item();
            item.setGitemId(gitem.getId());
            item.setIndkey(gitem.getIndkey());
            //诊断对 collected/blocked 都回填：取不到数时直接定位注册行/主体/池行数/零行策略
            for (String vk : config.valuesOf(gitem.getId()).keySet()) {
                item.getDiagnostics().put(vk,
                        buildDiag(config, gitem, vk, dto.getObjkey(),
                                outcome instanceof ExtractionValueCollector.Collected ok
                                        ? (ok.slots().get(vk) == null ? 0
                                        : ok.slots().get(vk).srcIds() == null ? 0
                                        : ok.slots().get(vk).srcIds().size()) : 0));
            }
            if (outcome instanceof ExtractionValueCollector.Collected ok) {
                item.setState("collected");
                ok.slots().forEach((vk, sv) -> {
                    PerfTdataExtractResult.Slot slot = new PerfTdataExtractResult.Slot();
                    slot.setValue(sv.value());
                    slot.setSrcCount(sv.srcIds() == null ? 0 : sv.srcIds().size());
                    slot.setDefaultValue(sv.srcIds() == null || sv.srcIds().isEmpty());
                    item.getSlots().put(vk, slot);
                });
            } else {
                item.setState("blocked");
            }
            result.getItems().add(item);
        }
        return result;
    }

    /** 组装单槽取数诊断：注册行/主体人话与实际查询键/聚合/零行策略/实际池行数 */
    private PerfTdataExtractResult.SlotDiag buildDiag(PerfExtractConfig config, Scheme.Gitem gitem,
                                                      String valuekey, String objkey, int poolRowCount) {
        PerfExtractConfig.ValueConf vc = config.valuesOf(gitem.getId()).get(valuekey);
        PerfTdataExtractResult.SlotDiag diag = new PerfTdataExtractResult.SlotDiag();
        List<org.farm2.perf.domain.PerfDataRegister> regs =
                registerDao.listEnabledByIndAndValue(gitem.getIndid(), valuekey);
        for (org.farm2.perf.domain.PerfDataRegister reg : regs) {
            diag.getRegNames().add(reg.getRegname());
            diag.getRegKeys().add(reg.getRegkey());
            diag.getSubjectTypes().add(subjectLabel(reg.getSubjecttype()));
            diag.getSubjectKeys().add(subjectKey(reg.getSubjecttype(), objkey));
        }
        if (vc != null) {
            diag.setAggr(vc.aggr());
            diag.setMissing(vc.missing() == null ? null : vc.missing().getCode());
        }
        diag.setPoolRowCount(poolRowCount);
        return diag;
    }

    /** 实际查询主体键：人=被评人登录名；公司=哨兵 NONE；机构在试算花名册无 orgid，给可读提示 */
    private String subjectKey(String subjectType, String objkey) {
        if (org.farm2.perf.constant.PerfDataSubjectEnum.PERSON.getCode().equals(subjectType)) {
            return objkey;
        }
        if (org.farm2.perf.constant.PerfDataSubjectEnum.COMPANY.getCode().equals(subjectType)) {
            return org.farm2.perf.constant.PerfDataConstants.COMPANY_SUBJECTKEY;
        }
        if (org.farm2.perf.constant.PerfDataSubjectEnum.ORG.getCode().equals(subjectType)) {
            return "试算花名册无机构 ID（按缺采收口）";
        }
        return objkey;
    }

    private String subjectLabel(String code) {
        try {
            return org.farm2.perf.constant.PerfDataSubjectEnum.of(code).getLabel();
        } catch (RuntimeException e) {
            return code;
        }
    }

    /** 从活表装配 collector 需要的最小 Scheme（只填取数/折叠路径读取的字段） */
    private Scheme assembleScheme(PerfEunit unitEntity, PerfExtractConfig config) {
        Scheme scheme = new Scheme();
        Scheme.Unit su = new Scheme.Unit();
        su.setId(unitEntity.getId());
        su.setGroupId(unitEntity.getGroupid());
        su.setEvaltype(unitEntity.getEvaltype());
        su.setEvalref(unitEntity.getEvalref());
        su.setFailsafe(unitEntity.getFailsafe());
        scheme.setUnits(List.of(su));

        List<Scheme.Gitem> gitems = new ArrayList<>();
        for (String gitemId : config.gitemIds()) {
            PerfGitem gi = gitemDao.findById(gitemId);
            if (gi == null) {
                continue;//与 collector 快照缺失挂接防御同口径：跳过
            }
            Scheme.Gitem sg = new Scheme.Gitem();
            sg.setId(gi.getId());
            sg.setGroupId(gi.getGroupid());
            sg.setIndid(gi.getIndid());
            PerfIndicator indicator = indicatorDao.findById(gi.getIndid());
            if (indicator != null) {
                sg.setIndkey(indicator.getIndkey());
            }
            List<Scheme.ValueDef> valueDefs = new ArrayList<>();
            for (PerfIvalue iv : ivalueDao.findByIndid(gi.getIndid())) {
                Scheme.ValueDef vd = new Scheme.ValueDef();
                vd.setValuekey(iv.getValuekey());
                vd.setName(iv.getName());
                vd.setValuetype(iv.getValuetype());
                vd.setAssist("1".equals(iv.getIsassist()));
                valueDefs.add(vd);
            }
            sg.setValues(valueDefs);
            gitems.add(sg);
        }
        scheme.setGitems(gitems);
        scheme.setGroups(List.of());
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
