package org.farm2.perf.dto.appeal;

import lombok.Data;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 申诉处理草稿保存请求（端点 13 PUT draft）。
 *
 * <p>动态行操作模型与校准 {@link PerfCalibrationRequest} 同构（直接复用其内部类型，禁复制漂移），
 * 但<strong>不放 coef 字段</strong>——人员系数只归校准环节，白名单隔离不靠"前端不传"侥幸
 * （详设 §20.5 第 4 条）。服务端转校准请求时 coef 恒为 null。
 * 草稿允许半成品：本端点不跑引擎/必填强校，合法性在预览与办结两道闸显红/硬拦。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealDraftRequest {

    /** 考核表 ID；服务端强制等于工单 SHEETID，不信入参跨单。 */
    private String sheetId;

    /** 客户端持有的草稿编辑版本，条件 UPDATE 同句比对，不匹配即中文冲突（ABA 防护）。 */
    private Integer expectedDraftEditRev;

    /** 环评人工值修改（行 ID 必须是服务端下发的真实票行）。 */
    private List<PerfCalibrationRequest.ValueChange> scoreChanges = new ArrayList<>();

    /** 共填当前值修改。 */
    private List<PerfCalibrationRequest.ValueChange> sharedChanges = new ArrayList<>();

    /** 动态行增/改/删操作。 */
    private PerfCalibrationRequest.DynOps dynOps = new PerfCalibrationRequest.DynOps();

    /** 被修改/删除行 ID → 客户端持有的 ETIME 锚点（预览/办结 strict 校验收口）。 */
    private Map<String, String> expectedInputTimes = new LinkedHashMap<>();
}
