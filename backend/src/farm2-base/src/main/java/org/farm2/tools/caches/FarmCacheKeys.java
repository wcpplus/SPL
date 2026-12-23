package org.farm2.tools.caches;

/**
 * 缓存key
 */
public enum FarmCacheKeys {
    //返回localUser
    API_TOKEN_USER("RESTFULL接口TOKEN缓存（授权用）", 100, minutes(30), NONE()),
    //返回localUser
    API_TICKET_USER("通过临时登录码获取用户", 1000, minutes(5), NONE()),
    //缓存当前登录用户
    LOGIN_USER("登录用户", 5000, NONE(), hour(3)),
    //用户缓存(loginname->FarmUserContext)
    CONTEXT_USER("用户缓存", 5000, NONE(), second(30)),
    //在线用户
    ONLINE_USER("在线用户", 5000, NONE(), minutes(30)),
    //用户前台菜单
    USER_MENUS_APP("用户前台菜单", 5000, NONE(), minutes(30)),
    //用户后台菜单
    USER_MENUS_FRAME("用户后台菜单", 5000, NONE(), minutes(30)),
    //缓存用户名称
    USER_NAME("用户姓名", 1000, minutes(10), NONE()),
    //返回LocalUser
    USER_BY_KEY("用户", 1000, minutes(10), NONE()),
    //
    USER_ROLES("用户角色列表", 1000, minutes(30), NONE()),
    //
    USER_JOIN_NUM("用户收藏数量", 1000, minutes(10), NONE()),
    //
    USER_KNOW_NUM("用户知识数量", 1000, minutes(10), NONE()),
    //
    USER_TODAY_EVENT_NUMS("用户当日事件统计数量", 1000, minutes(30), NONE()),
    // 缓存系统参数
    //全局唯一（subKey 固定 GLOBAL）：权限节点(type=2)定义的非通配 key 全集，
    //权限树增删改后主动清，12 小时 TTL 仅作兜底
    CONCRETE_ACTIONS("具体权限点全集", 100, NONE(), hour(12)),
    PARAMETER("系统参数", 5000, NONE(), hour(3)),
    // 缓存角色自定义参数
    ROLE_PARAMETER("角色自定义参数", 5000, NONE(), hour(3)),
    // 加密盐缓存
    SALT("加密盐", 5000, minutes(1), NONE()),
    //登录校验错误次数
    LOGIN_ERROR_NUM("登录校验错误次数", 5000, NONE(), minutes(10)),
    //图片验证码
    LOGIN_IMG_CODES("缓存的登录验证码", 5000, NONE(), minutes(2)),
    //刷新令牌使用量(目的为了放置过度使用)
    JWT_REFRESH_KES("JWT刷新次数", 5000, NONE(), minutes(10)),
    //客户端访问计数器
    CLIENT_VISIT_COUNTER("客户端访问计数器", 10000, minutes(1), NONE()),
    //附件信息 ResourceFile
    RESOURCE_FILE("附件信息", 3000, NONE(), hour(8)),
    //扩展文件 用于预览
    EXTEND_FILE("扩展文件信息", 3000, NONE(), hour(8)),
    //扩展文件 用于预览
    TALK_MSG("AI会话信息缓存", 3000, NONE(), hour(2)),
    //扩展文件 用于预览
    PROCESS("处理进度", 1000, minutes(10), NONE()),
    //AI模型客户端
    LLM_CLIENT("AI模型客户端", 1000, NONE(), minutes(5)),
    //通过TALK或EMB获得可用客户端
    LLM_AUTO_ABLE_CLIENT("可用的AI模型客户端", 1000, NONE(), minutes(5)),
    //AI流程上下文
    AI_APP_CONTEXT("AI流程上下文", 1000, NONE(), minutes(10)),
    //AI历史消息
    AI_APP_HIS_CONTEXT("AI历史上下文", 1000, NONE(), minutes(20)),
    //AI应用状态
    AI_APP_STATE("AI应用状态", 1000, NONE(), minutes(10)),
    //
    TAG_KNOW_NUM("标签下知识量", 3000, minutes(30), NONE()),
    //
    TAG("标签缓存", 3000, NONE(), minutes(30)),
    //id->SkcType
    TYPE("分类缓存", 1000, NONE(), minutes(10)),
    //
    TYPE_TAG("分类标签缓存", 3000, NONE(), minutes(60)),
    //tagId->标签分级(DOMAIN/ENTITY/SCENE/MANAGE)，无分型缓存空串
    TAG_LEVEL("标签分级缓存", 5000, NONE(), minutes(30)),
    //获得下级子分类
    TYPES_BY_PARENT_ID("获得下级子分类", 3000, minutes(30), NONE()),
    //
    KNOW_VIEW_IMGS("知识预览图册", 3000, NONE(), minutes(30)),
    //
    KNOW_SHOW_TYPES("知识分类信息", 3000, NONE(), minutes(30)),
    //
    KNOW("知识缓存", 10000, NONE(), minutes(30)),
    //
    KNOW_NEW_IDS("最新知识列表", 1000, minutes(30), NONE()),
    //
    KNOW_TAGS("知识标签缓存", 3000, NONE(), minutes(30)),
    //
    KNOW_TEXT("知识正文缓存", 3000, NONE(), minutes(30)),
    //
    EVENT_USER_KNOW_VISIT("用户知识访问事件缓存", 1000, minutes(5), NONE()),
    //
    SORT_KNOW("排序知识缓存", 100000, NONE(), hour(24)),
    //用户社交行为避免重复点击，点击后添加缓存
    SOCIAL_REPEAT_CHECK("社交点击", 1000, hour(24), NONE()),
    //
    SOCIAL_INFO("缓存社交统计", 2000, minutes(10), NONE()),
    //int
    SOCIAL_COMMENT_NUM("评论数量", 1000, minutes(20), NONE()),
    //
    SOCIAL_USER_MESSAGES("用户消息", 2000, minutes(5), NONE()),
    //boolean
    SOCIAL_JOIN_IS("用户是否收藏某对象", 1000, minutes(20), NONE()),
    //
    SOCIAL_USER_MESSAGE_NUM("用户消息数量", 2000, minutes(5), NONE()),
    //事件消息触发规则（含用户）
    SOCIAL_EMSGS("事件消息触发规则（含用户）", 500, minutes(60), NONE()),
    //事件消息防重复发送（userKey+msgHash -> timestamp）
    SOCIAL_MSG_DEDUP("事件消息防重复发送", 10000, second(5), NONE()),
    //
    PERMISSION_TYPE_KNOWIDS("分类知识id缓存", 1000, NONE(), minutes(60)),
    //
    PERMISSION_ROLE_TYPEIDS("角色分类id缓存", 1000, NONE(), minutes(60)),
    //
    PERMISSION_NO_PERM_TYPEIDS("未分配授权分类", 1000, NONE(), minutes(60)),
    //
    PERMISSION_USER_KNOW_POPS("知识的用户授权", 2000, NONE(), minutes(30)),
    //
    PERMISSION_USER_APPS("用户授权资源列表", 2000, minutes(30), NONE()),
    //
    PERMISSION_TYPE_OBJKEYS("分类授权对象", 2000, NONE(), minutes(30)),
    //
    PERMISSION_NUM_BY_APP("权限资源的授权数量", 2000, minutes(30), NONE()),
    //内存日志（记录短期日期在内存）
    FARM_RAM_LOGS("内存日志", 500, minutes(60), NONE()),
    //数字大屏实时聚合结果（KPI/排行等，5分钟刷新）
    DASHBOARD_STATS("数字大屏统计", 100, minutes(5), NONE()),
    //v0.4.1 企微对接：access_token 缓存（企微 expires_in=7200秒，提前5分钟刷新=115分钟）
    WECOM_TOKEN("企微 access_token", 1, minutes(115), NONE()),
    //v0.4.2 B：企微 OAuth state 防 CSRF（5 分钟过期，超时 state 失效）
    WECOM_OAUTH_STATE("企微 OAuth state", 100, minutes(5), NONE()),
    //v0.4.2 B-2：企微扫码登录 qrKey 状态（PC 浏览器轮询用，5 分钟过期）
    WECOM_OAUTH_QRKEY("企微 OAuth qrKey 状态", 100, minutes(5), NONE()),
    //v0.4.2 I：企微自助绑定密码错误计数（key="WECOM_SELF_BIND_FAIL:{exuserId}"，idle 5 分钟，3 次错锁）
    WECOM_SELF_BIND_FAIL("企微自助绑定失败计数", 5000, NONE(), minutes(5)),
    //钉钉 OAuth state 防 CSRF（5 分钟过期，超时 state 失效）
    DINGTALK_OAUTH_STATE("钉钉 OAuth state", 100, minutes(5), NONE()),
    //钉钉扫码登录 qrKey 状态（PC 浏览器轮询用，5 分钟过期）
    DINGTALK_OAUTH_QRKEY("钉钉 OAuth qrKey 状态", 100, minutes(5), NONE()),
    //钉钉自助绑定密码错误计数（key="DINGTALK_SELF_BIND_FAIL:{exuserId}"，idle 5 分钟，3 次错锁）
    DINGTALK_SELF_BIND_FAIL("钉钉自助绑定失败计数", 5000, NONE(), minutes(5)),
    //钉钉 access_token 缓存（expires_in=7200 秒，提前 5 分钟刷新=115 分钟）
    DINGTALK_TOKEN("钉钉 access_token", 1, minutes(115), NONE()),
    //流程业务分组整表缓存（小表高频读：门户渲染/保存校验/直启校验；CRUD/补种主动失效，TTL 仅兜底）
    FLOW_BIZTYPE("流程业务分组", 10, NONE(), hour(12)),
    //v0.0.6 开放平台接入层：各渠道 access_token 缓存（key="openapi:token:{WECOM|DINGTALK}"，token 有效期 7200 秒，提前 5 分钟刷新=115分钟）
    OPEN_PLATFORM_TOKEN("开放平台 access_token", 4, minutes(115), NONE()),
    //v0.0.6 F6 数据注册：注册行短缓存（事件/HTTP 高频坐标与事件身份查询穿透；CRUD 四写路径按坐标/事件 key 精准单撕，60 分 TTL 仅兜底）
    PERF_DATA_REGISTER("数据注册行短缓存", 500, minutes(60), NONE()),
    ;

    private String title;
    private Integer maxNum;
    private Integer liveSeconds;
    private Integer idleSeconds;

    /**
     * @param title       缓存描述
     * @param maxNum      最大缓存条目
     * @param liveSeconds 根据存入时间过期（TTL）
     * @param idleSeconds 根据最后一次访问时间过期（TTI）
     */
    FarmCacheKeys(String title, int maxNum, int liveSeconds, int idleSeconds) {
        this.title = title;
        this.maxNum = maxNum;
        this.liveSeconds = liveSeconds;
        this.idleSeconds = idleSeconds;
    }

    private static int minutes(int minute) {
        return minute * 60;
    }

    private static int second(int second) {
        return second;
    }

    private static int hour(int hour) {
        return minutes(hour * 60);
    }

    private static int NONE() {
        return -1;
    }

    public Integer getIdleSeconds() {
        return idleSeconds;
    }

    public Integer getMaxNum() {
        return maxNum;
    }

    public Integer getLiveSeconds() {
        return liveSeconds;
    }

    public String getTitle() {
        return title;
    }
}
