package org.farm2.perf.service;

import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfProjectCopyDto;
import org.farm2.perf.dto.PerfProjectDto;
import org.farm2.perf.dto.PerfValidateReport;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

/**
 * 考核项目
 *
 * @author farm2-perf
 */
public interface PerfProjectServiceInter {

    /** 条件查询（分页，DataResult 大写列 Map 行；CATEGORYNAME 由 Controller 行加工回填） */
    DataResult searchProject(DataQuery query);

    /** 项目详情（实体 JSON 小驼峰；STATE=9 返回 null） */
    PerfProject getProjectById(String id);

    /** 新建项目：白名单校验 + 同事务生成唯一根组"总分" */
    PerfProject insertProject(PerfProjectDto dto);

    /** 修改项目（PROKEY 锁定；白名单字段覆盖，GRADEJSON 保存期校验） */
    void updateProject(PerfProjectDto dto);

    /** 删除项目（单事务物理级联：F1 仅 group→project；F2 起顺序 rrule→gitem→eunit→group→project） */
    void deleteProject(String id);

    /** 发布前校验（F6-1）：E1~E12 错误 + W1~W10 提醒结构化报告；P2 期只报告不阻断 */
    PerfValidateReport validateProject(String id);

    /**
     * 项目复制（P2-详设 §九 落地）：同库单事务整体克隆定义层九表，
     * 新 PROKEY/新名称/草稿态；copyTdata=true 时附带环评试算样本（重置未启用）。
     * 不复制任何运行时数据与审计日志。
     */
    PerfProject copyProject(String sourceId, PerfProjectCopyDto dto);
}
