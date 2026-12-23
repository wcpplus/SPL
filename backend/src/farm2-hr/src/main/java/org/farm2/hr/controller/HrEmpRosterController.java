package org.farm2.hr.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.hr.dto.RosterQueryDto;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.report.excel.ExcelColumn;
import org.farm2.report.excel.FarmExcel;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HR 员工管理（后台）：与系统用户管理共源（用户/机构/分页走 farm2-auth 查询），
 * 只新增 HR 维度筛选、任职富化与档案动态列/动态筛选，不复制用户查询 SQL。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/hremproster")
public class HrEmpRosterController {

    /** 单次导出上限：与查询口径一致但不分页，超量提示缩小范围（中小企业规模下余量充足） */
    private static final int EXPORT_MAX_ROWS = 10000;

    /** 多值档案列（字典多选/选项多选）导出拼接符 */
    private static final String MULTI_VALUE_JOINER = "、";

    @Autowired
    private HrEmpRosterServiceInter hrEmpRosterServiceImpl;
    @Autowired
    private FileDownloadUtils fileDownloadUtils;

    /**
     * 员工管理条件分页查询。
     * 规则 key：default（姓名/登录名）、ORGID（机构子树）、HR_STATUS（逗号串 0/1/2/3/4，缺省 0,1,2）、
     * POSITIONID、SERIESID、LEVELID、DUTYID、ENTRYDATE_FROM/ENTRYDATE_TO（yyyyMMdd）、
     * PF_&lt;fieldkey&gt;（档案动态条件：文本 like/值类 = 多值逗号串）、PF_&lt;fieldkey&gt;_FROM/_TO（数字/日期区间）；
     * 未知 key 拒绝。profileFields 声明要富化的档案动态列。
     */
    @PreAuthorize("@farmAction.has('hrEmpRoster.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody RosterQueryDto query) {
        DataResult result = hrEmpRosterServiceImpl.searchRoster(
                DataQuery.getInstance(query), query.getProfileFields());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 档案动态字段元数据：当前发布模板可成列/可筛选的标量字段（含字典项/选项清单与版本号），
     * 前端据此渲染动态列与高级筛选，模板变更后按版本刷新。
     */
    @PreAuthorize("@farmAction.has('hrEmpRoster.query')")
    @GetMapping("/profilefields")
    public FarmResponseResult profileFields() {
        RosterProfileFieldsDto dto = hrEmpRosterServiceImpl.getProfileFields();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dto);
    }

    /**
     * 员工名册导出：筛选口径与 /query 完全一致（同样的 rules，忽略分页与前端列显隐），
     * 固定基础列 + 当前发布模板全部标量档案列（字典/选项/机构已在查询富化层翻译为名称）。
     * 列由代码模型定义、流式直写响应流，不落服务端临时文件。
     */
    @PreAuthorize("@farmAction.has('hrEmpRoster.export')")
    @PostMapping("/export")
    public void export(@RequestBody RosterQueryDto query, HttpServletResponse response) throws IOException {
        //动态列元数据：导出全部可成列标量字段（不看前端列设置），顺序按模板字段顺序
        RosterProfileFieldsDto meta = hrEmpRosterServiceImpl.getProfileFields();
        List<ExcelColumn> columns = buildBaseColumns();
        List<String> fieldKeys = new ArrayList<>();
        for (RosterProfileFieldsDto.Item field : meta.getFields()) {
            fieldKeys.add(field.getFieldkey());
            columns.add(ExcelColumn.of(field.getFieldkey(), field.getName()).width(18));
        }

        //复用查询主链路：规则白名单/维度交集/PF 条件/共源查询/富化全部同口径，仅放开分页
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setPage(1).setPageSize(EXPORT_MAX_ROWS);
        DataResult result = hrEmpRosterServiceImpl.searchRoster(dataQuery, fieldKeys);
        if (result.getTotalSize() > EXPORT_MAX_ROWS) {
            throw new RuntimeException("导出数量" + result.getTotalSize() + "条，超过单次上限"
                    + EXPORT_MAX_ROWS + "条，请缩小查询范围后重试");
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : result.getData()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("NAME", source.get("NAME"));
            row.put("LOGINNAME", source.get("LOGINNAME"));
            row.put("ACCOUNTSTATE", accountStateName(source.get("STATE")));
            row.put("ORGNAME", source.get("ORGNAME"));
            row.put("POSITIONNAME", source.get("POSITIONNAME"));
            row.put("SERIESNAME", source.get("SERIESNAME"));
            row.put("LEVELNAME", source.get("LEVELNAME"));
            row.put("DUTYNAME", source.get("DUTYNAME"));
            row.put("EMPSTATUS", empStatusName(source.get("STATUSCODE"), source.get("STATUSINFERRED")));
            row.put("ENTRYDATE", formatDate8(source.get("ENTRYDATE")));
            row.put("NOTE", source.get("NOTE"));
            for (String fieldkey : fieldKeys) {
                row.put(fieldkey, flattenCell(source.get(fieldkey)));
            }
            rows.add(row);
        }

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=utf-8''" + fileDownloadUtils.getFileNameByUTF8("员工列表.xlsx"));
        FarmExcel.write(response.getOutputStream(), "员工列表", columns, rows);
    }

    /** 固定基础列（顺序即导出列序） */
    private List<ExcelColumn> buildBaseColumns() {
        List<ExcelColumn> columns = new ArrayList<>();
        columns.add(ExcelColumn.of("NAME", "姓名").width(12));
        columns.add(ExcelColumn.of("LOGINNAME", "登录名").width(18));
        columns.add(ExcelColumn.of("ACCOUNTSTATE", "账号状态").width(10));
        columns.add(ExcelColumn.of("ORGNAME", "组织机构").width(28));
        columns.add(ExcelColumn.of("POSITIONNAME", "岗位").width(18));
        columns.add(ExcelColumn.of("SERIESNAME", "序列").width(12));
        columns.add(ExcelColumn.of("LEVELNAME", "职级").width(12));
        columns.add(ExcelColumn.of("DUTYNAME", "职务").width(12));
        columns.add(ExcelColumn.of("EMPSTATUS", "员工状态").width(12));
        columns.add(ExcelColumn.of("ENTRYDATE", "入职日期").width(14));
        columns.add(ExcelColumn.of("NOTE", "备注").width(24));
        return columns;
    }

    /** 账号状态：1 可用 / 0 禁用 / 8 停用（与用户管理导出同口径） */
    private String accountStateName(Object state) {
        if (state == null) {
            return "";
        }
        switch (String.valueOf(state)) {
            case "1":
                return "可用";
            case "0":
                return "禁用";
            case "8":
                return "停用";
            default:
                return "";
        }
    }

    /** 任职状态：null/0 未入职、1 试用、2 正式（正式推定加注）、3 离职、4 退休 */
    private String empStatusName(Object statusCode, Object inferred) {
        String code = statusCode == null ? "0" : String.valueOf(statusCode);
        switch (code) {
            case "1":
                return "试用";
            case "2":
                return Boolean.TRUE.equals(inferred) || "true".equals(String.valueOf(inferred))
                        ? "正式（推定）" : "正式";
            case "3":
                return "离职";
            case "4":
                return "退休";
            case "0":
            default:
                return "未入职";
        }
    }

    /** 入职日期 yyyyMMdd → yyyy-MM-dd（非 8 位数字原样输出） */
    private String formatDate8(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        if (text.length() == 8 && text.chars().allMatch(Character::isDigit)) {
            return text.substring(0, 4) + "-" + text.substring(4, 6) + "-" + text.substring(6, 8);
        }
        return text;
    }

    /** 档案动态值：多值（List）拼接、null 给空串，其余原样 */
    private Object flattenCell(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof List<?> list) {
            List<String> parts = new ArrayList<>(list.size());
            for (Object item : list) {
                if (item != null && !String.valueOf(item).isEmpty()) {
                    parts.add(String.valueOf(item));
                }
            }
            return String.join(MULTI_VALUE_JOINER, parts);
        }
        return value;
    }
}
