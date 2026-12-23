package org.farm2.perf.service;

import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.dto.PerfRruleSaveDto;

import java.util.List;

/**
 * 结果运用规则维护（P2-F7，仅项目级；P2 只配置不发射事件）。
 *
 * @author farm2-perf
 */
public interface PerfRruleServiceInter {

    /** 项目内全部规则（位次升序） */
    List<PerfRrule> listByProject(String projectId);

    /** 新建规则（落项目末位） */
    PerfRrule addRow(PerfRruleSaveDto dto);

    /** 编辑规则（projectid 创建锁定；携带 sortcode 时同项目重排） */
    void editRow(String id, PerfRruleSaveDto dto);

    /** 删除规则（同项目收编位次） */
    void deleteRow(String id);
}
