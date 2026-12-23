package org.farm2.perf.service;

import org.farm2.perf.dto.appeal.AppealVersionView;
import org.farm2.perf.dto.appeal.HandlerAppealView;
import org.farm2.perf.dto.appeal.HandlerCandidateView;
import org.farm2.perf.dto.appeal.HandlerTaskPageResult;
import org.farm2.perf.dto.appeal.HandlerTaskView;
import org.farm2.perf.dto.appeal.MineAppealView;
import org.farm2.perf.dto.appeal.PerfAppealDraftRequest;
import org.farm2.perf.dto.appeal.PerfAppealDraftView;
import org.farm2.perf.dto.appeal.PerfAppealFinishRequest;
import org.farm2.perf.dto.appeal.PerfAppealFinishView;
import org.farm2.perf.dto.appeal.PerfAppealPreviewView;
import org.farm2.perf.dto.appeal.PerfAppealRestoreRequest;
import org.farm2.perf.dto.appeal.PerfAppealRestoreView;
import org.farm2.perf.dto.appeal.PerfAppealReturnRequest;
import org.farm2.perf.dto.appeal.PerfAppealAssignRequest;
import org.farm2.perf.dto.appeal.PerfAppealBatchPurgeRequest;
import org.farm2.perf.dto.appeal.PerfAppealBatchVoidRequest;
import org.farm2.perf.dto.appeal.PerfAppealCreateRequest;
import org.farm2.perf.dto.appeal.PerfAppealProxyRequest;
import org.farm2.perf.dto.appeal.PerfAppealVoidRequest;
import org.farm2.perf.dto.appeal.ReceiptDetailView;
import org.farm2.perf.dto.appeal.ReceiptPageResult;
import org.farm2.perf.dto.cycle.PerfBatchResult;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.tools.db.DataQuery;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 申诉工单服务（P5-R3）。R3a 交付员工侧端点 1~5 与代登记端点；
 * R3b 交付受理总台端点 6~10；处理办结（11~18）随 R3c 追加。
 *
 * @author farm2-perf
 */
public interface PerfAppealServiceInter {

    /** 端点 1：本人提交申诉（资格硬校＋受理期闸＋证据注册＋SUBMIT 事件）。 */
    IdResult createMine(PerfAppealCreateRequest request, String loginname);

    /** 端点 2：受理台代登记（SOURCE=2，资格校验与本人同尺；界面 R3b 交付）。 */
    IdResult proxy(PerfAppealProxyRequest request, String operator);

    /** 端点 3 列表：本人申诉（cycleId 可空=跨周期；轻量视图，不含时间线/证据明细）。 */
    List<MineAppealView> mineList(String loginname, String cycleId);

    /** 端点 3 详情：本人单条（属主硬条；装配进度时间线与证据明细）。 */
    MineAppealView mineDetail(String appealId, String loginname);

    /** 端点 4：本人撤回（仅 1 态、SOURCE=1、本人三谓词条件 UPDATE）。 */
    void withdraw(String appealId, String loginname);

    /** 端点 5：申诉证据上传（落临时文件，注册归属在提单事务内完成）。 */
    AttachmentView uploadEvidence(MultipartFile file);

    /** 端点 6：受理总台分页（DataQuery 规则过滤，默认 CTIME 倒序；实时 handlerCount/zeroHandler）。 */
    ReceiptPageResult receipts(DataQuery query);

    /** 端点 7：总台全过程详情（1~5 态，全日志与草稿快照授权面读取）。 */
    ReceiptDetailView receiptView(String appealId);

    /** 端点 8：启用＋持 perfAppeal.handle 的处理候选人。 */
    List<HandlerCandidateView> handlerCandidates();

    /** 端点 9：分派（1→2）/改派（2/3，旧草稿转日志留档），锁内重查。 */
    void assign(String appealId, PerfAppealAssignRequest request, String operator);

    /** 端点 10：受理台单笔作废（1/2/3 态，原因必填；三渠道共用 ASTATE=5+CANCELSOURCE=DESK）。 */
    void voidAppeal(String appealId, PerfAppealVoidRequest request, String operator);

    /** 批量作废：统一原因，逐单独立事务部分失败不连坐，回传每单成败（点码 132）。 */
    PerfBatchResult<Void> batchVoid(PerfAppealBatchVoidRequest request, String operator);

    /** 单条物理删除（仅 1/5 态；级联日志/快照块/附件归属，不可恢复）；批量经自代理逐单独立事务。 */
    void purgeOne(String appealId, String operator);

    /** 批量物理删除：逐单独立事务部分失败不连坐，回传每单成败（点码 133）。 */
    PerfBatchResult<Void> batchPurge(PerfAppealBatchPurgeRequest request, String operator);

    /**
     * R3d 删周期级联：逐工单清理草稿快照块（APPEAL/LOG 双属主）、证据附件归属、处理日志，
     * 最后按周期物理清空工单。由删周期主事务调用，任一失败整体回滚；该周期无工单时零操作。
     * 与 purgeOne 同清理顺序，但不做状态闸（能删的周期仅限待启动/已停止，工单均为死信）。
     * 本门面不碰 perf_audit：审计统一由删周期主流程开头的 PerfAuditService 级联清理，
     * 末尾另留 CYCLE.DELETE 追责行。
     */
    void cascadeDeleteCycle(String cycleId);

    /**
     * R3d 强停级联：在周期强停主事务持有的周期 X 锁内，扫描本周期全部未办结工单（ASTATE 1/2/3），
     * 按工单 ID 序逐单 FOR UPDATE 当前读并终止（CANCELSOURCE=STOP）：有草稿先转 LOG 留档、
     * 清草稿三列、释放 WORKGUARD、DRAFTEDITREV+1，CANCELREASON 拼线下救济提示；
     * 4 已办结/5 已终止不动、RESOLVERKEY 保留。返回实际终止单数（供周期审计 canceled_appeals），
     * 无未办结工单零操作。任一失败随主事务整体回滚。
     */
    int cancelOpenByCycleStop(String cycleId, String cycleName, String reason, String operator);

    /**
     * R3d 刀3 发布闸只读视图（GET /api/perfcycle/{id}/publish-gate 的申诉域装配）。
     * 回答"还在等什么"：双期限到期标志（now&gt;截止严格大于）、未办结申诉分档计数与明细
     * （工单/被考核人/状态/停留天数）、前三道闸综合放行；不含第④道结果完整性与发布动作（R4）。
     * 只读不加锁，周期不存在/骨架外抛异常。
     */
    org.farm2.perf.dto.publicity.PerfPublishGateView buildPublishGateView(String cycleId);

    /**
     * 端点 11：当前处理人任务分页（点码 131）。状态集合与检索条件由 Controller 翻译成参数化
     * SqlRule 放入 DataQuery，服务端再补骨架/RESOLVERKEY 属主硬条与默认排序，不信任前端规则；
     * 撤权/停用直调抛异常不放行。分页四字段与 DataResult 同构。
     */
    HandlerTaskPageResult tasks(DataQuery query, String loginname);

    /**
     * 端点 12：处理人办案视图（点码 131）。当前处理人硬条，覆盖工单 2~5 态与周期 6/7/8；
     * 内嵌与校准 sheet 同构的工作台数据（匿名脱敏单点），writable 预演写口闸结果。
     */
    HandlerAppealView handleView(String appealId, String loginname);

    /**
     * 端点 13：保存处理草稿（点码 131）。写口四步硬校＋条件 UPDATE（RESOLVERKEY/ASTATE/DRAFTEDITREV
     * 同句，0 行中文冲突）；每次重盖 DRAFTREV 续命，首存 2→3 翻转；大草稿分块，旧块按 SNAPID 作用域 GC。
     */
    PerfAppealDraftView saveDraft(String appealId, PerfAppealDraftRequest request, String loginname);

    /**
     * 端点 14：草稿试算预览（点码 131）。复用校准计算器三参留痕，返回全场影响与完整性预检；
     * 全场 RESULTREV 过期只警告不硬拒。不落库、不翻状态。
     */
    PerfAppealPreviewView previewDraft(String appealId, PerfAppealDraftRequest request, String loginname);

    /**
     * 端点 15：本考核表可恢复版本列表（点码 131）。写口硬校同草稿（当前处理人＋2/3 态＋周期 6），
     * 白名单裁剪，不下发快照定位等内部列。
     */
    List<AppealVersionView> restoreVersions(String appealId, String loginname);

    /**
     * 端点 16：历史版本恢复进当前草稿（点码 131）。版本 AFTERINPUT 与当前票行 diff 产出变更清单，
     * 动态行按真实 DYNID 重建、系数不恢复；覆盖逻辑草稿＋RESTORE 日志＋EDITREV+1，不产生结果版本。
     */
    PerfAppealRestoreView restore(String appealId, PerfAppealRestoreRequest request, String loginname);

    /**
     * 端点 17：退回受理（点码 131）。原因必填；草稿转日志留档后工单回 1 态、
     * RESOLVERKEY=NONE、WORKGUARD 释放、EDITREV+1；正式输入与结果不动，不发事件不出版本。
     */
    void returnAppeal(String appealId, PerfAppealReturnRequest request, String loginname);

    /**
     * 端点 18：办结（点码 131）。锁序 周期→sheet→appeal→原始值行→其他 sheet，锁内当前读硬校；
     * 委托公共内核重算落账：6 态平行写口、SOURCE=2 唯一版本（零修改也出"维持原值"版本）、
     * 内存全场完整性闸不过零写入回滚、coef 不参与；工单 2/3→4 收口（清 WORKGUARD/草稿、
     * 写 FINISHTIME/RESULT/VERSIONID、EDITREV+1），发 FINISH 事件（含被动受影响人，不含他人申诉内容）。
     */
    PerfAppealFinishView finish(String appealId, PerfAppealFinishRequest request, String loginname);
}
