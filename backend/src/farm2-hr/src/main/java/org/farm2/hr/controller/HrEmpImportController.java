package org.farm2.hr.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.hr.dto.importdto.ImportConfirmDto;
import org.farm2.hr.dto.importdto.ImportConfirmResultDto;
import org.farm2.hr.dto.importdto.ImportPreviewDto;
import org.farm2.hr.service.HrEmpImportServiceInter;
import org.farm2.report.excel.ExcelErrorRow;
import org.farm2.report.excel.FarmExcel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 员工 Excel 导入（模板/预检/确认/错误回执），与员工名册查询/导出同基址。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/hremproster")
public class HrEmpImportController {

    @Autowired
    private HrEmpImportServiceInter hrEmpImportServiceImpl;
    @Autowired
    private FileDownloadUtils fileDownloadUtils;

    /** 下载导入模板（运行时按发布档案模板生成，仓库不维护 xlsx） */
    @PreAuthorize("@farmAction.has('hrEmpRoster.import')")
    @PostMapping("/import/template")
    public void template(HttpServletResponse response) throws IOException {
        writeExcelHeader(response, "员工导入模板.xlsx");
        FarmExcel.writeTemplate(response.getOutputStream(), "员工导入",
                hrEmpImportServiceImpl.templateColumns());
    }

    /** 预检（dry-run）：解析+逐行校验，不写库 */
    @PreAuthorize("@farmAction.has('hrEmpRoster.import')")
    @PostMapping("/import/preview")
    public FarmResponseResult preview(@RequestBody IdDto fileId) {
        ImportPreviewDto result = hrEmpImportServiceImpl.preview(fileId.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /** 确认导入：服务端重新校验后逐行独立事务写入 */
    @PreAuthorize("@farmAction.has('hrEmpRoster.import')")
    @PostMapping("/import/confirm")
    public FarmResponseResult confirm(@Valid @RequestBody ImportConfirmDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                hrEmpImportServiceImpl.confirm(dto));
    }

    /** 确认期失败行错误回执下载（正常 0 失败；前端拿 confirm 返回结果直接换发） */
    @PreAuthorize("@farmAction.has('hrEmpRoster.import')")
    @PostMapping("/import/errorreceipt")
    public void errorReceipt(@RequestBody ImportConfirmResultDto result, HttpServletResponse response)
            throws IOException {
        List<ExcelErrorRow> errorRows = new ArrayList<>();
        for (ImportConfirmResultDto.ImportFailRowDto fail : result.getFailures()) {
            errorRows.add(new ExcelErrorRow(fail.getRowNo(), fail.getMessage(), fail.getValues()));
        }
        writeExcelHeader(response, "导入错误回执.xlsx");
        FarmExcel.writeErrorReceipt(response.getOutputStream(), "导入错误",
                result.getDataTitles(), errorRows);
    }

    private void writeExcelHeader(HttpServletResponse response, String filename) {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=utf-8''" + fileDownloadUtils.getFileNameByUTF8(filename));
    }
}
