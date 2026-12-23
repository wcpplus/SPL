package org.farm2.hr.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.validation.ValidType;
import org.farm2.base.exception.FarmAppException;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.hr.dto.importdto.ImportConfirmDto;
import org.farm2.hr.dto.importdto.ImportConfirmResultDto;
import org.farm2.hr.dto.importdto.ImportPreviewDto;
import org.farm2.hr.dto.importdto.ImportPreviewRowDto;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.hr.service.HrEmpImportServiceInter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.report.excel.ExcelColumn;
import org.farm2.report.excel.ExcelReadResult;
import org.farm2.report.excel.FarmExcel;
import org.farm2.report.excel.FarmExcelException;
import org.farm2.report.excel.ParsedExcelRow;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 员工 Excel 导入实现：动态模板（固定基础列 + 发布模板标量档案列）、
 * 预检 dry-run（逐行校验不写库）、确认导入（逐行 REQUIRES_NEW 事务，单行失败隔离）。
 *
 * <p>新员工三档：未入职只建档；试用走 onboard（EVENT=1，须岗位+入职日期）；
 * 正式走 onboard+同日 regularize（EVENT=1+2，事件态正式，须岗位+入职日期）——
 * 导入不产生"正式(推定)"（推定态仅由页面单笔定岗产生）。库内存量登录名=更新：
 * 只改姓名/机构(可选)/备注与档案列（先读后合并），不动密码、不触发生命周期。</p>
 *
 * @author SPL
 */
@Service
public class HrEmpImportServiceImpl implements HrEmpImportServiceInter {

    private static final Logger log = LoggerFactory.getLogger(HrEmpImportServiceImpl.class);

    /** 基础列 key */
    private static final String K_NAME = "NAME";
    private static final String K_LOGINNAME = "LOGINNAME";
    private static final String K_EMPSTATUS = "EMPSTATUS";
    private static final String K_ORG = "ORG";
    private static final String K_POSCODE = "POSCODE";
    private static final String K_ENTRYDATE = "ENTRYDATE";
    private static final String K_NOTE = "NOTE";

    /** 员工状态文案（与导出一致；硬切口径：只认"正式"，旧模板"在职"不再放行） */
    private static final String STATUS_TEXT_NOT_JOINED = "未入职";
    private static final String STATUS_TEXT_PROBATION = "试用";
    private static final String STATUS_TEXT_ONJOB = "正式";

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private static final int MAX_ROWS = 5000;
    private static final Pattern LOGINNAME_PATTERN = Pattern.compile(ValidType.loginName.getRegEx());
    private static final DateTimeFormatter DATE_DASH = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_BASIC = DateTimeFormatter.BASIC_ISO_DATE;
    private static final List<String> MULTI_SPLITTERS = Arrays.asList("、", ",", "，", ";", "；", "\n", "\r");

    private final HrEmpRosterServiceInter rosterService;
    private final LocalUserServiceInter localUserService;
    private final LocalOrgDao localOrgDao;
    private final HrPositionServiceInter positionService;
    private final HrEmpProfileServiceInter profileService;
    private final ResourceFileServiceInter resourceFileService;
    private final HrEmpImportRowWriter rowWriter;

    public HrEmpImportServiceImpl(HrEmpRosterServiceInter rosterService,
                                  LocalUserServiceInter localUserService,
                                  LocalOrgDao localOrgDao,
                                  HrPositionServiceInter positionService,
                                  HrEmpProfileServiceInter profileService,
                                  ResourceFileServiceInter resourceFileService,
                                  HrEmpImportRowWriter rowWriter) {
        this.rosterService = rosterService;
        this.localUserService = localUserService;
        this.localOrgDao = localOrgDao;
        this.positionService = positionService;
        this.profileService = profileService;
        this.resourceFileService = resourceFileService;
        this.rowWriter = rowWriter;
    }

    @Override
    public List<ExcelColumn> templateColumns() {
        List<ExcelColumn> columns = new ArrayList<>();
        columns.add(ExcelColumn.of(K_NAME, "姓名").width(12).required()
                .comment("2-16 个字符"));
        columns.add(ExcelColumn.of(K_LOGINNAME, "登录名").width(20).required()
                .comment("字母/数字/下划线/短横线/点/@，2 位以上；与库内登录名重复=更新该员工"));
        columns.add(ExcelColumn.of(K_EMPSTATUS, "员工状态").width(12).required()
                .options(Arrays.asList(STATUS_TEXT_NOT_JOINED, STATUS_TEXT_PROBATION, STATUS_TEXT_ONJOB))
                .comment("（新员工）未入职=只建档；试用=入职（按入职日期）；正式=历史已转正员工，"
                        + "按入职日期当天入职并转正。试用/正式都必须同时填岗位编码和入职日期。"
                        + "更新已存在员工时本列及岗位/入职日期不生效"));
        columns.add(ExcelColumn.of(K_ORG, "组织机构").width(28)
                .comment("新员工必填，填机构全称或机构 ID；机构重名时必须填 ID。更新员工留空=不改机构"));
        columns.add(ExcelColumn.of(K_POSCODE, "岗位编码").width(16)
                .comment("试用/正式必填，填岗位主数据中的岗位编码（不是岗位名称）"));
        columns.add(ExcelColumn.of(K_ENTRYDATE, "入职日期").width(14)
                .comment("试用/正式必填，格式 yyyy-MM-dd 或 yyyyMMdd；未入职必须留空"));
        columns.add(ExcelColumn.of(K_NOTE, "备注").width(24)
                .comment("最长 256 字符；更新员工时留空=清空备注"));

        Set<String> baseTitles = columns.stream().map(ExcelColumn::getTitle).collect(Collectors.toSet());
        Set<String> profileTitles = new HashSet<>();
        for (RosterProfileFieldsDto.Item item : rosterService.getProfileFields().getFields()) {
            if (baseTitles.contains(item.getName())) {
                throw new FarmExcelException("档案字段名与导入基础列重名，请先在表单设计中改名字段:" + item.getName());
            }
            //档案字段互相重名=模板表头重名（读取侧判致命），下载前点名拦截，避免用户拿到永远过不了预检的模板
            if (!profileTitles.add(item.getName())) {
                throw new FarmExcelException("档案字段名重名:「" + item.getName()
                        + "」在发布模板中出现了多次，请先在表单设计中改名字段后重新下载模板");
            }
            columns.add(ExcelColumn.of(item.getFieldkey(), item.getName()).width(18)
                    .required(item.isRequired())
                    .options(profileColumnOptions(item))
                    .comment(profileColumnComment(item)));
        }
        return columns;
    }

    @Override
    public List<String> dataTitles() {
        return templateColumns().stream().map(ExcelColumn::getTitle).collect(Collectors.toList());
    }

    private List<String> profileColumnOptions(RosterProfileFieldsDto.Item item) {
        List<String> options = new ArrayList<>();
        if (item.getDicItems() != null) {
            for (RosterProfileFieldsDto.DicItem dicItem : item.getDicItems()) {
                options.add(dicItem.getName());
            }
        }
        if (item.getOptions() != null) {
            for (RosterProfileFieldsDto.Option option : item.getOptions()) {
                options.add(option.getLabel());
            }
        }
        return options;
    }

    private String profileColumnComment(RosterProfileFieldsDto.Item item) {
        StringBuilder sb = new StringBuilder();
        switch (item.getFieldtype()) {
            case "3":
                sb.append("，数字");
                break;
            case "4":
            case "20":
                sb.append("，日期，格式 yyyy-MM-dd 或 yyyyMMdd");
                break;
            case "5":
            case "11":
            case "18":
            case "19":
            case "21":
                sb.append("，从下拉选项中选择（也可填选项编码）");
                break;
            case "17":
                sb.append("，18 位居民身份证号（含校验位）");
                break;
            case "6":
            case "12":
                sb.append("，多值用 、 , ， ; ； 或换行分隔");
                break;
            case "15":
                sb.append("，填机构全称或机构 ID；机构重名时必须填 ID");
                break;
            default:
                break;
        }
        if (item.getValidLen() != null) {
            sb.append("，最长").append(item.getValidLen()).append("字符");
        }
        sb.append("；更新员工时留空=清空该列现值");
        return sb.toString();
    }

    @Override
    public ImportPreviewDto preview(String fileId) {
        ParsedFile parsed = readFile(fileId);
        return buildPreview(parsed);
    }

    @Override
    public ImportConfirmResultDto confirm(ImportConfirmDto dto) {
        ParsedFile parsed = readFile(dto.getFileId());
        //确认前重新完整预检：预检后数据若发生变化，整批中止而不是写入半批
        ImportPreviewDto preview = buildPreview(parsed);
        if (preview.getErrorCount() > 0) {
            String first = preview.getRows().stream()
                    .filter(r -> !r.getErrors().isEmpty())
                    .map(r -> "第" + r.getRowNo() + "行：" + r.getErrors().get(0))
                    .findFirst().orElse("存在错误行");
            //业务分支用 FarmAppException（warn 级）：RuntimeException 会被全局处理器记 ERROR 级并产生错误事件噪音
            throw new FarmAppException("导入数据存在错误，请修正后重新上传预检（" + first + "）");
        }
        ResolveResult resolved = resolveRows(parsed);

        ImportConfirmResultDto result = new ImportConfirmResultDto();
        result.setDataTitles(templateColumns().stream()
                .map(ExcelColumn::getTitle).collect(Collectors.toList()));

        for (HrEmpImportRowPlan plan : resolved.plans) {
            if (dto.isSkip() && HrEmpImportRowWriter.ACTION_UPDATE.equals(plan.action)) {
                result.setSkipCount(result.getSkipCount() + 1);
                continue;
            }
            try {
                rowWriter.write(plan);
                result.setSuccessCount(result.getSuccessCount() + 1);
                if (HrEmpImportRowWriter.ACTION_NEW.equals(plan.action)) {
                    result.setNewCount(result.getNewCount() + 1);
                } else {
                    result.setUpdateCount(result.getUpdateCount() + 1);
                }
            } catch (Exception e) {
                result.setFailCount(result.getFailCount() + 1);
                ImportConfirmResultDto.ImportFailRowDto fail = new ImportConfirmResultDto.ImportFailRowDto();
                fail.setRowNo(plan.rowNo);
                fail.setLoginname(plan.loginname);
                fail.setMessage(rootMessage(e));
                fail.setValues(rowRawValues(parsed, plan.rowNo));
                result.getFailures().add(fail);
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 解析与逐行校验
    // ------------------------------------------------------------------

    private static class ParsedFile {
        List<ExcelColumn> columns;
        ExcelReadResult read;
        RosterProfileFieldsDto meta;
    }

    private ParsedFile readFile(String fileId) {
        ResourceFile rfile = resourceFileService.getResourceFileById(fileId, false);
        if (rfile == null) {
            throw new FarmExcelException("上传文件不存在或已过期，请重新上传");
        }
        if (rfile.getFilesize() != null && rfile.getFilesize() >= MAX_FILE_SIZE) {
            throw new FarmExcelException("文件不能大于 10M");
        }
        ParsedFile parsed = new ParsedFile();
        parsed.columns = templateColumns();
        parsed.meta = rosterService.getProfileFields();
        File diskFile = resourceFileService.getFile(rfile);
        try (FileInputStream in = new FileInputStream(diskFile)) {
            parsed.read = FarmExcel.read(in, parsed.columns);
        } catch (IOException e) {
            //不透传异常消息（含服务器磁盘绝对路径），固定文案；详情进日志
            log.warn("导入文件读取失败 fileid={}: {}", fileId, e.getMessage());
            throw new FarmExcelException("上传文件已失效，请重新上传");
        }
        return parsed;
    }

    private ImportPreviewDto buildPreview(ParsedFile parsed) {
        ImportPreviewDto dto = new ImportPreviewDto();
        dto.setHeaderValid(parsed.read.isHeaderValid());
        dto.setMissingRequiredTitles(parsed.read.getMissingRequiredTitles());
        dto.setDuplicateTitles(parsed.read.getDuplicateTitles());
        parsed.read.getUnknownColumns().forEach(dto::addUnknownColumn);
        dto.setTemplateVersion(parsed.meta.getVersion());

        ResolveResult resolved = resolveRows(parsed);
        dto.setTotalRows(parsed.read.getRows().size());
        for (HrImportRowOutcome outcome : resolved.outcomes) {
            ImportPreviewRowDto row = new ImportPreviewRowDto();
            row.setRowNo(outcome.plan == null ? outcome.rowNo : outcome.plan.rowNo);
            row.setLoginname(outcome.loginname);
            row.setName(outcome.name);
            row.setErrors(outcome.errors);
            row.setWarnings(outcome.warnings);
            if (outcome.errors.isEmpty() && outcome.plan != null) {
                row.setAction(HrEmpImportRowWriter.ACTION_NEW.equals(outcome.plan.action) ? "新建" : "更新");
                if (HrEmpImportRowWriter.ACTION_NEW.equals(outcome.plan.action)) {
                    dto.setNewCount(dto.getNewCount() + 1);
                } else {
                    dto.setUpdateCount(dto.getUpdateCount() + 1);
                }
            } else if (!outcome.errors.isEmpty()) {
                dto.setErrorCount(dto.getErrorCount() + 1);
            }
            dto.getRows().add(row);
        }
        return dto;
    }

    private static class ResolveResult {
        List<HrImportRowOutcome> outcomes = new ArrayList<>();
        List<HrEmpImportRowPlan> plans = new ArrayList<>();
    }

    private static class HrImportRowOutcome {
        int rowNo;
        String loginname;
        String name;
        HrEmpImportRowPlan plan;
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
    }

    /** 逐行解析+校验（预检与确认共用，口径唯一） */
    private ResolveResult resolveRows(ParsedFile parsed) {
        List<ParsedExcelRow> rows = parsed.read.getRows();
        if (rows.size() > MAX_ROWS) {
            throw new FarmExcelException("单次导入不超过 " + MAX_ROWS + " 行，请分批导入");
        }
        ResolveResult result = new ResolveResult();

        //文件内登录名重复计数（重复双方都判错；按小写归并——与库端 utf8_general_ci 不区分大小写同口径）
        Map<String, Integer> loginnameFreq = new HashMap<>();
        for (ParsedExcelRow row : rows) {
            String loginname = StringUtils.trimToEmpty(value(row, K_LOGINNAME));
            if (!loginname.isEmpty()) {
                loginnameFreq.merge(loginname.toLowerCase(), 1, Integer::sum);
            }
        }

        //存量判定与写入查重 isExist 同口径：全部行（含已删除）+ 大小写不敏感，防预检误判"新建"、写入才撞名
        Set<String> existingLoginnames = localUserService.findAllLoginnames().stream()
                .map(String::toLowerCase).collect(Collectors.toSet());
        Map<String, ItemMaps> itemMaps = new HashMap<>();
        for (RosterProfileFieldsDto.Item item : parsed.meta.getFields()) {
            itemMaps.put(item.getFieldkey(), new ItemMaps(item));
        }
        ResolutionCtx ctx = new ResolutionCtx(existingLoginnames, itemMaps);

        for (ParsedExcelRow row : rows) {
            HrImportRowOutcome outcome = new HrImportRowOutcome();
            outcome.rowNo = row.getRowNo();
            outcome.loginname = StringUtils.trimToEmpty(value(row, K_LOGINNAME));
            outcome.name = StringUtils.trimToEmpty(value(row, K_NAME));

            HrEmpImportRowPlan plan = new HrEmpImportRowPlan();
            plan.rowNo = row.getRowNo();
            plan.loginname = outcome.loginname;
            plan.name = outcome.name;
            plan.note = StringUtils.trimToEmpty(value(row, K_NOTE));
            plan.profileValues = new LinkedHashMap<>();

            boolean isUpdate = existingLoginnames.contains(plan.loginname.toLowerCase());
            plan.action = isUpdate ? HrEmpImportRowWriter.ACTION_UPDATE : HrEmpImportRowWriter.ACTION_NEW;

            validateBaseRow(row, plan, outcome.errors, isUpdate, loginnameFreq, ctx);
            validateProfileRow(row, parsed, plan, outcome.errors, isUpdate, ctx);
            if (isUpdate) {
                outcome.warnings.add("更新行：员工状态/岗位编码/入职日期不生效（不触发人事变动），机构留空=不改机构；"
                        + "档案列与备注留空=清空该列现值，如不想改请导出后按现值填写");
            }

            outcome.plan = plan;
            result.outcomes.add(outcome);
            if (outcome.errors.isEmpty()) {
                result.plans.add(plan);
            }
        }
        return result;
    }

    /** 解析上下文中的机构/岗位/档案底图缓存（一次导入内共享，避免 N+1） */
    private class ResolutionCtx {
        final Set<String> existingLoginnames;
        final Map<String, ItemMaps> itemMaps;
        final Map<String, LocalOrg> orgById = new HashMap<>();
        final Map<String, LocalOrg> orgByName = new HashMap<>();
        final Set<String> ambiguousOrgNames = new HashSet<>();
        final Map<String, HrPosition> positionByCode = new HashMap<>();
        final Map<String, Map<String, Object>> existingProfileCache = new HashMap<>();

        ResolutionCtx(Set<String> existingLoginnames, Map<String, ItemMaps> itemMaps) {
            this.existingLoginnames = existingLoginnames;
            this.itemMaps = itemMaps;
        }
    }

    /** 单个档案字段的名称→编码反查表（字典/选项，重名预先标记歧义） */
    private static class ItemMaps {
        final Map<String, String> nameToCode = new HashMap<>();
        final Set<String> codes = new HashSet<>();
        final Set<String> ambiguousNames = new HashSet<>();

        ItemMaps(RosterProfileFieldsDto.Item item) {
            if (item.getDicItems() != null) {
                for (RosterProfileFieldsDto.DicItem dic : item.getDicItems()) {
                    codes.add(dic.getKeyid());
                    putName(dic.getName(), dic.getKeyid());
                }
            }
            if (item.getOptions() != null) {
                for (RosterProfileFieldsDto.Option option : item.getOptions()) {
                    codes.add(option.getValue());
                    putName(option.getLabel(), option.getValue());
                }
            }
        }

        private void putName(String name, String code) {
            String existed = nameToCode.get(name);
            if (existed != null && !existed.equals(code)) {
                ambiguousNames.add(name);
            } else {
                nameToCode.put(name, code);
            }
        }
    }

    private void validateBaseRow(ParsedExcelRow row, HrEmpImportRowPlan plan, List<String> errors,
                                 boolean isUpdate, Map<String, Integer> loginnameFreq, ResolutionCtx ctx) {
        //姓名
        if (plan.name.isEmpty()) {
            errors.add("姓名不能为空");
        } else if (plan.name.length() < 2 || plan.name.length() > 16) {
            errors.add("姓名长度须为 2-16 个字符");
        }
        //登录名
        if (plan.loginname.isEmpty()) {
            errors.add("登录名不能为空");
        } else if (!LOGINNAME_PATTERN.matcher(plan.loginname).matches()) {
            errors.add("登录名格式不合法（字母/数字/下划线/短横线/点/@，2 位以上）");
        } else if (loginnameFreq.getOrDefault(plan.loginname.toLowerCase(), 0) > 1) {
            errors.add("登录名在文件内重复");
        }
        //备注
        if (plan.note.length() > 256) {
            errors.add("备注最长 256 字符");
        }

        //机构（更新行可留空=不改；新员工必填）
        String orgText = StringUtils.trimToEmpty(value(row, K_ORG));
        LocalOrg org = null;
        if (!orgText.isEmpty()) {
            org = resolveOrg(orgText, errors, "组织机构", ctx);
            plan.orgid = org == null ? null : org.getId();
            plan.updateOrg = true;
        } else if (!isUpdate) {
            errors.add("组织机构不能为空（新员工必填）");
        }

        //员工状态与岗位/日期联动（更新行全部忽略，不校验）
        if (!isUpdate) {
            String statusText = StringUtils.trimToEmpty(value(row, K_EMPSTATUS));
            String statusCode = statusToCode(statusText);
            if (statusCode == null) {
                errors.add("员工状态必须为：未入职/试用/正式");
            } else {
                plan.status = statusCode;
                String posCode = StringUtils.trimToEmpty(value(row, K_POSCODE));
                String entryText = StringUtils.trimToEmpty(value(row, K_ENTRYDATE));
                if (HrEmpImportRowWriter.STATUS_NOT_JOINED.equals(statusCode)) {
                    if (!posCode.isEmpty()) {
                        errors.add("状态为未入职时岗位编码必须留空");
                    }
                    if (!entryText.isEmpty()) {
                        errors.add("状态为未入职时入职日期必须留空");
                    }
                } else {
                    //试用/正式统一规则：填了岗位就必须填入职日期（填岗位=走事件路径入职定岗）
                    if (posCode.isEmpty()) {
                        errors.add(statusText + "员工必须填写岗位编码");
                    } else {
                        HrPosition position = resolvePosition(posCode, errors, ctx);
                        plan.positionid = position == null ? null : position.getId();
                        if (position != null && org != null && !org.getId().equals(position.getOrgid())) {
                            errors.add("岗位所属机构与组织机构不一致（岗位 " + posCode + " 不属于 " + orgText + "）");
                        }
                    }
                    if (entryText.isEmpty()) {
                        errors.add(statusText + "员工必须填写入职日期"
                                + (HrEmpImportRowWriter.STATUS_ONJOB.equals(statusCode)
                                ? "（历史正式员工，按入职日期当天转正）" : ""));
                    } else {
                        plan.eventdate8 = parseEntryDate(entryText, errors);
                    }
                }
            }
        }
    }

    private void validateProfileRow(ParsedExcelRow row, ParsedFile parsed, HrEmpImportRowPlan plan,
                                    List<String> errors, boolean isUpdate, ResolutionCtx ctx) {
        //档案列转换（名称→编码、多值拆分、日期归一、机构反查）
        for (RosterProfileFieldsDto.Item item : parsed.meta.getFields()) {
            String raw = StringUtils.trimToEmpty(value(row, item.getFieldkey()));
            if (raw.isEmpty()) {
                plan.profileValues.put(item.getFieldkey(), "");
                continue;
            }
            try {
                plan.profileValues.put(item.getFieldkey(), convertProfileValue(item, raw, errors, ctx));
            } catch (RowValueException e) {
                errors.add(item.getName() + "：" + e.getMessage());
            }
        }
        //复用档案保存同一套校验（必填/长度/正则/字典/选项/数字/日期/机构）；
        //更新行以"现值底图+本次覆盖"校验，保证必填列不会因导入空白而误判（空=显式清空仍判错）。
        //基础列已有错误时跳过整表档案校验，避免错误噪音（列级转换错误仍照常收集）
        if (!errors.isEmpty()) {
            return;
        }
        try {
            if (isUpdate) {
                Map<String, Object> merged = ctx.existingProfileCache.computeIfAbsent(
                        plan.loginname, profileService::loadExistingProfileValues);
                Map<String, Object> effective = new LinkedHashMap<>(merged);
                effective.putAll(plan.profileValues);
                profileService.validateImportValues(effective);
            } else {
                profileService.validateImportValues(plan.profileValues);
            }
        } catch (Exception e) {
            errors.add("档案：" + rootMessage(e));
        }
    }

    private Object convertProfileValue(RosterProfileFieldsDto.Item item, String raw, List<String> errors,
                                       ResolutionCtx ctx) {
        String type = item.getFieldtype();
        switch (type) {
            case "6":
            case "12": {
                List<String> out = new ArrayList<>();
                for (String part : splitMulti(raw)) {
                    out.add(resolveCode(item, part, ctx));
                }
                return out;
            }
            case "5":
            case "11":
            case "18":
            case "19":
            case "21":
                //性别/学历/籍贯为内禀选项，item.options 已随 getProfileFields 下发，名称/编码反查与 5/11 同链路
                return resolveCode(item, raw, ctx);
            case "15":
                LocalOrg org = resolveOrg(raw, errors, item.getName(), ctx);
                return org == null ? "" : org.getId();
            case "4":
            case "20":
                //日期/生日：同一解析口径（yyyy-MM-dd/yyyyMMdd 等 → yyyyMMdd）
                return parseEntryDate(raw, errors);
            default:
                return raw;
        }
    }

    /** 字典/选项：名称→编码；本身就是合法编码时直收；重名/未知抛错 */
    private String resolveCode(RosterProfileFieldsDto.Item item, String text, ResolutionCtx ctx) {
        ItemMaps maps = ctx.itemMaps.get(item.getFieldkey());
        if (maps.codes.contains(text)) {
            return text;
        }
        if (maps.ambiguousNames.contains(text)) {
            throw new RowValueException("选项名称存在重名，请填写编码：" + text);
        }
        String code = maps.nameToCode.get(text);
        if (code == null) {
            throw new RowValueException("不是可选项：" + text);
        }
        return code;
    }

    private LocalOrg resolveOrg(String text, List<String> errors, String columnName, ResolutionCtx ctx) {
        LocalOrg byId = ctx.orgById.get(text);
        if (byId == null && !ctx.orgById.containsKey(text)) {
            byId = localOrgDao.findById(text);
            ctx.orgById.put(text, byId);
        }
        if (byId != null) {
            return checkActiveOrg(byId, text, errors, columnName);
        }
        if (ctx.ambiguousOrgNames.contains(text)) {
            errors.add(columnName + "存在多个同名机构，请填写机构 ID：" + text);
            return null;
        }
        LocalOrg byName = ctx.orgByName.get(text);
        if (byName == null && !ctx.orgByName.containsKey(text)) {
            List<LocalOrg> matches = localOrgDao.findByName(text);
            if (matches.size() > 1) {
                ctx.ambiguousOrgNames.add(text);
                errors.add(columnName + "存在多个同名机构，请填写机构 ID：" + text);
                return null;
            }
            byName = matches.isEmpty() ? null : matches.get(0);
            ctx.orgByName.put(text, byName);
        }
        if (byName == null) {
            errors.add(columnName + "未发现：" + text);
            return null;
        }
        return checkActiveOrg(byName, text, errors, columnName);
    }

    /** 与 onboard/档案机构列同口径：停用机构不能挂新员工（否则"未入职"行能建到停用机构、"试用"行却报错，口径分裂） */
    private LocalOrg checkActiveOrg(LocalOrg org, String text, List<String> errors, String columnName) {
        if (!"1".equals(org.getState())) {
            errors.add(columnName + "已停用：" + text);
            return null;
        }
        return org;
    }

    private HrPosition resolvePosition(String code, List<String> errors, ResolutionCtx ctx) {
        HrPosition position = ctx.positionByCode.get(code);
        if (position == null && !ctx.positionByCode.containsKey(code)) {
            position = positionService.getByCode(code);
            ctx.positionByCode.put(code, position);
        }
        if (position == null || !"1".equals(position.getState())) {
            errors.add("岗位编码不存在或已停用：" + code);
            return null;
        }
        return position;
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private static String value(ParsedExcelRow row, String key) {
        String v = row.getValues().get(key);
        return v == null ? "" : v;
    }

    private static String statusToCode(String text) {
        switch (text) {
            case STATUS_TEXT_NOT_JOINED:
                return HrEmpImportRowWriter.STATUS_NOT_JOINED;
            case STATUS_TEXT_PROBATION:
                return HrEmpImportRowWriter.STATUS_PROBATION;
            case STATUS_TEXT_ONJOB:
                return HrEmpImportRowWriter.STATUS_ONJOB;
            default:
                return null;
        }
    }

    /** 入职/档案日期：接受 yyyy-MM-dd、yyyy/MM/dd、yyyyMMdd，必须是真实日历日 */
    private String parseEntryDate(String text, List<String> errors) {
        String normalized = text.trim().replace("/", "-");
        try {
            if (normalized.length() == 8 && normalized.chars().allMatch(Character::isDigit)) {
                return LocalDate.parse(normalized, DATE_BASIC).format(DATE_BASIC);
            }
            return LocalDate.parse(normalized, DATE_DASH).format(DATE_BASIC);
        } catch (Exception e) {
            errors.add("日期不合法（yyyy-MM-dd 或 yyyyMMdd）：" + text);
            return null;
        }
    }

    private static List<String> splitMulti(String raw) {
        String text = raw;
        for (String splitter : MULTI_SPLITTERS) {
            text = text.replace(splitter, ",");
        }
        List<String> out = new ArrayList<>();
        for (String part : text.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    private List<String> rowRawValues(ParsedFile parsed, int rowNo) {
        List<String> values = new ArrayList<>();
        for (ParsedExcelRow row : parsed.read.getRows()) {
            if (row.getRowNo() == rowNo) {
                for (ExcelColumn column : parsed.columns) {
                    values.add(StringUtils.defaultString(row.getValues().get(column.getKey())));
                }
                break;
            }
        }
        return values;
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    /** 行内值转换错误（转成列级错误信息，不中断整行其它列校验） */
    private static class RowValueException extends RuntimeException {
        RowValueException(String message) {
            super(message);
        }
    }
}
