package org.farm2.perf.utils;

import org.farm2.perf.constant.PerfMissingPolicyEnum;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F6-4 提取规则纯函数测试：聚合相容性、达标率快照依据、defval 同型校验、
 * D-12 RATABLEJSON 可评宇宙判定。保存链与启动校验器共用本规则，故独立成测。
 */
class PerfExtractRulesTest {

    private PerfIvalue ivalue(String type) {
        PerfIvalue v = new PerfIvalue();
        v.setValuekey("value");
        v.setName("季度新签额");
        v.setValuetype(type);
        return v;
    }

    private PerfDataRegister register(String type, BigDecimal min, BigDecimal max, Integer scale,
                                      String optionsjson) {
        PerfDataRegister r = new PerfDataRegister();
        r.setRegname("测试注册行");
        r.setValuetype(type);
        r.setMinval(min);
        r.setMaxval(max);
        r.setScale(scale);
        r.setOptionsjson(optionsjson);
        return r;
    }

    private PerfExtractConfig.ValueConf conf(String aggr, PerfMissingPolicyEnum missing, String defval) {
        return new PerfExtractConfig.ValueConf(aggr, missing, defval);
    }

    /*--------------------------------- 聚合与值类型相容 ---------------------------------*/

    @Test
    void optionValueOnlyAllowsLastAndCountRatio() {
        PerfDataRegister reg = register("11", null, null, null,
                "[{\"label\":\"满意\",\"value\":\"opt_a\",\"score\":100}]");
        PerfIvalue iv = ivalue("11");
        assertNull(PerfExtractRules.checkValueAgainstRegister(
                reg, iv, conf("last", PerfMissingPolicyEnum.BLOCK, null)));
        assertNull(PerfExtractRules.checkValueAgainstRegister(
                reg, iv, conf("{\"fn\":\"count_ratio\",\"rate\":0.8}",
                        PerfMissingPolicyEnum.BLOCK, null)));
        for (String bad : List.of("sum", "avg", "max", "min", "first", "count", "median",
                "{\"fn\":\"trimmean\",\"n\":10}")) {
            assertTrue(PerfExtractRules.checkValueAgainstRegister(
                    reg, iv, conf(bad, PerfMissingPolicyEnum.BLOCK, null)).contains("仅支持"));
        }
    }

    @Test
    void countRatioRequiresSnapshotBasis() {
        //数字型：MAXVAL 空→拒
        PerfDataRegister noMax = register("3", null, null, 2, null);
        String err = PerfExtractRules.checkValueAgainstRegister(noMax, ivalue("3"),
                conf("{\"fn\":\"count_ratio\",\"rate\":0.8}", PerfMissingPolicyEnum.BLOCK, null));
        assertTrue(err.contains("上限"));
        //补上 MAXVAL 即合法
        PerfDataRegister withMax = register("3", new BigDecimal("0"), new BigDecimal("100"), 2, null);
        assertNull(PerfExtractRules.checkValueAgainstRegister(withMax, ivalue("3"),
                conf("{\"fn\":\"count_ratio\",\"rate\":0.8}", PerfMissingPolicyEnum.BLOCK, null)));
        //选项型：选项快照空→拒
        PerfDataRegister noOpts = register("11", null, null, null, null);
        String optErr = PerfExtractRules.checkValueAgainstRegister(noOpts, ivalue("11"),
                conf("{\"fn\":\"count_ratio\",\"rate\":0.8}", PerfMissingPolicyEnum.BLOCK, null));
        assertTrue(optErr.contains("选项档分"));
    }

    @Test
    void optionCountRatioRejectsAllNullScores() {
        //M1：选项存在但档分全空，达标率会恒为 0（监控欺骗），保存期与数字 MAXVAL 对称硬拦
        PerfDataRegister nullScore = register("11", null, null, null,
                "[{\"label\":\"满意\",\"value\":\"opt_a\",\"score\":null},"
                        + "{\"label\":\"一般\",\"value\":\"opt_b\"}]");
        String err = PerfExtractRules.checkValueAgainstRegister(nullScore, ivalue("11"),
                conf("{\"fn\":\"count_ratio\",\"rate\":0.8}", PerfMissingPolicyEnum.BLOCK, null));
        assertTrue(err.contains("非空档分"));
        //至少一个非空档分即合法（满分取最大档分）
        PerfDataRegister withScore = register("11", null, null, null,
                "[{\"label\":\"满意\",\"value\":\"opt_a\",\"score\":100},"
                        + "{\"label\":\"一般\",\"value\":\"opt_b\"}]");
        assertNull(PerfExtractRules.checkValueAgainstRegister(withScore, ivalue("11"),
                conf("{\"fn\":\"count_ratio\",\"rate\":0.8}", PerfMissingPolicyEnum.BLOCK, null)));
    }

    /*--------------------------------- defval 同型/精度/区间 ---------------------------------*/

    @Test
    void numericDefvalScaleAndRange() {
        PerfDataRegister reg = register("3", new BigDecimal("0"), new BigDecimal("100"), 2, null);
        PerfIvalue iv = ivalue("3");
        //合法
        assertNull(PerfExtractRules.checkValueAgainstRegister(reg, iv,
                conf("avg", PerfMissingPolicyEnum.DEFVAL, "50")));
        //非数字
        assertTrue(PerfExtractRules.checkValueAgainstRegister(reg, iv,
                conf("avg", PerfMissingPolicyEnum.DEFVAL, "abc")).contains("不是合法数字"));
        //超精度（注册快照 2 位）
        assertTrue(PerfExtractRules.checkValueAgainstRegister(reg, iv,
                conf("avg", PerfMissingPolicyEnum.DEFVAL, "50.123")).contains("小数位"));
        //越下限/上限
        assertTrue(PerfExtractRules.checkValueAgainstRegister(reg, iv,
                conf("avg", PerfMissingPolicyEnum.DEFVAL, "-1")).contains("下限"));
        assertTrue(PerfExtractRules.checkValueAgainstRegister(reg, iv,
                conf("avg", PerfMissingPolicyEnum.DEFVAL, "101")).contains("上限"));
        //block 策略不校验 defval（归一化已清 null，这里双保险）
        assertNull(PerfExtractRules.checkValueAgainstRegister(reg, iv,
                conf("avg", PerfMissingPolicyEnum.BLOCK, null)));
    }

    @Test
    void optionDefvalMustExistInSnapshot() {
        PerfDataRegister reg = register("11", null, null, null,
                "[{\"label\":\"满意\",\"value\":\"opt_a\",\"score\":100},"
                        + "{\"label\":\"一般\",\"value\":\"opt_b\",\"score\":60}]");
        PerfIvalue iv = ivalue("11");
        assertNull(PerfExtractRules.checkValueAgainstRegister(reg, iv,
                conf("last", PerfMissingPolicyEnum.DEFVAL, "opt_b")));
        assertTrue(PerfExtractRules.checkValueAgainstRegister(reg, iv,
                conf("last", PerfMissingPolicyEnum.DEFVAL, "opt_x")).contains("不在注册行选项清单"));
    }
}
