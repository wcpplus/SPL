package org.farm2.perf.dto.interview;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 点评面谈写口严格请求基类：Jackson 未识别的字段统一收进 rejectedFields，服务层拒绝，
 * 不让全局“忽略未知字段”配置把确认、完成时间或状态偷写静默吞掉。
 *
 * @author farm2-perf
 */
public abstract class PerfInterviewStrictRequest {

    @JsonIgnore
    private final Map<String, Object> rejectedFields = new LinkedHashMap<>();

    @JsonAnySetter
    public void collectRejectedField(String name, Object value) {
        rejectedFields.put(name, value);
    }

    @JsonIgnore
    public Map<String, Object> rejectedFields() {
        return Collections.unmodifiableMap(rejectedFields);
    }
}
