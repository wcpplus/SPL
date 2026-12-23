package org.farm2.hr.service;

import org.farm2.hr.dto.importdto.ImportConfirmDto;
import org.farm2.hr.dto.importdto.ImportConfirmResultDto;
import org.farm2.hr.dto.importdto.ImportPreviewDto;
import org.farm2.report.excel.ExcelColumn;

import java.util.List;

/**
 * 员工 Excel 导入：动态模板生成、预检（dry-run）、确认写入。
 *
 * @author SPL
 */
public interface HrEmpImportServiceInter {

    /** 导入模板列（固定基础列 + 发布模板全部标量档案列） */
    List<ExcelColumn> templateColumns();

    /** 模板数据列标题顺序（错误回执用） */
    List<String> dataTitles();

    /** 预检：解析 + 逐行校验，不写库 */
    ImportPreviewDto preview(String fileId);

    /** 确认导入：重新解析校验，逐行独立事务写入 */
    ImportConfirmResultDto confirm(ImportConfirmDto dto);
}
