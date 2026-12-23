package org.farm2.perf.service;

import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.dto.PerfRaterGroupSaveDto;

import java.util.List;

/**
 * 360 评价人组（项目级；6 型评分单元按 ID 引用）。
 *
 * @author farm2-perf
 */
public interface PerfRaterGroupServiceInter {

    /** 项目内全部有效组（位次升序） */
    List<PerfRaterGroup> listByProject(String projectId);

    /** 新建（落项目内末位） */
    PerfRaterGroup addGroup(PerfRaterGroupSaveDto dto);

    /** 编辑（sortcode 非空=项目内重排） */
    void editGroup(String id, PerfRaterGroupSaveDto dto);

    /** 删除（被 6 型单元引用时拦截） */
    void deleteGroup(String id);
}
