package org.farm2.perf.dto.appeal;

import lombok.Data;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 申诉办结请求（端点 18 POST finish）。
 *
 * <p>变更字段与 {@link PerfAppealDraftRequest} 同构（平铺不继承：白名单反射测试按
 * getDeclaredFields 钉死键集合，继承会漏父类字段），同样<strong>不含 coef</strong>——
 * 人员系数只归校准环节。额外携带处理意见（必填，4000 字）与草稿编辑版本（ABA 防护）。
 * 办结是草稿唯一"转正"口：零修改也合法，服务端仍完成一次全场重算校验并出"维持原值"版本。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealFinishRequest {

    /** 考核表 ID；服务端强制等于工单 SHEETID，不信入参跨单。 */
    private String sheetId;

    /** 客户端持有的草稿编辑版本，条件 UPDATE 同句比对，不匹配即中文冲突。 */
    private Integer expectedDraftEditRev;

    /** 环评人工值修改（行 ID 必须是服务端下发的真实票行）。 */
    private List<PerfCalibrationRequest.ValueChange> scoreChanges = new ArrayList<>();

    /** 共填当前值修改。 */
    private List<PerfCalibrationRequest.ValueChange> sharedChanges = new ArrayList<>();

    /** 动态行增/改/删操作。 */
    private PerfCalibrationRequest.DynOps dynOps = new PerfCalibrationRequest.DynOps();

    /** 被修改/删除行 ID → 客户端持有的 ETIME 锚点（办结 strict 校验收口）。 */
    private Map<String, String> expectedInputTimes = new LinkedHashMap<>();

    /** 办结处理意见（必填，服务端 removeEmoji 后封顶 4000 字；全文存工单 RESULT，版本副本截 512）。 */
    private String result;
}
