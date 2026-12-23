package org.farm2.perf.dto.data;

import lombok.Data;

import java.util.List;

/**
 * F6-2 标准化批次命令：四通道（HTTP/Excel/事件/手工录入 SOURCE=4）装配成同一形态后交接收中枢。
 *
 * <p>入口职责：HTTP 控制器做鉴权/频控/500 行上限后装配；Excel 控制器解析表格后装配；
 * 事件 Handle（F6-3）映射参数后装配；手工录入服务（PerfDataManualService）按注册行单行装配。
 * 接收服务不再感知入口差异，账号白名单只对 SOURCE=1 生效。
 *
 * @author farm2-perf
 */
@Data
public class PerfPushCommand {

    /** 来源：1HTTP/2Excel/3事件（PerfDataSourceEnum） */
    private String source;
    /** 业务批次号（HTTP=调用方传≤64；Excel=EXCEL-前缀；事件=EVENT-前缀拼装），uk 幂等锚点 */
    private String batchId;
    /** 推送账号 loginname（HTTP=接口账号；Excel=登录管理员；事件=SYSTEM） */
    private String apiUser;
    /**
     * 指纹原料（规范化前的原始批次对象，通常为请求体 Map 或行列表）。
     * 接收服务用 PerfSha256Utils 算 BODYHASH；同号重放据此判同体/冲突。
     */
    private Object canonicalBody;
    /** 行列表（1~500） */
    private List<PerfPushLine> lines;
}
