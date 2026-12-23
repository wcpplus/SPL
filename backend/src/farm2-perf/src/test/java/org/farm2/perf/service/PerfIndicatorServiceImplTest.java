package org.farm2.perf.service;

import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfItypeDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfItype;
import org.farm2.perf.domain.PerfItypeRel;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.PerfIndicatorDto;
import org.farm2.perf.dto.PerfIndicatorRefDto;
import org.farm2.perf.dto.PerfIvalueDto;
import org.farm2.perf.dto.PerfOptionItem;
import org.farm2.perf.service.PerfIndicatorServiceInter;
import org.farm2.perf.service.impl.PerfIndicatorServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfIndicatorServiceImpl 规则分支测试（Mockito，无需 DB）：
 * INDKEY 校验/占用、编辑白名单与 INDKEY 锁定、目标存在性、rel 重写、删除级联、详情回填、
 * 指标值重写（R23 平权：VALUEKEY/类型/扩展属性/选项清单）、得分四态与公式坐标。
 * （新建/编辑成功写库路径走 FarmUserContextLoader 登录上下文，由手工走查验证）
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfIndicatorServiceImplTest {

    @Mock
    private PerfIndicatorDao perfIndicatorDao;
    @Mock
    private PerfItypeDao perfItypeDao;
    @Mock
    private PerfTargetDao perfTargetDao;
    @Mock
    private PerfIvalueDao perfIvalueDao;
    @Mock
    private org.farm2.perf.dao.PerfGitemDao perfGitemDao;

    @InjectMocks
    private PerfIndicatorServiceImpl service;

    private PerfIndicator exist() {
        PerfIndicator e = new PerfIndicator();
        e.setId("ind1");
        e.setIndkey("sales_amount");
        e.setName("销售额");
        e.setState("1");
        e.setTargetid("NONE");
        return e;
    }

    private PerfIndicatorDto dto() {
        PerfIndicatorDto d = new PerfIndicatorDto();
        d.setIndkey("sales_amount");
        d.setName("销售额");
        //默认：单数字值 value + 空公式=录入即得分（最常见形态，供不关注值的用例复用）
        d.setValues(List.of(numberValue("value", "本期值")));
        return d;
    }

    private PerfIvalueDto numberValue(String key, String name) {
        PerfIvalueDto v = new PerfIvalueDto();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("3");
        v.setIsrequired("0");
        return v;
    }

    private PerfIvalueDto textValue(String key, String name, String type) {
        PerfIvalueDto v = new PerfIvalueDto();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype(type);
        v.setIsrequired("0");
        return v;
    }

    private PerfOptionItem option(String label, String value, Integer score) {
        PerfOptionItem o = new PerfOptionItem();
        o.setLabel(label);
        o.setValue(value);
        o.setScore(score == null ? null : new BigDecimal(score));
        return o;
    }

    private PerfIvalueDto optionValue(String key, String name) {
        PerfIvalueDto v = new PerfIvalueDto();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("11");
        v.setOptions(List.of(
                option("优", "opt_aaaaaaaa", 100),
                option("差", "opt_bbbbbbbb", 0)));
        v.setIsrequired("0");
        return v;
    }

    /*------------ INDKEY ------------*/

    @Test
    void insertRejectsInvalidIndkey() {
        PerfIndicatorDto d = dto();
        d.setIndkey("1bad");
        assertThrows(RuntimeException.class, () -> service.insertPerfIndicator(d));
        verify(perfIndicatorDao, never()).insert(any());
    }

    @Test
    void insertRejectsUppercaseIndkey() {
        //R27：公式世界标识符统一小写，INDKEY 不再接受大写
        PerfIndicatorDto d = dto();
        d.setIndkey("Sales_Amount");
        assertThrows(RuntimeException.class, () -> service.insertPerfIndicator(d));
        verify(perfIndicatorDao, never()).insert(any());
    }

    @Test
    void insertRejectsReservedWord() {
        PerfIndicatorDto d = dto();
        d.setIndkey("total");
        assertThrows(RuntimeException.class, () -> service.insertPerfIndicator(d));
        verify(perfIndicatorDao, never()).insert(any());
    }

    @Test
    void insertRejectsDuplicatedIndkey() {
        when(perfIndicatorDao.findByIndkey("sales_amount")).thenReturn(exist());
        assertThrows(RuntimeException.class, () -> service.insertPerfIndicator(dto()));
        verify(perfIndicatorDao, never()).insert(any());
    }

    @Test
    void editLocksIndkey() {
        PerfIndicator e = exist();
        when(perfIndicatorDao.findById("ind1")).thenReturn(e);
        PerfIndicatorDto d = dto();
        d.setIndkey("hacked_key");//编辑白名单不含 INDKEY，必须无效
        service.editPerfIndicator("ind1", d);
        assertEquals("sales_amount", e.getIndkey());
    }

    /*------------ 目标/分类 ------------*/

    @Test
    void editRejectsNonexistentTarget() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        when(perfTargetDao.findById("t9")).thenReturn(null);
        PerfIndicatorDto d = dto();
        d.setTargetid("t9");
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editRejectsDisabledTarget() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfTarget disabled = new PerfTarget();
        disabled.setId("tOff");
        disabled.setState("0");
        when(perfTargetDao.findById("tOff")).thenReturn(disabled);
        PerfIndicatorDto d = dto();
        d.setTargetid("tOff");
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editRewritesTypeRel() {
        PerfIndicator e = exist();
        when(perfIndicatorDao.findById("ind1")).thenReturn(e);
        PerfItype type = new PerfItype();
        type.setId("ty1");
        type.setState("1");
        when(perfItypeDao.findById("ty1")).thenReturn(type);
        PerfIndicatorDto d = dto();
        d.setTypeIds(List.of("ty1", "ty1"));//重复去重
        service.editPerfIndicator("ind1", d);
        verify(perfIndicatorDao).deleteRel("ind1");
        verify(perfIndicatorDao, org.mockito.Mockito.times(1)).insertRel(any());
    }

    @Test
    void editRejectsUnknownType() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        when(perfItypeDao.findById("tyX")).thenReturn(null);
        PerfIndicatorDto d = dto();
        d.setTypeIds(List.of("tyX"));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    /*------------ 解绑 ------------*/

    @Test
    void unbindTargetUsesSingleColumnUpdate() {
        PerfIndicator e = exist();
        e.setTargetid("t8");
        when(perfIndicatorDao.findById("ind1")).thenReturn(e);
        service.unbindTarget("ind1");
        //专用单条 UPDATE，不动内存实体、不走全字段 update
        verify(perfIndicatorDao).unbindTarget(org.mockito.ArgumentMatchers.eq("ind1"),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.nullable(String.class));
        verify(perfIndicatorDao, never()).update(any());
    }

    @Test
    void unbindTargetIsIdempotentWhenAlreadyNone() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        service.unbindTarget("ind1");//exist() 默认 targetid=NONE
        verify(perfIndicatorDao, never()).unbindTarget(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.nullable(String.class));
    }

    @Test
    void unbindTargetMissingThrows() {
        when(perfIndicatorDao.findById("x")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.unbindTarget("x"));
    }

    @Test
    void unbindTargetDeletedThrows() {
        PerfIndicator e = exist();
        e.setState("9");
        when(perfIndicatorDao.findById("ind1")).thenReturn(e);
        assertThrows(RuntimeException.class, () -> service.unbindTarget("ind1"));
        verify(perfIndicatorDao, never()).unbindTarget(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.nullable(String.class));
    }

    /*------------ 删除/详情 ------------*/

    @Test
    void deleteCascadesRelValuesAndIndicator() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        service.delPerfIndicator("ind1");
        verify(perfIndicatorDao).deleteRel("ind1");
        verify(perfIvalueDao).deleteByIndid("ind1");
        verify(perfIndicatorDao).deleteById("ind1");
    }

    @Test
    void deleteMissingThrows() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.delPerfIndicator("ind1"));
    }

    @Test
    void deleteRejectedWhenAttachedByGitem() {
        //F4（P1 TODO 落地）：被考核项目挂接引用时拒绝删除，提示挂接数
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        when(perfGitemDao.countByIndid("ind1")).thenReturn(2);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.delPerfIndicator("ind1"));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("2"),
                "提示应带出挂接数，实际:" + ex.getMessage());
        verify(perfIndicatorDao, never()).deleteById(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void nextAutoIndkeyIncrements() {
        //F4（P2-20）：i### 库级 max+1；无现存自动码从 i001 起
        when(perfIndicatorDao.findMaxAutoIndkeyNum()).thenReturn(null);
        org.junit.jupiter.api.Assertions.assertEquals("i001", service.nextAutoIndkey());
        when(perfIndicatorDao.findMaxAutoIndkeyNum()).thenReturn(17L);
        org.junit.jupiter.api.Assertions.assertEquals("i018", service.nextAutoIndkey());
    }

    @Test
    void detailReturnsTypeIdsAndValues() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        when(perfIndicatorDao.findRelTypeids("ind1")).thenReturn(List.of("ty1"));
        PerfIvalue v = new PerfIvalue();
        v.setValuekey("level");
        v.setName("满意度档");
        v.setValuetype("11");
        v.setOptions("[{\"label\":\"优\",\"value\":\"opt_aaaaaaaa\",\"score\":100}]");
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(List.of(v));
        PerfIndicatorDto detail = service.getDetail("ind1");
        assertEquals(List.of("ty1"), detail.getTypeIds());
        assertEquals(1, detail.getValues().size());
        assertEquals("level", detail.getValues().get(0).getValuekey());
        assertEquals("优", detail.getValues().get(0).getOptions().get(0).getLabel());
        assertEquals(new BigDecimal("100"), detail.getValues().get(0).getOptions().get(0).getScore());
    }

    /*------------ 指标值重写（R23） ------------*/

    @Test
    void editRewritesValuesWithSortcode() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v1 = numberValue("qty", "数量值");
        v1.setUnit("个");
        PerfIvalueDto v2 = textValue("evidence", "证据", "7");
        v2.setExnames("pdf,doc");
        d.setValues(List.of(v1, v2));
        service.editPerfIndicator("ind1", d);
        verify(perfIvalueDao).deleteByIndid("ind1");
        ArgumentCaptor<PerfIvalue> captor = ArgumentCaptor.forClass(PerfIvalue.class);
        verify(perfIvalueDao, org.mockito.Mockito.times(2)).insert(captor.capture());
        List<PerfIvalue> inserted = captor.getAllValues();
        assertEquals("qty", inserted.get(0).getValuekey());
        assertEquals(1, inserted.get(0).getSortcode());
        assertEquals("个", inserted.get(0).getUnit());
        assertEquals(2, inserted.get(1).getSortcode());
        //附件型扩展名白名单归一保留（去点、小写）
        assertEquals("pdf,doc", inserted.get(1).getExnames());
    }

    @Test
    void editNormalizesInputTip() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v1 = numberValue("qty", "数量值");
        v1.setInputtip("  按回款口径填写  ");
        PerfIvalueDto v2 = textValue("evidence", "证据", "7");//附件型也可带提示（全类型通用）
        v2.setInputtip("   ");
        d.setValues(List.of(v1, v2));
        service.editPerfIndicator("ind1", d);
        ArgumentCaptor<PerfIvalue> captor = ArgumentCaptor.forClass(PerfIvalue.class);
        verify(perfIvalueDao, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertEquals("按回款口径填写", captor.getAllValues().get(0).getInputtip());
        assertEquals(null, captor.getAllValues().get(1).getInputtip());//纯空白归一 null
    }

    @Test
    void editNonFileTypeClearsExnames() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = numberValue("value", "本期值");
        v.setExnames("pdf");//数字型不该携带扩展名白名单，强制丢弃
        d.setValues(List.of(v));
        service.editPerfIndicator("ind1", d);
        ArgumentCaptor<PerfIvalue> captor = ArgumentCaptor.forClass(PerfIvalue.class);
        verify(perfIvalueDao).insert(captor.capture());
        assertEquals(null, captor.getValue().getExnames());
    }

    @Test
    void editRejectsEmptyValues() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(null);
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
        verify(perfIvalueDao).deleteByIndid("ind1");
        verify(perfIvalueDao, never()).insert(any());
    }

    @Test
    void editRejectsDuplicatedValueKey() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(List.of(numberValue("hours", "工时"), numberValue("hours", "工时2")));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
        verify(perfIvalueDao, org.mockito.Mockito.times(1)).insert(any());
    }

    @Test
    void editRejectsUppercaseValueKey() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(List.of(numberValue("Hours", "工时")));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editRejectsReservedValueKey() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(List.of(numberValue("grp", "工时")));//坐标轴词
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editRejectsBlankValueName() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = numberValue("hours", "  ");
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editRejectsIllegalValueType() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(List.of(textValue("hours", "工时", "9")));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editNumberRangeMinGreaterThanMax() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = numberValue("value", "本期值");
        v.setMinval(new BigDecimal("100"));
        v.setMaxval(new BigDecimal("50"));
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editNumberScaleDefaultsToTwo() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(List.of(numberValue("value", "本期值")));//不传 scale
        service.editPerfIndicator("ind1", d);
        ArgumentCaptor<PerfIvalue> captor = ArgumentCaptor.forClass(PerfIvalue.class);
        verify(perfIvalueDao).insert(captor.capture());
        assertEquals(2, captor.getValue().getScale());
    }

    @Test
    void editNumberIntegerScaleZeroAcceptedWithIntegerBounds() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = numberValue("value", "招聘人数");
        v.setScale(0);
        v.setMinval(new BigDecimal("0"));
        v.setMaxval(new BigDecimal("100"));
        d.setValues(List.of(v));
        service.editPerfIndicator("ind1", d);
        ArgumentCaptor<PerfIvalue> captor = ArgumentCaptor.forClass(PerfIvalue.class);
        verify(perfIvalueDao).insert(captor.capture());
        assertEquals(0, captor.getValue().getScale());
    }

    @Test
    void editNumberScaleOutOfRangeRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = numberValue("value", "本期值");
        v.setScale(7);//允许 0~6
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
        verify(perfIvalueDao, never()).insert(any());
    }

    @Test
    void editNumberBoundExceedsScaleRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v0 = numberValue("headcount", "人数");
        v0.setScale(0);//整数型区间不能写小数
        v0.setMaxval(new BigDecimal("99.5"));
        d.setValues(List.of(v0));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));

        PerfIndicatorDto d2 = dto();
        PerfIvalueDto v2 = numberValue("rate", "率");
        v2.setScale(2);//2 位小数区间不能写 3 位
        v2.setMaxval(new BigDecimal("99.999"));
        d2.setValues(List.of(v2));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d2));
    }

    @Test
    void editOptionTypeRequiresTwoOptions() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = optionValue("level", "评级");
        v.setOptions(List.of(option("优", "opt_aaaaaaaa", 100)));//只有 1 项
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editOptionDuplicatedLabelRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = optionValue("level", "评级");
        v.setOptions(List.of(
                option("优", "opt_aaaaaaaa", 100),
                option("优", "opt_bbbbbbbb", 80)));
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editOptionIllegalValueFormatRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = optionValue("level", "评级");
        v.setOptions(List.of(
                option("优", "you", 100),
                option("差", "opt_bbbbbbbb", 0)));
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editOptionDuplicatedValueRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = optionValue("level", "评级");
        //label 不同但 opt 短码相同（同值内唯一，P2 档分映射按此锚定）
        v.setOptions(List.of(
                option("优", "opt_aaaaaaaa", 100),
                option("良", "opt_aaaaaaaa", 80)));
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editOptionScoreTooManyDecimalsRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = optionValue("level", "评级");
        PerfOptionItem bad = new PerfOptionItem();
        bad.setLabel("优");
        bad.setValue("opt_aaaaaaaa");
        bad.setScore(new BigDecimal("99.12345"));//档分小数位≤2（2026-10-25 由4收紧），与 SCALE 无关
        v.setOptions(List.of(bad, option("差", "opt_bbbbbbbb", 0)));
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editOptionScoreThreeDecimalsRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = optionValue("level", "评级");
        PerfOptionItem bad = new PerfOptionItem();
        bad.setLabel("优");
        bad.setValue("opt_aaaaaaaa");
        bad.setScore(new BigDecimal("99.123"));//3 位小数：新口径≤2 必须拒绝
        v.setOptions(List.of(bad, option("差", "opt_bbbbbbbb", 0)));
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void editTextValidLenMustBePositive() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto v = textValue("note", "说明", "1");
        v.setValidlen(0);
        d.setValues(List.of(v));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    /*------------ 得分四态 + 公式坐标 ------------*/

    @Test
    void singleNumberWithoutFormulaIsAccepted() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        //dto() 默认：恰 1 个数字值 + 空公式=录入即得分
        service.editPerfIndicator("ind1", dto());
        verify(perfIvalueDao, org.mockito.Mockito.times(1)).insert(any());
    }

    @Test
    void singleOptionWithoutFormulaIsAccepted() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        //空公式+恰 1 个选项值=选档默认分即得分（四态之二）
        PerfIndicatorDto d = dto();
        d.setValues(List.of(optionValue("level", "评级")));
        service.editPerfIndicator("ind1", d);
        verify(perfIvalueDao, org.mockito.Mockito.times(1)).insert(any());
    }

    @Test
    void multipleScorableValuesWithoutFormulaRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(List.of(numberValue("qty", "数量分"), numberValue("quality", "质量分")));
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void assistValueNotCountedAsScorable() {
        //R27：1 计分值 + 1 佐证值（数字）+ 空公式 → 合法（单值直取计分值，佐证仅留痕）
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto assist = numberValue("aux", "佐证值");
        assist.setIsassist("1");
        d.setValues(List.of(numberValue("value", "本期值"), assist));
        service.editPerfIndicator("ind1", d);
        verify(perfIvalueDao, org.mockito.Mockito.times(2)).insert(any());
    }

    @Test
    void formulaReferencingAssistValueRejected() {
        //R27：佐证值不参与得分，公式引用即拒
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto assist = numberValue("aux", "佐证值");
        assist.setIsassist("1");
        d.setValues(List.of(numberValue("value", "本期值"), assist));
        d.setScoreformula("{grp.unit.item.sales_amount.value} + {grp.unit.item.sales_amount.aux}");
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void assistOnNonScorableTypeNormalizedToZero() {
        //R27：文本型标佐证无意义 → 归一 0 落库
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        PerfIvalueDto note = textValue("note", "说明", "2");
        note.setIsassist("1");
        d.setValues(List.of(numberValue("value", "本期值"), note));
        service.editPerfIndicator("ind1", d);
        org.mockito.ArgumentCaptor<PerfIvalue> cap =
                org.mockito.ArgumentCaptor.forClass(PerfIvalue.class);
        verify(perfIvalueDao, org.mockito.Mockito.times(2)).insert(cap.capture());
        assertTrue(cap.getAllValues().stream().filter(v -> "note".equals(v.getValuekey()))
                .allMatch(v -> "0".equals(v.getIsassist())), "他型佐证标记应归一为 0");
    }

    @Test
    void formulaWithoutScorableValueRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(List.of(textValue("note", "说明", "2")));
        d.setScoreformula("{grp.unit.item.sales_amount.note}");
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void formulaSelfRefUnknownValueKeyRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setScoreformula("MIN({grp.unit.item.sales_amount.missing}, 100)");
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void formulaBareGrpPropertyChainRejectedAtSave() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setScoreformula("{grp.unit.item.sales_amount.value} + grp.unit.item.sales_amount.value");
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.editPerfIndicator("ind1", d));
        assertTrue(ex.getMessage().contains("花括号外"), "实际=" + ex.getMessage());
    }

    @Test
    void formulaOldFourSegmentRefRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        //旧坐标 {grp.unit.item.TARGETVAL} 只有四短段，R23 起拒绝
        d.setScoreformula("{grp.unit.item.TARGETVAL} * 0.8");
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void formulaAttrOnNonNumberValueRejected() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(List.of(numberValue("value", "本期值"), textValue("note", "说明", "2")));
        d.setScoreformula("{grp.unit.item.sales_amount.note.targetval}");
        assertThrows(RuntimeException.class, () -> service.editPerfIndicator("ind1", d));
    }

    @Test
    void formulaDirectTextValueRejectedWithReadableReason() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setValues(List.of(numberValue("value", "本期值"), textValue("note", "重点工作内容", "1")));
        d.setScoreformula("{grp.unit.item.sales_amount.value} + {grp.unit.item.sales_amount.note}");
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.editPerfIndicator("ind1", d));
        assertTrue(ex.getMessage().contains("重点工作内容")
                && ex.getMessage().contains("非数值型"), "实际=" + ex.getMessage());
    }

    @Test
    void formulaCrossIndicatorRefAllowed() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        //第四段为他指标 INDKEY：跨指标引用存在性留 P3 引擎期校验，本批放行
        d.setScoreformula("{grp.unit.item.other_ind.value} + {grp.unit.item.sales_amount.value}");
        service.editPerfIndicator("ind1", d);
        verify(perfIvalueDao, org.mockito.Mockito.times(1)).insert(any());
    }

    @Test
    void formulaSelfValueWithTargetvalAccepted() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        PerfIndicatorDto d = dto();
        d.setScoreformula("MIN({grp.unit.item.sales_amount.value} / "
                + "{grp.unit.item.sales_amount.value.targetval} * 100, 100)");
        service.editPerfIndicator("ind1", d);
        verify(perfIvalueDao, org.mockito.Mockito.times(1)).insert(any());
    }

    /*------------ 批量设置分类 ------------*/

    private PerfItype enabledType(String id) {
        PerfItype t = new PerfItype();
        t.setId(id);
        t.setState("1");
        return t;
    }

    @Test
    void batchAppendMergesExistingTypes() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        when(perfItypeDao.findById("ty1")).thenReturn(enabledType("ty1"));
        when(perfItypeDao.findById("ty2")).thenReturn(enabledType("ty2"));
        when(perfIndicatorDao.findRelTypeids("ind1")).thenReturn(List.of("ty1"));

        service.batchUpdateTypes(List.of("ind1"), List.of("ty1", "ty2"),
                PerfIndicatorServiceInter.BATCH_MODE_APPEND);

        //追加走整体重写：删旧后合并集合 [ty1,ty2] 全部重插
        verify(perfIndicatorDao).deleteRel("ind1");
        ArgumentCaptor<PerfItypeRel> captor = ArgumentCaptor.forClass(PerfItypeRel.class);
        verify(perfIndicatorDao, org.mockito.Mockito.times(2)).insertRel(captor.capture());
        List<String> inserted = captor.getAllValues().stream().map(PerfItypeRel::getTypeid).toList();
        assertEquals(List.of("ty1", "ty2"), inserted);
    }

    @Test
    void batchAppendNoopSkipsRewrite() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        when(perfItypeDao.findById("ty1")).thenReturn(enabledType("ty1"));
        when(perfIndicatorDao.findRelTypeids("ind1")).thenReturn(List.of("ty1"));

        service.batchUpdateTypes(List.of("ind1"), List.of("ty1"),
                PerfIndicatorServiceInter.BATCH_MODE_APPEND);

        //所选分类已全部在现有归属中：无新增，不触发删旧插新
        verify(perfIndicatorDao, never()).deleteRel(anyString());
        verify(perfIndicatorDao, never()).insertRel(any());
    }

    @Test
    void batchAppendRejectsEmptyTypes() {
        assertThrows(RuntimeException.class, () -> service.batchUpdateTypes(
                List.of("ind1"), List.of(), PerfIndicatorServiceInter.BATCH_MODE_APPEND));
        //参数校验先于查库，不产生任何读写
        verify(perfIndicatorDao, never()).findById(anyString());
        verify(perfIndicatorDao, never()).deleteRel(anyString());
    }

    @Test
    void batchReplaceRewritesAllTypes() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        when(perfItypeDao.findById("ty2")).thenReturn(enabledType("ty2"));
        when(perfIndicatorDao.findRelTypeids("ind1")).thenReturn(List.of("ty1"));

        service.batchUpdateTypes(List.of("ind1"), List.of("ty2"),
                PerfIndicatorServiceInter.BATCH_MODE_REPLACE);

        verify(perfIndicatorDao).deleteRel("ind1");
        ArgumentCaptor<PerfItypeRel> captor = ArgumentCaptor.forClass(PerfItypeRel.class);
        verify(perfIndicatorDao, org.mockito.Mockito.times(1)).insertRel(captor.capture());
        assertEquals("ty2", captor.getValue().getTypeid());
    }

    @Test
    void batchReplaceEmptyClearsAllTypes() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        when(perfIndicatorDao.findRelTypeids("ind1")).thenReturn(List.of("ty1"));

        //替换模式空分类=清空全部归属（rewriteTypeRel 仅物理删旧）
        service.batchUpdateTypes(List.of("ind1"), List.of(),
                PerfIndicatorServiceInter.BATCH_MODE_REPLACE);

        verify(perfIndicatorDao).deleteRel("ind1");
        verify(perfIndicatorDao, never()).insertRel(any());
    }

    @Test
    void batchRejectsUnknownMode() {
        assertThrows(RuntimeException.class, () -> service.batchUpdateTypes(
                List.of("ind1"), List.of("ty1"), "X"));
        verify(perfIndicatorDao, never()).deleteRel(anyString());
    }

    @Test
    void batchRejectsEmptySelection() {
        assertThrows(RuntimeException.class, () -> service.batchUpdateTypes(
                List.of(), List.of("ty1"), PerfIndicatorServiceInter.BATCH_MODE_APPEND));
        verify(perfIndicatorDao, never()).deleteRel(anyString());
    }

    @Test
    void batchRejectsUnknownTypeBeforeAnyWrite() {
        when(perfItypeDao.findById("tyX")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.batchUpdateTypes(
                List.of("ind1"), List.of("tyX"), PerfIndicatorServiceInter.BATCH_MODE_APPEND));
        verify(perfIndicatorDao, never()).deleteRel(anyString());
    }

    @Test
    void batchRejectsMissingIndicatorBeforeAnyWrite() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(null);
        when(perfItypeDao.findById("ty1")).thenReturn(enabledType("ty1"));
        assertThrows(RuntimeException.class, () -> service.batchUpdateTypes(
                List.of("ind1"), List.of("ty1"), PerfIndicatorServiceInter.BATCH_MODE_APPEND));
        verify(perfIndicatorDao, never()).deleteRel(anyString());
    }

    @Test
    void batchDedupesIndicatorIds() {
        when(perfIndicatorDao.findById("ind1")).thenReturn(exist());
        when(perfItypeDao.findById("ty1")).thenReturn(enabledType("ty1"));
        when(perfIndicatorDao.findRelTypeids("ind1")).thenReturn(List.of());

        service.batchUpdateTypes(List.of("ind1", "ind1"), List.of("ty1"),
                PerfIndicatorServiceInter.BATCH_MODE_APPEND);

        //ids 去重：同一指标只处理一次
        verify(perfIndicatorDao, org.mockito.Mockito.times(1)).findRelTypeids("ind1");
        verify(perfIndicatorDao, org.mockito.Mockito.times(1)).deleteRel("ind1");
    }

    @Test
    void listRefProjectsGroupsRowsByProjectAndKeepsOrder() {
        //Mapper 扁平行（方案×评价组粒度）：P1 挂两组、P2 挂一组，顺序即 SQL 排序
        when(perfGitemDao.findRefProjectRows("ind1")).thenReturn(List.of(
                refRow("p1", "方案甲", "pk1", "1", "g1", "环评组", "2"),
                refRow("p1", "方案甲", "pk1", "1", "g2", "共评组", "4"),
                refRow("p2", "方案乙", "pk2", "0", "g3", "环评组B", "2")));

        List<PerfIndicatorRefDto> list = service.listRefProjects("ind1");

        assertEquals(2, list.size());
        PerfIndicatorRefDto first = list.get(0);
        assertEquals("p1", first.getProjectid());
        assertEquals("方案甲", first.getProjectname());
        assertEquals("pk1", first.getProkey());
        assertEquals("1", first.getPubstate());
        //挂接处数=组明细条数（同组同指标 uk 唯一）
        assertEquals(2, first.getGitemcount());
        assertEquals(2, first.getGroups().size());
        assertEquals("g1", first.getGroups().get(0).getGroupid());
        assertEquals("环评组", first.getGroups().get(0).getGroupname());
        assertEquals("2", first.getGroups().get(0).getGrouptype());
        assertEquals("g2", first.getGroups().get(1).getGroupid());
        PerfIndicatorRefDto second = list.get(1);
        assertEquals("p2", second.getProjectid());
        assertEquals(1, second.getGitemcount());
        assertEquals("0", second.getPubstate());
    }

    @Test
    void listRefProjectsReturnsEmptyWhenNoReference() {
        when(perfGitemDao.findRefProjectRows("indX")).thenReturn(List.of());
        assertTrue(service.listRefProjects("indX").isEmpty());
    }

    @Test
    void listRefProjectsFallsBackWhenGroupNameMissing() {
        //组已删的理论兜底：LEFT JOIN 落空给中文占位，不抛 NPE
        when(perfGitemDao.findRefProjectRows("ind1")).thenReturn(List.of(
                refRow("p1", "方案甲", "pk1", "0", "g1", null, "2")));

        PerfIndicatorRefDto dto = service.listRefProjects("ind1").get(0);

        assertEquals("（评价组已删除）", dto.getGroups().get(0).getGroupname());
    }

    @Test
    void countRefProjectsDelegatesToDao() {
        when(perfGitemDao.countRefProjects(List.of("ind1"))).thenReturn(Map.of("ind1", 2));

        assertEquals(2, service.countRefProjects(List.of("ind1")).get("ind1"));
        assertTrue(service.countRefProjects(List.of()).isEmpty());
    }

    /** 构造 Mapper 返回的方案×评价组扁平行（key 与 SQL 大写别名一致） */
    private static Map<String, Object> refRow(String projectId, String projectName, String prokey,
                                              String pubstate, String groupId, String groupName,
                                              String groupType) {
        Map<String, Object> row = new HashMap<>();
        row.put("PROJECTID", projectId);
        row.put("PROJECTNAME", projectName);
        row.put("PROKEY", prokey);
        row.put("PUBSTATE", pubstate);
        row.put("GROUPID", groupId);
        row.put("GROUPNAME", groupName);
        row.put("GROUPTYPE", groupType);
        return row;
    }

}
