package org.farm2.service.controller.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.skc.domain.SkcKnowFile;
import org.farm2.skc.service.SkcKnowFileServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 接口：附件
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/v1/file")
@Slf4j
public class WebApiV1FileController {
    /**
     * 大文件分段下载阈值，与 {@code FileAccessController#downloadFile} 保持一致：100 MB
     */
    private static final long RANGE_DOWNLOAD_THRESHOLD = 104857600L;

    /** 无权限/附件不存在统一文案：不区分存在与否，防止 fileId 枚举探测，且不回显 fileId */
    private static final String FILE_FORBIDDEN_MSG = "附件不存在或无下载权限";
    /** 鉴权类失败统一文案：不回显 token、IP、登录名 */
    private static final String AUTH_FAIL_MSG = "令牌校验失败或来源 IP 未授权";
    /** 未预期异常兜底文案：不回显异常原文与服务器本地路径 */
    private static final String INTERNAL_FAIL_MSG = "附件下载失败，请稍后重试";

    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private SkcKnowFileServiceInter skcKnowFileServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private FileDownloadUtils fileDownloadUtils;
    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 通过附件id下载附件
     * <p>
     * 调用前需先通过 /api/v1/auth/token 获取 Bearer Token；
     * 权限规则：附件必须归属于至少一个接口用户有阅读权限的知识。
     * 任何失败（鉴权/IP、附件不存在、无下载权限、内部异常）均在本方法内收口为
     * HTTP 200 + code=0 的脱敏 JSON 错误信封，不回显 token/IP/fileId/服务器路径；
     * 附件不存在与无权限同文案，防止 fileId 枚举探测。
     * <p>
     * 对 &gt; 100 MB 的附件自动启用 Range 分段下载，否则直接整文件输出。
     *
     * @param fileId   附件id（即 {@code SkcKnowFile.fileid} 或 {@code ResourceFile.id}）
     * @param request  http请求
     * @param response http响应
     */
    @GetMapping("/download/{fileId}")
    public void download(@PathVariable("fileId") String fileId,
                         HttpServletRequest request,
                         HttpServletResponse response) throws IOException {
        try {
            // 1. 校验接口用户身份（token、IP白名单），鉴权失败抛 RuntimeException，由本方法 catch 统一收口
            LocalUser apiUser = FarmSkcApiUtils.getApiUser(request);
            // 2. 加载附件元数据
            ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(fileId, true);
            if (rfile == null) {
                // 与无权限同文案：不向调用方透露 fileId 是否真实存在，防止枚举探测
                writeSafeError(response, FILE_FORBIDDEN_MSG);
                return;
            }
            // 3. 权限校验：附件必须挂载在接口用户有读权限的知识上
            FarmUserContext userContext = farmUserService.getUserByLoginName(apiUser.getLoginname(), true);
            if (userContext == null) {
                log.warn("附件开放下载：接口账号无效或已停用");
                writeSafeError(response, AUTH_FAIL_MSG);
                return;
            }
            FarmUserContextLoader.put(userContext);
            try {
                if (!hasReadPermission(fileId, userContext.getLoginname())) {
                    writeSafeError(response, FILE_FORBIDDEN_MSG);
                    return;
                }
                // 4. 输出文件流（与 web 端 /api/files/download 完全一致的策略）
                File file = resourceFileServiceImpl.getFile(rfile);
                if (rfile.getFilesize() != null && rfile.getFilesize() > RANGE_DOWNLOAD_THRESHOLD) {
                    fileDownloadUtils.rangeStreamDownloadFile(request, response, file, rfile.getTitle(), "application/octet-stream");
                } else {
                    fileDownloadUtils.simpleDownloadFile(file, rfile.getTitle(), "application/octet-stream", response, true);
                }
            } finally {
                // 清理线程上下文，避免污染后续请求
                SecurityContextHolder.clearContext();
            }
        } catch (Exception e) {
            // 本控制器是唯一异常边界：任何异常都转脱敏 JSON 信封，绝不回显 token/IP/fileId/服务器路径
            writeClassifiedError(response, e);
        }
    }

    /**
     * 字节流端点的异常收口：响应尚未提交时重置后写统一 JSON 错误信封（HTTP 200 + code=0），
     * 与 /api/v1/perf/package/guide 同尺；响应已提交（流输出中途失败）则无法改写为 JSON，仅记日志。
     */
    private void writeSafeError(HttpServletResponse response, String msg) throws IOException {
        if (response.isCommitted()) {
            log.warn("响应已提交，无法改写为 JSON 错误信封：{}", msg);
            return;
        }
        response.reset();
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        FarmResponseResult<?> body = FarmResponseResult.getInstance(FarmResponseCode.ERROR, msg, null);
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }

    /**
     * 兜底分类：仅鉴权链（{@link FarmSkcApiUtils}/{@code FarmIpUtils}）抛出的三类固定前缀异常
     * 归为鉴权失败（客户端问题，warn 不打堆栈，不回显原文，IP/token 不外泄）；
     * 其余未预期异常只记服务端日志（含堆栈），响应通用安全文案。
     * 用前缀精确匹配而非 contains，避免 "multiple"/"zip" 等含 "ip" 子串的普通异常被误判。
     */
    private void writeClassifiedError(HttpServletResponse response, Exception e) throws IOException {
        String message = e.getMessage() == null ? "" : e.getMessage();
        if (message.startsWith("Missing or invalid Authorization")
                || message.startsWith("Invalid token:")
                || message.startsWith("Invalid ip:")) {
            log.warn("附件开放下载鉴权失败：{}", message.startsWith("Invalid ip:") ? "IP 白名单不通过" : "令牌无效或缺失");
            writeSafeError(response, AUTH_FAIL_MSG);
        } else {
            log.error("附件开放下载未预期异常", e);
            writeSafeError(response, INTERNAL_FAIL_MSG);
        }
    }

    /**
     * 上传附件（临时）
     * <p>
     * 调用前需先通过 /api/v1/auth/token 获取 Bearer Token；
     * 上传的文件经类型/大小校验后暂存为<b>临时附件</b>（state=0），本接口<b>不做持久化</b>，
     * 返回附件元数据（含附件 id）。真正的持久化由后续业务功能完成：业务保存时通过 submit
     * 将附件转正（state=1）并写入注册关系；未被业务转正的临时附件会被定时任务自动清理。
     *
     * @param file    上传的附件（multipart/form-data，表单字段名 file）
     * @param request http请求
     * @return {@link ResourceFile} 临时附件元数据，其中 id 供业务功能持久化时引用
     */
    @PostMapping("/upload")
    public FarmResponseResult<?> upload(@RequestParam("file") MultipartFile file,
                                        HttpServletRequest request) {
        // 1. 校验接口用户身份（token、IP白名单）
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(request);
        // 2. 加载用于权限过滤的用户上下文
        FarmUserContext userContext = farmUserService.getUserByLoginName(apiUser.getLoginname(), true);
        if (userContext == null) {
            throw new RuntimeException("Invalid apiUser:" + apiUser.getLoginname());
        }
        FarmUserContextLoader.put(userContext);
        try {
            if (file == null || file.isEmpty()) {
                return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "请上传文件", null);
            }
            // 3. 文件类型/大小校验（与 web 端 /api/files/upload 一致）
            resourceFileServiceImpl.validateFileByUpload(file, true);
            // 4. 暂存为临时附件（state=0），不持久化；等待业务功能 submit 转正
            ResourceFile rfile = resourceFileServiceImpl.saveFile(file.getOriginalFilename(), file);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, rfile);
        } catch (Exception e) {
            log.error("api upload file error", e);
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, e.getMessage(), null);
        } finally {
            // 清理线程上下文，避免污染后续请求
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 判定附件是否可被该接口用户下载：
     * 反查 SkcKnowFile 找到所有引用此附件的知识，与用户可读知识集合求交集；
     * 任一交集元素存在即放行。孤儿附件（不挂在任何知识上的）不允许下载。
     */
    private boolean hasReadPermission(String fileId, String userKey) {
        List<SkcKnowFile> bindings = skcKnowFileServiceImpl.getSkcKnowFiles(
                DataQuery.getInstance().addRule(new DBRule("FILEID", fileId, "=")).setPageSizeAll());
        if (bindings == null || bindings.isEmpty()) {
            return false;
        }
        Set<String> referenceKnowIds = new HashSet<>();
        for (SkcKnowFile binding : bindings) {
            if (binding.getKnowid() != null && !binding.getKnowid().isEmpty()) {
                referenceKnowIds.add(binding.getKnowid());
            }
        }
        if (referenceKnowIds.isEmpty()) {
            return false;
        }
        Set<String> myKnowIds = skcPermissionServiceImpl.getUserReadKnowids(userKey, true);
        for (String knowId : referenceKnowIds) {
            if (myKnowIds.contains(knowId)) {
                return true;
            }
        }
        return false;
    }
}
