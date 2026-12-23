package org.farm2.perf.service;

import org.farm2.perf.domain.PerfCheckin;
import org.farm2.perf.dto.process.CheckinSaveDto;

import java.util.List;

/**
 * 过程沟通（check-in）服务（F4，D-86 纯员工本人自助）。
 *
 * <p>三条读路径权限口径不同：/mine 与写路径强制 sheet.OBJKEY=登录人属主硬条；
 * /view 走评价任务（etask）属主+实名双硬条；/list 是管理员端点，服务层不加属主条，
 * 横向越权由点码 perfCheckin.query 在注解层拦（L5 分层纪律）。
 *
 * @author farm2-perf
 */
public interface PerfCheckinServiceInter {

    /** 员工查本人考核表的过程沟通时间线（属主硬条，按登记时间升序） */
    List<PerfCheckin> listMine(String sheetId, String loginname);

    /** 评价人在评分窗查被评人时间线（etask 属主+匿名拒绝双硬条） */
    List<PerfCheckin> listForView(String etaskId, String loginname);

    /** 管理员按考核表查时间线（仅点码层拦，无属主条） */
    List<PerfCheckin> listForAdmin(String sheetId);

    /** 登记一条过程沟通，返回新记录 ID */
    String create(CheckinSaveDto dto, String loginname);

    /** 修改本人登记的过程沟通（仅创建人；progress 传 null=显式清空） */
    void update(String id, CheckinSaveDto dto, String loginname);

    /** 物理删除本人登记的过程沟通（仅创建人） */
    void delete(String id, String loginname);
}
