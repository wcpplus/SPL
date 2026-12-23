package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.exception.FarmAccessLimitException;
import org.farm2.luser.domain.LocalUser;
import org.farm2.perf.constant.PerfDataSourceEnum;
import org.farm2.perf.constant.PerfPushErrorCode;
import org.farm2.perf.dto.api.ApiPerfErrorLine;
import org.farm2.perf.dto.api.ApiPerfPushDto;
import org.farm2.perf.dto.api.ApiPerfPushItem;
import org.farm2.perf.dto.api.ApiPerfPushResponse;
import org.farm2.perf.dto.api.ApiPerfQueryDto;
import org.farm2.perf.dto.api.ApiPerfRegisterQueryDto;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.exception.PerfPushRequestException;
import org.farm2.perf.service.PerfDataReceiveServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.service.utils.OpenApiAuthFailures;
import org.farm2.base.utils.FarmAccessLimitUtils;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * F6-2 绩效数据开放接口（/api/v1/perf）：外部系统客观指标数据推送与池数据查询。
 *
 * <p>安全纪律：
 * <ul>
 *   <li>Bearer Token + IP 白名单鉴权（{@link FarmSkcApiUtils#getApiUser}），失败归 AUTH_FAILED/IP_DENIED；</li>
 *   <li>推送挂 perf_push 频控场景（总开关运维侧控制，关闭期 checkLimit 直接放行）；</li>
 *   <li>本控制器是唯一异常边界：任何内部异常都转成 14 码中文安全响应，
 *       响应体绝不携带 token、IP、异常原文；</li>
 *   <li>请求级 5 码整单退回（无 errors[]）；行级 9 码只出现在 code=2 的 errors[] 元素里。</li>
 * </ul>
 *
 * @author farm2-perf
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/perf")
public class WebApiV1PerfController {

    /** 频控场景标识（accessLimit.xml 同 scene；总开关 false 期不生效，对接时运维拨开） */
    private static final String LIMIT_SCENE = "perf_push";

    private final PerfDataReceiveServiceInter receiveService;

    public WebApiV1PerfController(PerfDataReceiveServiceInter receiveService) {
        this.receiveService = receiveService;
    }

    /** 推送一批客观数据；全成 code=1、部分成功（含全败）code=2、请求级失败 code=0 */
    @PostMapping("/values/push")
    public FarmResponseResult push(@RequestBody ApiPerfPushDto dto, HttpServletRequest request) {
        try {
            LocalUser apiUser = FarmSkcApiUtils.getApiUser(request);
            FarmAccessLimitUtils.checkLimit(LIMIT_SCENE, apiUser.getLoginname());

            PerfPushCommand command = toCommand(dto, apiUser.getLoginname());
            PerfReceiveResult result = receiveService.receive(command);

            ApiPerfPushResponse data = new ApiPerfPushResponse();
            data.setBatchId(result.getBatchId());
            data.setTotal(result.getTotal());
            data.setSuccess(result.getSuccess());
            data.setFail(result.getFail());
            data.setReplayed(result.isReplayed());
            data.setErrors(result.getErrors().stream().map(this::toErrorLine).toList());

            FarmResponseCode code = result.allSuccess() ? FarmResponseCode.SUCESS : FarmResponseCode.WARN;
            return FarmResponseResult.getInstance(code, data);
        } catch (PerfPushRequestException e) {
            return requestLevelFail(e.getErrorCode());
        } catch (FarmAccessLimitException e) {
            return requestLevelFail(PerfPushErrorCode.RATE_LIMITED);
        } catch (IllegalArgumentException e) {
            //请求体形状问题（空批次号/空行列表等），消息为本服务自写中文安全文案
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, e.getMessage());
        } catch (Exception e) {
            return toAuthOrGenericFail(e);
        }
    }

    /** 池数据查询：坐标三元组必填、强制有效行、受注册行账号白名单约束 */
    @PostMapping("/values/query")
    public FarmResponseResult query(@RequestBody ApiPerfQueryDto dto, HttpServletRequest request) {
        try {
            LocalUser apiUser = FarmSkcApiUtils.getApiUser(request);
            DataResult data = receiveService.queryApiValues(dto, apiUser.getLoginname());
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        } catch (IllegalArgumentException e) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, e.getMessage());
        } catch (Exception e) {
            return toAuthOrGenericFail(e);
        }
    }

    /**
     * 注册行清单查询：调用方自助取得本账号可用的 regKey 与合规推送约束（区间/精度/选项/窗口）。
     * 仅返回 STATE=1 且白名单放行当前账号的行，停用/他账号专属行不外露存在性；纯只读。
     */
    @PostMapping("/registers/query")
    public FarmResponseResult queryRegisters(@RequestBody(required = false) ApiPerfRegisterQueryDto dto,
                                             HttpServletRequest request) {
        try {
            LocalUser apiUser = FarmSkcApiUtils.getApiUser(request);
            DataResult data = receiveService.queryApiRegisters(dto, apiUser.getLoginname());
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        } catch (IllegalArgumentException e) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, e.getMessage());
        } catch (Exception e) {
            return toAuthOrGenericFail(e);
        }
    }

    /*--------------------------------- 私有装配 ---------------------------------*/

    private PerfPushCommand toCommand(ApiPerfPushDto dto, String loginname) {
        if (dto == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        List<PerfPushLine> lines = dto.getItems() == null ? List.of()
                : dto.getItems().stream().map(this::toLine).toList();
        PerfPushCommand command = new PerfPushCommand();
        command.setSource(PerfDataSourceEnum.HTTP.getCode());
        command.setBatchId(dto.getBatchId());
        command.setApiUser(loginname);
        //指纹原料=原始请求 DTO：同内容字段序不同仍得同 hash（规范化在指纹工具内完成）
        command.setCanonicalBody(dto);
        command.setLines(lines);
        return command;
    }

    private PerfPushLine toLine(ApiPerfPushItem item) {
        PerfPushLine line = new PerfPushLine();
        line.setLineNo(item.getLineNo());
        line.setRegKey(item.getRegKey());
        line.setSubjectKey(item.getSubjectKey());
        line.setOccurDate(item.getOccurDate());
        line.setValue(item.getValue());
        return line;
    }

    private ApiPerfErrorLine toErrorLine(PerfLineResult r) {
        return ApiPerfErrorLine.of(r.getLineNo(), r.getErrorCode(), r.getErrorMessage());
    }

    /** 请求级失败：整单退回、无 errors[]，data 仅携带机器可读错误码 */
    private FarmResponseResult requestLevelFail(PerfPushErrorCode errorCode) {
        return FarmResponseResult.getInstance(FarmResponseCode.ERROR, errorCode.getMessage(),
                Map.of("errorCode", errorCode.name()));
    }

    /**
     * 兜底分类：鉴权链路异常统一走 {@link OpenApiAuthFailures#classify} 精确归类
     * （不回显原文，IP/token 不外泄）；其余未预期异常只记服务端日志，响应通用安全文案。
     */
    private FarmResponseResult toAuthOrGenericFail(Exception e) {
        switch (OpenApiAuthFailures.classify(e)) {
            case IP_DENIED -> {
                log.warn("F6-2 开放接口 IP 校验失败");
                return requestLevelFail(PerfPushErrorCode.IP_DENIED);
            }
            case AUTH_FAILED -> {
                log.warn("F6-2 开放接口令牌校验失败");
                return requestLevelFail(PerfPushErrorCode.AUTH_FAILED);
            }
            default -> {
                log.error("F6-2 开放接口未预期异常", e);
                return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "请求处理失败，请联系管理员");
            }
        }
    }
}
