package org.farm2.external.channel.wecom;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.farm2.external.channel.UserChannel;
import org.farm2.external.channel.dto.ExternalUser;
import org.farm2.external.channel.dto.PageResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 企微 User Channel 真实实现（v0.4.1）
 * <p>
 * 调企微 Open API：
 * <ul>
 *     <li>{@code /cgi-bin/user/list?department_id=exdeptid&fetch_child=0} 拉部门下用户（含手机/邮箱）</li>
 *     <li>{@code /cgi-bin/user/get?userid=exuserid} 查单个用户详情</li>
 * </ul>
 * <p>
 * 注意：企微 {@code user/list} 一次性返回部门下所有成员，**不**支持 offset/limit 参数；
 * 本类在内存中做 offset+limit 分页后返回 {@link PageResult}，调用方按需翻页。
 *
 * @author wecom-integration 2026-08-29
 */
@Component
@Slf4j
public class WecomUserChannel implements UserChannel {

    private static final String BASE = "https://qyapi.weixin.qq.com/cgi-bin";

    @Autowired
    private WecomTokenHolder tokenHolder;

    @Override
    public PageResult<ExternalUser> listUsers(String exdeptid, int offset, int limit) {
        // 1. 调企微 user/list 拿全量
        //    - exdeptid=null 时默认拉根部门 1
        //    - fetch_child=1：**包含所有子部门**用户（v0.4.1 写的 fetch_child=0 只拉根部门，
        //      子部门用户漏了，v0.4.2 J 改成 1 解决"子部门用户同步不到"的问题）
        String path = BASE + "/user/list?access_token=" + tokenHolder.getAccessToken()
                + "&department_id=" + (exdeptid == null || exdeptid.isBlank() ? "1" : exdeptid)
                + "&fetch_child=1";
        JSONObject json = WecomHttpUtils.get(path);
        JSONArray arr = json.getJSONArray("userlist");
        List<ExternalUser> all = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                all.add(toExternalUser(arr.getJSONObject(i)));
            }
        }
        log.debug("WecomUserChannel.listUsers: exdeptid={}, total={}", exdeptid, all.size());

        // 2. 内存中按 offset+limit 分页
        PageResult<ExternalUser> page = new PageResult<>();
        page.setTotal(all.size());
        page.setOffset(offset);
        page.setLimit(limit);
        if (offset >= all.size()) {
            page.setItems(new ArrayList<>());
            return page;
        }
        int end = Math.min(offset + limit, all.size());
        page.setItems(new ArrayList<>(all.subList(offset, end)));
        return page;
    }

    @Override
    public ExternalUser getUser(String exuserid) {
        String path = BASE + "/user/get?access_token=" + tokenHolder.getAccessToken()
                + "&userid=" + exuserid;
        JSONObject json = WecomHttpUtils.get(path);
        // /cgi-bin/user/get 返 flat 结构（顶层就是 userid/name/department），不是嵌套 {"user":{...}}
        // v0.4.2 J 修复：传 json 本身，不要 .getJSONObject("user")
        return toExternalUser(json);
    }

    private ExternalUser toExternalUser(JSONObject obj) {
        ExternalUser u = new ExternalUser();
        u.setExuserid(obj.getString("userid"));
        u.setName(obj.getString("name"));
        // 主部门 = department 数组第一个（v0.4.1 ADR D9：只存主部门）
        JSONArray depts = obj.getJSONArray("department");
        if (depts != null && !depts.isEmpty()) {
            u.setExdeptid(String.valueOf(depts.getIntValue(0)));
        }
        u.setMobile(obj.getString("mobile"));
        u.setEmail(obj.getString("email"));
        u.setPosition(obj.getString("position"));
        // status: 1=激活 2=禁用 4=未激活（企微约定）
        Integer status = obj.getInteger("status");
        if (status != null) {
            u.setStatus(String.valueOf(status));
        }
        return u;
    }
}
