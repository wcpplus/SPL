package org.farm2.service.tools;

import jakarta.servlet.http.HttpServletResponse;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.service.tools.model.SeedExportRequest;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 系统工具（运维管理-系统工具页）：初始化 SQL 导出。
 */
@RestController
@RequestMapping("/api/devtools")
public class ToolsController {

    @Autowired
    private SeedExportService seedExportService;
    @Autowired
    private FileDownloadUtils fileDownloadUtils;

    /** 导出项与可选项元数据（10 组勾选清单） */
    @PreAuthorize("@farmAction.has('devTools.query')")
    @GetMapping("/seedExport/meta")
    public FarmResponseResult seedExportMeta() {
        List<Map<String, Object>> groups = seedExportService.meta();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, groups);
    }

    /** 导出预览：行数统计 + 级联说明 + 全部警示（BLOCK 红警需先处理） */
    @PreAuthorize("@farmAction.has('devTools.query')")
    @PostMapping("/seedExport/preview")
    public FarmResponseResult seedExportPreview(@RequestBody SeedExportRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, seedExportService.preview(request));
    }

    /** 生成并下载初始化 SQL（NOT EXISTS 守卫，可重复执行） */
    @PreAuthorize("@farmAction.has('devTools.download')")
    @PostMapping("/seedExport/download")
    public void seedExportDownload(@RequestBody SeedExportRequest request, HttpServletResponse response)
            throws Exception {
        String sql = seedExportService.buildSql(request);
        response.setContentType("application/sql");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=utf-8''" + fileDownloadUtils.getFileNameByUTF8("seed_export.sql"));
        response.getOutputStream().write(sql.getBytes(StandardCharsets.UTF_8));
    }
}
