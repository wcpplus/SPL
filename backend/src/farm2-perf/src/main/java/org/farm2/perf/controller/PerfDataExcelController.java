package org.farm2.perf.controller;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.perf.service.impl.PerfDataExcelService;
import org.farm2.report.excel.ExcelErrorRow;
import org.farm2.report.excel.FarmExcel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;

/**
 * F6-2 数据注册 Excel 入口：动态模板下载、单阶段导入、错误回执。
 *
 * <p>挂治理基址 /api/perfdataregister，两端点复用点码 111 perfDataRegister.add
 * （模板/导入是注册治理的附加动作，不新设权限）。
 *
 * @author farm2-perf
 */
@Slf4j
@RestController
@RequestMapping("/api/perfdataregister")
public class PerfDataExcelController {

    private final PerfDataExcelService excelService;
    private final FileDownloadUtils fileDownloadUtils;

    public PerfDataExcelController(PerfDataExcelService excelService,
                                   FileDownloadUtils fileDownloadUtils) {
        this.excelService = excelService;
        this.fileDownloadUtils = fileDownloadUtils;
    }

    /** 按勾选注册行动态生成导入模板（五列+下拉+填写说明） */
    @PreAuthorize("@farmAction.has('perfDataRegister.add')")
    @PostMapping("/excel/template")
    public void template(@RequestBody TemplateRequest request, HttpServletResponse response) throws IOException {
        writeExcelHeader(response, "绩效数据导入模板.xlsx");
        FarmExcel.writeTemplate(response.getOutputStream(),
                excelService.sheetName(), excelService.templateColumns(request.getRegisterIds()));
    }

    /** 单阶段导入：上传即解析校验入池，返回批次结果与错误回执素材 */
    @PreAuthorize("@farmAction.has('perfDataRegister.add')")
    @PostMapping("/excel/import")
    public FarmResponseResult importExcel(@RequestParam("file") MultipartFile file,
                                          @RequestParam("registerIds") List<String> registerIds)
            throws IOException {
        if (file == null || file.isEmpty()) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "上传文件为空");
        }
        //统一走用户上下文取登录名（FarmUserContext 未实现 Principal，不能用 Authentication.getName()）
        String loginname = org.farm2.base.domain.FarmUserContextLoader.getCurrentUserKey();
        PerfDataExcelService.ExcelImportOutcome outcome =
                excelService.importData(file.getInputStream(), registerIds, loginname);
        //部分失败/全败 code=2（WARN），全成 code=1
        FarmResponseCode code = outcome.result().allSuccess() ? FarmResponseCode.SUCESS : FarmResponseCode.WARN;
        return FarmResponseResult.getInstance(code, outcome);
    }

    /** 错误回执换发：前端把导入返回的 errorRows/dataTitles 原样回传，出 xlsx 流 */
    @PreAuthorize("@farmAction.has('perfDataRegister.add')")
    @PostMapping("/excel/errorreceipt")
    public void errorReceipt(@RequestBody ReceiptRequest request, HttpServletResponse response) throws IOException {
        writeExcelHeader(response, "绩效数据导入错误回执.xlsx");
        FarmExcel.writeErrorReceipt(response.getOutputStream(), excelService.sheetName(),
                request.getDataTitles(), request.getErrorRows());
    }

    private void writeExcelHeader(HttpServletResponse response, String filename) {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=utf-8''" + fileDownloadUtils.getFileNameByUTF8(filename));
    }

    /** 模板请求体：勾选的注册行 ID（模板与导入同范围闭环） */
    @Data
    public static class TemplateRequest {
        private List<String> registerIds;
    }

    /** 错误回执请求体：导入响应中的回执素材原样回传 */
    @Data
    public static class ReceiptRequest {
        private List<String> dataTitles;
        private List<ExcelErrorRow> errorRows;
    }
}
