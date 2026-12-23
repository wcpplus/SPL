package org.farm2.perf.dto.etask;

import java.util.List;

import org.farm2.tools.db.DataQueryDto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 管理员任务查询入参（F3-2b M4，093 点码）：通用 DataQueryDto 形态 + 两个人名关键字。
 * rules/sorts/page/pageSize 语义同通用查询；关键字由服务端翻译为安全参数化规则：
 * objKeyword 走 perf_sheet 姓名/登录名模糊反查 SHEETID 集合（WhereInRule），
 * raterKeyword 匹配实名票 RATERNAME/RATERKEY，匿名票不参与（D-45，守 D-43 匿名承诺）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class EtaskAdminQueryDto extends DataQueryDto {
    /** 被评人关键字（姓名/登录名模糊，空=不过滤） */
    private String objKeyword;
    /** 评价人关键字（姓名/登录名模糊，空=不过滤；匿名单元任务不参与匹配） */
    private String raterKeyword;
    /**
     * 多任务态合集（D-52 进度看板「应评」钻取：传 ['1','2','4']，跳过票 3 不入应评）。
     * 非空时服务端按 1/2/3/4 白名单清洗后拼 A.TSTATE IN 参数化规则；
     * 与 rules 中单值 TSTATE 条件 AND 共存（前端两种入口互斥发送）；null/空=不按状态限缩。
     */
    private List<String> tstates;
    /**
     * F3-4 D-61「待再关闭」钻取：传 '1' 时加 A.REOPENFLAG='1' 参数化规则，
     * 服务端按 '0'/'1' 白名单清洗，非法值忽略（防注入）；null/空=不按标记限缩。
     */
    private String reopenFlag;
}
