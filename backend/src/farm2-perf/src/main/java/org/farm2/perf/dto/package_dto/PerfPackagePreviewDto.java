package org.farm2.perf.dto.package_dto;

import lombok.Data;

import java.util.List;

/**
 * 方案导出预检结果（POST /{id}/export/preview）。
 * <p>
 * 数据来源与实际导出同一个装配器 {@code PerfProjectPackageService.assemble}，
 * 保证预检看到的摘要/警告与下载到的包完全一致。
 * 硬阻断（不支持的单元类型/歧义路径/闭包缺失等）在装配期直接抛异常，不以本结构返回。
 * v1 纯模板口径无外部 HR 引用计数。
 *
 * @author farm2-perf
 */
@Data
public class PerfPackagePreviewDto {

    /** 源项目标识（建议文件名素材） */
    private String prokey;
    /** 源项目名称 */
    private String name;
    /** 建议磁盘文件名 {PROKEY}-{yyyyMMdd}.json，最终以前端传参为准 */
    private String suggestedFilename;
    /** 方案内容摘要计数 */
    private Summary summary;
    /** 可恢复警告（不阻断导出）；空列表表示无警告 */
    private List<String> warnings;

    @Data
    public static class Summary {
        private int groups;
        private int raterGroups;
        private int gitems;
        private int units;
        private int refLines;
        private int rules;
        /** 指标总数（含闭包带入） */
        private int indicators;
        /** 其中公式跨指标闭包带入的指标数 */
        private int closureIndicators;
        /** 项目内试算测试数据套数（导出勾选后随包携带） */
        private int testDataSets;
    }
}
