package org.farm2.perf.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dto.data.PerfManualValueDto;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.service.impl.PerfDataManualService;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 池数据手工录入入口（测试造数通道）：池数据查询窗口单行录入。
 *
 * <p>挂治理基址 /api/perfdataregister，复用点码 111 perfDataRegister.add
 * （与 Excel 导入同口径：治理附加动作不新设权限，不写权限种子 SQL）。
 * 入池全程走接收中枢，来源固定 4=手工录入，批次号 MANUAL- 前缀。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfdataregister")
public class PerfDataManualController {

    private final PerfDataManualService manualService;

    public PerfDataManualController(PerfDataManualService manualService) {
        this.manualService = manualService;
    }

    /** 单行手工录入：校验不通过由全局异常处理转 code=0 + 中文文案 */
    @PreAuthorize("@farmAction.has('perfDataRegister.add')")
    @PostMapping("/values/manual")
    public FarmResponseResult manualInsert(@RequestBody PerfManualValueDto dto) {
        //统一走用户上下文取登录名（同 Excel 控制器口径，不能用 Authentication.getName()）
        String loginname = FarmUserContextLoader.getCurrentUserKey();
        PerfReceiveResult result = manualService.insert(dto, loginname);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }
}
