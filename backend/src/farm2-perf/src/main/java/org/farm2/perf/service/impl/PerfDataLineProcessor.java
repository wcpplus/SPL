package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSourceEnum;
import org.farm2.perf.constant.PerfDataSubjectEnum;
import org.farm2.perf.constant.PerfPushErrorCode;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfDataValue;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * F6-2 逐行处理器：独立 bean 承载 REQUIRES_NEW 事务（自调用 @Transactional 不生效），
 * 单行校验失败只回滚本行、不连坐同批其他行。
 *
 * <p>定位只认推送行的 regKey（注册行 REGKEY 唯一索引直查+短缓存），主体类型/坐标全部
 * 以注册行为准。校验闸顺序：注册行存在（启用/停用区分）→ HTTP 账号白名单 → 发生日合法与
 * 推送窗口 → 主体键（公司补 NONE）→ 类型/精度/区间/选项 → uk 幂等兜底。
 * 错误码只用行级 9 码，请求级失败由控制器/接收服务拦截。
 *
 * @author farm2-perf
 */
@Slf4j
@Component
public class PerfDataLineProcessor {

    /** 严格日历：uuuu 纪年配合 STRICT 才能拒绝 20260230 这类伪日期 */
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);

    private final PerfRegisterLocator locator;
    private final PerfDataValueDao valueDao;

    public PerfDataLineProcessor(PerfRegisterLocator locator, PerfDataValueDao valueDao) {
        this.locator = locator;
        this.valueDao = valueDao;
    }

    /**
     * 处理一行（独立事务）。任何分支都不抛出异常，全部转成成功/失败结果，由接收服务汇总。
     *
     * @param lineNo 规范化行号（显式值或数组序，从 1 起；Excel 为物理行号）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public PerfLineResult process(PerfPushCommand command, PerfPushLine line, int lineNo) {
        try {
            return doProcess(command, line, lineNo);
        } catch (DuplicateKeyException e) {
            //uk_perf_pdv_idem(SOURCE,BATCHID,LINENO) 并发兜底（批内重复已在接收服务预检）
            return PerfLineResult.fail(lineNo, PerfPushErrorCode.DUPLICATE_LINE, null);
        } catch (Exception e) {
            //行级兜底：内部异常不外抛成 500，转通用行失败且不泄露异常原文
            log.warn("F6-2 行处理异常 batch={} line={}", command.getBatchId(), lineNo, e);
            return PerfLineResult.fail(lineNo, PerfPushErrorCode.REGISTER_NOT_FOUND, "行数据处理异常");
        }
    }

    private PerfLineResult doProcess(PerfPushCommand command, PerfPushLine line, int lineNo) {
        /* ① 注册 key 定位：启用 miss 再查非删除态区分停用与未注册 */
        if (isBlank(line.getRegKey())) {
            return PerfLineResult.fail(lineNo, PerfPushErrorCode.REGISTER_NOT_FOUND, "注册 key 不能为空");
        }
        PerfDataRegister register = locator.locateEnabled(line.getRegKey());
        if (register == null) {
            PerfDataRegister active = locator.locateActive(line.getRegKey());
            if (active != null && PerfDataConstants.REG_STATE_DISABLED.equals(active.getState())) {
                return PerfLineResult.fail(lineNo, PerfPushErrorCode.REGISTER_DISABLED, null);
            }
            return PerfLineResult.fail(lineNo, PerfPushErrorCode.REGISTER_NOT_FOUND,
                    "注册 key 未注册：" + line.getRegKey());
        }

        /* ② 账号白名单：仅 HTTP 入口校验；Excel/事件走治理权限或 SYSTEM 上下文 */
        if (PerfDataSourceEnum.HTTP.getCode().equals(command.getSource())
                && !locator.isAccountAllowed(register, command.getApiUser())) {
            return PerfLineResult.fail(lineNo, PerfPushErrorCode.ACCOUNT_NOT_ALLOWED, command.getApiUser());
        }

        /* ③ 发生日：严格日历 + 推送窗口（PUSHWINDOWDAYS 非空时 |今天-发生日| ≤ N） */
        LocalDate occur = parseOccurDate(line.getOccurDate());
        if (occur == null) {
            return PerfLineResult.fail(lineNo, PerfPushErrorCode.OCCURDATE_OUT_OF_WINDOW,
                    "发生日须为合法 yyyyMMdd：" + line.getOccurDate());
        }
        if (register.getPushwindowdays() != null && register.getPushwindowdays() > 0) {
            long distance = Math.abs(ChronoUnit.DAYS.between(occur, LocalDate.now()));
            if (distance > register.getPushwindowdays()) {
                return PerfLineResult.fail(lineNo, PerfPushErrorCode.OCCURDATE_OUT_OF_WINDOW,
                        "超出允许窗口 " + register.getPushwindowdays() + " 天");
            }
        }

        /* ④ 主体键：公司级强制 NONE；人/机构缺失视为数据不成立 */
        String subjectKey = normalizeSubjectKey(line, register);
        if (subjectKey == null) {
            return PerfLineResult.fail(lineNo, PerfPushErrorCode.REGISTER_NOT_FOUND, "主体键不能为空");
        }

        /* ⑤ 值校验与入池（按注册快照类型分支） */
        PerfDataValue entity = buildBaseEntity(command, line, lineNo, register, subjectKey, occur);
        if (PerfDataConstants.VALUE_TYPE_NUMBER.equals(register.getValuetype())) {
            BigDecimal num = parseNumber(line.getValue());
            if (num == null) {
                return PerfLineResult.fail(lineNo, PerfPushErrorCode.VALUE_TYPE_UNSUPPORTED,
                        "数字值无法解析：" + line.getValue());
            }
            if (exceedsScale(line.getValue(), register)) {
                return PerfLineResult.fail(lineNo, PerfPushErrorCode.VALUE_SCALE,
                        "允许小数位 " + register.getScale());
            }
            int scale = register.getScale() == null ? 2 : register.getScale();
            BigDecimal scaled = num.setScale(scale, RoundingMode.HALF_UP);
            if (outOfRange(scaled, register)) {
                return PerfLineResult.fail(lineNo, PerfPushErrorCode.VALUE_OUT_OF_RANGE, null);
            }
            entity.setNumval(scaled);
        } else if (PerfDataConstants.VALUE_TYPE_OPTION.equals(register.getValuetype())) {
            if (isBlank(line.getValue()) || !optionExists(register.getOptionsjson(), line.getValue())) {
                return PerfLineResult.fail(lineNo, PerfPushErrorCode.OPTION_NOT_FOUND, line.getValue());
            }
            entity.setOptval(line.getValue().trim());
        } else {
            //注册准入只放 3/11，走到这里说明快照数据异常
            return PerfLineResult.fail(lineNo, PerfPushErrorCode.VALUE_TYPE_UNSUPPORTED, register.getValuetype());
        }

        valueDao.insert(entity);
        return PerfLineResult.ok(lineNo, entity.getId());
    }

    /*--------------------------------- 私有装配 ---------------------------------*/

    /** 公司级补 NONE；人/机构空白返 null 由调用方报错 */
    private String normalizeSubjectKey(PerfPushLine line, PerfDataRegister register) {
        if (PerfDataSubjectEnum.COMPANY.getCode().equals(register.getSubjecttype())) {
            return PerfDataConstants.COMPANY_SUBJECTKEY;
        }
        return isBlank(line.getSubjectKey()) ? null : line.getSubjectKey().trim();
    }

    private LocalDate parseOccurDate(String occurDate) {
        if (occurDate == null || occurDate.length() != PerfDataConstants.OCCUR_DATE_LEN) {
            return null;
        }
        try {
            return LocalDate.parse(occurDate.trim(), DATE_FMT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private BigDecimal parseNumber(String raw) {
        if (isBlank(raw)) {
            return null;
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 小数位超注册快照返 true；整数/未配 scale（按默认 2 位入库）不拦 */
    private boolean exceedsScale(String raw, PerfDataRegister register) {
        if (register.getScale() == null) {
            return false;
        }
        String trimmed = raw.trim();
        int dot = trimmed.indexOf('.');
        if (dot < 0) {
            return false;
        }
        return trimmed.length() - dot - 1 > register.getScale();
    }

    private boolean outOfRange(BigDecimal value, PerfDataRegister register) {
        if (register.getMinval() != null && value.compareTo(register.getMinval()) < 0) {
            return true;
        }
        return register.getMaxval() != null && value.compareTo(register.getMaxval()) > 0;
    }

    private boolean optionExists(String optionsJson, String optValue) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return false;
        }
        List<Map<String, Object>> options = JSON.parseObject(optionsJson,
                new com.alibaba.fastjson2.TypeReference<List<Map<String, Object>>>() {
                });
        return options.stream().anyMatch(o -> optValue.trim().equals(String.valueOf(o.get("value"))));
    }

    private PerfDataValue buildBaseEntity(PerfPushCommand command, PerfPushLine line, int lineNo,
                                          PerfDataRegister register, String subjectKey, LocalDate occur) {
        PerfDataValue entity = new PerfDataValue();
        FarmDbFields.initInsertBean(entity, null);
        entity.setId(FarmUUID.getUUID32());
        entity.setRegisterid(register.getId());
        //主体/指标坐标全部以注册行为准，不信任外部入参拼写
        entity.setSubjecttype(register.getSubjecttype());
        entity.setSubjectkey(subjectKey);
        entity.setIndkey(register.getIndkey());
        entity.setValuekey(register.getValuekey());
        entity.setOccurdate(occur.format(DATE_FMT));
        entity.setReceivetime(FarmTimeTool.getTimeDate14());
        entity.setSource(command.getSource());
        entity.setBatchid(command.getBatchId());
        entity.setLineno(lineNo);
        entity.setState(PerfDataConstants.POOL_STATE_ACTIVE);
        entity.setCuserkey(command.getApiUser());
        entity.setEuserkey(command.getApiUser());
        return entity;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
