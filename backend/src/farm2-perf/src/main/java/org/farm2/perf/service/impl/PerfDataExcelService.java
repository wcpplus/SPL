package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSourceEnum;
import org.farm2.perf.constant.PerfDataSubjectEnum;
import org.farm2.perf.constant.PerfPushErrorCode;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.service.PerfDataReceiveServiceInter;
import org.farm2.report.excel.ExcelColumn;
import org.farm2.report.excel.ExcelReadResult;
import org.farm2.report.excel.FarmExcel;
import org.farm2.report.excel.ParsedExcelRow;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * F6-2 Excel 入口：动态模板生成 + 单阶段导入（A4 拍板，无 preview/confirm 两步）。
 *
 * <p>定位口径：模板五列（注册Key/主体/业务日期/值/备注），以注册行对外唯一的 REGKEY 单字段定位，
 * 主体类型/指标坐标全部由注册行决定（填表人无需理解技术三元组）。模板按勾选注册行闭包生成，
 * 导入定位后还须校验命中行在模板 registerIds 范围内，防跨模板推送。
 *
 * <p>备注列为纯人工辅助：不参与定位/校验、不入池表，仅随错误回执原样回显，帮助识别错行业务含义。
 *
 * <p>行号沿用 Excel 物理行号（含表头，数据行从 2 起），与池行 uk 的 LINENO 口径一致。
 *
 * @author farm2-perf
 */
@Service
public class PerfDataExcelService {

    public static final String COL_REGKEY = "regKey";
    public static final String COL_SUBJECTKEY = "subjectKey";
    public static final String COL_OCCURDATE = "occurDate";
    public static final String COL_VALUE = "value";
    public static final String COL_NOTE = "note";
    private static final String SHEET_NAME = "绩效数据";

    private final PerfDataRegisterDao registerDao;
    private final PerfRegisterLocator locator;
    private final PerfDataReceiveServiceInter receiveService;

    public PerfDataExcelService(PerfDataRegisterDao registerDao,
                                PerfRegisterLocator locator,
                                PerfDataReceiveServiceInter receiveService) {
        this.registerDao = registerDao;
        this.locator = locator;
        this.receiveService = receiveService;
    }

    /*--------------------------------- 模板 ---------------------------------*/

    /** 按勾选注册行动态生成五列模型（注册Key/值挂下拉，批注给 key→名称对照，末列备注选填） */
    public List<ExcelColumn> templateColumns(List<String> registerIds) {
        List<PerfDataRegister> regs = registerDao.findEnabledByIds(registerIds);
        if (regs.isEmpty()) {
            throw new IllegalArgumentException("模板范围为空：请先勾选启用状态的数据注册行");
        }
        List<ExcelColumn> columns = new ArrayList<>();
        columns.add(new ExcelColumn(COL_REGKEY, "注册Key").width(20).required()
                .comment("注册行唯一标识，须与下拉一致。对照：" + regKeyLegend(regs))
                .options(regs.stream().map(PerfDataRegister::getRegkey).toList()));
        columns.add(new ExcelColumn(COL_SUBJECTKEY, "主体").width(20)
                .comment("人=登录名；机构=机构 ID；公司型注册行留空"));
        columns.add(new ExcelColumn(COL_OCCURDATE, "业务日期").width(12).required()
                .comment("格式 yyyyMMdd，如 20261116"));
        List<String> optionValues = regs.stream()
                .filter(r -> PerfDataConstants.VALUE_TYPE_OPTION.equals(r.getValuetype()))
                .flatMap(r -> parseOptionValues(r.getOptionsjson()).stream())
                .distinct().toList();
        columns.add(new ExcelColumn(COL_VALUE, "值").width(16).required()
                .comment("数字型填数值（遵守注册精度与区间）；选项型填选项 value")
                .options(optionValues));
        //备注：纯人工辅助列，不校验不入库，错误回执原样回显
        columns.add(new ExcelColumn(COL_NOTE, "备注").width(28)
                .comment("选填，仅用于人工记录本行业务含义；导入时不校验、不入数据库，会随错误回执原样带回"));
        return columns;
    }

    /** 模板 sheet 名（控制器写盘与读取同口径） */
    public String sheetName() {
        return SHEET_NAME;
    }

    /** 五列中文表头（错误回执 dataTitles 用，顺序即模板列序） */
    public List<String> dataTitles() {
        return List.of("注册Key", "主体", "业务日期", "值", "备注");
    }

    /*--------------------------------- 导入 ---------------------------------*/

    /**
     * 单阶段导入：解析→regKey 定位与范围校验→接收中枢入池。
     *
     * @return 接收结果（errors 行号为 Excel 物理行号）与原始行（错误回执素材）
     */
    public ExcelImportOutcome importData(InputStream in, List<String> registerIds, String loginname) {
        List<PerfDataRegister> scopeRegs = registerDao.findEnabledByIds(registerIds);
        if (scopeRegs.isEmpty()) {
            throw new IllegalArgumentException("导入范围为空：注册行 ID 无效或已停用/删除");
        }
        //模板范围 ID 闭包：regKey 命中行必须在此集合内，否则拒（防拿 A 模板推 B 范围）
        Set<String> scopeIds = scopeRegs.stream().map(PerfDataRegister::getId).collect(Collectors.toSet());

        ExcelReadResult read = FarmExcel.read(in, SHEET_NAME, templateColumnsLight());
        if (!read.isHeaderValid()) {
            throw new IllegalArgumentException("模板表头失效：缺失必填列 "
                    + String.join("、", read.getMissingRequiredTitles())
                    + (read.getDuplicateTitles().isEmpty() ? "" : "；重名列 " + String.join("、", read.getDuplicateTitles()))
                    + "，请重新下载模板");
        }

        List<PerfLineResult> preErrors = new ArrayList<>();
        Map<Integer, List<String>> rawByRow = new LinkedHashMap<>();
        List<PerfPushLine> dispatchLines = new ArrayList<>();
        for (ParsedExcelRow parsed : read.getRows()) {
            Map<String, String> v = parsed.getValues();
            int rowNo = parsed.getRowNo();
            rawByRow.put(rowNo, rawValues(v));

            String regKey = trim(v.get(COL_REGKEY));
            if (isBlank(regKey)) {
                preErrors.add(PerfLineResult.fail(rowNo, PerfPushErrorCode.REGISTER_NOT_FOUND, "注册Key 不能为空"));
                continue;
            }
            //regKey 定位（带短缓存）：启用 miss 再查非删除态区分停用
            PerfDataRegister register = locator.locateEnabled(regKey);
            if (register == null) {
                PerfDataRegister active = locator.locateActive(regKey);
                if (active != null && PerfDataConstants.REG_STATE_DISABLED.equals(active.getState())) {
                    preErrors.add(PerfLineResult.fail(rowNo, PerfPushErrorCode.REGISTER_DISABLED, null));
                } else {
                    preErrors.add(PerfLineResult.fail(rowNo, PerfPushErrorCode.REGISTER_NOT_FOUND,
                            "注册Key 未注册：" + regKey));
                }
                continue;
            }
            if (!scopeIds.contains(register.getId())) {
                preErrors.add(PerfLineResult.fail(rowNo, PerfPushErrorCode.REGISTER_NOT_FOUND,
                        "注册Key 不在本次模板勾选范围内：" + regKey));
                continue;
            }

            PerfPushLine line = new PerfPushLine();
            line.setLineNo(rowNo);
            line.setRegKey(regKey);
            //公司型注册行主体键补 NONE；人/机构取 Excel 填写值（缺失由逐行处理器拦）
            line.setSubjectKey(PerfDataSubjectEnum.COMPANY.getCode().equals(register.getSubjecttype())
                    ? PerfDataConstants.COMPANY_SUBJECTKEY : trim(v.get(COL_SUBJECTKEY)));
            line.setOccurDate(trim(v.get(COL_OCCURDATE)));
            line.setValue(trim(v.get(COL_VALUE)));
            dispatchLines.add(line);
        }

        PerfReceiveResult result;
        if (dispatchLines.isEmpty()) {
            //全部前置失败：不构造空批次，直接汇总行级错误
            result = emptyResult(preErrors, rawByRow.size());
        } else {
            PerfPushCommand command = new PerfPushCommand();
            command.setSource(PerfDataSourceEnum.EXCEL.getCode());
            command.setBatchId(PerfDataConstants.BATCH_PREFIX_EXCEL + System.currentTimeMillis()
                    + "-" + FarmUUID.getUUID32().substring(0, 8));
            command.setApiUser(loginname);
            command.setCanonicalBody(dispatchLines);
            command.setLines(dispatchLines);
            result = receiveService.receive(command);
            result.getErrors().addAll(preErrors);
            result.setFail(result.getFail() + preErrors.size());
            result.setLstate(PerfDataConstants.BATCH_LSTATE_PARTIAL);
        }

        List<org.farm2.report.excel.ExcelErrorRow> errorRows = buildErrorRows(result, rawByRow);
        return new ExcelImportOutcome(result, errorRows, dataTitles());
    }

    /*--------------------------------- 私有 ---------------------------------*/

    /** regKey→注册名称对照（模板批注，帮助填表人识别技术 key） */
    private String regKeyLegend(List<PerfDataRegister> regs) {
        return regs.stream()
                .map(r -> r.getRegkey() + "=" + r.getRegname())
                .limit(20)
                .collect(Collectors.joining("；"));
    }

    /** 读取期列模型：仅保留 key/title/required 锚点，下拉不影响解析（包级可见供单测构造夹具）；备注列选填 */
    List<ExcelColumn> templateColumnsLight() {
        return List.of(
                new ExcelColumn(COL_REGKEY, "注册Key").required(),
                new ExcelColumn(COL_SUBJECTKEY, "主体"),
                new ExcelColumn(COL_OCCURDATE, "业务日期").required(),
                new ExcelColumn(COL_VALUE, "值").required(),
                new ExcelColumn(COL_NOTE, "备注"));
    }

    private List<String> parseOptionValues(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return List.of();
        }
        List<Map<String, Object>> options = JSON.parseObject(optionsJson,
                new com.alibaba.fastjson2.TypeReference<List<Map<String, Object>>>() {
                });
        return options.stream().map(o -> String.valueOf(o.get("value"))).toList();
    }

    private PerfReceiveResult emptyResult(List<PerfLineResult> preErrors, int total) {
        PerfReceiveResult r = new PerfReceiveResult();
        r.setTotal(total);
        r.setSuccess(0);
        r.setFail(preErrors.size());
        r.setReplayed(false);
        r.setErrors(new ArrayList<>(preErrors));
        r.setLstate(PerfDataConstants.BATCH_LSTATE_PARTIAL);
        return r;
    }

    private List<org.farm2.report.excel.ExcelErrorRow> buildErrorRows(
            PerfReceiveResult result, Map<Integer, List<String>> rawByRow) {
        List<org.farm2.report.excel.ExcelErrorRow> rows = new ArrayList<>();
        for (PerfLineResult error : result.getErrors()) {
            List<String> raw = rawByRow.getOrDefault(error.getLineNo(), List.of());
            rows.add(new org.farm2.report.excel.ExcelErrorRow(
                    error.getLineNo(), error.getErrorMessage(), new ArrayList<>(raw)));
        }
        return rows;
    }

    private List<String> rawValues(Map<String, String> v) {
        return List.of(
                nullToEmpty(v.get(COL_REGKEY)),
                nullToEmpty(v.get(COL_SUBJECTKEY)),
                nullToEmpty(v.get(COL_OCCURDATE)),
                nullToEmpty(v.get(COL_VALUE)),
                nullToEmpty(v.get(COL_NOTE)));
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private String trim(String s) {
        return s == null ? null : s.trim();
    }

    /** 导入产出：批次结果 + 错误回执素材（控制器随 JSON 返回，前端可原样回传换回执文件） */
    public record ExcelImportOutcome(PerfReceiveResult result,
                                     List<org.farm2.report.excel.ExcelErrorRow> errorRows,
                                     List<String> dataTitles) {
    }
}
