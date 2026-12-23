package org.farm2.base.event;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EParamT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.event.registry.EventDefinitionRegistry;
import org.farm2.tools.time.FarmTimeTool;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 事件构造器：构造带主题/描述/类型化参数/internal技术属性的事件。
 * <p>
 * - 操作人在 build() 调用时从请求线程一次性快照，不延迟到事务提交或消费线程；
 * - 单次使用，重复 emit/build 抛异常；
 * - 参数名规则：小写字母开头，字符集 [a-z0-9_]，长度 2~64；
 * - 参数值超长（&gt;{@link F2EParam#MAX_VALUE_LENGTH}）或参数重名抛异常，不静默截断。
 */
@Slf4j
public class F2EventBuilder {

    /**
     * DATETIME 参数统一 ISO-8601 格式
     */
    private static final String ISO_DATETIME = "yyyy-MM-dd'T'HH:mm:ss";

    private static final Pattern NAME_PATTERN = Pattern.compile("[a-z][a-z0-9_]{1,63}");

    /**
     * 事件携带接收人名单上限：fail-fast 防异常调用把事件对象撑爆，
     * 真实规模受组织花名册人数约束（百到千级），远低于此值。
     */
    public static final int MAX_RECEIVER_KEYS = 10000;

    private final F2EObjectT objectType;
    private final String objectId;
    private final F2EActionT actionType;
    private String subject;
    private String content;
    private final Map<String, F2EParam> params = new LinkedHashMap<>();
    private final Map<String, String> internals = new LinkedHashMap<>();
    private FarmUserContext explicitOperator;
    private String operatorLoginName;
    private boolean anonymous;
    private String objectOwnerKey;
    /** 事件携带接收人名单；null=未携带（归一化后不会是空列表） */
    private List<String> receiverKeys;
    private boolean used;

    public F2EventBuilder(F2EObjectT objectType, String objectId, F2EActionT actionType) {
        this.objectType = objectType;
        this.objectId = objectId;
        this.actionType = actionType;
    }

    public F2EventBuilder subject(String subject) {
        this.subject = subject;
        return this;
    }

    public F2EventBuilder content(String content) {
        this.content = content;
        return this;
    }

    public F2EventBuilder number(String name, int value) {
        addParam(F2EParamT.INT, name, Integer.toString(value));
        return this;
    }

    public F2EventBuilder number(String name, long value) {
        addParam(F2EParamT.LONG, name, Long.toString(value));
        return this;
    }

    public F2EventBuilder decimal(String name, double value) {
        addParam(F2EParamT.DECIMAL, name, Double.toString(value));
        return this;
    }

    public F2EventBuilder text(String name, String value) {
        addParam(F2EParamT.TEXT, name, value);
        return this;
    }

    public F2EventBuilder bool(String name, boolean value) {
        addParam(F2EParamT.BOOL, name, Boolean.toString(value));
        return this;
    }

    public F2EventBuilder date(String name, String time14) {
        addParam(F2EParamT.DATETIME, name, FarmTimeTool.getFormatTimeDate12(time14, ISO_DATETIME));
        return this;
    }

    public F2EventBuilder internal(String key, String value) {
        if (StringUtils.isBlank(key)) {
            throw new IllegalArgumentException("internal属性名不能为空");
        }
        if (internals.put(key, value) != null) {
            throw new IllegalStateException("internal属性重复:" + key);
        }
        return this;
    }

    private void addParam(F2EParamT type, String name, String value) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw new IllegalArgumentException("事件参数名必须小写字母开头、2~64位[a-z0-9_]:" + name);
        }
        if (value != null && value.length() > F2EParam.MAX_VALUE_LENGTH) {
            throw new IllegalArgumentException("事件参数[" + name + "]值超过" + F2EParam.MAX_VALUE_LENGTH
                    + "字，不允许截断，请拆分或缩短");
        }
        if (params.put(name, new F2EParam(name, type, value)) != null) {
            throw new IllegalStateException("事件参数重名:" + name);
        }
    }

    /**
     * 显式指定操作人（带IP）
     */
    public F2EventBuilder operator(FarmUserContext user) {
        this.explicitOperator = user;
        return this;
    }

    /**
     * 显式指定操作人登录名（动作人与当前线程用户不一致，如审核通过时动作人为提交人）
     */
    public F2EventBuilder operatorLoginName(String loginName) {
        this.operatorLoginName = loginName;
        return this;
    }

    /**
     * 显式表达无操作人
     */
    public F2EventBuilder anonymous() {
        this.anonymous = true;
        return this;
    }

    /**
     * 事件对象属主登录名
     */
    public F2EventBuilder objectOwner(String userKey) {
        this.objectOwnerKey = userKey;
        return this;
    }

    /**
     * 携带接收人名单（Collection 形态）：业务发射时一次性指定的路由数据，
     * 配合消息规则的"事件携带接收人群"类型使用，不进参数、不落审计库。
     * 不携带的标准姿势是不调用本方法；请勿裸传 null（与可变参数重载构成编译歧义）。
     */
    public F2EventBuilder receiverKeys(List<String> keys) {
        this.receiverKeys = normalizeReceiverKeys(keys);
        return this;
    }

    /**
     * 携带接收人名单（可变参数形态，少量人时省事）。运行期 null 数组防御为"不携带"。
     */
    public F2EventBuilder receiverKeys(String... keys) {
        this.receiverKeys = normalizeReceiverKeys(keys == null ? null : Arrays.asList(keys));
        return this;
    }

    /**
     * 名单归一化（两入口共用，禁止各写判空）：
     * ①过滤 null 元素与空白项（StringUtils.isBlank，String::isBlank 遇 null 元素会 NPE）
     * ②按首次出现顺序去重 ③全空归一为 null ④超限 fail-fast ⑤List.copyOf 不可变副本。
     * 顺序铁律：过滤必须严格先于 copyOf——List.copyOf 遇 null 元素直接 NPE。
     */
    private static List<String> normalizeReceiverKeys(List<String> keys) {
        if (keys == null) {
            return null;
        }
        LinkedHashSet<String> distinct = new LinkedHashSet<>();
        for (String key : keys) {
            if (StringUtils.isNotBlank(key)) {
                distinct.add(key);
            }
        }
        if (distinct.isEmpty()) {
            return null;
        }
        if (distinct.size() > MAX_RECEIVER_KEYS) {
            throw new IllegalStateException("事件携带接收人名单超过上限 " + MAX_RECEIVER_KEYS
                    + " 人，实际 " + distinct.size() + " 人，不允许静默截断");
        }
        return List.copyOf(distinct);
    }

    /**
     * 构造事件：操作人快照；参数按事件定义校验；主题缺省生成；content/subject 截断
     */
    public F2Event build() {
        if (used) {
            throw new IllegalStateException("事件Builder单次使用，不能重复构造");
        }
        used = true;

        F2EObject obj = StringUtils.isNotBlank(objectOwnerKey)
                ? new F2EObject(objectType, objectId, objectOwnerKey)
                : new F2EObject(objectType, objectId);
        F2EAction action = buildAction();
        validateParams();

        String sub = StringUtils.isBlank(subject)
                ? objectType.getTitle() + "·" + actionType.getTitle()
                : truncate("主题", subject, 128);
        String cont = StringUtils.isBlank(content) ? null : truncate("描述", content, 2000);
        List<F2EParam> paramList = params.isEmpty() ? null : List.copyOf(params.values());
        Map<String, String> internalMap = internals.isEmpty() ? null : Map.copyOf(internals);

        return new F2Event(obj, action, sub, cont, paramList, internalMap, receiverKeys);
    }

    private F2EAction buildAction() {
        if (anonymous) {
            return new F2EAction(actionType, (FarmUserContext) null);
        }
        if (explicitOperator != null) {
            return new F2EAction(actionType, explicitOperator);
        }
        if (StringUtils.isNotBlank(operatorLoginName)) {
            return new F2EAction(actionType, operatorLoginName);
        }
        return new F2EAction(actionType);
    }

    private void validateParams() {
        EventDefinition def = EventDefinitionRegistry.get(new EventKey(objectType, actionType));
        if (def == null) {
            return;
        }
        for (F2EParam param : params.values()) {
            EventParamSpec expected = def.getParamSpecs().get(param.getName());
            if (expected == null) {
                throw new IllegalStateException("事件" + objectType.name() + "." + actionType.name()
                        + "不允许传入参数:" + param.getName());
            }
            if (expected.getType() != param.getType()) {
                throw new IllegalStateException("事件参数[" + param.getName() + "]规格为" + expected.getType()
                        + "，实传" + param.getType());
            }
        }
    }

    private String truncate(String field, String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        log.warn("事件{}长度超过{}字已截断", field, max);
        return text.substring(0, max);
    }

    public void emit() {
        Farm2Events.emit(build());
    }
}
