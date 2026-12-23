package org.farm2.service.controller.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.perf.constant.PerfPackageApiErrorCode;
import org.farm2.perf.dto.api.ApiPerfPackageValidateResponse;
import org.farm2.perf.dto.package_dto.PerfPackageImportPreviewDto;
import org.farm2.perf.service.impl.PerfPackageImportService;
import org.farm2.perf.utils.PerfPackageGuideDocument;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.service.utils.OpenApiAuthFailures;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 考核方案包开放接口（/api/v1/perf/package/**）。
 *
 * <p>供外部 AI/系统自助完成方案包构造与自验，含两个端点：
 * <ul>
 *   <li>GET /guide：下载《AI 方案包格式说明书》Markdown（与网页导入窗同一份类路径资源，单一事实源）；</li>
 *   <li>POST /validate：正式导入前自验方案包，直接 POST 完整方案包 JSON（与导入窗口同一格式，
 *       无需 multipart 包装），返回与网页导入预检同口径的 canImport/errors/warnings/摘要。
 *       纯只读，不写库、不产生任何项目数据。</li>
 * </ul>
 *
 * <p>安全纪律（与 {@link WebApiV1PerfController} 同尺）：
 * <ul>
 *   <li>Bearer Token + IP 白名单鉴权（{@link FarmSkcApiUtils#getApiUser}），失败归 AUTH_FAILED/IP_DENIED；</li>
 *   <li>本控制器是唯一异常边界：任何内部异常都转成安全响应，响应体绝不携带 token、IP、异常原文；</li>
 *   <li>方案包自身问题不是请求级失败：HTTP 调用成功即 code=1，阻断项在 data.errors[] 内逐条返回。</li>
 * </ul>
 *
 * @author farm2-perf
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/perf/package")
public class WebApiV1PerfPackageController {

    private final PerfPackageImportService perfPackageImportService;
    private final FileDownloadUtils fileDownloadUtils;
    private final ObjectMapper objectMapper;

    public WebApiV1PerfPackageController(PerfPackageImportService perfPackageImportService,
                                         FileDownloadUtils fileDownloadUtils,
                                         ObjectMapper objectMapper) {
        this.perfPackageImportService = perfPackageImportService;
        this.fileDownloadUtils = fileDownloadUtils;
        this.objectMapper = objectMapper;
    }

    /**
     * 下载《AI 方案包格式说明书》（Markdown）：外部 AI 凭 Bearer Token 取得方案包完整格式定义，
     * 与网页导入窗下载的是同一份类路径资源（{@link PerfPackageGuideDocument}），不存在第二份拷贝。
     *
     * <p>安全纪律与 /validate 同尺：本方法自带异常边界，鉴权/IP/资源异常在任何字节写出之前发生，
     * 捕获后把响应重置为脱敏 JSON 信封（AUTH_FAILED/IP_DENIED/INTERNAL_ERROR），
     * 绝不让全局处理器把含 token/IP/资源路径的原始异常文案回给调用方。
     */
    @GetMapping("/guide")
    public void downloadGuide(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            LocalUser apiUser = FarmSkcApiUtils.getApiUser(request);
            log.debug("方案包格式说明书开放下载调用账号:{}", apiUser.getLoginname());
            byte[] body = PerfPackageGuideDocument.loadBytes();
            response.setContentType("text/markdown;charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Content-Disposition",
                    "attachment; filename*=utf-8''" + fileDownloadUtils.getFileNameByUTF8(
                            PerfPackageGuideDocument.DOWNLOAD_FILENAME));
            response.setContentLength(body.length);
            response.getOutputStream().write(body);
        } catch (Exception e) {
            writeSafeError(response, toAuthOrGenericFail(e));
        }
    }

    /** 字节流端点的异常收口：响应尚未提交，重置后写统一 JSON 错误信封，杜绝 token/IP/异常原文外泄 */
    private void writeSafeError(HttpServletResponse response, FarmResponseResult error) throws IOException {
        response.reset();
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(error));
    }

    /**
     * 校验方案包。请求体=方案包原始 JSON 文本（原样转字节，保证完整性指纹等校验与文件导入完全同口径）。
     * 成功调用恒 code=1；鉴权/空体/未预期异常才是 code=0（data.errorCode 机器码）。
     */
    @PostMapping("/validate")
    public FarmResponseResult validate(@RequestBody(required = false) String rawBody,
                                       HttpServletRequest request) {
        try {
            LocalUser apiUser = FarmSkcApiUtils.getApiUser(request);
            log.debug("方案包开放校验调用账号:{}", apiUser.getLoginname());
            if (rawBody == null || rawBody.isBlank()) {
                return requestLevelFail(PerfPackageApiErrorCode.EMPTY_BODY);
            }
            PerfPackageImportPreviewDto preview =
                    perfPackageImportService.preview(rawBody.getBytes(StandardCharsets.UTF_8));
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                    ApiPerfPackageValidateResponse.from(preview));
        } catch (HttpMessageNotReadableException e) {
            //请求体无法按 JSON 文本读取（空体/错误 Content-Type 等），归空体错误码
            return requestLevelFail(PerfPackageApiErrorCode.EMPTY_BODY);
        } catch (Exception e) {
            return toAuthOrGenericFail(e);
        }
    }

    /** 请求级失败：整单退回，data 仅携带机器可读错误码 */
    private FarmResponseResult requestLevelFail(PerfPackageApiErrorCode errorCode) {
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
                log.warn("方案包开放校验 IP 校验失败");
                return requestLevelFail(PerfPackageApiErrorCode.IP_DENIED);
            }
            case AUTH_FAILED -> {
                log.warn("方案包开放校验令牌校验失败");
                return requestLevelFail(PerfPackageApiErrorCode.AUTH_FAILED);
            }
            default -> {
                log.error("方案包开放校验未预期异常", e);
                return requestLevelFail(PerfPackageApiErrorCode.INTERNAL_ERROR);
            }
        }
    }
}
