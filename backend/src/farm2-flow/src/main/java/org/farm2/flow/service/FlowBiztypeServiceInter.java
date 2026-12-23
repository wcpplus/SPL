package org.farm2.flow.service;

import org.farm2.flow.domain.FlowBiztype;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Set;

/**
 * 流程业务分组（流程定义"业务类型"portalTypes 的动态来源）
 *
 * @author SPL
 */
public interface FlowBiztypeServiceInter {

    /**
     * 新增分组（自建，ISSYS 恒置 0；TYPEKEY 全局唯一、位次制排序落指定位次或组尾）
     */
    FlowBiztype insert(FlowBiztype entity);

    /**
     * 修改分组（白名单：名称/图标/级别/描述/状态/排序号；TYPEKEY 任何行均不可改；
     * 系统保留行可改名/改样式/禁用，仅禁删）
     */
    FlowBiztype update(FlowBiztype entity);

    /**
     * 删除分组：系统保留行（ISSYS=1）禁删；有流程引用（PORTALTYPES FIND_IN_SET 命中）禁删；
     * 删除后全表收编位次
     */
    void delete(String id);

    FlowBiztype getById(String id);

    DataResult search(DataQuery query);

    int count(DataQuery query);

    /**
     * 全表按排序号升序（走整表缓存，CRUD/补种后失效）——门户渲染、保存校验等高频读统一走此
     */
    List<FlowBiztype> findAllCached();

    /**
     * 全部 key 集合（含禁用）——保存校验 normalize 用：存量标签不因分组禁用而报错
     */
    Set<String> allKeys();

    /**
     * 启用中的 key 集合——直启校验、"其他流程"兜底反选集用
     * （禁用分组关闭新入口；只打禁用标签的在途单计入"其他流程"）
     */
    Set<String> enabledKeys();

    /**
     * PORTALTYPES 逗号串规范化：按逗号拆分 → trim/去空 → 去重 → key 存在性校验
     * （含禁用，理由见 allKeys）→ 按表排序号排列 → 逗号拼接。
     *
     * @param raw 入参原始串（null/空白视为"不打标"）
     * @return 规范化后的存储串；无任何值时返回 null（空=普通流程）
     * @throws RuntimeException 出现表中不存在的 key（防脏数据悬空）
     */
    String normalizePortalTypes(String raw);

    /**
     * 启动自愈：分组表为空时自动补种三行系统保留分组（onboard/regular/leave）。
     * 正常路径由增量 SQL 种入，本方法为双保险（用户拍板口径）；表非空时零操作。
     */
    void seedIfEmpty();
}
