package org.farm2.perf.service;

import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.dto.PerfRefprojectSaveDto;

import java.util.List;

/**
 * 引用组引用项目行维护（P2-F3.5 骨架；求值在 P4）。
 *
 * @author farm2-perf
 */
public interface PerfRefprojectServiceInter {

    /** 组内全部行（SORTCODE 升序） */
    List<PerfGroupRefproject> listByGroup(String groupId);

    /** 项目内全部引用行（/design） */
    List<PerfGroupRefproject> listByProject(String projectId);

    /** 新建行（校验引用组类型/被引项目/查重/防环，落同组末位） */
    PerfGroupRefproject addRow(PerfRefprojectSaveDto dto);

    /** 面板编辑（refprojectid/groupid 锁定；sortcode 触发同组 FarmSortUtils） */
    void editRow(String id, PerfRefprojectSaveDto dto);

    /** 物理删除（同组位次收编） */
    void deleteRow(String id);
}
