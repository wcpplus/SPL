package org.farm2.perf.it;

import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfAiApps;
import org.farm2.perf.dao.*;
import org.farm2.perf.domain.NameRow;
import org.farm2.perf.domain.PerfInterview;
import org.farm2.perf.dto.interview.*;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.impl.ConfSnapshotParser;
import org.farm2.perf.service.impl.PerfInterviewAiMaterialBuilder;
import org.farm2.perf.service.impl.PerfInterviewServiceImpl;
import org.farm2.perf.service.resolve.PerfAppealHandlerResolver;
import org.junit.jupiter.api.*;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.*;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** P6-8 单方版真库：点评人单签自动完成、被点评人只读、重开再确认、删除回退；不启动8180。 */
class PerfInterviewIT extends AbstractPerfIT {
    private static final String PREFIX="ITR4F", TS="20261125100000";
    private TransactionTemplate transaction;
    private PerfCycleDao cycleDao;
    private PerfInterviewServiceImpl service;
    private org.farm2.perf.service.PerfResultServiceInter resultService;
    private org.farm2.perf.analysis.service.PerfAnalysisServiceInter analysisService;

    @BeforeEach void initRealService() {
        DataSource dataSource=sessionFactory().getConfiguration().getEnvironment().getDataSource();
        Configuration configuration=new Configuration(new Environment("r4f-it",new SpringManagedTransactionFactory(),dataSource));
        configuration.addMapper(PerfInterviewMapper.class);configuration.addMapper(PerfSheetMapper.class);
        configuration.addMapper(PerfCycleMapper.class);configuration.addMapper(PerfProjectMapper.class);
        SqlSessionFactory factory=new SqlSessionFactoryBuilder().build(configuration);
        SqlSessionTemplate session=new SqlSessionTemplate(factory);
        transaction=new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        PerfInterviewDao interviewDao=new PerfInterviewDao();PerfSheetDao sheetDao=new PerfSheetDao();
        cycleDao=new PerfCycleDao();PerfProjectDao projectDao=new PerfProjectDao();
        ReflectionTestUtils.setField(interviewDao,"interviewMapper",session.getMapper(PerfInterviewMapper.class));
        ReflectionTestUtils.setField(sheetDao,"perfSheetMapper",session.getMapper(PerfSheetMapper.class));
        ReflectionTestUtils.setField(cycleDao,"perfCycleMapper",session.getMapper(PerfCycleMapper.class));
        ReflectionTestUtils.setField(projectDao,"perfProjectMapper",session.getMapper(PerfProjectMapper.class));
        PerfAppealHandlerResolver resolver=mock(PerfAppealHandlerResolver.class);
        when(resolver.isEnabledHolder(anyString(),anyString())).thenReturn(true);
        //P7-2：两个结果服务构造极重（全量重算器），IT 只验证真实 readContext 链路与身份闸，素材内容由 Builder 单测锁死
        resultService=mock(org.farm2.perf.service.PerfResultServiceInter.class);
        analysisService=mock(org.farm2.perf.analysis.service.PerfAnalysisServiceInter.class);
        service=new PerfInterviewServiceImpl(interviewDao,sheetDao,cycleDao,projectDao,
                mock(PerfAuditServiceInter.class),resolver,new ConfSnapshotParser(),
                resultService,analysisService,new PerfInterviewAiMaterialBuilder());
        ReflectionTestUtils.setField(service,"self",service);
        //P8-4 事件发射器为字段注入，IT 装配补 mock（既有缺口，非此补全整组 IT 均 NPE）
        ReflectionTestUtils.setField(service,"eventEmitter",mock(org.farm2.perf.event.PerfEventEmitter.class));
        try {ensureRealUser("rater");ensureRealUser("employee");ensureRealUser("other");}
        catch (SQLException e) {throw new RuntimeException(e);}
        loginAs("manager");
    }
    @AfterEach void clean() throws SQLException {
        try(Statement st=rawConnection().createStatement()){
            st.executeUpdate("DELETE FROM PERF_INTERVIEW WHERE ID LIKE '"+PREFIX+"%' OR CYCLEID LIKE '"+PREFIX+"%'");
            st.executeUpdate("DELETE FROM PERF_SHEET WHERE ID LIKE '"+PREFIX+"%' OR CYCLEID LIKE '"+PREFIX+"%'");
            st.executeUpdate("DELETE FROM PERF_CYCLE WHERE ID LIKE '"+PREFIX+"%'");
            st.executeUpdate("DELETE FROM FARM2_LOCAL_USER WHERE ID LIKE '"+PREFIX+"%'");
        }
    }

    @Test void raterSingleSign_autoComplete_reopenKeepsContent_deleteAndSelfReadd() throws SQLException {
        String cycleId=id("C1"),sheetId=id("S1");
        seedCycle(cycleId);seedSheet(sheetId,cycleId,"employee","7","0","rater");
        String interviewId=assign(sheetId,"rater");
        saveRater(interviewId,"rater","<p>点评面谈正文</p>","20261125");
        //P6-8 收口：被点评人进不了参与口（未完成/完成都一样被身份硬校拒绝）
        assertThrows(RuntimeException.class,()->service.participantDetail(interviewId,"employee"));
        //未完成：考核结果窗的点评卡片对本人也不出现
        assertNull(service.resultCardBySheet(sheetId,"employee",false));
        //被点评人没有写口
        PerfInterviewParticipantSaveDto edit=new PerfInterviewParticipantSaveDto();
        edit.setExpectedContentRev(1);edit.setContent("<p>员工伪造</p>");
        RuntimeException denied=assertThrows(RuntimeException.class,
                ()->inTx(()->service.saveParticipant(interviewId,edit,"employee")));
        assertTrue(denied.getMessage().contains("只有点评人"));
        //点评人单签即完成，正常考核表 7→8
        PerfInterviewView completed=signRater(interviewId,"rater");
        assertNotNull(completed.getFinishTime());assertEquals("8",completed.getSheetState());
        assertEquals("1",completed.getRaterSign());
        //完成后被点评人仍进不了参与口，但可经考核结果窗的点评卡片只读查看（本人零门槛）
        assertThrows(RuntimeException.class,()->service.participantDetail(interviewId,"employee"));
        InterviewResultCardView card=service.resultCardBySheet(sheetId,"employee",false);
        assertNotNull(card);assertEquals("<p>点评面谈正文</p>",card.getRaterContent());
        assertEquals(interviewId,card.getId());
        //完成即锁定：点评人再保存被只读闸拒绝
        RuntimeException locked=assertThrows(RuntimeException.class,
                ()->inTx(()->service.saveParticipant(interviewId,edit,"rater")));
        assertTrue(locked.getMessage().contains("只读"));
        //被点评人确认也被身份闸拒绝
        PerfInterviewSignDto employeeSign=new PerfInterviewSignDto();
        employeeSign.setExpectedContentRev(completed.getContentRev());
        assertThrows(RuntimeException.class,()->inTx(()->service.sign(interviewId,employeeSign,"employee")));

        //管理员重开：正文保留、确认失效、考核表 8→7
        PerfInterviewReopenDto reopen=new PerfInterviewReopenDto();reopen.setReason("内容需要更正");
        PerfInterviewView reopened=inTx(()->service.reopen(interviewId,reopen));
        assertNull(reopened.getFinishTime());assertEquals("7",reopened.getSheetState());
        assertEquals("0",reopened.getRaterSign());
        assertEquals("<p>点评面谈正文</p>",reopened.getRaterContent());
        //重开后点评卡片再次对本人隐藏（未完成）
        assertNull(service.resultCardBySheet(sheetId,"employee",false));
        signRater(interviewId,"rater");
        assertNotNull(service.participantDetail(interviewId,"rater").getFinishTime());

        //完成记录删除：同事务回退考核表，可重新添加
        inTx(()->service.deleteOne(interviewId,"测试完成删除"));
        assertEquals("7",readSheetState(sheetId));assertEquals(0,countInterview(sheetId));

        //自我点评面谈：同一账号兼两边，退化为单卡单签
        String newId=assign(sheetId,"employee");
        assertNotEquals(interviewId,newId);assertEquals(1,countInterview(sheetId));
        saveRater(newId,"employee","<p>自我点评面谈记录</p>","20261126");
        PerfInterviewView selfView=service.participantDetail(newId,"employee");
        assertEquals("<p>自我点评面谈记录</p>",selfView.getRaterContent());
        signRater(newId,"employee");
        assertNotNull(service.participantDetail(newId,"employee").getFinishTime());
        assertEquals("8",readSheetState(sheetId));
    }

    @Test void participant_scopeAndVersionAndHtmlCleaning() throws SQLException {
        String cycleId=id("C2"),sheetId=id("S2");seedCycle(cycleId);seedSheet(sheetId,cycleId,"employee","7","0","rater");
        String interviewId=assign(sheetId,"rater");
        //P6-8 收口：菜单列表只认点评人，被点评人与无关人员都是 0
        assertEquals(1,service.participants(cycleId,null,1,20,"rater").totalSize());
        assertEquals(0,service.participants(cycleId,null,1,20,"employee").totalSize());
        assertEquals(0,service.participants(cycleId,null,1,20,"outsider").totalSize());
        assertThrows(RuntimeException.class,()->service.participantDetail(interviewId,"outsider"));
        assertThrows(RuntimeException.class,()->service.participantDetail(interviewId,"employee"));
        PerfInterviewView saved=saveRater(interviewId,"rater",
                "<p onclick='bad()'>点评面谈</p><script>alert(1)</script>","20261125");
        assertEquals("<p>点评面谈</p>",saved.getRaterContent());
        //管理端详情不受参与身份限制，始终可见正文
        assertEquals("<p>点评面谈</p>",service.manageDetailBySheet(sheetId).getRaterContent());
        //完成后被点评人经结果卡片只读可见；他人无 147 被拒、持 147 可见
        signRater(interviewId,"rater");
        InterviewResultCardView ownerCard=service.resultCardBySheet(sheetId,"employee",false);
        assertNotNull(ownerCard);assertEquals("<p>点评面谈</p>",ownerCard.getRaterContent());
        assertThrows(RuntimeException.class,()->service.resultCardBySheet(sheetId,"other",false));
        InterviewResultCardView otherCard=service.resultCardBySheet(sheetId,"other",true);
        assertNotNull(otherCard);assertEquals("rater",otherCard.getInterviewerKey());
        PerfInterviewParticipantSaveDto stale=new PerfInterviewParticipantSaveDto();stale.setExpectedContentRev(0);
        stale.setContent("<p>旧页面覆盖</p>");
        assertThrows(RuntimeException.class,()->inTx(()->service.saveParticipant(interviewId,stale,"rater")));
        PerfInterviewSignDto oldSign=new PerfInterviewSignDto();oldSign.setExpectedContentRev(0);
        assertThrows(RuntimeException.class,()->inTx(()->service.sign(interviewId,oldSign,"rater")));
        assertNull(service.participants(cycleId,null,1,20,"rater").rows().get(0).getRaterContent());
    }

    @Test void textColorAndHorizontalRule_surviveSaveAndReadback() throws SQLException {
        String cycleId=id("C6"),sheetId=id("S7");seedCycle(cycleId);seedSheet(sheetId,cycleId,"employee","7","0","rater");
        String interviewId=assign(sheetId,"rater");
        PerfInterviewView saved=saveRater(interviewId,"rater",
                "<p><span style='color: rgb(239, 109, 89); position: fixed'>重点</span></p><hr>","20261126");
        String expected="<p><span style=\"color: #ef6d59\">重点</span></p>";
        assertNotNull(saved.getRaterContent());assertTrue(saved.getRaterContent().startsWith(expected));
        assertTrue(saved.getRaterContent().contains("<hr>"));
        assertEquals(saved.getRaterContent(),service.manageDetailBySheet(sheetId).getRaterContent());
    }

    @Test void generateForCycle_managerMissingDoesNotBlockAndIsIdempotent() throws SQLException {
        String cycleId=id("C3"),one=id("S3"),two=id("S4");
        seedCycle(cycleId);seedSheet(one,cycleId,"employee","7","0","rater");
        seedSheet(two,cycleId,"other","9","2","NONE");
        setConf(cycleId,"{\"version\":4,\"project\":{\"interviewMode\":\"1\"}}");
        var cycleRow=cycleDao.findById(cycleId);
        var result=service.generateForCycle(cycleRow);
        assertEquals(2,result.get("created"));assertEquals(1,result.get("missing"));
        assertEquals(0,service.generateForCycle(cycleRow).get("created"));
        assertEquals(1,countInterview(one));assertEquals(1,countInterview(two));
        assertNull(readInterviewBySheet(two).getInterviewerkey());
        setConf(cycleId,"{\"version\":4,\"project\":{\"interviewMode\":\"0\"}}");
        assertEquals(0,service.generateForCycle(cycleRow).get("created"));
    }

    @Test void specialSheet_raterConfirmAndReopenAlwaysStayNine() throws SQLException {
        String cycleId=id("C4"),sheetId=id("S5");seedCycle(cycleId);seedSheet(sheetId,cycleId,"employee","9","2","rater");
        String id=assign(sheetId,"rater");
        saveRater(id,"rater","<p>正文</p>","20261125");
        PerfInterviewView completed=signRater(id,"rater");
        assertNotNull(completed.getFinishTime());assertEquals("9",completed.getSheetState());
        PerfInterviewReopenDto reopen=new PerfInterviewReopenDto();reopen.setReason("更正内容");
        PerfInterviewView reopened=inTx(()->service.reopen(id,reopen));
        assertNull(reopened.getFinishTime());assertEquals("9",reopened.getSheetState());
        assertEquals("0",reopened.getRaterSign());
        assertEquals("<p>正文</p>",reopened.getRaterContent());
        signRater(id,"rater");
        assertNotNull(service.participantDetail(id,"rater").getFinishTime());
        assertEquals("9",readSheetState(sheetId));
        //特殊处理表完成后员工结果卡片同样可见，表态仍为 9
        InterviewResultCardView specialCard=service.resultCardBySheet(sheetId,"employee",false);
        assertNotNull(specialCard);assertEquals("<p>正文</p>",specialCard.getRaterContent());
    }

    @Test void aiMaterial_identityGate_specialSheetCompatible_andLockRejects() throws SQLException {
        //正常表 + 无成绩最小视图（特殊/离职形态），真实 Builder 验证 readContext 全闸与兜底句
        String cycleId=id("C9"),sheetId=id("SA");
        seedCycle(cycleId);seedSheet(sheetId,cycleId,"employee","7","0","rater");
        String interviewId=assign(sheetId,"rater");
        when(resultService.viewBySheetId(sheetId)).thenReturn(noScoreView("R4F"+cycleId));
        when(analysisService.sheetHistory(sheetId)).thenReturn(new PerfMineHistoryView());
        //越权先测：被点评人与无关账号在结果服务调用前即被记录级身份硬闸拒绝
        assertThrows(RuntimeException.class,()->service.aiMaterial(interviewId,"employee"));
        assertThrows(RuntimeException.class,()->service.aiMaterial(interviewId,"outsider"));
        verify(resultService,never()).viewBySheetId(anyString());
        //点评人成功：应用 key、兜底句、无历史句、篇幅自洽
        PerfInterviewAiMaterialView material=service.aiMaterial(interviewId,"rater");
        assertEquals(PerfAiApps.APP_PERF_INTERVIEW,material.getAppKey());
        assertTrue(material.getMaterialText().contains("无考核成绩"));
        assertTrue(material.getMaterialText().contains("暂无历史考核结果"));
        assertEquals(material.getMaterialText().length(),material.getMaterialLength());
        //特殊处理表（sstate=9）readContext 兼容，不炸（无成绩兜底由单测/本用例共同担保）
        String spCycle=id("CA"),spSheet=id("SB");
        seedCycle(spCycle);seedSheet(spSheet,spCycle,"employee","9","2","rater");
        String spInterview=assign(spSheet,"rater");
        PerfMineResultView spView=noScoreView("R4F"+spCycle);
        spView.setExempttype("2");
        when(resultService.viewBySheetId(spSheet)).thenReturn(spView);
        when(analysisService.sheetHistory(spSheet)).thenReturn(new PerfMineHistoryView());
        PerfInterviewAiMaterialView spMaterial=service.aiMaterial(spInterview,"rater");
        assertTrue(spMaterial.getMaterialText().contains("类型码 2"));
        //确认提交后再请求 → 锁定拒绝
        signRater(interviewId,"rater");
        RuntimeException locked=assertThrows(RuntimeException.class,
                ()->service.aiMaterial(interviewId,"rater"));
        assertTrue(locked.getMessage().contains("锁定"));
    }

    @Test void interviewResult_raterGetsStrippedBundle_outsiderRejected() throws SQLException {
        String cycleId=id("CB"),sheetId=id("SC");
        seedCycle(cycleId);seedSheet(sheetId,cycleId,"employee","7","0","rater");
        String interviewId=assign(sheetId,"rater");
        PerfMineResultView full=noScoreView("R4F"+cycleId);
        full.getScoreRows().add(new PerfMineResultView.ScoreRow());
        full.getSharedRows().add(new PerfMineResultView.SharedRow());
        PerfMineHistoryView history=new PerfMineHistoryView();
        when(resultService.viewBySheetId(sheetId)).thenReturn(full);
        when(analysisService.sheetHistory(sheetId)).thenReturn(history);
        //被点评人/无关账号在记录级身份闸被拒
        assertThrows(RuntimeException.class,()->service.interviewResult(interviewId,"employee"));
        //点评人拿到聚合视图：票行剥离、历史带回
        PerfInterviewResultView bundle=service.interviewResult(interviewId,"rater");
        assertTrue(bundle.getResult().getScoreRows().isEmpty());
        assertTrue(bundle.getResult().getSharedRows().isEmpty());
        assertTrue(bundle.getResult().getFileMetas().isEmpty());
        assertSame(history,bundle.getHistory());
    }

    /** P7-2 IT 夹具：无成绩的最小结果视图（totalscore=null，scheme/result 均不挂，验 Builder 空安全） */
    private PerfMineResultView noScoreView(String cycleName){
        PerfMineResultView view=new PerfMineResultView();
        view.setObjname("员工");view.setCycleName(cycleName);
        view.setBeginDate("20260101");view.setEndDate("20261231");
        view.setExempttype("0");
        return view;
    }

    private String assign(String sheetId,String login){
        NameRow user=projectUser(login);if(user==null)throw new RuntimeException("测试账号不存在:"+login);
        PerfInterviewAssignDto dto=new PerfInterviewAssignDto();dto.setSheetIds(List.of(sheetId));dto.setInterviewerKey(login);
        return inTx(()->service.assign(dto)).get(0).getId();
    }

    @Test void blankInterviewDate_defaultsToSubmitDate_filledDateKept() throws SQLException {
        String cycleId=id("C7"),sheetId=id("S8");seedCycle(cycleId);seedSheet(sheetId,cycleId,"employee","7","0","rater");
        //场景一：日期留空，确认提交后兜底为提交当天（FINISHTIME 的 yyyyMMdd 前 8 位）
        String interviewId=assign(sheetId,"rater");
        saveRater(interviewId,"rater","<p>无日期点评</p>",null);
        assertNull(service.participantDetail(interviewId,"rater").getIntvDate());
        PerfInterviewView completed=signRater(interviewId,"rater");
        String submitDay=completed.getFinishTime().substring(0,8);
        assertEquals(submitDay,completed.getIntvDate());
        assertEquals(submitDay,readInterviewBySheet(sheetId).getIntvdate());
        //结果卡片同口径带出兜底日期
        InterviewResultCardView card=service.resultCardBySheet(sheetId,"employee",false);
        assertNotNull(card);assertEquals(submitDay,card.getIntvDate());

        //场景二：删除重建后手填日期，提交后保留手填值不被覆盖
        inTx(()->service.deleteOne(interviewId,"测试删后重建"));
        String second=assign(sheetId,"rater");
        saveRater(second,"rater","<p>有日期点评</p>","20260115");
        PerfInterviewView completed2=signRater(second,"rater");
        assertEquals("20260115",completed2.getIntvDate());
        assertEquals("20260115",readInterviewBySheet(sheetId).getIntvdate());
    }
    @Test
    void pendingInterviews_followLifecycleAndGlobalCountIncludesMissing() throws SQLException {
        String cycleId=id("C8"),sheetA=id("S9"),sheetB=id("ST");
        seedCycle(cycleId);
        seedSheet(sheetA,cycleId,"employee","7","0","rater");
        seedSheet(sheetB,cycleId,"other","7","0","NONE");
        //发布建档 mode=1：A 按 MGRKEY 落到 rater，B 上级 NONE 留缺口（INTERVIEWERKEY 为空）
        setConf(cycleId,"{\"version\":4,\"project\":{\"interviewMode\":\"1\"}}");
        var cycleRow=cycleDao.findById(cycleId);
        var gen=service.generateForCycle(cycleRow);
        assertEquals(2,gen.get("created"));
        assertEquals(1,gen.get("missing"));

        //HR 全局计数：两条未完成（含缺口），同周期汇总一行 count=2。
        //开发库可能存在其他周期的历史数据，按本周期 ID 过滤断言，不假设全库只有本行
        assertEquals(2, pendingCountOf(cycleId));

        //rater 个人待办只有 A；缺口记录不属于任何人，other 无待办
        List<InterviewTodoItemView> mine=service.myPendingInterviews("rater");
        assertEquals(1,mine.size());
        InterviewTodoItemView item=mine.get(0);
        assertEquals(sheetA,item.getSheetId());
        assertEquals("employee",item.getObjName());
        assertEquals("R4F"+cycleId,item.getCycleName());
        assertTrue(service.myPendingInterviews("other").isEmpty());

        //保存草稿未提交：仍是待办
        String interviewId=readInterviewBySheet(sheetA).getId();
        saveRater(interviewId,"rater","<p>草稿</p>",null);
        assertEquals(1,service.myPendingInterviews("rater").size());

        //确认提交后个人待办消失，全局只剩缺口 1 条
        signRater(interviewId,"rater");
        assertTrue(service.myPendingInterviews("rater").isEmpty());
        assertEquals(1,pendingCountOf(cycleId));

        //管理员重开后待办回来，全局回到 2
        PerfInterviewReopenDto reopen=new PerfInterviewReopenDto();
        reopen.setReason("内容更正");
        inTx(()->service.reopen(interviewId,reopen));
        assertEquals(1,service.myPendingInterviews("rater").size());
        assertEquals(2,pendingCountOf(cycleId));
    }

    /** 取指定周期的全局未完成点评面谈数，隔离开发库其他周期的历史数据 */
    private int pendingCountOf(String cycleId) {
        return service.pendingCountByCycle().stream()
                .filter(c -> cycleId.equals(c.getCycleId()))
                .map(InterviewPendingCycleCount::getCount)
                .findFirst().orElse(0);
    }

    private PerfInterviewView saveRater(String id,String login,String content,String date){
        PerfInterviewView current=service.participantDetail(id,login);
        PerfInterviewParticipantSaveDto dto=new PerfInterviewParticipantSaveDto();
        dto.setExpectedContentRev(current.getContentRev());
        dto.setContent(content);dto.setIntvDate(date);
        return inTx(()->service.saveParticipant(id,dto,login));
    }
    private PerfInterviewView signRater(String id,String login){
        PerfInterviewView current=service.participantDetail(id,login);
        PerfInterviewSignDto dto=new PerfInterviewSignDto();
        dto.setExpectedContentRev(current.getContentRev());
        return inTx(()->service.sign(id,dto,login));
    }
    private NameRow projectUser(String login){
        try(PreparedStatement ps=rawConnection().prepareStatement("SELECT LOGINNAME,NAME FROM FARM2_LOCAL_USER WHERE LOGINNAME=? AND STATE='1' AND TYPE!='9'")){
            ps.setString(1,login);try(ResultSet rs=ps.executeQuery()){if(!rs.next())return null;NameRow n=new NameRow();n.setUserkey(rs.getString(1));n.setName(rs.getString(2));return n;}
        }catch(SQLException e){throw new RuntimeException(e);}
    }
    private void ensureRealUser(String login) throws SQLException {
        try(PreparedStatement check=rawConnection().prepareStatement("SELECT ID FROM FARM2_LOCAL_USER WHERE LOGINNAME=?")){
            check.setString(1,login);try(ResultSet rs=check.executeQuery()){if(rs.next())return;}
        }
        try(PreparedStatement ps=rawConnection().prepareStatement(
                "INSERT INTO FARM2_LOCAL_USER (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,PASSWORD,ENCODE,TYPE,LOGINNAME,NAME,STATE,PHOTOID) "
                        + "VALUES (?,?,?,?,?,'x','x','1',?,?, '1','NONE')")){
            ps.setString(1,PREFIX+"-USR-"+login);ps.setString(2,TS);ps.setString(3,TS);ps.setString(4,LOGIN);ps.setString(5,LOGIN);
            ps.setString(6,login);ps.setString(7,login);ps.executeUpdate();
        }
    }
    private <T>T inTx(Supplier<T> action){return transaction.execute(status->action.get());}
    private String id(String suffix){String raw=UUID.randomUUID().toString().replace("-","");return PREFIX+raw.substring(0,27-suffix.length())+suffix;}
    private void seedCycle(String id) throws SQLException {
        try(PreparedStatement ps=rawConnection().prepareStatement("INSERT INTO PERF_CYCLE(ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,NAME,BEGINDATE,ENDDATE,CSTATE,CONFJSON) VALUES(?,?,?,?,?,'1',?,?,?,?,'7','{}')")){
            ps.setString(1,id);ps.setString(2,TS);ps.setString(3,TS);ps.setString(4,LOGIN);ps.setString(5,LOGIN);ps.setString(6,id);ps.setString(7,"R4F"+id);ps.setString(8,"20261101");ps.setString(9,"20261130");ps.executeUpdate();
        }
    }
    private void seedSheet(String id,String cycleId,String objkey,String state,String exempt,String manager) throws SQLException {
        try(PreparedStatement ps=rawConnection().prepareStatement("INSERT INTO PERF_SHEET(ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,STATE,CYCLEID,OBJKEY,OBJNAME,ORGNAME,SSTATE,EXEMPTTYPE,MGRKEY) VALUES(?,?,?,?,?,?,?,'1',?,?,?,?,?,?,?)")){
            ps.setString(1,id);ps.setString(2,TS);ps.setString(3,TS);ps.setString(4,LOGIN);ps.setString(5,LOGIN);ps.setString(6,"IT");ps.setString(7,"IT");ps.setString(8,cycleId);ps.setString(9,objkey);ps.setString(10,objkey);ps.setString(11,"IT机构");ps.setString(12,state);ps.setString(13,exempt);ps.setString(14,manager);ps.executeUpdate();
        }
    }
    private String readSheetState(String id) throws SQLException {try(PreparedStatement ps=rawConnection().prepareStatement("SELECT SSTATE FROM PERF_SHEET WHERE ID=?")){ps.setString(1,id);try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next());return rs.getString(1);}}}
    private int countInterview(String sheetId) throws SQLException {try(PreparedStatement ps=rawConnection().prepareStatement("SELECT COUNT(1) FROM PERF_INTERVIEW WHERE SHEETID=?")){ps.setString(1,sheetId);try(ResultSet rs=ps.executeQuery()){rs.next();return rs.getInt(1);}}}
    private PerfInterview readInterviewBySheet(String sheetId){try(var session=sessionFactory().openSession(true)){return session.getMapper(PerfInterviewMapper.class).findBySheetId(sheetId);}}
    private void setConf(String id,String json) throws SQLException {try(PreparedStatement ps=rawConnection().prepareStatement("UPDATE PERF_CYCLE SET CONFJSON=? WHERE ID=?")){ps.setString(1,json);ps.setString(2,id);ps.executeUpdate();}}
    private static void loginAs(String login){FarmUserContext user=new FarmUserContext();user.setLoginname(login);user.setName(login);user.setType("1");FarmUserContextLoader.put(user);}
}
