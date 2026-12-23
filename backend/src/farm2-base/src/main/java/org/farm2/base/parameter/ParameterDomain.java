package org.farm2.base.parameter;

import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class ParameterDomain {
    private String groupName;
    private String groupKey;
    private String parameterName;
    private String parameterKey;
    private String parameterVal;
    private String parameterDescribe;
    private String parameterVersion;
    private String parameterType;
    private boolean userAble;
    private String scope;
    /**
     * 枚举类型(vtype=enum)参数的可选项，元素为 {"value":..,"label":..}。
     * 仅枚举参数非空；由 XML 的 <options><option> 解析得到，不持久化。
     */
    private List<Map<String, String>> options;

    public ParameterDomain(String groupName, String groupKey, String parameterName, String parameterKey, String parameterVal, String parameterDescribe, String parameterVersion, String parameterType, boolean userAble) {
        this.groupName = groupName;
        this.groupKey = groupKey;
        this.parameterName = parameterName;
        this.parameterKey = parameterKey;
        this.parameterVal = parameterVal;
        this.parameterDescribe = parameterDescribe;
        this.parameterVersion = parameterVersion;
        this.parameterType = parameterType;
        this.userAble = userAble;
    }

    public ParameterDomain(String groupName, String groupKey, String parameterName, String parameterKey, String parameterVal, String parameterDescribe, String parameterVersion, String parameterType, boolean userAble, String scope) {
        this.groupName = groupName;
        this.groupKey = groupKey;
        this.parameterName = parameterName;
        this.parameterKey = parameterKey;
        this.parameterVal = parameterVal;
        this.parameterDescribe = parameterDescribe;
        this.parameterVersion = parameterVersion;
        this.parameterType = parameterType;
        this.userAble = userAble;
        this.scope = scope;
    }
}
