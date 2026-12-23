package org.farm2.hr.service;

import org.farm2.hr.domain.HrContract;
import org.farm2.hr.dto.HrContractExpire30dDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 劳动合同台账
 *
 * @author farm2-hr
 */
public interface HrContractServiceInter {

    /** 台账/门户通用关键字过滤（配合 DataQuery#setRuleAsSql("default", …)，值按 ALL 模糊）：姓名/登录名/合同编号 */
    String KEYWORD_FILTER_SQL = "and (B.NAME like ? or B.LOGINNAME like ? or A.CTNO like ?)";

    HrContract insertContractEntity(HrContract entity);

    HrContract editContractEntity(HrContract entity);

    void delContract(String id);

    HrContract getContractById(String id);

    List<HrContract> getContracts(DataQuery query);

    DataResult searchContract(DataQuery query);

    /**
     * 员工自助：本人有效合同分页查询（登录即可调，loginname 由 Controller 从登录上下文硬取）。
     * 与 {@link #searchContract} 的差异：前端传入规则整体丢弃（防越权，身份服务端定）、
     * 不走 HR_STATUS 分类器（离职/退休员工仍可查本人合同）；排序白名单与行富化口径完全一致。
     */
    DataResult searchMyContracts(String loginname, DataQuery query);

    int getContractNum(DataQuery query);

    int getNum(DataQuery query);

    /** 单行附件元数据反解（详情端点回显；键：id/title/filename/exname/filesize） */
    List<Map<String, Object>> resolveRowFiles(String rowId);

    /** 按来源键查有效合同行（D10 动作幂等锚 SRCKEY='FLW:实例ID'）；无行返回 null */
    HrContract getContractBySrckey(String srckey);

    /**
     * 门户合同 30 天到期聚合：窗口 (今天, 今天+30] 内有效未解除合同涉及的去重员工数与最早到期日；
     * activeUserKeys 为驾驶舱状态{1,2}的员工集合，空集合返回 {0, null}。
     */
    HrContractExpire30dDto countExpiringUsers30d(Collection<String> activeUserKeys);

    /**
     * 门户合同待办组：窗口 (今天, 今天+60] 内有效未解除合同的份数（一人多份各计 1）；
     * activeUserKeys 为驾驶舱状态{1,2}的员工集合，空集合返回 0。
     */
    int countExpiringContracts60d(Collection<String> activeUserKeys);
}
