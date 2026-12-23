package org.farm2.flow.engine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.enums.FlowVariableType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 运行时上下文组装器（M4.2）：把 flow_variable 的扁平 EAV 行组装为
 * Aviator 点号属性访问所需的嵌套 Map。
 *
 * <p>口径（与 M4.1 变量树 key 规则一致）：
 * <ul>
 *   <li>标量：VKEY 按 '.' 切段逐层嵌套；N→Long/Double、B→Boolean、S→String</li>
 *   <li>明细（VKEY 命中 {@link DetailSpec}）：VVALUE JSON 行数组 →
 *       {@code {list:[行...], count:行数, sum:{数字列:合计}}}</li>
 *   <li>决策变量 node.&lt;节点ID&gt;.result 正常嵌套，与明细结构无冲突</li>
 * </ul>
 *
 * @author SPL
 */
@Component
public class FlowEnvBuilder {
    private static final Logger log = LoggerFactory.getLogger(FlowEnvBuilder.class);

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * @param variables          实例全部变量行（STATE=9 的行自动跳过）
     * @param details            明细结构元数据（无明细给空列表）
     * @param currentOperatorKey 当前段驱动者登录名（自动节点的"当前办理人"；每段可能不同，
     *                           不持久化，组装时以 sys.currentOperator 注入；null=不注入）
     * @return 嵌套 env（永不为 null）
     */
    public Map<String, Object> build(List<FlowRuntimeVariable> variables, List<DetailSpec> details,
                                     String currentOperatorKey) {
        Map<String, DetailSpec> detailMap = details == null ? Map.of()
                : details.stream().collect(Collectors.toMap(DetailSpec::getVkey,
                        Function.identity(), (a, b) -> a));
        Map<String, Object> env = new HashMap<>();
        if (variables != null) {
            for (FlowRuntimeVariable v : variables) {
                if (v.getVkey() == null) {
                    continue;
                }
                //库行跳过删除态(STATE=9)；但发起渲染时入参是未落库的内存对象(state=null)，必须纳入，
                //不能用 state='1' 硬过滤——否则启动表单变量在标题渲染时全被跳过（占位无法替换）
                if ("9".equals(v.getState())) {
                    continue;
                }
                String[] segments = splitSegments(v.getVkey());
                if (segments == null) {
                    continue;
                }
                Object value = detailMap.containsKey(v.getVkey())
                        ? buildDetail(v.getVvalue(), detailMap.get(v.getVkey()))
                        : toScalar(v.getVtype(), v.getVvalue());
                nest(env, segments, value, v.getVkey());
            }
        }
        //动态系统变量 sys.currentOperator：当前段驱动者（自动节点的"当前办理人"；
        //区别于发起时持久化的 sys.starterKey，每段可能不同，组装时注入不入库）
        if (currentOperatorKey != null && !currentOperatorKey.isBlank()) {
            nest(env, new String[]{"sys", "currentOperator"}, currentOperatorKey, "sys.currentOperator");
        }
        return env;
    }

    /** 标量值按 VTYPE 转换（保证数字条件的比较双方都是数值类型，避免 "3" > "10" 式字符串比较） */
    private Object toScalar(String vtype, String vvalue) {
        if (vvalue == null) {
            return null;
        }
        if (FlowVariableType.NUMBER.equals(vtype)) {
            try {
                if (vvalue.contains(".") || vvalue.contains("e") || vvalue.contains("E")) {
                    return Double.parseDouble(vvalue);
                }
                return Long.parseLong(vvalue);
            } catch (NumberFormatException e) {
                log.warn("数字变量值无法解析，降级为字符串: [{}]", vvalue);
                return vvalue;
            }
        }
        if (FlowVariableType.BOOLEAN.equals(vtype)) {
            return Boolean.parseBoolean(vvalue);
        }
        //U 用户（登录名）/P 岗位（编码）/O 机构（ID）：均按字符串，运行时与 S 同
        return vvalue;
    }

    /** 明细值：行数组 JSON → list/count/sum 结构；任何异常按空明细处理（不阻断办理） */
    private Map<String, Object> buildDetail(String json, DetailSpec spec) {
        List<Map<String, Object>> rows = new ArrayList<>();
        try {
            JsonNode array = objectMapper.readTree(json == null ? "[]" : json);
            if (array.isArray()) {
                for (JsonNode row : array) {
                    rows.add(objectMapper.convertValue(row, new TypeReference<Map<String, Object>>() {
                    }));
                }
            }
        } catch (Exception e) {
            log.warn("明细变量 JSON 解析失败，按空明细处理: {} | {}", spec.getVkey(), e.getMessage());
        }

        Map<String, Object> sum = new HashMap<>();
        Set<String> numericKeys = spec.getNumericFieldkeys();
        if (numericKeys != null) {
            for (String fk : numericKeys) {
                double total = 0d;
                for (Map<String, Object> row : rows) {
                    Object cell = row.get(fk);
                    if (cell instanceof Number n) {
                        total += n.doubleValue();
                    } else if (cell != null) {
                        //容错：行内数字列以字符串提交时仍计入合计
                        try {
                            total += Double.parseDouble(cell.toString());
                        } catch (NumberFormatException ignore) {
                            //非数字单元格不计
                        }
                    }
                }
                sum.put(fk, normalizeTotal(total));
            }
        }

        Map<String, Object> detail = new HashMap<>();
        detail.put("list", rows);
        detail.put("count", rows.size());
        detail.put("sum", sum);
        return detail;
    }

    /** 合计为整数时落 Long（Aviator 比较时 1000 与 Long 行为一致，展示不带 .0） */
    private Object normalizeTotal(double total) {
        if (!Double.isInfinite(total) && total == Math.rint(total) && Math.abs(total) < 9.007199254740992E15) {
            return Long.valueOf((long) total);
        }
        return Double.valueOf(total);
    }

    private String[] splitSegments(String vkey) {
        String[] segments = vkey.split("\\.", -1);
        for (String s : segments) {
            if (s.isEmpty()) {
                log.warn("变量键含空段，跳过: [{}]", vkey);
                return null;
            }
        }
        return segments;
    }

    /** 按 segments 逐层嵌套；路径中途已是叶子（键冲突）时防御性跳过并告警 */
    @SuppressWarnings("unchecked")
    private void nest(Map<String, Object> root, String[] segments, Object value, String vkey) {
        Map<String, Object> current = root;
        for (int i = 0; i < segments.length - 1; i++) {
            Object next = current.get(segments[i]);
            if (next == null) {
                Map<String, Object> child = new HashMap<>();
                current.put(segments[i], child);
                current = child;
            } else if (next instanceof Map<?, ?>) {
                current = (Map<String, Object>) next;
            } else {
                log.warn("变量键路径与已有叶子冲突，跳过: [{}]", vkey);
                return;
            }
        }
        String leaf = segments[segments.length - 1];
        if (current.containsKey(leaf)) {
            log.warn("变量键重复嵌套（以最后写入覆盖）: [{}]", vkey);
        }
        current.put(leaf, value);
    }
}
