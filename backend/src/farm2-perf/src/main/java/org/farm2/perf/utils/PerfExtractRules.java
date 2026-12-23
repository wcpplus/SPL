package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.constant.PerfAggrEnum;
import org.farm2.perf.constant.PerfMissingPolicyEnum;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.dto.PerfOptionItem;
import org.farm2.perf.dto.extract.PerfExtractConfig;

import java.math.BigDecimal;
import java.util.List;

/**
 * F6-4 数据提取静态规则集（无 Spring/DAO 依赖，保存链与启动校验器同源复用）。
 *
 * <p>纪律：方法只返回中文错误文案（合法返 null），不抛异常——
 * 保存期服务层拿到非 null 即抛，启动校验器拿到非 null 记 E7 finding，两条链一把尺。
 *
 * @author farm2-perf
 */
public final class PerfExtractRules {

    /** 注册行快照缺省小数位（与 PerfIvalue/接收服务同口径，SCALE 快照为 NULL 时） */
    private static final int DEFAULT_SCALE = 2;

    private PerfExtractRules() {
    }

    /**
     * 单注册行快照与值级配置的相容性：聚合与值类型、count_ratio 判据快照、defval 同型/精度/区间。
     *
     * @return null=合法；否则=可直接展示的中文错误
     */
    public static String checkValueAgainstRegister(PerfDataRegister reg, PerfIvalue ivalue,
                                                   PerfExtractConfig.ValueConf vc) {
        PerfAggrEnum.Spec spec;
        try {
            spec = PerfAggrEnum.parse(vc.aggr());
        } catch (RuntimeException e) {
            return "计分值「" + ivalue.getName() + "」聚合方式：" + e.getMessage();
        }
        boolean option = PerfValueType.isOption(reg.getValuetype());
        if (option && !PerfAggrEnum.allowedForOption(spec.fn())) {
            return "选项型值「" + ivalue.getName() + "」仅支持「最新一条/达标率」聚合，当前："
                    + spec.fn().getCode();
        }
        if (!option && !PerfValueType.isNumber(reg.getValuetype())) {
            return "注册行「" + reg.getRegname() + "」的值类型不支持入池提取:" + reg.getValuetype();
        }
        if (spec.isCountRatio()) {
            if (option) {
                //与数字型 MAXVAL 对称：清单空或档分全空都会让达标率恒为 0（监控欺骗），保存期硬拦
                List<PerfOptionItem> options = parseOptionsSafe(reg.getOptionsjson());
                if (options.isEmpty()) {
                    return "选项型值「" + ivalue.getName()
                            + "」配达标率必须有选项档分（注册行选项快照为空）";
                }
                if (options.stream().noneMatch(o -> o.getScore() != null)) {
                    return "选项型值「" + ivalue.getName()
                            + "」配达标率必须至少有一个非空档分（注册行选项快照档分全空），请先在指标值定义配置档分";
                }
            } else if (reg.getMaxval() == null) {
                return "数字型值「" + ivalue.getName()
                        + "」配达标率必须有数值上限作为判据（注册行 MAXVAL 为空），请先在指标值定义配置上限";
            }
        }
        if (vc.missing() == PerfMissingPolicyEnum.DEFVAL && vc.defval() != null) {
            return checkDefval(reg, ivalue, vc, option);
        }
        return null;
    }

    private static String checkDefval(PerfDataRegister reg, PerfIvalue ivalue,
                                      PerfExtractConfig.ValueConf vc, boolean option) {
        String dv = vc.defval();
        if (option) {
            boolean exists = parseOptionsSafe(reg.getOptionsjson()).stream()
                    .anyMatch(o -> dv.equals(o.getValue()));
            return exists ? null
                    : "值「" + ivalue.getName() + "」默认值「" + dv + "」不在注册行选项清单内";
        }
        BigDecimal d;
        try {
            d = new BigDecimal(dv);
        } catch (NumberFormatException ex) {
            return "值「" + ivalue.getName() + "」默认值不是合法数字:" + dv;
        }
        int scale = reg.getScale() == null ? DEFAULT_SCALE : reg.getScale();
        if (d.stripTrailingZeros().scale() > scale) {
            return "值「" + ivalue.getName() + "」默认值小数位不能超过 " + scale + " 位";
        }
        if (reg.getMinval() != null && d.compareTo(reg.getMinval()) < 0) {
            return "值「" + ivalue.getName() + "」默认值低于注册区间下限 "
                    + reg.getMinval().toPlainString();
        }
        if (reg.getMaxval() != null && d.compareTo(reg.getMaxval()) > 0) {
            return "值「" + ivalue.getName() + "」默认值高于注册区间上限 "
                    + reg.getMaxval().toPlainString();
        }
        return null;
    }

    /** 注册行选项快照宽容解析（坏 JSON 按空清单，结构损坏由注册保存链兜底） */
    public static List<PerfOptionItem> parseOptionsSafe(String optionsjson) {
        if (StringUtils.isBlank(optionsjson)) {
            return List.of();
        }
        try {
            List<PerfOptionItem> list = JSON.parseArray(optionsjson, PerfOptionItem.class);
            return list == null ? List.of() : list;
        } catch (RuntimeException e) {
            return List.of();
        }
    }
}
