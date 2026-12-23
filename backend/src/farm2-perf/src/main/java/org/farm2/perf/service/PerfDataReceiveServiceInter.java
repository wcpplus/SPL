package org.farm2.perf.service;

import org.farm2.perf.dto.api.ApiPerfQueryDto;
import org.farm2.perf.dto.api.ApiPerfRegisterQueryDto;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.tools.db.DataResult;

/**
 * 数据接收中枢：HTTP/Excel/事件三入口与手工录入通道（SOURCE=4）共用同一套校验、入池与批次台账逻辑。
 *
 * @author farm2-perf
 */
public interface PerfDataReceiveServiceInter {

    /**
     * 接收一个批次。逐行隔离事务，单行失败不连坐；批次级失败（鉴权/频控/冲突/超限）
     * 由入口控制器或本方法以 {@link org.farm2.perf.exception.PerfPushRequestException} 抛出。
     */
    PerfReceiveResult receive(PerfPushCommand command);

    /**
     * 开放接口池数据查询：坐标三元组必填（禁止全表扫），强制 STATE=1，
     * 接口账号受注册行 ALLOWEDUSERS 白名单约束。
     */
    DataResult queryApiValues(ApiPerfQueryDto dto, String apiUser);

    /**
     * 开放接口注册行清单查询：仅当前账号白名单内的启用行（停用/他账号专属不外露存在性），
     * 支持注册名模糊、主体类型过滤与内存分页；响应剥离库内 ID/白名单/事件配置。
     */
    DataResult queryApiRegisters(ApiPerfRegisterQueryDto dto, String apiUser);
}
