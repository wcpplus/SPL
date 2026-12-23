package org.farm2.perf.event;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventParamSpec;
import org.farm2.base.event.EventReceipt;
import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.enums.F2EParamT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.event.registry.EventDefinitionRegistry;
import org.farm2.perf.domain.PerfRrun;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 结果规则事件发射组件（P5-R4c）。
 *
 * <p>把一条 perf_rrun 记录构造成系统事件并经 {@link Farm2Events#emitWithReceipt} 发射。
 * 规则动作可选全系统任意已登记事件（不仅限本批 7 个 PERF_RESULT），故本组件通用解析 ACTIONTYPE。
 *
 * <p><b>参数装配铁律（审查 M1）</b>：规则静态 PARASJSON 与运行期参数先合并成单个 Map
 * （运行期同名键覆盖静态键；F2EventBuilder 同名键二次 addParam 会直接抛，严禁分两次塞），
 * 再按目标事件 EventDefinition.paramSpecs 过滤——规格内的键才注入，未登记键一律丢弃，
 * 否则存量规则指向既有事件时 build() 必抛、记录永久卡待人工且重试同路径必败。
 *
 * @author farm2-perf
 */
@Slf4j
@Component
public class PerfResultEventEmitter {

    /** LASTERROR 截断长度（表列 varchar1024，留余量给前缀）。 */
    private static final int ERROR_MAX = 900;

    /**
     * 构造并发射一条结果事件。调用方必须处于无活动事务上下文（afterCommit 回调或手工重试发射段）。
     *
     * @param run           执行记录（含 actionType/parasJson/execKey/sheetId/cycleId）
     * @param ownerObjkey   被考核人登录名（走 objectOwner 路由，不进静态参数）
     * @param runtimeParams 运行期参数（键为事件参数名、值统一字符串；score/coef 传数字字符串、publish_time 传 14 位）
     * @return 总线回执；构造失败（动作未登记/参数非法）包装为 REJECTED，不向上抛，由调用方转待人工
     */
    public EventReceipt emit(PerfRrun run, String ownerObjkey, Map<String, String> runtimeParams) {
        try {
            EventDefinition definition = resolveDefinition(run.getActiontype());
            if (definition == null) {
                return EventReceipt.rejected(truncate("目标事件未登记事件定义: " + run.getActiontype()));
            }
            //铁律：合并 + 按目标事件 paramSpecs 过滤，未登记键不注入（纯逻辑抽到 assembleParams 可单测）
            Map<String, String> filtered = assembleParams(run.getParasjson(), runtimeParams, definition);
            F2EventBuilder builder = Farm2Events.builder(
                            definition.getKey().getObjectType(), run.getSheetid(),
                            definition.getKey().getActionType())
                    .objectOwner(ownerObjkey);
            for (Map.Entry<String, EventParamSpec> entry : definition.getParamSpecs().entrySet()) {
                String value = filtered.get(entry.getKey());
                if (value == null) {
                    continue; //规格内但本次无值：少传合法（与 PerfEventEmitter 匿名参数同口径）
                }
                addTypedParam(builder, entry.getValue(), entry.getKey(), value);
            }
            return Farm2Events.emitWithReceipt(builder.build());
        } catch (Exception e) {
            //构造/发射异常不连累调用方主流程，转 REJECTED 由派发器落待人工（LASTERROR 可溯）
            log.warn("R4c 结果事件发射被拒 execKey={} action={}: {}",
                    run.getExeckey(), run.getActiontype(), e.getMessage());
            return EventReceipt.rejected(truncate("事件构造/发射异常: " + e.getMessage()));
        }
    }

    private EventDefinition resolveDefinition(String actionType) {
        if (actionType == null || actionType.indexOf('.') < 0) {
            return null;
        }
        int dot = actionType.indexOf('.');
        try {
            F2EObjectT objectType = F2EObjectT.valueOf(actionType.substring(0, dot));
            F2EActionT actionT = F2EActionT.valueOf(actionType.substring(dot + 1));
            return EventDefinitionRegistry.get(new EventKey(objectType, actionT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 参数装配铁律的纯逻辑（包级静态，便于黄金单测直接断言）：静态 PARASJSON 与运行期参数先合并
     * （运行期同名键覆盖静态键），再只保留目标事件 paramSpecs 规格内的键，未登记键一律剔除。
     */
    static Map<String, String> assembleParams(String staticParasJson, Map<String, String> runtimeParams,
                                              EventDefinition definition) {
        Map<String, String> merged = new LinkedHashMap<>();
        if (staticParasJson != null && !staticParasJson.isBlank()) {
            Map<String, String> staticMap = JSON.parseObject(staticParasJson, LinkedHashMap.class);
            if (staticMap != null) {
                merged.putAll(staticMap);
            }
        }
        if (runtimeParams != null) {
            merged.putAll(runtimeParams); //运行期同名键覆盖静态键
        }
        //按规格过滤：只保留目标事件登记的参数
        Map<String, String> filtered = new LinkedHashMap<>();
        for (String key : definition.getParamSpecs().keySet()) {
            String value = merged.get(key);
            if (value != null) {
                filtered.put(key, value);
            }
        }
        return filtered;
    }

    /** 按规格类型走 builder 的强类型方法（错型会在 build() 抛，这里让异常上浮到 emit 的 catch 转 REJECTED）。 */
    private void addTypedParam(F2EventBuilder builder, EventParamSpec spec, String name, String value) {
        F2EParamT type = spec.getType();
        switch (type) {
            case INT -> builder.number(name, Integer.parseInt(value));
            case LONG -> builder.number(name, Long.parseLong(value));
            case DECIMAL -> builder.decimal(name, Double.parseDouble(value));
            case BOOL -> builder.bool(name, Boolean.parseBoolean(value));
            case DATETIME -> builder.date(name, value); //12/14 位时间码，builder 内部转 ISO
            case TEXT -> builder.text(name, value);
        }
    }

    private String truncate(String msg) {
        if (msg == null) {
            return "未知错误";
        }
        return msg.length() > ERROR_MAX ? msg.substring(0, ERROR_MAX) : msg;
    }
}
