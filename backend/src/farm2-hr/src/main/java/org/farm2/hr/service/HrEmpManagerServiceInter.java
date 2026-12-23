package org.farm2.hr.service;

import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.dto.ManagerChangeDto;
import org.farm2.hr.dto.ManagerCorrectDto;
import org.farm2.hr.dto.UpChainView;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

/**
 * 员工汇报关系（只追加留痕，与任职变动解耦）
 *
 * @author farm2-hr
 */
public interface HrEmpManagerServiceInter {

    /** 变更直属上级（旧记录填 ENDDATE + 插入新记录，事务内单一有效汇报校验） */
    public HrEmpManager changeManager(ManagerChangeDto dto);

    /** 历史纠错（旧记录 STATE='0' 作废 + 重开一条正确记录） */
    public HrEmpManager correct(ManagerCorrectDto dto);

    /** 当前有效汇报关系（USERKEY + STATE='1' + ENDDATE='NONE'），无则 null */
    public HrEmpManager getCurrentManager(String userkey);

    /**
     * 汇报链走查（只读，F2a-1）：从 userkey 的直属上级起，沿有效汇报线
     * （STATE='1' + ENDDATE='NONE'）逐跳上行，返回不含本人的上级登录名有序序列与终止原因。
     * seen 防环、中游缺线判断裂、MAX_CHAIN_DEPTH 兜底防超长脏数据链；全程不写库。
     */
    public UpChainView findFirstUpChain(String userkey);

    /**
     * 下链走查（只读，P6-1 人才盘点圈人，TR-35）：给主管登录名，返回其下属登录名集合（不含主管本人）。
     * directOnly=true 只取直接下属一层；false 沿有效汇报线（STATE='1'+ENDDATE='NONE'）逐层 BFS 全层级，
     * seen 防环、MAX_CHAIN_DEPTH 兜底；自动线(RELTYPE=1)/手工线(RELTYPE=2)均纳入。全程不写库。
     * 主管 key 为空/NONE 返回空集合。
     */
    public java.util.Set<String> findSubChain(String managerKey, boolean directOnly);

    /** 结束当前有效汇报关系（填 ENDDATE；结束任职时同事务调用） */
    public void endCurrentManager(String userkey, String enddate, String note);

    /**
     * 定岗/调岗时的默认汇报关系（规则 8）：员工无有效汇报记录才创建——
     * managerkey 非空用之，否则按"任职机构负责人"推导，推导落空填 'NONE'；
     * 已有有效汇报记录则不触碰返回 null。
     */
    public HrEmpManager ensureDefaultManager(String userkey, String orgid, String startdate, String managerkey);

    /** 删除汇报关系（逻辑删 STATE='9'；当前有效记录禁止删除，应先换上级或结束任职） */
    public void delEmpManager(String id);

    /** 物理删除该用户全部汇报关系（管理员清理HR数据用，绕过只追加护栏） */
    public void purgeAllByUserkey(String userkey);

    /**
     * 级联重推导（规则 13）：某机构发生任职变动（定岗/调岗/结束任职）后，
     * 重写该机构【含子孙机构】员工的"自动推导"汇报关系——推导结果变化的结束旧线开新线、
     * 原本落空的在负责人到任后补建；手工指定的汇报关系不触碰。
     * 范围含子孙：推导沿机构树向上找负责人，父机构候选变化会影响子机构线的推导结果。
     *
     * @param orgid      发生变动的机构
     * @param effectDate 新汇报关系生效日（旧线结束于前一天）
     */
    public void rederiveAutoLines(String orgid, String effectDate);

    /**
     * 跨机构重推导所有"指向指定用户"的自动汇报线（负责人离职/被清理/跨机构调岗时用）：
     * 下级机构经父级负责人推导而来的线也能覆盖，避免悬空；手工线不触碰。
     *
     * @param managerkey 离开/变动的负责人登录名
     * @param effectDate 新线生效日（旧线结束于前一天）
     */
    public void rederiveLinesPointingTo(String managerkey, String effectDate);

    /**
     * 机构负责人推导（无"本人"语义场景，如空挂岗位基准求汇报人）：
     * 锚点为岗位职务——沿机构树逐圈子树找"职务级别严格高于锚点职务"的在任管理者
     * （机构就近优先：祖先本体→同层子机构→更高祖先），同职务级别互不指认，不排除任何人。
     *
     * @param orgid        起始机构
     * @param anchorDutyid 锚点职务 ID（null/NONE=无职务，级别0，任何挂职务者都合格）
     * @return 负责人登录名；全链无候选返回 "NONE"
     */
    public String deriveChargeOfOrg(String orgid, String anchorDutyid);

    /**
     * 管理端手动刷新（v0.8.4）：重推指定范围内员工的自动汇报线——
     * 手工线一律跳过、落空补建、推导变化结束旧线开新线（与级联同一 replaceAutoLine 口径）。
     * 用于岗位/职等/机构等元数据编辑后收口口径变化（此类编辑不自动级联），亦可修复存量不一致。
     *
     * @param orgid 起始机构（含子孙，TREECODE 前缀圈定）；空/NONE=全量
     * @return 统计 {total 重推人数, adjusted 调整, created 补建, unchanged 无变化, skippedManual 跳过手工线}
     */
    public java.util.Map<String, Integer> rederiveScope(String orgid);

    /**
     * 员工"有效职等"数值解析（智能体数据权限专用，M2）：
     * 当前主岗 → 岗位所挂职务若配了管理职等优先取之，否则回退岗位专业职等 → HrJobGrade.levelnum。
     * 无主岗 / 职等未维护（NONE/缺失/职等行被删）一律返回哨兵 Integer.MAX_VALUE-1（比任何真实职等大）。
     * 注意与汇报推导链路的两套语义有意区分：汇报推导 currentUserDutyLevel 只认职务级别（无职务=0），
     * 本方法含职务优先的职等解析——汇报推导不切换，本方法仅供权限视野比较使用。
     * （当前权限链路实际走批量 SQL findMainGradeInfos，本方法为单人解析预留，勿与批量口径双轨演进。）
     *
     * @param userkey 员工登录名
     * @return 有效职等数值（levelnum 越大职等越高）；无法解析返回哨兵
     */
    public int resolveEffectiveGradeNum(String userkey);

    public HrEmpManager getEmpManagerById(String id);

    public DataResult searchEmpManager(DataQuery query);

    public int getNum(DataQuery query);
}
