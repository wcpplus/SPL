package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSourceEnum;
import org.farm2.perf.constant.PerfPushErrorCode;
import org.farm2.perf.dao.PerfDataBatchDao;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.domain.PerfDataBatch;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.dto.api.ApiPerfQueryDto;
import org.farm2.perf.dto.api.ApiPerfRegisterQueryDto;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.exception.PerfPushRequestException;
import org.farm2.perf.event.PerfEventEmitter;
import org.farm2.perf.service.PerfDataReceiveServiceInter;
import org.farm2.perf.utils.PerfExtractRules;
import org.farm2.perf.utils.PerfSha256Utils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * F6-2 接收中枢实现：批次幂等闸 → 行号规范化与批内去重 → 逐行 REQUIRES_NEW 隔离处理 →
 * 批次落账 → afterCommit 接缝通知。四通道（HTTP/Excel/事件/手工录入 SOURCE=4）一池同逻辑。
 *
 * <p>本类不加外层事务：逐行事务在 {@link PerfDataLineProcessor} 独立提交，
 * 批次台账最后单条插入，保证行失败不连坐、批次记录不被行回滚带走。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfDataReceiveServiceImpl implements PerfDataReceiveServiceInter {

    private final PerfDataBatchDao batchDao;
    private final PerfDataValueDao valueDao;
    private final PerfDataLineProcessor lineProcessor;
    private final PerfValueInjectCallback injectCallback;
    private final PerfRegisterLocator locator;
    private final PerfEventEmitter eventEmitter;

    public PerfDataReceiveServiceImpl(PerfDataBatchDao batchDao,
                                      PerfDataValueDao valueDao,
                                      PerfDataLineProcessor lineProcessor,
                                      PerfValueInjectCallback injectCallback,
                                      PerfRegisterLocator locator,
                                      PerfEventEmitter eventEmitter) {
        this.batchDao = batchDao;
        this.valueDao = valueDao;
        this.lineProcessor = lineProcessor;
        this.injectCallback = injectCallback;
        this.locator = locator;
        this.eventEmitter = eventEmitter;
    }

    @Override
    public DataResult queryApiValues(ApiPerfQueryDto dto, String apiUser) {
        if (dto == null || isBlank(dto.getRegKey())) {
            throw new IllegalArgumentException("regKey 必填");
        }
        PerfDataRegister register = locator.locateEnabled(dto.getRegKey().trim());
        if (register == null) {
            throw new RuntimeException("未找到匹配的启用数据注册行");
        }
        if (!locator.isAccountAllowed(register, apiUser)) {
            throw new RuntimeException("当前接口账号无权查询该注册行数据");
        }
        DataQuery query = new DataQuery();
        query.addRule(new DBRule("REGISTERID", register.getId(), "="));
        query.addRule(new DBRule("STATE", PerfDataConstants.POOL_STATE_ACTIVE, "="));
        if (!isBlank(dto.getSubjectKey())) {
            query.addRule(new DBRule("SUBJECTKEY", dto.getSubjectKey().trim(), "="));
        }
        if (!isBlank(dto.getBeginDate())) {
            query.addRule(new DBRule("OCCURDATE", dto.getBeginDate().trim(), ">="));
        }
        if (!isBlank(dto.getEndDate())) {
            query.addRule(new DBRule("OCCURDATE", dto.getEndDate().trim(), "<="));
        }
        query.addDefaultSort(new DBSort("RECEIVETIME", DBSort.SORT_TYPE.DESC));
        query.setPage(dto.getPage() == null || dto.getPage() < 1 ? 1 : dto.getPage());
        int pageSize = dto.getPageSize() == null ? 20 : Math.min(dto.getPageSize(), PerfDataConstants.PUSH_MAX_LINES);
        query.setPageSize(pageSize);
        query.setCount(true);
        return valueDao.queryData(query);
    }

    @Override
    public DataResult queryApiRegisters(ApiPerfRegisterQueryDto dto, String apiUser) {
        ApiPerfRegisterQueryDto q = dto == null ? new ApiPerfRegisterQueryDto() : dto;
        //可见性与过滤全部收口在 locator（白名单口径与推送/池查询同源），本方法只负责分页与视图装配
        List<PerfDataRegister> visible = locator.listEnabledAllowed(apiUser, q.getRegName(), q.getSubjectType());
        int page = q.getPage() == null || q.getPage() < 1 ? 1 : q.getPage();
        int pageSize = q.getPageSize() == null || q.getPageSize() < 1
                ? 20 : Math.min(q.getPageSize(), PerfDataConstants.PUSH_MAX_LINES);
        int total = visible.size();
        //long 运算防极端 page（如 Integer.MAX_VALUE）下 int 乘法溢出成负数、subList 越界；
        //超大页码稳定收敛为空页而非抛异常
        int from = (int) Math.min((long) (page - 1) * pageSize, total);
        int to = Math.min(from + pageSize, total);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PerfDataRegister reg : visible.subList(from, to)) {
            //手工白名单装配：只外露合规推送所需字段，库内 ID/白名单/事件配置在此物理隔离
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("regKey", reg.getRegkey());
            view.put("regName", reg.getRegname());
            view.put("subjectType", reg.getSubjecttype());
            view.put("valueType", reg.getValuetype());
            view.put("indKey", reg.getIndkey());
            view.put("valueKey", reg.getValuekey());
            view.put("scale", reg.getScale());
            view.put("minVal", reg.getMinval());
            view.put("maxVal", reg.getMaxval());
            view.put("pushWindowDays", reg.getPushwindowdays());
            view.put("options", PerfExtractRules.parseOptionsSafe(reg.getOptionsjson()));
            rows.add(view);
        }
        return new DataResult(rows, page, pageSize, total);
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    @Override
    public PerfReceiveResult receive(PerfPushCommand command) {
        validateShape(command);
        PerfDataSourceEnum.of(command.getSource());

        String bodyHash = PerfSha256Utils
                .sha256OfCanonical(command.getCanonicalBody() != null ? command.getCanonicalBody() : command.getLines());

        /* 幂等闸：同号同体原样返回首结果；同号异体整单拒绝 */
        PerfDataBatch existing = batchDao.findByBatchId(command.getBatchId());
        if (existing != null) {
            if (bodyHash.equals(existing.getBodyhash())) {
                return replay(existing);
            }
            throw new PerfPushRequestException(PerfPushErrorCode.BATCH_CONFLICT, command.getBatchId());
        }

        /* 行号规范化（省略=数组序，从 1 起）+ 批内重复预检，重复行进 errors 不送处理器 */
        Set<Integer> seenLineNos = new HashSet<>();
        List<PerfLineResult> errors = new ArrayList<>();
        List<LineDispatch> dispatches = new ArrayList<>();
        List<PerfPushLine> lines = command.getLines();
        for (int i = 0; i < lines.size(); i++) {
            PerfPushLine line = lines.get(i);
            int lineNo = line.getLineNo() != null ? line.getLineNo() : i + 1;
            if (!seenLineNos.add(lineNo)) {
                errors.add(PerfLineResult.fail(lineNo, PerfPushErrorCode.DUPLICATE_LINE, "批内行号重复"));
            } else {
                dispatches.add(new LineDispatch(line, lineNo));
            }
        }

        /* 逐行独立事务：任何结果都不中断后续行 */
        List<PerfLineResult> allResults = new ArrayList<>(errors);
        //逐行结果只在这里能准确对应原始行；重复 lineNo 的失败行不能反过头屏蔽同名成功行。
        List<PerfPushLine> successfulLines = new ArrayList<>();
        int successCount = 0;
        for (LineDispatch dispatch : dispatches) {
            PerfLineResult result = lineProcessor.process(command, dispatch.line, dispatch.lineNo);
            allResults.add(result);
            if (result.isSuccess()) {
                successCount++;
                successfulLines.add(dispatch.line);
            } else {
                errors.add(result);
            }
        }

        int failCount = command.getLines().size() - successCount;
        PerfReceiveResult result = new PerfReceiveResult();
        result.setBatchId(command.getBatchId());
        result.setTotal(command.getLines().size());
        result.setSuccess(successCount);
        result.setFail(failCount);
        result.setReplayed(false);
        result.setErrors(errors);
        result.setLstate(failCount == 0
                ? PerfDataConstants.BATCH_LSTATE_ALL_SUCCESS : PerfDataConstants.BATCH_LSTATE_PARTIAL);

        /* 批次落账（uk BATCHID 并发兜底：同号竞行整单拒绝，已入池行由幂等重放收口） */
        PerfDataBatch batch = new PerfDataBatch();
        FarmDbFields.initInsertBean(batch, null);
        batch.setId(FarmUUID.getUUID32());
        batch.setBatchid(command.getBatchId());
        batch.setSource(command.getSource());
        batch.setApicuser(command.getApiUser());
        batch.setTotal(result.getTotal());
        batch.setSuccess(successCount);
        batch.setFail(failCount);
        batch.setBodyhash(bodyHash);
        batch.setLstate(result.getLstate());
        batch.setDetailjson(JSON.toJSONString(result));
        batch.setCuserkey(command.getApiUser());
        batch.setEuserkey(command.getApiUser());
        try {
            batchDao.insert(batch);
        } catch (DuplicateKeyException e) {
            throw new PerfPushRequestException(PerfPushErrorCode.BATCH_CONFLICT, command.getBatchId());
        }

        //成功行+批次台账均落库后才发事件；失败行、全败批次与幂等重放不发。
        //发射器自身隔离异常，事件只承担通知/消息规则，不承担提取刷新触发。
        emitValueInjectEvents(successfulLines, command.getBatchId());

        /* afterCommit 接缝：F6-4 异步刷新，noop 期零开销；回调异常不污染入池结果 */
        try {
            injectCallback.afterValuesCommitted(command, result);
        } catch (Exception e) {
            log.warn("F6-2 入池后回调异常（不影响接收结果）batch={}", command.getBatchId(), e);
        }
        return result;
    }

    /*--------------------------------- 私有 ---------------------------------*/

    /** 四通道统一事件出口（含手工录入）：每条真实成功入池行发一次 PERF_VALUE.INJECT。 */
    private void emitValueInjectEvents(List<PerfPushLine> successfulLines, String batchId) {
        for (PerfPushLine line : successfulLines) {
            PerfDataRegister register = locator.locateEnabled(line.getRegKey());
            if (register == null) {
                //入池后注册行被并发停用的极端时序：不伪造名称、不连累已提交数据，留 warn 供对账。
                log.warn("F6 入池事件跳过：注册行已不可用 regKey={} batch={}", line.getRegKey(), batchId);
                continue;
            }
            eventEmitter.emitValueInject(line, register.getRegname());
        }
    }

    private void validateShape(PerfPushCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("推送命令不能为空");
        }
        if (command.getBatchId() == null || command.getBatchId().isBlank()) {
            throw new IllegalArgumentException("批次号不能为空");
        }
        if (command.getBatchId().length() > PerfDataConstants.BATCH_ID_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "批次号长度不能超过 " + PerfDataConstants.BATCH_ID_MAX_LENGTH + " 个字符");
        }
        List<PerfPushLine> lines = command.getLines();
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("推送行列表不能为空");
        }
        if (lines.size() > PerfDataConstants.PUSH_MAX_LINES) {
            throw new PerfPushRequestException(PerfPushErrorCode.BATCH_LIMIT,
                    "实际 " + lines.size() + " 行，上限 " + PerfDataConstants.PUSH_MAX_LINES);
        }
    }

    /** 同号同体重放：从首次台账的 DETAILJSON 原样还原，标记 replayed，不重复写任何数据 */
    private PerfReceiveResult replay(PerfDataBatch existing) {
        PerfReceiveResult replayed = JSON.parseObject(existing.getDetailjson(), PerfReceiveResult.class);
        if (replayed == null) {
            //极端情况：首台账明细缺失（理论不可达，防御性重建摘要）
            replayed = new PerfReceiveResult();
            replayed.setBatchId(existing.getBatchid());
        }
        replayed.setReplayed(true);
        return replayed;
    }

    /** 行派发载体：规范化行号与行对象绑定 */
    private record LineDispatch(PerfPushLine line, int lineNo) {
    }
}
