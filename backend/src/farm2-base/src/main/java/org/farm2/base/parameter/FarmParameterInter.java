package org.farm2.base.parameter;

import java.util.List;
import java.util.Map;

public interface FarmParameterInter {
    public String getStringParameter(String key);

    /**
     * 读取字符串参数（新版键优先，读不到值时回落旧版键）
     * <p>
     * 用于参数键改名的兼容期：新键已在 farm2config.xml 中定义，但存量库的值仍写在旧键下，
     * 直接读新键只能拿到 XML 默认值（空串）。此处新键为空时回落旧键取值，保证存量部署不回归。
     *
     * @param key       新版参数键
     * @param legacyKey 旧版参数键（为空则等同只读新键）
     * @return 参数值；两键均无值时返回 null
     */
    default String getStringParameterWithLegacy(String key, String legacyKey) {
        String value = getStringParameter(key);
        if (value == null || value.isBlank()) {
            value = (legacyKey == null || legacyKey.isBlank()) ? null : getStringParameter(legacyKey);
        }
        return value;
    }

    public void initXmlToDatabase();

    public List<ParameterGroupDomain> getGroups();

    /**
     * 获取枚举参数(vtype=enum)的可选项，每项为 {"value":..,"label":..}。
     * 非枚举参数或未配置选项时返回空列表。
     */
    public List<Map<String, String>> getParameterOptions(String key);

    public int getIntParameter(String key);

    public List<String> getStringListParameter(String key);

    public Long getLongParameter(String key);

    public boolean getBooleanParameter(String key);

    public Object getObjectParameter(String key);

    public String getParameterScope(String key);

    public List<String> getParameterKeysByScope(String scope);
}
