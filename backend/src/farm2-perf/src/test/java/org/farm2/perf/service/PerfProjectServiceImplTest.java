package org.farm2.perf.service;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfProjectDto;
import org.farm2.perf.service.impl.PerfProjectServiceImpl;
import org.farm2.tools.db.commons.FarmUUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfProjectServiceImpl 规则分支测试（Mockito，无需 DB）：
 * 根组同事务生成、PROKEY 查重/锁定、NOGRADE 空信封、POSTSCOPE 归一与岗位反查、
 * 删除级联、默认值。GRADEJSON 细则见 PerfGradeUtilsTest。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfProjectServiceImplTest {

    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfPtypeDao perfPtypeDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfEunitDao perfEunitDao;
    @Mock
    private org.farm2.perf.dao.PerfGitemDao perfGitemDao;
    @Mock
    private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock
    private org.farm2.perf.dao.PerfRruleDao perfRruleDao;
    @Mock
    private org.farm2.perf.dao.PerfTdataDao perfTdataDao;
    @Mock
    private org.farm2.perf.dao.PerfTdataGroupDao perfTdataGroupDao;
    @Mock
    private org.farm2.perf.service.PerfProjectPubstateServiceInter pubstateService;

    @InjectMocks
    private PerfProjectServiceImpl service;

    /** 模拟 SuperDao.insert 的 ID 回填（FarmUUID.to），让同事务根组能拿到项目 ID */
    @BeforeEach
    void stubIdBackfill() {
        doAnswer(inv -> {
            FarmUUID.to(inv.getArgument(0), "id");
            return null;
        }).when(perfProjectDao).insert(any());
        doAnswer(inv -> {
            FarmUUID.to(inv.getArgument(0), "id");
            return null;
        }).when(perfGroupDao).insert(any());
        //F7：更新项目时查 rrule 引用，默认无规则
        when(perfRruleDao.findByProject(any())).thenReturn(java.util.List.of());
    }

    private PerfProjectDto dto() {
        PerfProjectDto dto = new PerfProjectDto();
        dto.setProkey("sales_year_kpi");
        dto.setName(" 年度销售 KPI ");
        dto.setNograde("1");//默认用不定档：免 GRADEJSON，专注被测分支
        return dto;
    }

    @Test
    void insertCreatesRootGroupInSameTransactionWithDefaults() {
        PerfProject saved = service.insertProject(dto());

        ArgumentCaptor<PerfProject> projectCap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao).insert(projectCap.capture());
        PerfProject project = projectCap.getValue();
        assertNotNull(project.getId());
        assertEquals("sales_year_kpi", project.getProkey());
        assertEquals("年度销售 KPI", project.getName(), "名称应 trim");
        assertEquals("NONE", project.getCategoryid());
        assertEquals("2", project.getCycletype(), "周期默认季");
        assertEquals("1", project.getNograde());
        assertEquals("0", project.getNeedconfirm());
        assertEquals("1", project.getNeedmgrconfirm(), "免确认项目二级开关强制 1 占位（D-70）");
        assertEquals(5, project.getPublishdays());
        assertEquals(5, project.getAppealdays());
        assertNull(project.getPostscope());
        assertNull(project.getWarnjson());
        //NOGRADE=1：空信封固定形状
        assertTrue(project.getGradejson().contains("\"grades\":[]"), project.getGradejson());

        //根组：同项目、固定短码 g001（R28）、聚合型、根属性
        ArgumentCaptor<PerfGroup> groupCap = ArgumentCaptor.forClass(PerfGroup.class);
        verify(perfGroupDao).insert(groupCap.capture());
        PerfGroup root = groupCap.getValue();
        assertEquals(project.getId(), root.getProjectid());
        assertEquals("NONE", root.getParentid());
        assertEquals("1", root.getGrouptype());
        assertEquals(PerfProjectServiceImpl.ROOT_GROUP_NAME, root.getName());
        assertEquals(1, root.getSortcode());
        assertNull(root.getWeight(), "根组 WEIGHT 恒 NULL");
        assertEquals(0, root.getInitscore().signum());
        assertEquals("g001", root.getGrpkey());
        //插入后 TREECODE 回填为自身 ID 并二次 update
        assertEquals(root.getId(), root.getTreecode());
        verify(perfGroupDao).update(root);
        assertEquals(saved.getId(), project.getId());
    }

    @Test
    void insertRejectsDuplicateProkey() {
        when(perfProjectDao.findByProkey("sales_year_kpi")).thenReturn(new PerfProject());
        assertThrows(RuntimeException.class, () -> service.insertProject(dto()));
        verify(perfProjectDao, never()).insert(any());
        verify(perfGroupDao, never()).insert(any());
    }

    @Test
    void insertRejectsUppercaseProkey() {
        PerfProjectDto dto = dto();
        dto.setProkey("Sales_KPI");
        assertThrows(RuntimeException.class, () -> service.insertProject(dto));
    }

    @Test
    void insertRejectsInvalidCycleOrFlagOrDays() {
        PerfProjectDto badCycle = dto();
        badCycle.setCycletype("9");
        assertThrows(RuntimeException.class, () -> service.insertProject(badCycle));

        PerfProjectDto badFlag = dto();
        badFlag.setNeedconfirm("Y");
        assertThrows(RuntimeException.class, () -> service.insertProject(badFlag));

        PerfProjectDto badDays = dto();
        badDays.setPublishdays(400);
        assertThrows(RuntimeException.class, () -> service.insertProject(badDays));
    }

    /** R40 目标确认期限：开启带负期限原样入库（负=周期开始前）；免确认带期限强制 NULL */
    @Test
    void confirmDaysStoredWhenOnAndForcedNullWhenOff() {
        PerfProjectDto on = dto();
        on.setNeedconfirm("1");
        on.setConfirmdays(-3);
        service.insertProject(on);
        PerfProjectDto off = dto();
        off.setNeedconfirm("0");
        off.setConfirmdays(5);
        service.insertProject(off);

        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao, times(2)).insert(cap.capture());
        assertEquals(-3, cap.getAllValues().get(0).getConfirmdays(), "开启+负期限应原样入库");
        assertNull(cap.getAllValues().get(1).getConfirmdays(), "免确认时期限应强制 NULL");
    }

    /** R40：期限越界（±365 之外）拒绝且不入库 */
    @Test
    void confirmDaysRejectsOutOfRange() {
        PerfProjectDto dto = dto();
        dto.setNeedconfirm("1");
        dto.setConfirmdays(366);
        assertThrows(RuntimeException.class, () -> service.insertProject(dto));
        verify(perfProjectDao, never()).insert(any());
    }

    /** R40：更新时关掉确认开关→存量期限走专用 SET NULL 清库（通用 update 跳过 null） */
    @Test
    void updateClearsConfirmDaysWhenSwitchedOff() {
        PerfProject exist = new PerfProject();
        exist.setId("p1");
        exist.setNeedconfirm("1");
        exist.setConfirmdays(10);
        when(perfProjectDao.findById("p1")).thenReturn(exist);
        PerfProjectDto dto = dto();
        dto.setId("p1");
        dto.setNeedconfirm("0");
        service.updateProject(dto);
        verify(perfProjectDao).clearConfirmdays("p1");
    }

    /*---------------- F1b 需要上级复核二级开关（D-70，专用归一口径） ----------------*/

    @Test
    void insertConfirmProject_missingMgrFlag_defaultsToDualSign() {
        PerfProjectDto dto = dto();
        dto.setNeedconfirm("1");
        //不带 needmgrconfirm（模拟老前端/漏字段请求）

        PerfProject saved = service.insertProject(dto);

        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao).insert(cap.capture());
        assertEquals("1", cap.getValue().getNeedmgrconfirm(), "空白必须归 1，严禁翻仅本人模式");
        assertEquals("1", saved.getNeedmgrconfirm());
    }

    @Test
    void insertSelfOnlyProject_mgrFlagZeroPreserved() {
        PerfProjectDto dto = dto();
        dto.setNeedconfirm("1");
        dto.setNeedmgrconfirm("0");

        service.insertProject(dto);

        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao).insert(cap.capture());
        assertEquals("0", cap.getValue().getNeedmgrconfirm(), "显式仅本人模式须原样保存");
    }

    @Test
    void insertConfirmOff_forcesMgrFlagOneEvenWhenZeroSent() {
        PerfProjectDto dto = dto();
        dto.setNeedconfirm("0");
        dto.setNeedmgrconfirm("0");

        service.insertProject(dto);

        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao).insert(cap.capture());
        assertEquals("1", cap.getValue().getNeedmgrconfirm(), "总开关关时二级开关无意义，强制回 1");
    }

    @Test
    void insertRejectsIllegalMgrFlag() {
        PerfProjectDto dto = dto();
        dto.setNeedconfirm("1");
        dto.setNeedmgrconfirm("2");
        assertThrows(RuntimeException.class, () -> service.insertProject(dto));
        verify(perfProjectDao, never()).insert(any());
    }

    @Test
    void updateProject_persistsMgrFlagWithDedicatedNormalization() {
        PerfProject exist = new PerfProject();
        exist.setId("p1");
        exist.setNeedconfirm("1");
        exist.setNeedmgrconfirm("1");
        when(perfProjectDao.findById("p1")).thenReturn(exist);
        PerfProjectDto dto = dto();
        dto.setId("p1");
        dto.setNeedconfirm("1");
        dto.setNeedmgrconfirm("0");//双签改仅本人

        service.updateProject(dto);

        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao).update(cap.capture());
        assertEquals("0", cap.getValue().getNeedmgrconfirm());
    }

    @Test
    void insertRejectsMissingCategory() {
        PerfProjectDto dto = dto();
        dto.setCategoryid("ctg_x");
        when(perfPtypeDao.findById("ctg_x")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.insertProject(dto));
        verify(perfProjectDao, never()).insert(any());
    }

    @Test
    void gradedProjectRejectsBlankGradeJson() {
        PerfProjectDto dto = dto();
        dto.setNograde("0");
        dto.setGradejson(null);
        assertThrows(RuntimeException.class, () -> service.insertProject(dto));
    }

    @Test
    void postscopeEmptySkipsPositionCheckAndStoresNull() {
        PerfProjectDto dto = dto();
        dto.setPostscope("[]");
        service.insertProject(dto);
        verify(perfProjectDao, never()).countEnabledPositions(anyCollection());
        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao).insert(cap.capture());
        assertNull(cap.getValue().getPostscope());
    }

    @Test
    void postscopeRejectsWhenPositionMissingOrDisabled() {
        PerfProjectDto dto = dto();
        dto.setPostscope("[{\"id\":\"p1\",\"name\":\"销售岗\"},{\"id\":\"p2\",\"name\":\"岗2\"}]");
        when(perfProjectDao.countEnabledPositions(anyCollection())).thenReturn(1);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.insertProject(dto));
        assertTrue(ex.getMessage().contains("岗位"));
        verify(perfProjectDao, never()).insert(any());
    }

    @Test
    void postscopeValidDedupesAndStores() {
        PerfProjectDto dto = dto();
        dto.setPostscope("[{\"id\":\"p1\",\"name\":\"销售岗\"},{\"id\":\"p1\",\"name\":\"重复\"}]");
        when(perfProjectDao.countEnabledPositions(anyCollection())).thenReturn(1);
        service.insertProject(dto);
        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao).insert(cap.capture());
        //旧裸数组兼容归入 posts 维；按 id 去重后只剩一个岗位
        com.alibaba.fastjson2.JSONObject obj =
                com.alibaba.fastjson2.JSON.parseObject(cap.getValue().getPostscope());
        com.alibaba.fastjson2.JSONArray arr = obj.getJSONArray("posts");
        assertEquals(1, arr.size());
        assertEquals("p1", arr.getJSONObject(0).getString("id"));
        assertEquals("销售岗", arr.getJSONObject(0).getString("name"));
    }

    @Test
    void editLocksProkeyAndClearsPostscopeViaDedicatedUpdate() {
        PerfProject exist = new PerfProject();
        exist.setId("proj1");
        exist.setState("1");
        exist.setProkey("old_key");
        exist.setPostscope("[{\"id\":\"p1\",\"name\":\"岗\"}]");
        when(perfProjectDao.findById("proj1")).thenReturn(exist);

        PerfProjectDto dto = dto();
        dto.setId("proj1");
        dto.setProkey("hacked_new_key");//必须被忽略
        dto.setPostscope(null);//清空→全员
        dto.setNograde("1");
        service.updateProject(dto);

        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao).update(cap.capture());
        assertEquals("old_key", cap.getValue().getProkey(), "PROKEY 创建后锁定");
        //通用 update 跳过 null：实体须先置 null 再 update，否则旧值回写使 SET NULL 失效（顺序坑真机审查抓获）
        assertNull(cap.getValue().getPostscope(), "清空分支实体须先置 null，防 update 回写旧值");
        verify(perfProjectDao).clearPostscope("proj1");
    }

    /*---------------- 周期锚点（P2-19：节奏+锚点；不定期恒 NULL） ----------------*/

    @Test
    void insertAcceptsAnchorPerCycleType() {
        PerfProjectDto week = dto();
        week.setCycletype("0");
        week.setCycleanchor("5");
        service.insertProject(week);

        PerfProjectDto year = dto();
        year.setCycletype("4");
        year.setCycleanchor("07-01");
        service.insertProject(year);

        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao, times(2)).insert(cap.capture());
        assertEquals("5", cap.getAllValues().get(0).getCycleanchor(), "周锚 1~7 原样存");
        assertEquals("07-01", cap.getAllValues().get(1).getCycleanchor(), "年锚 MM-dd 原样存");
    }

    @Test
    void insertRejectsBadAnchor() {
        PerfProjectDto badWeek = dto();
        badWeek.setCycletype("0");
        badWeek.setCycleanchor("8");
        assertThrows(RuntimeException.class, () -> service.insertProject(badWeek));

        PerfProjectDto badMonth = dto();
        badMonth.setCycletype("1");
        badMonth.setCycleanchor("32");
        assertThrows(RuntimeException.class, () -> service.insertProject(badMonth));

        PerfProjectDto badMd = dto();
        badMd.setCycletype("2");
        badMd.setCycleanchor("13-01");
        assertThrows(RuntimeException.class, () -> service.insertProject(badMd));

        PerfProjectDto badMd2 = dto();
        badMd2.setCycletype("4");
        badMd2.setCycleanchor("7-1");
        assertThrows(RuntimeException.class, () -> service.insertProject(badMd2), "MM-dd 须补零");
    }

    @Test
    void irregularCycleForcesNullAnchor() {
        PerfProjectDto dto = dto();
        dto.setCycletype("5");
        dto.setCycleanchor("07-01");//不定期忽略锚点
        service.insertProject(dto);
        ArgumentCaptor<PerfProject> cap = ArgumentCaptor.forClass(PerfProject.class);
        verify(perfProjectDao).insert(cap.capture());
        assertNull(cap.getValue().getCycleanchor(), "不定期锚点恒 NULL");
    }

    @Test
    void editClearsAnchorViaSetNull() {
        //通用 update 跳过 null 列：锚点改回默认/改不定期须走专用 SET NULL
        PerfProject exist = new PerfProject();
        exist.setId("proj1");
        exist.setState("1");
        exist.setProkey("old_key");
        exist.setCycletype("4");
        exist.setCycleanchor("07-01");
        when(perfProjectDao.findById("proj1")).thenReturn(exist);

        PerfProjectDto dto = dto();
        dto.setId("proj1");
        dto.setCycletype("5");//改不定期→锚点应清空
        service.updateProject(dto);
        verify(perfProjectDao).clearCycleanchor("proj1");
    }

    @Test
    void editRejectsWhenProjectMissing() {
        when(perfProjectDao.findById("nope")).thenReturn(null);
        PerfProjectDto dto = dto();
        dto.setId("nope");
        assertThrows(RuntimeException.class, () -> service.updateProject(dto));
    }

    @Test
    void deleteCascadesGroupsThenProject() {
        PerfProject exist = new PerfProject();
        exist.setId("proj1");
        exist.setState("1");
        when(perfProjectDao.findById("proj1")).thenReturn(exist);
        service.deleteProject("proj1");
        //级联顺序：eunit → refproject（F3.5）→ group（含根组）→ 测试数据两表（F6a）→ project
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(perfEunitDao, perfGroupRefprojectDao,
                perfGroupDao, perfTdataGroupDao, perfTdataDao, perfProjectDao);
        inOrder.verify(perfEunitDao).deleteByProjectId("proj1");
        inOrder.verify(perfGroupRefprojectDao).deleteByProjectId("proj1");
        inOrder.verify(perfGroupDao).deleteByProjectId("proj1");
        inOrder.verify(perfTdataGroupDao).deleteByProjectId("proj1");
        inOrder.verify(perfTdataDao).deleteByProjectId("proj1");
        inOrder.verify(perfProjectDao).deleteById("proj1");
    }

    @Test
    void deleteBlockedWhenReferencedByOtherProject() {
        //F3.5 审查补：他项目引用组引用了本项目时拦截删除（防悬空 REFPROJECTID）
        PerfProject exist = new PerfProject();
        exist.setId("proj1");
        exist.setState("1");
        when(perfProjectDao.findById("proj1")).thenReturn(exist);
        when(perfGroupRefprojectDao.findReferencingProjectNames("proj1"))
                .thenReturn(java.util.List.of("季度考核"));
        assertThrows(RuntimeException.class, () -> service.deleteProject("proj1"));
        verify(perfGroupDao, never()).deleteByProjectId(org.mockito.ArgumentMatchers.anyString());
        verify(perfProjectDao, never()).deleteById(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void deleteRejectsMissingProject() {
        when(perfProjectDao.findById("x")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.deleteProject("x"));
        verify(perfGroupDao, never()).deleteByProjectId(org.mockito.ArgumentMatchers.anyString());
    }
}
