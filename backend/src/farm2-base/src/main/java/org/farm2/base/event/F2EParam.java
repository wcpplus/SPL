package org.farm2.base.event;

import lombok.Data;
import org.farm2.base.event.enums.F2EParamT;

/**
 * 事件参数：类型标签 + 统一字符串存储，配合强类型取值器。
 * <p>
 * 取值规则：允许窄类型按宽类型读取（INT→long/decimal，LONG→decimal），
 * 宽类型按窄类型读取时抛出异常（异常信息带参数名）。
 */
@Data
public class F2EParam {
    /**
     * 单参数值最大长度，超过在构建事件时抛异常，避免ID类参数被静默截断
     */
    public static final int MAX_VALUE_LENGTH = 512;

    private final String name;
    private final F2EParamT type;
    private final String value;

    public F2EParam(String name, F2EParamT type, String value) {
        this.name = name;
        this.type = type;
        this.value = value;
    }

    public int intValue() {
        if (type == F2EParamT.INT) {
            return Integer.parseInt(value);
        }
        throw typeMismatch(F2EParamT.INT);
    }

    public long longValue() {
        if (type == F2EParamT.INT) {
            return Integer.parseInt(value);
        }
        if (type == F2EParamT.LONG) {
            return Long.parseLong(value);
        }
        throw typeMismatch(F2EParamT.LONG);
    }

    public double decimalValue() {
        if (type == F2EParamT.INT) {
            return Integer.parseInt(value);
        }
        if (type == F2EParamT.LONG) {
            return Long.parseLong(value);
        }
        if (type == F2EParamT.DECIMAL) {
            return Double.parseDouble(value);
        }
        throw typeMismatch(F2EParamT.DECIMAL);
    }

    public boolean boolValue() {
        if (type == F2EParamT.BOOL) {
            return Boolean.parseBoolean(value);
        }
        throw typeMismatch(F2EParamT.BOOL);
    }

    /**
     * 文本读取对所有类型开放（参数本身就是字符串存储）
     */
    public String textValue() {
        return value;
    }

    private IllegalStateException typeMismatch(F2EParamT expected) {
        return new IllegalStateException("事件参数[" + name + "]类型为" + type + "，不能按" + expected + "读取");
    }
}
