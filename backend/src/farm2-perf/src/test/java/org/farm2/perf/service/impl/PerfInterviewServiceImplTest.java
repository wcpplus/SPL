package org.farm2.perf.service.impl;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfAiApps;
import org.farm2.perf.constant.PerfR4Constants;
import org.farm2.perf.dao.*;
import org.farm2.perf.domain.*;
import org.farm2.perf.dto.interview.*;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.resolve.PerfAppealHandlerResolver;
import org.farm2.perf.utils.PerfInterviewHtmlUtils;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** P6-8 单方版：点评人单签自动完成、被点评人只读、管理端重开、参与越权与删除原子回退。 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfInterviewServiceImplTest {
    private static final String ID="i1", SHEET="s1", CYCLE="c1";
    @Mock PerfInterviewDao interviewDao;
    @Mock PerfSheetDao sheetDao;
    @Mock PerfCycleDao cycleDao;
    @Mock PerfProjectDao projectDao;
    @Mock PerfAuditServiceInter auditService;
    @Mock PerfAppealHandlerResolver holderResolver;
    @Mock ConfSnapshotParser snapshotParser;
    //P7-2：智能点评素材两服务与拼装器
    @Mock org.farm2.perf.service.PerfResultServiceInter resultService;
    @Mock org.farm2.perf.analysis.service.PerfAnalysisServiceInter analysisService;
    @Mock PerfInterviewAiMaterialBuilder aiMaterialBuilder;
    //P8-4：面谈事件发射器（字段注入，手工塞 mock）
    @Mock org.farm2.perf.event.PerfEventEmitter eventEmitter;
    PerfInterviewServiceImpl service;
    PerfInterview row;
    PerfSheet sheet;
    PerfCycle cycle;

    @BeforeEach void setUp() {
        service=new PerfInterviewServiceImpl(interviewDao,sheetDao,cycleDao,projectDao,auditService,holderResolver,snapshotParser,
                resultService,analysisService,aiMaterialBuilder);
        ReflectionTestUtils.setField(service,"self",service);
        ReflectionTestUtils.setField(service,"eventEmitter",eventEmitter);
        loginAs("manager","管理员");
        row=new PerfInterview(); row.setId(ID);row.setState("1");row.setSheetid(SHEET);row.setCycleid(CYCLE);
        row.setContentrev(2);row.setRatersign("0");row.setInterviewerkey("rater");
        row.setRatercontent("<p>点评面谈内容</p>");
        sheet=new PerfSheet();sheet.setId(SHEET);sheet.setState("1");sheet.setCycleid(CYCLE);sheet.setObjkey("employee");
        sheet.setObjname("员工");sheet.setSstate("7");sheet.setExempttype("0");sheet.setMgrkey("rater");
        cycle=new PerfCycle();cycle.setId(CYCLE);cycle.setState("1");cycle.setCstate("7");cycle.setName("年度考核");
        when(interviewDao.lockById(ID)).thenReturn(row);when(interviewDao.findById(ID)).thenReturn(row);
        when(sheetDao.findById(SHEET)).thenReturn(sheet);when(cycleDao.findById(CYCLE)).thenReturn(cycle);
        when(cycleDao.lockById(CYCLE)).thenReturn(cycle);
        when(holderResolver.isEnabledHolder(anyString(),anyString())).thenReturn(true);
        when(interviewDao.saveRaterContent(anyString(),any(),anyBoolean(),any(),any(),any(),any())).thenReturn(1);
        when(interviewDao.fillMissingInterviewer(anyString(),any(),any(),any(),any())).thenReturn(1);
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}

    @Test void archivedCycle_rejectsReadAndLocksCycleBeforeInterviewOnWrite() {
        cycle.setArchstate("1");
        assertThrows(RuntimeException.class,()->service.participantDetail(ID,"employee"));
        assertThrows(RuntimeException.class,()->service.saveParticipant(ID,participant("x"),"rater"));
        verify(interviewDao,never()).saveRaterContent(anyString(),any(),anyBoolean(),any(),any(),any(),any());
    }

    @Test void write_lockOrderIsCycleThenInterview() {
        service.saveParticipant(ID,participant("<p>顺序</p>"),"rater");
        var order=inOrder(cycleDao,interviewDao);
        order.verify(cycleDao).lockById(CYCLE);
        order.verify(interviewDao).lockById(ID);
    }

    @Test void participantDetail_outsiderAndRateeAreRejected_raterAllowed() {
        Exception ex=assertThrows(RuntimeException.class,()->service.participantDetail(ID,"outsider"));
        assertTrue(ex.getMessage().contains("只能查看"));verify(holderResolver,never()).isEnabledHolder(anyString(),anyString());
        //P6-8 收口：被点评人不再有参与口权限，未完成/完成都一样被拒
        RuntimeException ratee=assertThrows(RuntimeException.class,()->service.participantDetail(ID,"employee"));
        assertTrue(ratee.getMessage().contains("点评人"));
        row.setFinishtime("20261125100000");
        assertThrows(RuntimeException.class,()->service.participantDetail(ID,"employee"));
        //点评人本人完成前后都可见正文
        row.setFinishtime(null);
        assertEquals("<p>点评面谈内容</p>",service.participantDetail(ID,"rater").getRaterContent());
    }

    /*---------------- P6-8 考核结果窗口·点评卡片 resultCardBySheet ----------------*/

    @Test void resultCard_ownerSeesFinishedCardWithoutAnalysisPerm() {
        row.setFinishtime("20261125100000");row.setInterviewername("点评人甲");row.setIntvdate("20261124");
        when(interviewDao.findBySheetId(SHEET)).thenReturn(row);
        InterviewResultCardView card=service.resultCardBySheet(SHEET,"employee",false);
        assertNotNull(card);
        assertEquals(ID,card.getId());assertEquals(SHEET,card.getSheetId());
        assertEquals("<p>点评面谈内容</p>",card.getRaterContent());
        assertEquals("20261125100000",card.getFinishTime());
        assertEquals("点评人甲",card.getInterviewerName());assertEquals("20261124",card.getIntvDate());
    }

    @Test void resultCard_otherUserRequiresAnalysisPerm() {
        row.setFinishtime("20261125100000");
        when(interviewDao.findBySheetId(SHEET)).thenReturn(row);
        assertThrows(RuntimeException.class,()->service.resultCardBySheet(SHEET,"other",false));
        InterviewResultCardView card=service.resultCardBySheet(SHEET,"other",true);
        assertNotNull(card);assertEquals("<p>点评面谈内容</p>",card.getRaterContent());
    }

    @Test void resultCard_unfinishedOrMissingReturnsNull() {
        when(interviewDao.findBySheetId(SHEET)).thenReturn(row);
        assertNull(service.resultCardBySheet(SHEET,"employee",false));
        when(interviewDao.findBySheetId(SHEET)).thenReturn(null);
        assertNull(service.resultCardBySheet(SHEET,"employee",false));
    }

    @Test void resultCard_archivedCycleReturnsNullAndPublicityCycleAllowed() {
        cycle.setArchstate("1");
        assertNull(service.resultCardBySheet(SHEET,"employee",false));
        cycle.setArchstate("0");cycle.setCstate("6");
        row.setFinishtime("20261125100000");
        when(interviewDao.findBySheetId(SHEET)).thenReturn(row);
        assertNotNull(service.resultCardBySheet(SHEET,"employee",false));
    }

    /*---------------- P7-2 智能点评素材 aiMaterial ----------------*/

    @Test void aiMaterial_outsiderAndRateeRejected_beforeResultServicesTouched() {
        assertThrows(RuntimeException.class, () -> service.aiMaterial(ID, "outsider"));
        assertThrows(RuntimeException.class, () -> service.aiMaterial(ID, "employee"));
        verify(resultService, never()).viewBySheetId(anyString());
        verify(analysisService, never()).sheetHistory(anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test void aiMaterial_lockedAndArchivedRejected() {
        row.setRatersign("1");
        assertThrows(RuntimeException.class, () -> service.aiMaterial(ID, "rater"));
        verify(resultService, never()).viewBySheetId(anyString());
        row.setRatersign("0");
        cycle.setArchstate("1");
        assertThrows(RuntimeException.class, () -> service.aiMaterial(ID, "rater"));
        verify(resultService, never()).viewBySheetId(anyString());
        verify(analysisService, never()).sheetHistory(anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aiMaterial_raterGetsAssembledMaterialAndAuditTrail() {
        PerfMineResultView resultView = new PerfMineResultView();
        resultView.setObjname("员工");
        PerfMineHistoryView history = new PerfMineHistoryView();
        when(resultService.viewBySheetId(SHEET)).thenReturn(resultView);
        when(analysisService.sheetHistory(SHEET)).thenReturn(history);
        when(aiMaterialBuilder.build(any(), any())).thenReturn("素材正文");

        PerfInterviewAiMaterialView view = service.aiMaterial(ID, "rater");

        assertEquals(PerfAiApps.APP_PERF_INTERVIEW, view.getAppKey());
        assertEquals("素材正文", view.getMaterialText());
        assertEquals(4, view.getMaterialLength());
        assertEquals("年度考核", view.getCycleName());
        assertEquals("员工", view.getObjName());
        verify(resultService).viewBySheetId(SHEET);
        verify(analysisService).sheetHistory(SHEET);
        ArgumentCaptor<Map<String, Object>> afterCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("SHEET"), eq(SHEET),
                eq(PerfR4Constants.AUDIT_INTERVIEW_AI_DRAFT), isNull(), afterCaptor.capture(),
                eq("智能点评素材拉取"));
        assertEquals(PerfAiApps.APP_PERF_INTERVIEW, afterCaptor.getValue().get("appKey"));
        assertEquals(4, afterCaptor.getValue().get("materialLength"));
    }

    /*---------------- P7-2 点评人视角考核结果 interviewResult ----------------*/

    @Test void interviewResult_outsiderAndRateeRejected_beforeResultServicesTouched() {
        assertThrows(RuntimeException.class, () -> service.interviewResult(ID, "outsider"));
        assertThrows(RuntimeException.class, () -> service.interviewResult(ID, "employee"));
        verify(resultService, never()).viewBySheetId(anyString());
        verify(analysisService, never()).sheetHistory(anyString());
    }

    @Test void interviewResult_stripsTicketRowsButKeepsDynRowsAndHistory() {
        PerfMineResultView resultView = new PerfMineResultView();
        resultView.setDynRows(new ArrayList<>(List.of(new PerfMineResultView.DynRow())));
        resultView.getScoreRows().add(new PerfMineResultView.ScoreRow());
        resultView.getSharedRows().add(new PerfMineResultView.SharedRow());
        resultView.setFileMetas(new LinkedHashMap<>(Map.of("score", Map.of("f1", "meta"))));
        PerfMineHistoryView history = new PerfMineHistoryView();
        when(resultService.viewBySheetId(SHEET)).thenReturn(resultView);
        when(analysisService.sheetHistory(SHEET)).thenReturn(history);

        PerfInterviewResultView bundle = service.interviewResult(ID, "rater");

        assertSame(history, bundle.getHistory());
        assertSame(resultView, bundle.getResult());
        assertTrue(bundle.getResult().getScoreRows().isEmpty(), "票行必须剥离");
        assertTrue(bundle.getResult().getSharedRows().isEmpty(), "共填票行必须剥离");
        assertTrue(bundle.getResult().getFileMetas().isEmpty(), "附件元数据必须剥离");
        assertEquals(1, bundle.getResult().getDynRows().size(), "本人动态指标行保留");
    }

    @Test void interviewResult_lockedRecordStillReadable_archivedRejected() {
        //确认提交后锁定不影响只读回看（与 aiMaterial 的锁定拒绝不同）
        row.setRatersign("1");
        when(resultService.viewBySheetId(SHEET)).thenReturn(new PerfMineResultView());
        when(analysisService.sheetHistory(SHEET)).thenReturn(new PerfMineHistoryView());
        assertDoesNotThrow(() -> service.interviewResult(ID, "rater"));

        row.setRatersign("0");
        cycle.setArchstate("1");
        clearInvocations(resultService);
        assertThrows(RuntimeException.class, () -> service.interviewResult(ID, "rater"));
        verify(resultService, never()).viewBySheetId(anyString());
    }

    @Test void participantSave_employeeCannotWriteRaterContent() {
        PerfInterviewParticipantSaveDto dto=participant("<p>伪造点评人</p>");
        dto.setIntvDate("20261125");
        assertThrows(RuntimeException.class,()->service.saveParticipant(ID,dto,"employee"));
        verify(interviewDao,never()).saveRaterContent(anyString(),any(),anyBoolean(),any(),any(),any(),any());
    }

    @Test void participantSave_raterContentAndVersionIsPassed() {
        PerfInterviewView view=service.saveParticipant(ID,participant("<p>新点评</p>"),"rater");
        verify(interviewDao).saveRaterContent(eq(ID),eq("<p>新点评</p>"),eq(true),any(),eq(2),anyString(),eq("rater"));
        assertEquals("<p>点评面谈内容</p>",view.getRaterContent());
    }

    @Test void participantSave_confirmedRaterIsLocked() {
        row.setRatersign("1");row.setRaterhash(PerfInterviewHtmlUtils.fingerprint(row.getRatercontent()));
        RuntimeException ex=assertThrows(RuntimeException.class,
                ()->service.saveParticipant(ID,participant("<p>确认后修改</p>"),"rater"));
        assertTrue(ex.getMessage().contains("已确认并锁定"));
        verify(interviewDao,never()).saveRaterContent(anyString(),any(),anyBoolean(),any(),any(),any(),any());
    }

    @Test void sign_rejectsStalePage() {
        assertThrows(RuntimeException.class,()->service.sign(ID,signDto(1),"rater"));
        verify(interviewDao,never()).signRater(anyString(),any(),any(),any(),any(),any());
    }

    @Test void sign_employeeCannotConfirm() {
        assertThrows(RuntimeException.class,()->service.sign(ID,signDto(2),"employee"));
        verify(interviewDao,never()).signRater(anyString(),any(),any(),any(),any(),any());
        verify(sheetDao,never()).completeInterview(anyString(),anyString(),anyString());
    }

    @Test void sign_raterConfirm_autoFinishesNormalSheet() {
        stubRaterSignWritesRow();
        when(sheetDao.completeInterview(anyString(),anyString(),anyString())).thenAnswer(inv->{sheet.setSstate("8");return 1;});
        when(interviewDao.complete(anyString(),anyString(),anyString())).thenAnswer(inv->{row.setFinishtime(inv.getArgument(1));return 1;});
        PerfInterviewView view=service.sign(ID,signDto(2),"rater");
        assertNotNull(view.getFinishTime());assertTrue(view.getReadOnly());assertEquals("8",view.getSheetState());
        verify(sheetDao).completeInterview(eq(SHEET),anyString(),eq("rater"));
        verify(interviewDao).complete(eq(ID),anyString(),eq("rater"));
        verify(auditService).append(eq("CYCLE"),eq(CYCLE),eq(PerfR4Constants.AUDIT_INTERVIEW_COMPLETE),isNull(),any(),anyString());
        //P8-4：完成事件告知被点评人（sheet.objkey=employee）
        verify(eventEmitter).emitInterviewFinish(eq(cycle), eq("employee"));
    }

    @Test void sign_raterConfirm_specialSheetStaysNine() {
        stubRaterSignWritesRow();sheet.setSstate("9");sheet.setExempttype("1");
        when(interviewDao.complete(anyString(),anyString(),anyString())).thenAnswer(inv->{row.setFinishtime(inv.getArgument(1));return 1;});
        PerfInterviewView view=service.sign(ID,signDto(2),"rater");
        assertTrue(view.getReadOnly());assertEquals("9",view.getSheetState());
        verify(sheetDao,never()).completeInterview(anyString(),anyString(),anyString());
    }

    @Test void sign_idempotentWhenSignatureAlreadyValid() {
        row.setRatersign("1");row.setRaterhash(PerfInterviewHtmlUtils.fingerprint(row.getRatercontent()));
        PerfInterviewView view=service.sign(ID,signDto(2),"rater");
        verify(interviewDao,never()).signRater(anyString(),any(),any(),any(),any(),any());
        assertEquals("1",view.getRaterSign());
    }

    @Test void reopen_keepsBodyAndInvalidatesRaterConfirmation() {
        row.setRatersign("1");row.setRaterhash(PerfInterviewHtmlUtils.fingerprint(row.getRatercontent()));
        row.setFinishtime("20261125000000");sheet.setSstate("8");
        String body=row.getRatercontent();
        when(sheetDao.reopenInterview(anyString(),anyString(),anyString())).thenAnswer(inv->{sheet.setSstate("7");return 1;});
        when(interviewDao.reopen(anyString(),anyString(),anyString())).thenAnswer(inv->{
            row.setFinishtime(null);row.setRatersign("0");row.setContentrev(row.getContentrev()+1);return 1;});
        PerfInterviewReopenDto dto=new PerfInterviewReopenDto();dto.setReason("内容需要更正");
        PerfInterviewView view=service.reopen(ID,dto);
        assertNull(view.getFinishTime());assertEquals("0",view.getRaterSign());
        assertEquals(body,view.getRaterContent());assertEquals("7",view.getSheetState());
        verify(interviewDao).reopen(eq(ID),anyString(),eq("manager"));
        //P8-4：重开=重新派活给原点评人，source=REOPEN
        verify(eventEmitter).emitInterviewAssign(eq(cycle), eq(List.of("rater")),
                eq(org.farm2.perf.event.PerfEventEmitter.INTERVIEW_SOURCE_REOPEN));
    }

    @Test void deleteFinished_revertsNormalSheetAndDeletesAtomically() {
        row.setFinishtime("20261125000000");sheet.setSstate("8");
        when(sheetDao.reopenInterview(anyString(),anyString(),anyString())).thenReturn(1);
        when(interviewDao.deleteByInterviewId(ID)).thenReturn(1);
        service.deleteOne(ID,"误建任务");
        verify(sheetDao).reopenInterview(eq(SHEET),anyString(),anyString());verify(interviewDao).deleteByInterviewId(ID);
        verify(auditService).append(anyString(),eq(SHEET),eq("INTERVIEW_DELETE"),any(),any(),eq("误建任务"));
    }

    @Test void deleteFinishedSpecialKeepsNine() {
        row.setFinishtime("20261125000000");sheet.setSstate("9");sheet.setExempttype("1");
        when(interviewDao.deleteByInterviewId(ID)).thenReturn(1);
        service.deleteOne(ID,null);verify(sheetDao,never()).reopenInterview(anyString(),anyString(),anyString());
    }

    @Test void assign_allowsSelfButNeverTrustsClientName() {
        row.setInterviewerkey(null);
        NameRow user=new NameRow();user.setUserkey("employee");user.setName("真实姓名");
        when(projectDao.findEnabledUser("employee")).thenReturn(user);
        PerfInterviewAssignDto dto=new PerfInterviewAssignDto();dto.setSheetIds(List.of(SHEET));dto.setInterviewerKey("employee");
        when(interviewDao.findBySheetId(SHEET)).thenReturn(row);
        service.assign(dto);
        verify(interviewDao).fillMissingInterviewer(eq(ID),eq("employee"),eq("真实姓名"),anyString(),anyString());
        //P8-4：手工指派聚合发 1 条，source=MANUAL，名单为本次点评人
        verify(eventEmitter).emitInterviewAssign(eq(cycle), eq(List.of("employee")),
                eq(org.farm2.perf.event.PerfEventEmitter.INTERVIEW_SOURCE_MANUAL));
    }

    @Test void assign_existingDifferentInterviewerRequiresDeleteFirst() {
        NameRow user=new NameRow();user.setUserkey("employee");user.setName("真实姓名");
        when(projectDao.findEnabledUser("employee")).thenReturn(user);
        PerfInterviewAssignDto dto=new PerfInterviewAssignDto();dto.setSheetIds(List.of(SHEET));dto.setInterviewerKey("employee");
        when(interviewDao.findBySheetId(SHEET)).thenReturn(row);
        RuntimeException error=assertThrows(RuntimeException.class,()->service.assign(dto));
        assertTrue(error.getMessage().contains("先删除"));
        verify(interviewDao,never()).fillMissingInterviewer(anyString(),any(),any(),any(),any());
    }

    @Test void generateForCycle_emitsGenerateEventWithDistinctInterviewers() {
        //mode=1 按经理自动建档；两 sheet 同经理去重、NONE 经理成 missing 不进名单
        org.farm2.perf.dto.cycle.ConfSnapshot snapshot = new org.farm2.perf.dto.cycle.ConfSnapshot();
        org.farm2.perf.dto.cycle.ConfSnapshot.Project proj = new org.farm2.perf.dto.cycle.ConfSnapshot.Project();
        proj.setInterviewMode("1");
        snapshot.setProject(proj);
        when(snapshotParser.parse(cycle)).thenReturn(snapshot);
        PerfSheet s1 = sheet("s1", "m1", "7");
        PerfSheet s2 = sheet("s2", "m1", "7");
        PerfSheet s3 = sheet("s3", "NONE", "7");
        when(sheetDao.listByCycle(CYCLE)).thenReturn(List.of(s1, s2, s3));
        when(interviewDao.findByCycleId(CYCLE)).thenReturn(List.of());
        NameRow m1 = new NameRow();
        m1.setUserkey("m1");
        m1.setName("经理一");
        when(projectDao.findEnabledUsersByLogins(any())).thenReturn(List.of(m1));

        Map<String, Integer> stats = service.generateForCycle(cycle);

        assertEquals(3, stats.get("created"));
        assertEquals(1, stats.get("missing"));
        //P8-4：有效点评人去重后只 m1，source=GENERATE
        verify(eventEmitter).emitInterviewAssign(eq(cycle), eq(List.of("m1")),
                eq(org.farm2.perf.event.PerfEventEmitter.INTERVIEW_SOURCE_GENERATE));
    }

    @Test void generateForCycle_modeZero_emitsNoEvent() {
        org.farm2.perf.dto.cycle.ConfSnapshot snapshot = new org.farm2.perf.dto.cycle.ConfSnapshot();
        org.farm2.perf.dto.cycle.ConfSnapshot.Project proj = new org.farm2.perf.dto.cycle.ConfSnapshot.Project();
        proj.setInterviewMode("0");
        snapshot.setProject(proj);
        when(snapshotParser.parse(cycle)).thenReturn(snapshot);

        service.generateForCycle(cycle);

        verify(eventEmitter, never()).emitInterviewAssign(any(), anyList(), anyString());
    }

    private PerfSheet sheet(String id, String mgrkey, String sstate) {
        PerfSheet s = new PerfSheet();
        s.setId(id);
        s.setState("1");
        s.setCycleid(CYCLE);
        s.setObjkey("emp-" + id);
        s.setMgrkey(mgrkey);
        s.setSstate(sstate);
        s.setExempttype("0");
        return s;
    }

    @Test void htmlCleaning_drivesStoredContentAndFingerprint() {
        String clean=PerfInterviewHtmlUtils.normalize("<p onclick='x'>反馈</p><script>alert(1)</script>","点评人记录");
        assertEquals("<p>反馈</p>",clean);
        assertNotEquals(PerfInterviewHtmlUtils.fingerprint(clean),PerfInterviewHtmlUtils.fingerprint("<p>其他</p>"));
        assertEquals("反馈",PerfInterviewHtmlUtils.auditSummary("<p>反馈</p>"));
        String withRule=PerfInterviewHtmlUtils.normalize("<p>上</p><hr><p>下</p>","点评人记录");
        assertNotNull(withRule);assertTrue(withRule.contains("<hr>"));
        assertEquals(withRule,PerfInterviewHtmlUtils.normalize(withRule,"点评人记录"));
    }

    @Test void htmlCleaning_preservesTextColorButDropsOtherStyles() {
        String clean=PerfInterviewHtmlUtils.normalize("<p><span onclick='alert(1)' style='color: #EF6D59; position: fixed; background-image: url(javascript:alert(1))'>重点</span></p><span style='color: expression(alert(1))'>普通</span>","点评人记录");
        assertEquals("<p><span style=\"color: #ef6d59\">重点</span></p>普通",clean);
        String editorOutput=PerfInterviewHtmlUtils.normalize("<p><span style=\"color: rgb(239, 109, 89);\">重点</span></p>","点评人记录");
        assertEquals("<p><span style=\"color: #ef6d59\">重点</span></p>",editorOutput);
        assertEquals(clean,PerfInterviewHtmlUtils.normalize(clean,"点评人记录"));
    }

    private PerfInterviewParticipantSaveDto participant(String content) {
        PerfInterviewParticipantSaveDto dto=new PerfInterviewParticipantSaveDto();dto.setContent(content);dto.setExpectedContentRev(2);return dto;
    }
    private PerfInterviewSignDto signDto(int rev){PerfInterviewSignDto dto=new PerfInterviewSignDto();dto.setExpectedContentRev(rev);return dto;}
    private void stubRaterSignWritesRow(){when(interviewDao.signRater(anyString(),any(),any(),any(),any(),any())).thenAnswer(inv->{
        row.setRatersign("1");row.setRaterrev(inv.getArgument(1));row.setRaterhash(inv.getArgument(2));row.setRatertime(inv.getArgument(4));return 1;});}
    private static void loginAs(String login,String name){
        FarmUserContext user=new FarmUserContext();user.setLoginname(login);user.setName(name);user.setType("1");FarmUserContextLoader.put(user);
    }

    /*--------------------------------- P6-4 门户 E2 myParticipation（标志语义见 P6-8 注释） ---------------------------------*/

    @Test
    void myParticipation_emptyCycleIdsShortCircuits() {
        List<InterviewParticipantBrief> briefs = service.myParticipation("manager", List.of());
        assertTrue(briefs.isEmpty());
        verify(interviewDao, never()).findParticipantBrief(anyString(), anyList());
    }

    /*--------------------------------- P6-9 门户待办 myPendingInterviews / pendingCountByCycle ---------------------------------*/

    @Test
    void myPendingInterviews_mapsRowsAndPassesLogin() {
        Map<String, Object> row = new HashMap<>();
        row.put("INTERVIEWID", "i1");
        row.put("CYCLEID", "c1");
        row.put("SHEETID", "s1");
        row.put("CYCLENAME", "年度考核");
        row.put("PROJECTNAME", "2026销售线年度考核方案");
        row.put("OBJKEY", "employee");
        row.put("OBJNAME", "员工");
        when(interviewDao.findMyPendingInterviews("rater")).thenReturn(List.of(row));

        List<InterviewTodoItemView> items = service.myPendingInterviews("rater");

        assertEquals(1, items.size());
        InterviewTodoItemView item = items.get(0);
        assertEquals("i1", item.getInterviewId());
        assertEquals("s1", item.getSheetId());
        assertEquals("c1", item.getCycleId());
        assertEquals("年度考核", item.getCycleName());
        assertEquals("2026销售线年度考核方案", item.getProjectName());
        assertEquals("employee", item.getObjKey());
        assertEquals("员工", item.getObjName());
    }

    @Test
    void myPendingInterviews_blankLoginRejected() {
        assertThrows(RuntimeException.class, () -> service.myPendingInterviews("  "));
        verify(interviewDao, never()).findMyPendingInterviews(anyString());
    }

    @Test
    void pendingCountByCycle_mapsCountsAndSkipsMalformedRows() {
        Map<String, Object> good = new HashMap<>();
        good.put("CYCLEID", "c1");
        good.put("CNT", 3L);
        Map<String, Object> bad = new HashMap<>();
        bad.put("CYCLEID", null);
        bad.put("CNT", 1L);
        when(interviewDao.countPendingGroupByCycle()).thenReturn(List.of(good, bad));

        List<InterviewPendingCycleCount> counts = service.pendingCountByCycle();

        assertEquals(1, counts.size());
        assertEquals("c1", counts.get(0).getCycleId());
        assertEquals(3, counts.get(0).getCount());
    }

    @Test
    void myParticipation_mapsLocatorIdsOnlyAfterRaterOnlyScoping() {
        //P6-8 收口：摘要只承载定位三键，身份布尔已移除（SQL 只回点评人记录）
        Map<String, Object> firstRow = new HashMap<>();
        firstRow.put("INTERVIEWID", "i1");
        firstRow.put("CYCLEID", "c1");
        firstRow.put("SHEETID", "s1");
        firstRow.put("INTERVIEWERKEY", "manager");
        Map<String, Object> secondRow = new HashMap<>();
        secondRow.put("INTERVIEWID", "i2");
        secondRow.put("CYCLEID", "c2");
        secondRow.put("SHEETID", "s2");
        secondRow.put("INTERVIEWERKEY", "manager");
        when(interviewDao.findParticipantBrief(eq("manager"), anyList()))
                .thenReturn(List.of(firstRow, secondRow));

        List<InterviewParticipantBrief> briefs = service.myParticipation("manager", List.of("c1", "c2"));

        assertEquals(2, briefs.size());
        assertEquals("i1", briefs.get(0).getInterviewId());
        assertEquals("s1", briefs.get(0).getSheetId());
        assertEquals("c2", briefs.get(1).getCycleId());
        assertEquals("s2", briefs.get(1).getSheetId());
    }
}
