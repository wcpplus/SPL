package org.farm2.perf.utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 360 评价人确定性抽签（P4-F1-4，详设 §3.10②/§5.4）。
 *
 * <p>口径：候选先按 loginname 字典序排序（SQL 无 ORDER BY，顺序不可依赖）；
 * 种子=SHA-256(长度前缀三段拼接 cycleId|sheetId|raterGroupId) 前 8 字节派生 long；
 * 用 {@link Random}（LCG 算法为 Java 规范保证，跨 JDK 稳定）Fisher-Yates 洗牌取前 N。
 * 同 (周期,考核表,评价人组) 重放结果必然一致；不同表/组种子不同。
 *
 * <p><b>仅 PICKMODE=1（直接发卷）且评价人数 N 非空且候选数&gt;N 时调用</b>；
 * PICKMODE=2（HR 圈定）候选恒保留态 1，禁止抽签（详设 §3.10 三分支）。
 *
 * @author farm2-perf
 */
public final class PerfRaterDraw {

    private PerfRaterDraw() {
    }

    /**
     * 中签候选（返回结果按 loginname 排序，便于批量落库与测试断言）。
     *
     * @param candidates   候选人登录名（已排除本人/停用/离职）
     * @param n            评价人数 N（调用方保证 n&gt;0 且候选数&gt;n 才进入抽签）
     * @param cycleId      周期 ID
     * @param sheetId      考核表 ID
     * @param raterGroupId 360 评价人组 ID
     * @return 中签登录名有序列表；n≥候选数时返回全员（防御，正常由调用方分流）
     */
    public static List<String> winners(Collection<String> candidates, int n,
                                       String cycleId, String sheetId, String raterGroupId) {
        //返回统一不可变列表，调用方不得修改抽签结果
        List<String> pool = candidates.stream().distinct().sorted().collect(ArrayList::new,
                ArrayList::add, ArrayList::addAll);
        if (n <= 0) {
            return List.of();
        }
        if (n >= pool.size()) {
            return List.copyOf(pool);
        }
        Collections.shuffle(pool, new Random(seed(cycleId, sheetId, raterGroupId)));
        List<String> won = new ArrayList<>(pool.subList(0, n));
        Collections.sort(won);
        return List.copyOf(won);
    }

    /** 确定性种子：SHA-256 前 8 字节拼 long（可为负，Random 接受任意 long） */
    public static long seed(String cycleId, String sheetId, String raterGroupId) {
        //长度前缀定界，防 ("a|b","c","")/("a","b|c","") 类拼接碰撞
        String material = seg(cycleId) + "|" + seg(sheetId) + "|" + seg(raterGroupId);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(material.getBytes(StandardCharsets.UTF_8));
            long v = 0;
            for (int i = 0; i < 8; i++) {
                v = (v << 8) | (digest[i] & 0xffL);
            }
            return v;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    /** 长度前缀段：段长 + ':' + 内容（null 段长度=-1） */
    private static String seg(String s) {
        return (s == null ? -1 : s.length()) + ":" + s;
    }
}
