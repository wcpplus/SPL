package org.farm2.perf.event.handle;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.F2EParam;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSourceEnum;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.exception.PerfPushRequestException;
import org.farm2.perf.service.PerfDataReceiveServiceInter;
import org.farm2.perf.service.impl.PerfRegisterLocator;
import org.farm2.perf.utils.PerfSha256Utils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * F6-3 外部数据注入事件处理器：消费事件并入池，事件总线第三入口
 * （与 HTTP/Excel 共用 {@link PerfDataReceiveServiceInter} 接收中枢）。
 *
 * <p>两条入池路径：
 * <ul>
 *   <li><b>专用注入</b>：PERF_VALUE.INJECT 事件，参数直接带 regKey，单字段定位，
 *       供业务模块显式推送；</li>
 *   <li><b>通用绑定</b>：外部业务事件（对象.动作），按注册行 EVENTKEY 反查全部绑定的启用注册行，
 *       逐行按 VALUEPARAM/SUBJECTPARAM/DATEPARAM 从事件参数映射取值，一个事件可入多行。</li>
 * </ul>
 *
 * <p>共同纪律：身份硬过滤防自激；无登录会话时合成 SYSTEM(type=9) 上下文并 finally 清理；
 * 批次号哈希定长保证重放幂等；A11 数值走 TEXT，解析/越界等错误由逐行处理器转行级错误，
 * 本 Handle 全捕获不向事件总线抛异常。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfDataInjectHandle implements Farm2EventHandle {

    private final PerfRegisterLocator locator;
    private final PerfDataReceiveServiceInter receiveService;

    public PerfDataInjectHandle(PerfRegisterLocator locator,
                                PerfDataReceiveServiceInter receiveService) {
        this.locator = locator;
        this.receiveService = receiveService;
    }

    @Override
    public void handle(F2Event event) {
        if (event.getObj() == null || event.getAction() == null
                || event.getObj().getType() == null || event.getAction().getType() == null) {
            return;
        }
        try {
            if (event.getObj().getType() == F2EObjectT.PERF_VALUE
                    && event.getAction().getType() == F2EActionT.INJECT) {
                handleDedicatedInject(event);
            } else {
                handleBoundEvent(event);
            }
        } catch (PerfPushRequestException e) {
            //批次级业务拒绝（典型=日粒度幂等 BATCH_CONFLICT）：事件入口无响应通道、批次台账落账前抛出，
            //单独醒目 warn 带错误码留痕，与未知异常的 error 区分，便于运维事后排查"后值未生效"
            log.warn("F6-3 注入事件批次级拒绝 code={} msg={} event={}",
                    e.getErrorCode(), e.getMessage(), event);
        } catch (Exception e) {
            //事件车道隔离已兜底，这里再吞一层保证总线绝不被业务异常打断
            log.error("F6-3 注入事件处理失败 event={}", event, e);
        }
    }

    /*--------------------------------- 专用注入：PERF_VALUE.INJECT + regKey ---------------------------------*/

    private void handleDedicatedInject(F2Event event) {
        //接收服务成功入池后会发同身份出站事件供日志/消息规则消费；本 Handle 不得再次吃回，
        //否则事件入口会形成“入池→INJECT→重复入池”的自激链。外部专用注入不带此内部标记。
        if ("1".equals(param(event, PerfDataConstants.EVENT_PARAM_POOL_EMITTED))) {
            return;
        }
        String regKey = param(event, "regkey");
        String occurDate = param(event, "occur_date");
        //objectId 在发射时取主体键，参数 subjectkey 作兜底
        String subjectKey = firstNonBlank(event.getObj().getId(), param(event, "subjectkey"));
        String value = param(event, "value");
        if (isBlank(regKey) || isBlank(occurDate) || isBlank(value)) {
            log.warn("F6-3 注入事件参数不完整，丢弃 regKey={} occurDate={} valueBlank={}",
                    regKey, occurDate, isBlank(value));
            return;
        }
        PerfDataRegister register = locator.locateEnabled(regKey);
        if (register == null) {
            log.warn("F6-3 注入事件注册 key 未启用或不存在：{}", regKey);
            return;
        }
        if (isBlank(register.getEventkey())) {
            log.warn("F6-3 注册行未绑定事件身份，拒绝事件入池 regKey={}", regKey);
            return;
        }
        PerfPushLine line = new PerfPushLine();
        line.setLineNo(1);
        line.setRegKey(regKey);
        line.setSubjectKey(subjectKey);
        line.setOccurDate(occurDate);
        line.setValue(value);

        PerfPushCommand command = newCommand(buildEventBatchId(regKey, subjectKey, occurDate), List.of(line));
        dispatch(command, "专用注入 regKey=" + regKey);
    }

    /*--------------------------------- 通用绑定：外部事件身份 + 参数映射 ---------------------------------*/

    private void handleBoundEvent(F2Event event) {
        //硬过滤：绩效自有生命周期事件不参与通用绑定，防"入池→发事件→再入池"自激
        if (event.getObj().getType().name().startsWith("PERF_")) {
            return;
        }
        String identity = event.getObj().getType().name() + "." + event.getAction().getType().name();
        //Locator 读穿透短缓存：注册行绑定变更由四写路径精准撕缓存，热生效且挡住无关事件打库
        List<PerfDataRegister> registers = locator.locateByEventKey(identity);
        if (registers.isEmpty()) {
            //无人绑定该事件，正常忽略（绝大多数外部事件与数据池无关）
            return;
        }
        String objectId = event.getObj().getId();
        String eventTime = event.getAction().getTime();
        List<PerfPushLine> lines = new ArrayList<>();
        int lineNo = 1;
        for (PerfDataRegister reg : registers) {
            String value = isBlank(reg.getValueparam()) ? null : param(event, reg.getValueparam());
            if (isBlank(value)) {
                log.warn("F6-3 注册行 {} 值参数[{}]在事件中无值，跳过", reg.getRegkey(), reg.getValueparam());
                continue;
            }
            String subjectKey = resolveSubjectKey(reg, event, objectId);
            if (subjectKey == null) {
                //内置身份（操作人/对象作者）在本事件缺席：匿名操作或对象无属主，跳过不把匿名键当主体落库
                log.warn("F6-3 注册行 {} 配置的内置主体身份缺席（匿名操作或对象无属主），跳过本行", reg.getRegkey());
                continue;
            }
            String occurDate = resolveOccurDate(reg, event, eventTime);
            PerfPushLine line = new PerfPushLine();
            line.setLineNo(lineNo++);
            line.setRegKey(reg.getRegkey());
            line.setSubjectKey(subjectKey);
            line.setOccurDate(occurDate);
            line.setValue(value);
            lines.add(line);
        }
        if (lines.isEmpty()) {
            return;
        }
        //同事件身份+主体+发生日重放稳定；多行共享批次号、LINENO 区分
        String firstDate = lines.get(0).getOccurDate();
        PerfPushCommand command = newCommand(buildEventBatchId(identity, objectId, firstDate), lines);
        dispatch(command, "通用绑定 identity=" + identity + " 行数=" + lines.size());
    }

    /**
     * 主体键解析。公司型固定 NONE；SUBJECTPARAM 三种来源：
     * 内置身份哨兵（操作人/对象作者/对象 ID）、普通业务参数名、留空（回退对象 ID）。
     * 内置身份取到空或匿名账号时返回 null，由调用方跳过本行。
     */
    private String resolveSubjectKey(PerfDataRegister reg, F2Event event, String objectId) {
        if (org.farm2.perf.constant.PerfDataSubjectEnum.COMPANY.getCode().equals(reg.getSubjecttype())) {
            return PerfDataConstants.COMPANY_SUBJECTKEY;
        }
        String mapped = reg.getSubjectparam();
        if (isBlank(mapped) || PerfDataConstants.SUBJECT_SRC_OBJECT_ID.equals(mapped)) {
            return objectId;
        }
        if (PerfDataConstants.SUBJECT_SRC_ACTION_USER.equals(mapped)) {
            return validUserKey(event.getActionUserKey());
        }
        if (PerfDataConstants.SUBJECT_SRC_OBJECT_USER.equals(mapped)) {
            return validUserKey(event.getObjUserKey());
        }
        //普通业务参数：取到空仍回退 objectId（F6-2 既有口径，参数缺省不致整行丢失）
        String paramValue = param(event, mapped);
        return isBlank(paramValue) ? objectId : paramValue;
    }

    /** 内置身份有效性：空或匿名账号视为缺席 */
    private String validUserKey(String userKey) {
        if (isBlank(userKey) || PerfDataConstants.ANONYMOUS_USER_KEY.equals(userKey)) {
            return null;
        }
        return userKey;
    }

    /** 发生日：DATEPARAM 指定则取事件参数前 8 位，否则取事件发生时间前 8 位（均为 yyyyMMdd） */
    private String resolveOccurDate(PerfDataRegister reg, F2Event event, String eventTime) {
        if (!isBlank(reg.getDateparam())) {
            String mapped = param(event, reg.getDateparam());
            if (!isBlank(mapped) && mapped.length() >= 8) {
                return mapped.substring(0, 8);
            }
        }
        return eventTime != null && eventTime.length() >= 8 ? eventTime.substring(0, 8) : eventTime;
    }

    /*--------------------------------- 公共装配 ---------------------------------*/

    private PerfPushCommand newCommand(String batchId, List<PerfPushLine> lines) {
        PerfPushCommand command = new PerfPushCommand();
        command.setSource(PerfDataSourceEnum.EVENT.getCode());
        command.setBatchId(batchId);
        command.setApiUser(PerfProcessConstants.SYSTEM_LOGIN);
        command.setCanonicalBody(lines);
        command.setLines(lines);
        return command;
    }

    private void dispatch(PerfPushCommand command, String logTag) {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(PerfProcessConstants.SYSTEM_LOGIN);
        synth.setName(PerfProcessConstants.SYSTEM_NAME);
        synth.setType(PerfProcessConstants.SYSTEM_TYPE);
        FarmUserContextLoader.put(synth);
        try {
            PerfReceiveResult result = receiveService.receive(command);
            if (result.getFail() > 0) {
                //行级错误（非法数字/越界等）只记日志，不抛总线；明细已落批次台账
                log.warn("F6-3 事件入池存在失败行 {} batchId={} errors={}",
                        logTag, command.getBatchId(), result.getErrors());
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 事件幂等批次号：EVT- + sha256(定位键|主体|发生日) 前 16 位。
     * regKey/事件身份可能超长，无法直接拼进 64 位 BATCHID，哈希定长且同事件重放稳定；
     * 配合 uk(SOURCE,BATCHID,LINENO) 实现重复事件幂等。
     */
    private String buildEventBatchId(String locator, String subjectKey, String occurDate) {
        String fingerprint = PerfSha256Utils.sha256Hex(locator + "|" + subjectKey + "|" + occurDate);
        return "EVT-" + fingerprint.substring(0, 16);
    }

    private String param(F2Event event, String name) {
        if (event.getParams() == null || isBlank(name)) {
            return null;
        }
        for (F2EParam p : event.getParams()) {
            if (name.equals(p.getName())) {
                return p.textValue();
            }
        }
        return null;
    }

    private String firstNonBlank(String a, String b) {
        return !isBlank(a) ? a : b;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
