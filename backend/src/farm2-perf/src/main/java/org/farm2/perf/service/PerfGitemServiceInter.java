package org.farm2.perf.service;

import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.dto.PerfGitemSaveDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.Map;

/**
 * 挂接指标维护（P2-F4a，详设 §4.5/§七）。
 *
 * @author farm2-perf
 */
public interface PerfGitemServiceInter {

    /** 条件查询（按 GROUPID 查同组挂接，调用方强制全量） */
    DataResult queryItems(DataQuery query);

    /**
     * 配置抽屉开窗数据（P2-24）：挂接行 + 指标最新 values/options（鲜活比对用，
     * /design 是快照会漏判指标他页改动）。
     * 返回 {gitem:{实体小写}, indkey, indname, refcount（指标被挂接引用总数，含本行）,
     * indicator:{scoreformula,tags,content,note,targetid,targetname}
     * （指标定义完整只读回显，"指标定义"卡用）,
     * values:[{valuekey,name,valuetype,scale,minval,maxval,unit,options,isrequired,inputtip}]}。
     */
    Map<String, Object> getDetail(String id);

    /** 新建挂接（一步填全；落同组末位；PROJECTID 按组回填） */
    PerfGitem addItem(PerfGitemSaveDto dto);

    /** 编辑挂接（groupid/indid 锁定忽略；sortcode 非空时同组位次重排） */
    void editItem(String id, PerfGitemSaveDto dto);

    /** 删除挂接（物理删除+同组位次收编；同组单元 RATABLEJSON 本键清理随 F4b 接线） */
    void deleteItem(String id);

    /**
     * 设计期覆盖公式试编译（2026-11-27 公式编辑器推广，不写库、公式错误不抛）：
     * 按组查同组挂接装配值定义上下文，复用 PerfFormulaUtils.checkGitemFormula
     * （文法/函数白名单/本指标值存在性/跨指标坐标勾稽+Aviator 真编译）；
     * 组内依赖环是全组维度检测，仍只在保存闸，不在此跑。
     *
     * @param groupId 挂接所属组 ID
     * @param indkey  当前编辑挂接的指标 INDKEY（新建态记录尚不存在也可校验）
     * @param expr    五段式覆盖公式原文
     * @return null=通过；非空=中文错误消息（组/指标已删除回消息而非抛，供端点恒回 200）
     */
    String checkScoreFormula(String groupId, String indkey, String expr);

    /**
     * 设计期行公式试编译（2026-11-27 公式编辑器推广第四站，不写库、公式错误不抛）：
     * 按组+指标查库拿鲜活值定义，组 expr JSON 壳复用保存闸同源
     * {@link org.farm2.perf.utils.PerfGitemJsonUtils#checkRowExpr}
     * （括号/函数白名单/row·rows·echo 四形态变量结构闸+Aviator 真编译），
     * 并复刻保存闸的共评组禁 echo 勾稽；单元保存期的回显字段勾选交叉校验不在此跑
     * （属评价单元窗配置职责）。
     *
     * @param groupId 挂接所属组 ID
     * @param indkey  当前编辑挂接的指标 INDKEY（新建态记录尚不存在也可校验）
     * @param tpl     行模板原文（aggrfunc JSON 内的 tpl 段，不含 JSON 壳）
     * @return null=通过；非空=中文错误消息（组/指标已删除回消息而非抛，供端点恒回 200）
     */
    String checkRowFormula(String groupId, String indkey, String tpl);
}
