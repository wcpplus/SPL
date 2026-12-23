package org.farm2.hr.service.impl;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.hr.dao.HrContractDao;
import org.farm2.hr.dao.HrContractRemindDao;
import org.farm2.hr.domain.HrContract;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalUser;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.db.commons.SqlRule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 合同台账 ServiceImpl 单测（S1+S2）：空值归一 'NONE'、行级校验全分支（编号唯一/历法/先后/字典项）、
 * 解除/撤销与提醒队列联动、软删清理链、查询白名单 fail-closed、附件注册移动与坏 JSON 拦截、单行附件反解。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrContractServiceImplTest {

    @Mock private HrContractDao hrContractDao;
    @Mock private HrContractRemindDao hrContractRemindDao;
    @Mock private LocalUserDao localUserDao;
    @Mock private LocalOrgDao localOrgDao;
    @Mock private DicEntityServiceInter dicEntityService;
    @Mock private DicTypeServiceInter dicTypeService;
    @Mock private HrEmpStatusClassifier hrEmpStatusClassifier;
    @Mock private ResourceFileServiceInter resourceFileService;
    @Mock private org.farm2.files.dao.ResourceFileRegisteDao resourceFileRegisteDao;
    @Mock private HrEmpPositionServiceInter hrEmpPositionService;

    private HrContractServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new HrContractServiceImpl(hrContractDao, hrContractRemindDao, localUserDao,
                localOrgDao, dicEntityService, dicTypeService, hrEmpStatusClassifier, resourceFileService,
                resourceFileRegisteDao, hrEmpPositionService);
        //字典桩（lenient：个别失败分支不走字典）
        DicEntity dicEntity = new DicEntity();
        dicEntity.setId("dicEntityId1");
        lenient().when(dicEntityService.getDicEntityByKeyId("HR_CONTRACT_TYPE")).thenReturn(dicEntity);
        DicType fixed = new DicType();
        fixed.setKeyid("FIXED_TERM");
        DicType open = new DicType();
        open.setKeyid("OPEN_ENDED");
        lenient().when(dicTypeService.getDicTypes(any(DataQuery.class))).thenReturn(List.of(fixed, open));
        //员工存在桩
        lenient().when(localUserDao.lockByLoginname(anyString())).thenReturn(new LocalUser());
    }

    private HrContract sample() {
        HrContract c = new HrContract();
        c.setUserkey("qa01");
        c.setCttype("FIXED_TERM");
        c.setCtno("HT-2026-001");
        c.setCtstart("20260101");
        c.setCtend("20281231");
        return c;
    }

    // ==================== insert：归一与校验 ====================

    @Test
    void insertNormalizesBlankToNone() {
        HrContract c = sample();
        c.setCtend("  ");
        c.setCtterminate(null);
        when(hrContractDao.findDupId("qa01", "HT-2026-001", null)).thenReturn(null);
        service.insertContractEntity(c);
        assertEquals("NONE", c.getCtend());
        assertEquals("NONE", c.getCtterminate());
        assertEquals("NONE", c.getSrckey());
        assertEquals("1", c.getState());
        verify(hrContractDao).insert(c);
    }

    @Test
    void insertThrowsWhenEmployeeMissing() {
        HrContract c = sample();
        c.setUserkey("qa99");
        when(localUserDao.lockByLoginname("qa99")).thenReturn(null);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.insertContractEntity(c));
        assertTrue(ex.getMessage().contains("qa99"));
        verify(hrContractDao, never()).insert(any(HrContract.class));
    }

    @Test
    void insertThrowsWhenCtnoDuplicated() {
        when(hrContractDao.findDupId("qa01", "HT-2026-001", null)).thenReturn("existRowId");
        assertThrows(RuntimeException.class, () -> service.insertContractEntity(sample()));
        verify(hrContractDao, never()).insert(any(HrContract.class));
    }

    @Test
    void insertThrowsOnInvalidCalendar() {
        HrContract c = sample();
        c.setCtend("20261332");//13月32日，非真实日历
        assertThrows(RuntimeException.class, () -> service.insertContractEntity(c));
    }

    @Test
    void insertThrowsWhenEndBeforeStart() {
        HrContract c = sample();
        c.setCtend("20251231");
        assertThrows(RuntimeException.class, () -> service.insertContractEntity(c));
    }

    @Test
    void insertThrowsWhenTerminateBeforeStart() {
        HrContract c = sample();
        c.setCtterminate("20250101");
        assertThrows(RuntimeException.class, () -> service.insertContractEntity(c));
    }

    @Test
    void insertThrowsOnUnknownDicItem() {
        HrContract c = sample();
        c.setCttype("NOT_IN_DICT");
        assertThrows(RuntimeException.class, () -> service.insertContractEntity(c));
    }

    @Test
    void insertThrowsWhenDictEntityMissing() {
        when(dicEntityService.getDicEntityByKeyId("HR_CONTRACT_TYPE")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.insertContractEntity(sample()));
    }

    // ==================== edit：白名单复制与解除/撤销联动 ====================

    @Test
    void editTerminationCancelsPendingRemind() {
        HrContract db = sample();
        db.setId("row1");
        db.setCtterminate("NONE");
        when(hrContractDao.findById("row1")).thenReturn(db);
        HrContract input = sample();
        input.setId("row1");
        input.setCtterminate("20260601");
        when(hrContractDao.findDupId("qa01", "HT-2026-001", "row1")).thenReturn(null);
        service.editContractEntity(input);
        verify(hrContractRemindDao).cancelPending("row1");
        verify(hrContractRemindDao, never()).reviveCancelled(anyString());
    }

    @Test
    void editReviveOnTerminationWithdrawn() {
        HrContract db = sample();
        db.setId("row1");
        db.setCtterminate("20260601");
        when(hrContractDao.findById("row1")).thenReturn(db);
        HrContract input = sample();
        input.setId("row1");
        input.setCtterminate("");//撤销解除→归一 NONE
        when(hrContractDao.findDupId("qa01", "HT-2026-001", "row1")).thenReturn(null);
        service.editContractEntity(input);
        assertEquals("NONE", db.getCtterminate());
        verify(hrContractRemindDao).reviveCancelled("row1");
        verify(hrContractRemindDao, never()).cancelPending(anyString());
    }

    @Test
    void editNoRemindActionWhenTerminationUnchanged() {
        HrContract db = sample();
        db.setId("row1");
        db.setCtterminate("NONE");
        when(hrContractDao.findById("row1")).thenReturn(db);
        when(hrContractDao.findDupId("qa01", "HT-2026-001", "row1")).thenReturn(null);
        HrContract input = sample();
        input.setId("row1");
        service.editContractEntity(input);
        verify(hrContractRemindDao, never()).cancelPending(anyString());
        verify(hrContractRemindDao, never()).reviveCancelled(anyString());
    }

    @Test
    void editKeepsUserkeyAndSrckey() {
        HrContract db = sample();
        db.setId("row1");
        db.setSrckey("FLW:flowIns1");
        when(hrContractDao.findById("row1")).thenReturn(db);
        HrContract input = sample();
        input.setId("row1");
        input.setUserkey("qa02");//试图改归属，应被忽略
        input.setSrckey("HACK");
        when(hrContractDao.findDupId("qa01", "HT-2026-001", "row1")).thenReturn(null);
        service.editContractEntity(input);
        assertEquals("qa01", db.getUserkey());
        assertEquals("FLW:flowIns1", db.getSrckey());
    }

    // ==================== del：清理链 ====================

    @Test
    void delSoftDeletesAndCleans() {
        HrContract db = sample();
        db.setId("row1");
        when(hrContractDao.findById("row1")).thenReturn(db);
        service.delContract("row1");
        assertEquals("9", db.getState());
        verify(hrContractDao).update(db);
        verify(hrContractRemindDao).cancelPending("row1");
        verify(resourceFileService).cancelByApp(org.farm2.files.utils.Farm2RegisteTypeEnum.HR_CONTRACT, "row1");
    }

    // ==================== search：白名单与规则装配 ====================

    @Test
    void searchRejectsUnknownRuleKey() {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("PASSWORD", "x", "="));
        assertThrows(RuntimeException.class, () -> service.searchContract(query));
    }

    @Test
    void searchRejectsInvalidExpireStatus() {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("EXPIRE_STATUS", "9", "="));
        assertThrows(RuntimeException.class, () -> service.searchContract(query));
    }

    @Test
    void searchAssemblesRulesAndRangeExcludesNone() {
        when(hrEmpStatusClassifier.load()).thenReturn(mockSnapshot());
        org.farm2.tools.db.DataResult dataResult = org.mockito.Mockito.mock(org.farm2.tools.db.DataResult.class);
        when(dataResult.getData()).thenReturn(List.of());
        when(hrContractDao.queryData(any(DataQuery.class))).thenReturn(dataResult);
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("USERKEY", "qa01", "="))
                .addRule(new DBRule("CTTYPE", "FIXED_TERM", "="))
                .addRule(new DBRule("CTEND_FROM", "20260101", ">="))
                .addRule(new DBRule("EXPIRE_STATUS", "1,2", "="));
        service.searchContract(query);
        //维度规则已取走（不流入裸列名 SQL）
        assertEquals(null, query.getRuleValue("CTTYPE"));
        //强排有效合同
        assertNotNull(query.getRuleValue("A.STATE"));
        //到期区间显式排除 NONE（'N'>'9'，裸 >= 会误命中无固定期限）
        boolean hasNoneExclude = query.getRules().stream()
                .filter(r -> r instanceof SqlRule)
                .map(r -> ((SqlRule) r).toString())
                .anyMatch(s -> s.contains("A.CTEND<>?"));
        assertTrue(hasNoneExclude, "到期区间应携带 CTEND<>'NONE' 排除段");
        verify(hrContractDao).queryData(query);
    }

    // ==================== searchMyContracts：员工自助通道 ====================

    @Test
    void myContractsDiscardsClientRulesAndForcesSelf() {
        //前端伪造他人 USERKEY/机构规则：入口必须整体丢弃，身份只认服务端传入的登录名
        org.farm2.tools.db.DataResult dataResult = org.mockito.Mockito.mock(org.farm2.tools.db.DataResult.class);
        when(dataResult.getData()).thenReturn(List.of());
        when(hrContractDao.queryData(any(DataQuery.class))).thenReturn(dataResult);
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("USERKEY", "boss01", "="))
                .addRule(new DBRule("ORGID", "org01", "="));
        service.searchMyContracts("qa01", query);
        //伪造规则已清空，替换为强制本人 + 有效行
        assertEquals(null, query.getRuleValue("USERKEY"), "前端 USERKEY 规则必须丢弃");
        assertEquals(null, query.getRuleValue("ORGID"), "前端 ORGID 规则必须丢弃");
        assertEquals("qa01", query.getRuleValue("A.USERKEY"));
        assertEquals("1", query.getRuleValue("A.STATE"));
        //不走员工状态分类器：离职/退休员工同样能查本人合同
        verify(hrEmpStatusClassifier, never()).load();
        verify(hrContractDao).queryData(query);
    }

    @Test
    void myContractsEnrichesRowsSameAsLedger() {
        //富化口径与台账一致：状态档/附件元数据/字典名随行返回，前端零适配
        org.farm2.tools.db.DataResult dataResult = org.mockito.Mockito.mock(org.farm2.tools.db.DataResult.class);
        java.util.Map<String, Object> row = new java.util.HashMap<>();
        row.put("ID", "row1");
        row.put("USERKEY", "qa01");
        row.put("CTTYPE", "FIXED_TERM");
        row.put("CTEND", "20991231");//远期日期，稳定落"生效中"档，不受测试运行日影响
        row.put("CTTERMINATE", "NONE");
        when(dataResult.getData()).thenReturn(List.of(row));
        when(hrContractDao.queryData(any(DataQuery.class))).thenReturn(dataResult);
        //附件注册查询桩（无注册行，回空列表，避免 mock 默认 null 触发 NPE）
        org.farm2.tools.db.DataResult emptyReg = org.mockito.Mockito.mock(org.farm2.tools.db.DataResult.class);
        when(resourceFileRegisteDao.queryData(any(DataQuery.class))).thenReturn(emptyReg);
        when(emptyReg.getData(org.farm2.files.domain.ResourceFileRegiste.class)).thenReturn(List.of());

        org.farm2.tools.db.DataResult result = service.searchMyContracts("qa01", DataQuery.getInstance());
        assertEquals(1, result.getData().size());
        java.util.Map<String, Object> out = result.getData().get(0);
        assertEquals("1", out.get("EXPIRESTATUS"), "远期未解除合同应为生效中档 1");
        assertEquals(List.of(), out.get("FILES"));
        assertTrue(out.containsKey("CTTYPENAME"), "字典富化应执行（无字典名时落空串/null 键存在）");
    }

    // ==================== S2：附件注册移动与反解 ====================

    @Test
    void insertSubmitsFilesFromCtfiles() {
        HrContract c = sample();
        c.setCtfiles("[\"fileId1\",\"fileId2\"]");
        when(hrContractDao.findDupId("qa01", "HT-2026-001", null)).thenReturn(null);
        service.insertContractEntity(c);
        verify(resourceFileService).submit(eq("fileId1"),
                eq(org.farm2.files.utils.Farm2RegisteTypeEnum.HR_CONTRACT), eq(c.getId()));
        verify(resourceFileService).submit(eq("fileId2"),
                eq(org.farm2.files.utils.Farm2RegisteTypeEnum.HR_CONTRACT), eq(c.getId()));
    }

    @Test
    void insertThrowsOnBadFilesJson() {
        HrContract c = sample();
        c.setCtfiles("not-a-json");
        assertThrows(RuntimeException.class, () -> service.insertContractEntity(c));
    }

    @Test
    void editMovesFileRegistration() {
        HrContract db = sample();
        db.setId("row1");
        db.setCtfiles("[\"oldFile\"]");
        when(hrContractDao.findById("row1")).thenReturn(db);
        HrContract input = sample();
        input.setId("row1");
        input.setCtfiles("[\"newFile\"]");
        when(hrContractDao.findDupId("qa01", "HT-2026-001", "row1")).thenReturn(null);
        service.editContractEntity(input);
        verify(resourceFileService).cancelByApp(org.farm2.files.utils.Farm2RegisteTypeEnum.HR_CONTRACT, "row1");
        verify(resourceFileService).submit(eq("newFile"),
                eq(org.farm2.files.utils.Farm2RegisteTypeEnum.HR_CONTRACT), eq("row1"));
        verify(resourceFileService, never()).submit(eq("oldFile"), any(), anyString());
    }

    @Test
    void editSkipsFileMoveWhenCtfilesAbsent() {
        HrContract db = sample();
        db.setId("row1");
        db.setCtfiles("[\"oldFile\"]");
        when(hrContractDao.findById("row1")).thenReturn(db);
        HrContract input = sample();
        input.setId("row1");
        input.setCtfiles(null);//前端未提交附件，不动
        when(hrContractDao.findDupId("qa01", "HT-2026-001", "row1")).thenReturn(null);
        service.editContractEntity(input);
        verify(resourceFileService, never()).cancelByApp(any(), anyString());
        assertEquals("[\"oldFile\"]", db.getCtfiles());
    }

    @Test
    void resolveRowFilesReturnsActiveFileMeta() {
        org.farm2.files.domain.ResourceFileRegiste registe = new org.farm2.files.domain.ResourceFileRegiste();
        registe.setAppid("row1");
        registe.setFileid("fileId1");
        org.farm2.tools.db.DataResult dataResult = org.mockito.Mockito.mock(org.farm2.tools.db.DataResult.class);
        when(resourceFileRegisteDao.queryData(any(DataQuery.class))).thenReturn(dataResult);
        when(dataResult.getData(org.farm2.files.domain.ResourceFileRegiste.class))
                .thenReturn(List.of(registe));
        org.farm2.files.domain.ResourceFile file = new org.farm2.files.domain.ResourceFile();
        file.setId("fileId1");
        file.setState("1");
        file.setFilename("contract.pdf");
        when(resourceFileService.getResourceFileById("fileId1", false)).thenReturn(file);
        List<java.util.Map<String, Object>> files = service.resolveRowFiles("row1");
        assertEquals(1, files.size());
        assertEquals("contract.pdf", files.get(0).get("filename"));
    }

    @Test
    void expireStatusRuleParamsMatchPlaceholdersAllTiers() {
        //占位符/参数错位不跑真 SQL 不会暴露（联调实踩 case 5 漏 paras）：六档逐档断言 ? 数与参数数一致
        when(hrEmpStatusClassifier.load()).thenReturn(mockSnapshot());
        org.farm2.tools.db.DataResult dataResult = org.mockito.Mockito.mock(org.farm2.tools.db.DataResult.class);
        when(dataResult.getData()).thenReturn(List.of());
        when(hrContractDao.queryData(any(DataQuery.class))).thenReturn(dataResult);
        for (String tier : List.of("1", "2", "3", "4", "5", "6", "2,3,5", "4,6")) {
            DataQuery query = DataQuery.getInstance()
                    .addRule(new DBRule("EXPIRE_STATUS", tier, "="));
            service.searchContract(query);
            boolean checked = false;
            for (Object rule : query.getRules()) {
                if (!(rule instanceof SqlRule)) {
                    continue;
                }
                String sql = org.springframework.test.util.ReflectionTestUtils.getField(rule, "sql").toString();
                List<?> paras = org.springframework.test.util.ReflectionTestUtils.getField(rule, "paras") == null
                        ? List.of() : (List<?>) org.springframework.test.util.ReflectionTestUtils.getField(rule, "paras");
                long placeholders = sql.chars().filter(c -> c == '?').count();
                assertTrue(placeholders == paras.size(),
                        "档位[" + tier + "] SqlRule 占位符数 " + placeholders + " != 参数数 " + paras.size() + " sql=" + sql);
                //v0.19 回归：档 1-4 必须带未解除护栏，已解除合同只能由档 5 命中
                if (List.of("1", "2", "3", "4").contains(tier)) {
                    assertTrue(sql.contains("CTTERMINATE"),
                            "档位[" + tier + "] 缺少 CTTERMINATE='NONE' 护栏（筛选/富化口径会不一致） sql=" + sql);
                }
                checked = true;
            }
            assertTrue(checked, "档位[" + tier + "] 未生成 EXPIRE_STATUS SqlRule");
        }
    }

    private HrEmpStatusClassifier.Snapshot mockSnapshot() {
        //Snapshot 无公开构造，经分类器真实 load 不可行（依赖三条全量 SQL）；以 spy 分类器返回空集合口径验证装配
        return new HrEmpStatusClassifierSnapshotProxy().snapshot();
    }

    //------------ 门户聚合（v0.19 F2③）：30 天按人+最近到期日 / 60 天按份 ------------

    @Test
    void countExpiringUsers30dEmptySetShortCircuits() {
        //空员工集合：不查库（避免非法 IN ()），0 人且最近到期日 null
        org.farm2.hr.dto.HrContractExpire30dDto dto = service.countExpiringUsers30d(java.util.Set.of());
        assertEquals(0, dto.getUserCount());
        assertEquals(null, dto.getNearestEnd());
        verify(hrContractDao, never()).countExpiring30d(anyString(), anyString(), any());
    }

    @Test
    void countExpiringUsers30dParsesRow() {
        //CNT/NEAREST 装配为 DTO；集合原样透传 IN 参数
        when(hrContractDao.countExpiring30d(anyString(), anyString(), any()))
                .thenReturn(java.util.Map.of("CNT", 5L, "NEAREST", "20261111"));
        java.util.Set<String> keys = java.util.Set.of("u1", "u2");
        org.farm2.hr.dto.HrContractExpire30dDto dto = service.countExpiringUsers30d(keys);
        assertEquals(5, dto.getUserCount());
        assertEquals("20261111", dto.getNearestEnd());
        ArgumentCaptor<java.util.Collection<String>> cap = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(hrContractDao).countExpiring30d(anyString(), anyString(), cap.capture());
        assertEquals(keys, new java.util.HashSet<>(cap.getValue()));
    }

    @Test
    void countExpiringUsers30dZeroHitsHasNoNearestKey() {
        //零命中：聚合行可能只有 CNT 而无 NEAREST 键（MyBatis callSettersOnNulls=false），不得 NPE，nearestEnd=null
        when(hrContractDao.countExpiring30d(anyString(), anyString(), any()))
                .thenReturn(java.util.Map.of("CNT", 0L));
        org.farm2.hr.dto.HrContractExpire30dDto dto =
                service.countExpiringUsers30d(java.util.Set.of("u1"));
        assertEquals(0, dto.getUserCount());
        assertEquals(null, dto.getNearestEnd());
    }

    @Test
    void countExpiringContracts60dEmptyAndPassThrough() {
        //空集合短路 0；非空走按份计数并透传集合
        assertEquals(0, service.countExpiringContracts60d(java.util.Set.of()));
        verify(hrContractDao, never()).countExpiring60dByContract(anyString(), anyString(), any());

        when(hrContractDao.countExpiring60dByContract(anyString(), anyString(), any())).thenReturn(7);
        assertEquals(7, service.countExpiringContracts60d(java.util.Set.of("u1")));
    }

    /** 测试替身：反射构造快照（universe 含 qa01，状态 2 正式） */
    private static final class HrEmpStatusClassifierSnapshotProxy {
        HrEmpStatusClassifier.Snapshot snapshot() {
            java.util.Set<String> universe = new java.util.HashSet<>(List.of("qa01"));
            java.util.Map<String, String> statuses = new java.util.HashMap<>();
            statuses.put("qa01", "2");
            try {
                java.lang.reflect.Constructor<HrEmpStatusClassifier.Snapshot> ctor =
                        HrEmpStatusClassifier.Snapshot.class.getDeclaredConstructor(
                                java.util.Set.class, java.util.Map.class, java.util.Set.class,
                                java.util.Map.class, java.util.Set.class);
                ctor.setAccessible(true);
                return ctor.newInstance(universe, statuses, new java.util.HashSet<>(),
                        new java.util.HashMap<>(), java.util.Set.of());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
