package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.event.F2EParam;
import org.farm2.base.event.F2Event;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.service.dto.AppInfoDto;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.social.domain.EmsgEvent;
import org.farm2.social.domain.EmsgUser;
import org.farm2.social.dto.EmsgEventDto;
import org.farm2.social.dto.EmsgUserDto;
import org.farm2.social.dto.web.SkcMsgDto;
import org.farm2.social.enums.SkcEmsgReceiverTypeEnum;
import org.farm2.social.enums.SkcEmsgTemplateFlagEnum;
import org.farm2.social.service.EmsgEventServiceInter;
import org.farm2.social.service.EmsgUserServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 事件自动消息服务
 */
@Component
@Slf4j
public class WebUserMsgService {

    /**
     * 参数占位符 {p:参数名}
     */
    private static final Pattern PARAM_PLACEHOLDER = Pattern.compile("\\{p:([a-z][a-z0-9_]{1,63})}");

    @Autowired
    private EmsgEventServiceInter emsgEventServiceImpl;
    @Autowired
    private EmsgUserServiceInter emsgUserServiceImpl;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private WebEventService webEventService;
    @Autowired
    private HrEmpPositionDao hrEmpPositionDao;
    @Autowired
    private HrEmpManagerServiceInter hrEmpManagerService;

    /**
     * 检查消息是否应该被发送（5秒内不发送重复消息）
     *
     * @param userKey 用户key
     * @param title   消息标题
     * @param content 消息内容
     * @return true-可以发送，false-应该过滤掉
     */
    private boolean shouldSendMessage(String userKey, String title, String content) {
        try {
            // 生成消息的唯一标识（基于用户key、标题和内容的哈希）
            String msgHash = generateMessageHash(userKey, title, content);
            String cacheKey = "MSG_DEDUP_" + userKey + "_" + msgHash;

            // 检查缓存中是否存在该消息的记录
            Long lastSendTime = FarmCaches.getInstance().getCacheData(cacheKey, FarmCacheKeys.SOCIAL_MSG_DEDUP);

            if (lastSendTime != null) {
                long currentTime = System.currentTimeMillis();
                long timeDiff = currentTime - lastSendTime;

                // 如果距离上次发送不足5秒，则不发送
                if (timeDiff < 5000) {
                    log.debug("消息去重：用户[{}]在{}ms内收到过相同消息，标题[{}]", userKey, timeDiff, title);
                    return false;
                }
            }

            // 记录当前发送时间
            FarmCaches.getInstance().putCacheData(cacheKey, System.currentTimeMillis(), FarmCacheKeys.SOCIAL_MSG_DEDUP);
            return true;
        } catch (Exception e) {
            log.error("消息去重检查失败: {}", e.getMessage(), e);
            // 如果检查失败，默认允许发送，避免影响正常功能
            return true;
        }
    }

    /**
     * 生成消息的唯一哈希值
     *
     * @param userKey 用户key
     * @param title   消息标题
     * @param content 消息内容
     * @return 哈希值
     */
    private String generateMessageHash(String userKey, String title, String content) {
        String combined = userKey + "|" + title + "|" + content;
        return Integer.toString(combined.hashCode());
    }

    public List<SkcMsgDto> getEventMsgs(F2Event event) {
        List<SkcMsgDto> msgs = new ArrayList<>();
        /*
          1.加载系统定义的触发规则
          2.加载用户
         */
        List<EmsgEventDto> allEmsgEvents = FarmCaches.getInstance().getCacheData("ALL", FarmCacheKeys.SOCIAL_EMSGS, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                List<EmsgEventDto> eventDtos = new ArrayList<>();
                List<EmsgEvent> events = emsgEventServiceImpl.getEmsgEvents(DataQuery.getInstance().addRule(new DBRule("STATE", "1", "=")));
                for (EmsgEvent emsgEvent : events) {
                    EmsgEventDto dto = new EmsgEventDto();
                    dto = FarmBeanUtils.copyProperties(emsgEvent, dto);
                    List<EmsgUser> users = emsgUserServiceImpl.getEmsgUsers(DataQuery.getInstance().addRule(new DBRule("EMSGEVENTID", emsgEvent.getId(), "=")));
                    if (users != null && !users.isEmpty()) {
                        dto.setUsers(users.stream().map(node -> FarmBeanUtils.copyProperties(node, new EmsgUserDto())).toList());
                    } else {
                        dto.setUsers(new ArrayList<>());
                    }
                    eventDtos.add(dto);
                }
                return eventDtos;
            }
        });
        //加载事件消息定义
        for (EmsgEventDto msgEvent : allEmsgEvents) {
            // 检查事件类型是否匹配
            if (!isEventMatch(msgEvent, event)) {
                continue;
            }

            //管理员模板优先；模板标题/内容留空时兜底事件自带主题/描述（按字段各自独立兜底）
            String title = StringUtils.isNotBlank(msgEvent.getMsgtitle())
                    ? replaceTemplateFlag(msgEvent.getMsgtitle(), event)
                    : replaceTemplateFlag(event.getSubjectOrDefault(), event);
            String content = StringUtils.isNotBlank(msgEvent.getMsgcontent())
                    ? replaceTemplateFlag(msgEvent.getMsgcontent(), event)
                    : (event.getContent() != null ? replaceTemplateFlag(event.getContent(), event) : null);
            //事件无正文且管理员未配内容：避免空通知，跳过本规则
            if (StringUtils.isBlank(content)) {
                continue;
            }

            //加载事件用户定义
            if (msgEvent.getUsers() != null) {
                for (EmsgUserDto user : msgEvent.getUsers()) {
                    //获得用户实例
                    for (String userKey : getMsgUserKeys(user, event)) {
                        // 检查是否在5秒内发送过相同消息
                        if (!shouldSendMessage(userKey, title, content)) {
                            continue; // 跳过重复消息
                        }

                        SkcMsgDto msg = new SkcMsgDto();
                        msg.setTitle(title);
                        msg.setContent(content);
                        msg.setUserKey(userKey);
                        msgs.add(msg);
                    }
                }
            }
        }
        return msgs;
    }

    private List<String> getMsgUserKeys(EmsgUserDto user, F2Event event) {
        /*
            ACTION_USER("事件触发者"),           // 执行操作的用户
            OBJECT_USER("事件对象作者"),            // 被操作对象的创建者/所有者
            SPECIFIED_USER("指定用户"),          // RECEIVER_KEY = 用户key
            SPECIFIED_ROLE("指定角色"),          // RECEIVER_KEY = 角色key
            SPECIFIED_POSITION("指定岗位"),      // RECEIVER_KEY = HR岗位ID
            ACTION_USER_MANAGER("触发者的直接领导"),
            OBJECT_USER_MANAGER("对象作者的直接领导"),
         */
        List<String> users = new ArrayList<>();
        if (SkcEmsgReceiverTypeEnum.ACTION_USER.name().equals(user.getReceivertype())) {
            //"事件触发者"
            if (event.getAction() != null && event.getAction().getOperator() != null && StringUtils.isNotBlank(event.getAction().getOperator().getUserKey())) {
                users.add(event.getAction().getOperator().getUserKey());
            }
        }
        if (SkcEmsgReceiverTypeEnum.OBJECT_USER.name().equals(user.getReceivertype())) {
            //"事件对象作者"
            String userKey = resolveObjOwnerKey(event);
            if (StringUtils.isNotBlank(userKey)) {
                users.add(userKey);
            }
        }
        if (SkcEmsgReceiverTypeEnum.SPECIFIED_USER.name().equals(user.getReceivertype())) {
            //指定用户
            if (StringUtils.isNotBlank(user.getReceiverkey())) {
                users.add(user.getReceiverkey());
            }
        }
        if (SkcEmsgReceiverTypeEnum.SPECIFIED_ROLE.name().equals(user.getReceivertype())) {
            //指定角色
            if (StringUtils.isNotBlank(user.getReceiverkey())) {
                Set<String> userkeys = farmUserService.getUserkeysByRole(user.getReceiverkey());
                if (userkeys != null) {
                    users.addAll(userkeys);
                }
            }
        }
        if (SkcEmsgReceiverTypeEnum.SPECIFIED_POSITION.name().equals(user.getReceivertype())) {
            //指定岗位：receiverkey=HR岗位ID，通知当前在岗人员（事件时实时解析，任职变动即时生效）
            if (StringUtils.isNotBlank(user.getReceiverkey())) {
                List<String> userkeys = hrEmpPositionDao.findUserKeysByPositionId(user.getReceiverkey());
                if (userkeys != null) {
                    users.addAll(userkeys);
                }
            }
        }
        if (SkcEmsgReceiverTypeEnum.ACTION_USER_MANAGER.name().equals(user.getReceivertype())) {
            //触发者的直接领导
            addManagerKey(users, event != null ? event.getActionUserKey() : null);
        }
        if (SkcEmsgReceiverTypeEnum.OBJECT_USER_MANAGER.name().equals(user.getReceivertype())) {
            //对象作者的直接领导
            addManagerKey(users, resolveObjOwnerKey(event));
        }
        if (SkcEmsgReceiverTypeEnum.EVENT_RECEIVERS.name().equals(user.getReceivertype())) {
            //事件携带接收人群：名单由业务发射时给定（F2Event.receiverKeys），引擎不认识业务、不做任何反查；
            //事件未携带名单（null/空）解析为 0 人静默跳过，与"岗位无人在岗"同口径
            List<String> carried = event.getReceiverKeys();
            if (carried != null && !carried.isEmpty()) {
                users.addAll(carried);
            }
        }
        // 跳过操作人：仅显式 SKIPSELF='1'/'true' 才跳过；空/未配置默认不跳过（v0.9.0 起）
        if (shouldSkipSelf(user) && event != null) {
            String actorKey = event.getActionUserKey();
            if (StringUtils.isNotBlank(actorKey)) {
                users.removeIf(actorKey::equals);
            }
        }
        return users;
    }

    /**
     * 解析事件对象属主登录名：事件自带属主直接用，否则经 appInfo 补全
     * （"对象作者"/"对象作者的直接领导"两类接收人共用口径）
     */
    private String resolveObjOwnerKey(F2Event event) {
        if (event == null || event.getObj() == null) {
            return null;
        }
        if (event.getObj().getOperator() != null && StringUtils.isNotBlank(event.getObj().getOperator().getUserKey())) {
            return event.getObj().getOperator().getUserKey();
        }
        //如果事件没有带全信息，就自动补全
        AppInfoDto info = webEventService.getAppInfo(event.getObj().getType().name(), event.getObj().getId());
        return info != null ? info.getUserKey() : null;
    }

    /**
     * 把指定用户的当前直接领导加入接收人清单。
     * 无汇报关系 / managerkey 为空 / 推导落空('NONE') 一律静默跳过（与"指定角色空集"同口径）
     */
    private void addManagerKey(List<String> users, String userKey) {
        if (StringUtils.isBlank(userKey)) {
            return;
        }
        HrEmpManager manager = hrEmpManagerService.getCurrentManager(userKey);
        if (manager == null || StringUtils.isBlank(manager.getManagerkey()) || "NONE".equals(manager.getManagerkey())) {
            return;
        }
        users.add(manager.getManagerkey());
    }

    /**
     * 是否跳过操作人。SKIPSELF 字段语义（v0.9.0 起默认不跳过）：
     *   '1' / 'true' → 跳过
     *   '0' / 'false' → 不跳
     *   null / 空 → 不跳过（默认，与 DB DEFAULT '0' 保持一致）
     */
    private boolean shouldSkipSelf(EmsgUserDto user) {
        if (user == null) {
            return false;
        }
        String skipSelf = user.getSkipself();
        if (StringUtils.isBlank(skipSelf)) {
            return false;
        }
        return "1".equals(skipSelf) || "true".equalsIgnoreCase(skipSelf);
    }

    /**
     * 检查事件是否与配置匹配
     */
    private boolean isEventMatch(EmsgEventDto msgEvent, F2Event event) {
        if (event == null || event.getObj() == null || event.getAction() == null) {
            return false;
        }

        // 检查对象类型是否匹配
        if (StringUtils.isNotBlank(msgEvent.getObjecttype())) {
            if (!msgEvent.getObjecttype().equals(event.getObj().getType().name())) {
                return false;
            }
        }

        // 检查动作类型是否匹配
        if (StringUtils.isNotBlank(msgEvent.getActiontype())) {
            if (!msgEvent.getActiontype().equals(event.getAction().getType().name())) {
                return false;
            }
        }

        return true;
    }

    /**
     * 替换模板参数
     *
     * @param str
     * @param event
     * @return
     */
    private String replaceTemplateFlag(String str, F2Event event) {
        try {
            if (event == null) {
                return str;
            }

            // 事件主题（不依赖操作人）
            str = str.replace(SkcEmsgTemplateFlagEnum.SUBJECT.getFlag(),
                    event.getSubjectOrDefault() != null ? event.getSubjectOrDefault() : "");
            // 事件描述（F2Event.content，可为空；提前注入——描述内嵌的 {p:x}/{USER_NAME}
            // 等占位符由后续轮次照常展开，与"未配内容模板时兜底渲染描述"同一管线）
            str = str.replace(SkcEmsgTemplateFlagEnum.CONTENT.getFlag(),
                    event.getContent() != null ? event.getContent() : "");

            // 动作操作人：操作人缺席时 USER_NAME/USER_KEY 保持原样，不影响其他占位符
            String operatorUserKey = event.getAction() != null && event.getAction().getOperator() != null
                    ? event.getAction().getOperator().getUserKey() : null;
            if (StringUtils.isNotBlank(operatorUserKey)) {
                FarmUserContext user = farmUserService.getUserByLoginName(operatorUserKey, true);
                String userName = user != null ? user.getName() : operatorUserKey;
                str = str.replace(SkcEmsgTemplateFlagEnum.USER_NAME.getFlag(), userName);
                str = str.replace(SkcEmsgTemplateFlagEnum.USER_KEY.getFlag(), operatorUserKey);
            }

            // 对象相关占位符
            if (event.getObj() != null) {
                String objTitle = webEventService.getObjTitle(event.getObj().getType().name(), event.getObj().getId());
                str = str.replace(SkcEmsgTemplateFlagEnum.OBJ_NAME.getFlag(), objTitle != null ? objTitle : "");
                str = str.replace(SkcEmsgTemplateFlagEnum.OBJ_TYPE.getFlag(), event.getObj().getType().getTitle() != null ? event.getObj().getType().getTitle() : "");
                str = str.replace(SkcEmsgTemplateFlagEnum.OBJ_ID.getFlag(), event.getObj().getId() != null ? event.getObj().getId() : "");

                //对象所属人：事件自带属主直接用，否则经 appInfo 补全（与"对象作者"接收人同口径）
                String ownerKey = event.getObj().getOperator() != null
                        ? event.getObj().getOperator().getUserKey() : null;
                if (StringUtils.isBlank(ownerKey)) {
                    AppInfoDto info = webEventService.getAppInfo(event.getObj().getType().name(), event.getObj().getId());
                    ownerKey = info != null ? info.getUserKey() : null;
                }
                str = str.replace(SkcEmsgTemplateFlagEnum.OBJ_USER_KEY.getFlag(),
                        StringUtils.isNotBlank(ownerKey) ? ownerKey : "");
                if (StringUtils.isNotBlank(ownerKey)) {
                    FarmUserContext owner = farmUserService.getUserByLoginName(ownerKey, true);
                    String ownerName = owner != null && owner.getName() != null ? owner.getName() : ownerKey;
                    str = str.replace(SkcEmsgTemplateFlagEnum.OBJ_USER_NAME.getFlag(), ownerName);
                }
            }

            // 处理action类型和时间
            if (event.getAction() != null) {
                if (event.getAction().getType() != null) {
                    str = str.replace(SkcEmsgTemplateFlagEnum.ACTION_NAME.getFlag(), event.getAction().getType().getTitle() != null ? event.getAction().getType().getTitle() : "");
                }
                if (event.getAction().getTime() != null) {
                    str = str.replace(SkcEmsgTemplateFlagEnum.TIME.getFlag(), FarmTimeTool.getFormatTimeDate12(event.getAction().getTime(), "yyyy年MM月dd日HH点mm分"));
                }
            }

            //事件参数 {p:参数名}：正则单次扫描替换，参数值不再展开，防止递归
            if (event.getParams() != null && !event.getParams().isEmpty()) {
                Map<String, String> paramValues = new LinkedHashMap<>();
                for (F2EParam param : event.getParams()) {
                    paramValues.put(param.getName(), param.getValue());
                }
                Matcher matcher = PARAM_PLACEHOLDER.matcher(str);
                StringBuilder result = new StringBuilder();
                while (matcher.find()) {
                    String value = paramValues.get(matcher.group(1));
                    matcher.appendReplacement(result,
                            Matcher.quoteReplacement(value != null ? value : matcher.group(0)));
                }
                matcher.appendTail(result);
                str = result.toString();
            }

            return str;
        } catch (Exception e) {
            log.error("模板参数替换失败: {}", e.getMessage(), e);
            return str;
        }
    }
}
