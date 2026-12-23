package org.farm2.perf.controller;

import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.service.impl.PerfAttachmentService;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 评分附件上传（F3-3 D-53 方案 A）：绩效专属上传通道。
 *
 * <p>背景：通用 POST /api/files/upload 是管理员口径（点码 files.upload 未授全员角色），
 * 员工评分附件走本端点，点码 094 perfEtask.upload 挂菜单 029 并授 ROLE-EMP，
 * 权限边界限定在绩效域；端点只落 STATE=0 临时文件并回文件 ID，
 * 归属注册/注销在评分票保存事务内由 PerfAttachmentService 平衡。
 *
 * <p>下载/预览免登录走既有 /api/files/download/{id} 与 file_view_win 通用模式，本类不重复建设。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfetask/attachment")
public class PerfAttachmentController {

    private final PerfAttachmentService attachmentService;

    public PerfAttachmentController(PerfAttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    /**
     * 上传评分附件。
     *
     * @param file    multipart 文件（字段名 file，与通用上传端点一致）
     * @param exNames 当前附件指标的扩展名白名单（逗号分隔，可空；空=只走系统全局白名单）
     */
    @PreAuthorize("@farmAction.has('perfEtask.upload')")
    @PostMapping("/upload")
    public FarmResponseResult upload(@RequestParam("file") MultipartFile file,
                                     @RequestParam(value = "exNames", required = false) String exNames) {
        AttachmentView view = attachmentService.upload(file, exNames);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }
}
