package org.farm2.perf.service;

import org.farm2.perf.dto.rater.RaterAvoidDto;
import org.farm2.perf.dto.rater.RaterMatch;
import org.farm2.perf.dto.rater.RaterPickResult;
import org.farm2.perf.dto.rater.RaterStateDto;
import org.farm2.perf.dto.rater.RaterTemplateDto;
import org.farm2.perf.dto.rater.RaterTemplateResult;
import org.farm2.tools.db.DataResult;

/**
 * 360 圈定工作台服务（F2b）：名单态状态机（候选 1/选中 2/回避 3）+ 圈定模板。
 * 全部写操作要求周期可运维（CSTATE 2~6）且 360 组未因引用评价组关窗而冻结；逐行审计。
 *
 * @author farm2-perf
 */
public interface PerfRaterPickServiceInter {

    /**
     * 名单分页查询：基础谓词（组/被评人/名单态/关键字）+ 增强筛选
     * （账号状态/机构子树/操作来源/不足警示），当页富化账号状态与主岗机构名。
     */
    DataResult queryRaterPage(RaterMatch match, Integer page, Integer pageSize);

    /** 圈入（→2）/ 取消圈定、撤销回避（→1）；返回变更行数与同事务任务对账摘要 */
    RaterPickResult changeState(RaterStateDto dto);

    /** 回避（→3，必填原因）；返回变更行数与同事务任务对账摘要 */
    RaterPickResult avoid(RaterAvoidDto dto);

    /** 模板应用预览（只读不落库，与执行同构计数） */
    RaterTemplateResult previewTemplate(RaterTemplateDto dto);

    /** 模板覆盖对齐执行；返回逐被评人变更明细 */
    RaterTemplateResult applyTemplate(RaterTemplateDto dto);
}
