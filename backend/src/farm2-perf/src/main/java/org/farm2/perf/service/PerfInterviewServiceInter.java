package org.farm2.perf.service;

import org.farm2.perf.dto.interview.*;
import org.farm2.perf.dto.process.IdResult;

import java.util.List;
import java.util.Map;

/** P6-8 单方版：考核结果管理、点评人办理/被点评人只读、发布内部建档三类接口严格分开。 */
public interface PerfInterviewServiceInter {

    PerfInterviewPage participants(String cycleId, String keyword, Integer page, Integer pageSize, String login);
    PerfInterviewView participantDetail(String id, String login);

    /**
     * 考核结果窗口的点评面谈卡片：按考核表取本人/他人已完成点评，未完成或无记录返 null。
     * 本人（考核表 OBJKEY=登录人）零门槛；他人须 canViewAnalysis=true（147 点码），否则无权。
     */
    InterviewResultCardView resultCardBySheet(String sheetId, String login, boolean canViewAnalysis);

    /**
     * 门户 E2：按周期集合批量查"我作为点评人"的办理摘要（只认 INTERVIEWERKEY），
     * 口径与 participants 同源（周期已发布且非归档）。cycleIds 为空返空表。
     */
    List<InterviewParticipantBrief> myParticipation(String login, List<String> cycleIds);

    /**
     * P6-9 门户员工待办：我作为点评人、尚未提交完成的点评面谈条目（FINISHTIME 为空）。
     * 口径与参与菜单同源（周期已发布且非归档、考核表有效）；已保存未确认同样算待办。
     */
    List<InterviewTodoItemView> myPendingInterviews(String login);

    /**
     * P6-9 HR 全局待办：按周期汇总未完成点评面谈数（含点评人空缺的缺口记录）。
     * 只覆盖已发布(7)非归档周期；无未完成记录返空表，装配端按缺省 0 处理。
     */
    List<InterviewPendingCycleCount> pendingCountByCycle();

    /** 点评人保存点评正文；被点评人无写口，服务层硬校 INTERVIEWERKEY 身份。 */
    PerfInterviewView saveParticipant(String id, PerfInterviewParticipantSaveDto dto, String login);

    /**
     * P7-2 智能点评素材：硬校「登录人=本条记录点评人」且记录未锁定后，
     * 拼装本次考核结果与同方案历次成绩为纯文本（汇总层+指标最终值，不含票行），并写审计。
     */
    PerfInterviewAiMaterialView aiMaterial(String id, String login);

    /**
     * P7-2 点评人视角考核结果：硬校「登录人=本条记录点评人」（锁定后仍可只读回看），
     * 返回剥票行的本场结果视图与同方案历次走势，不需要 147 分析查看权。
     */
    PerfInterviewResultView interviewResult(String id, String login);

    /** 点评人确认提交；单签有效即同事务自动完成，被点评人不参与确认。 */
    PerfInterviewView sign(String id, PerfInterviewSignDto dto, String login);

    PerfInterviewView manageDetailBySheet(String sheetId);
    List<IdResult> assign(PerfInterviewAssignDto dto);
    PerfInterviewView reopen(String id, PerfInterviewReopenDto dto);
    Map<String, Object> deleteOne(String id, String reason);
    List<Map<String, Object>> deleteBatch(PerfInterviewBatchDeleteDto dto);

    /** 发布事务内调用；返回生成数/缺失数，不依赖当前登录人。 */
    Map<String, Integer> generateForCycle(org.farm2.perf.domain.PerfCycle cycle);
}
