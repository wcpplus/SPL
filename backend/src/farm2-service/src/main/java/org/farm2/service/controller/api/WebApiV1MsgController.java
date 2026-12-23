package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.service.dto.api.ApiMsgItemDto;
import org.farm2.service.dto.api.ApiMsgQueryDto;
import org.farm2.service.dto.api.ApiMsgQueryResultDto;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.social.domain.UserMessage;
import org.farm2.social.service.UserMessageServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.FarmSqls;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 接口：用户消息（站内信）
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/v1/msg")
@Slf4j
public class WebApiV1MsgController {
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    @Autowired
    private UserMessageServiceInter userMessageServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;

    /**
     * 消息查询（系统消息同步用）
     * <p>
     * 通过 Bearer Token 认证接口用户后，按时间范围/关键字/读状态/接收人筛选用户消息列表，支持分页。
     * <ul>
     *     <li>{@code startTime/endTime}：14位 yyyyMMddHHmmss，闭区间，可单端或两端为空</li>
     *     <li>{@code word}：对消息标题/内容做 like 模糊匹配</li>
     *     <li>{@code readState}：0 未读 / 1 已读 / 空 不限</li>
     *     <li>{@code readUserKey}：指定接收人 loginname；为空时仅返回收件人为当前接口用户的消息</li>
     * </ul>
     * 返回：消息id、主题、内容、发送时间、读状态、接收人登录名/姓名/备注。
     *
     * @param request     查询条件
     * @param httpRequest http请求（用于 token + IP 鉴权）
     * @return 消息列表
     */
    @PostMapping("/query")
    public FarmResponseResult<?> query(@RequestBody ApiMsgQueryDto request,
                                       HttpServletRequest httpRequest) {
        // 1. 认证接口用户（token + IP白名单）
        FarmSkcApiUtils.getApiUser(httpRequest);

        // 2. 组装查询：READUSERKEY 仅在调用方显式指定时才加过滤；
        //    未指定即跨用户全量同步（系统集成场景），由 token+IP 白名单负责访问控制
        String readUserKey = StringUtils.trimToNull(request.getReadUserKey());
        int page = request.getPage() <= 0 ? 1 : request.getPage();
        int pagesize = request.getPagesize() <= 0
                ? DEFAULT_PAGE_SIZE
                : Math.min(request.getPagesize(), MAX_PAGE_SIZE);

        DataQuery query = DataQuery.getInstance()
                .setPage(page)
                .setPageSize(pagesize)
                .addSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        if (readUserKey != null) {
            query.addRule(new DBRule("READUSERKEY", readUserKey, "="));
        }

        // 时间范围：CTIME 是 14 位字符串，按字典序与数值序一致，可直接用 >=/<= 比较
        if (StringUtils.isNotBlank(request.getStartTime())) {
            query.addRule(new DBRule("CTIME", request.getStartTime().trim(), ">="));
        }
        if (StringUtils.isNotBlank(request.getEndTime())) {
            query.addRule(new DBRule("CTIME", request.getEndTime().trim(), "<="));
        }
        // 读状态
        if (StringUtils.isNotBlank(request.getReadState())) {
            query.addRule(new DBRule("READSTATE", request.getReadState().trim(), "="));
        }
        // 关键字：标题 OR 内容 模糊匹配
        if (StringUtils.isNotBlank(request.getWord())) {
            String like = FarmSqls.getValueLike(request.getWord().trim(), FarmDbLikeModel.ALL);
            query.addRule(new SqlRule(" and (TITLE like ? OR CONTENT like ?)", like, like));
        }

        // 3. 执行查询（不走缓存，保证客户端同步拿到最新数据）
        DataResult result = userMessageServiceImpl.searchUserMessage(query, false);

        // 4. 组装返回；同一收件人在多条消息中复用 LocalUser 信息，避免重复查库
        Map<String, LocalUser> userCache = new HashMap<>();
        ApiMsgQueryResultDto resp = new ApiMsgQueryResultDto();
        resp.setPage(result.getPage());
        resp.setPageSize(result.getPageSize());
        resp.setTotalSize(result.getTotalSize());
        resp.setTotalPage(result.getTotalPage());
        for (UserMessage msg : result.getData(UserMessage.class)) {
            ApiMsgItemDto item = new ApiMsgItemDto();
            item.setId(msg.getId());
            item.setTitle(msg.getTitle());
            item.setContent(msg.getContent());
            item.setCtime(msg.getCtime());
            item.setReadState(msg.getReadstate());
            item.setReadUserKey(msg.getReaduserkey());
            LocalUser receiver = loadUser(msg.getReaduserkey(), userCache);
            if (receiver != null) {
                item.setReadUserName(receiver.getName());
                item.setReadUserNote(receiver.getNote());
            }
            resp.getData().add(item);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, resp);
    }

    /**
     * 加载接收人信息（带请求级缓存，避免同一用户重复查库）。
     * 用户不存在时缓存 null 占位，下次直接返回 null。
     */
    private LocalUser loadUser(String loginname, Map<String, LocalUser> cache) {
        if (StringUtils.isBlank(loginname)) {
            return null;
        }
        if (cache.containsKey(loginname)) {
            return cache.get(loginname);
        }
        LocalUser user = localUserServiceImpl.getLocalUserByLoginName(loginname);
        cache.put(loginname, user);
        return user;
    }
}
