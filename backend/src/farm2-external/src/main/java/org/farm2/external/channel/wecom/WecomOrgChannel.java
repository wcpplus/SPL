package org.farm2.external.channel.wecom;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.farm2.external.channel.OrgChannel;
import org.farm2.external.channel.dto.ExternalOrg;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 企微 Org Channel 真实实现（v0.4.1）
 * <p>
 * 调企微 Open API：
 * <ul>
 *     <li>{@code /cgi-bin/department/list?id=parentId} 拉父部门下子部门列表</li>
 *     <li>{@code /cgi-bin/department/get?id=exdeptid} 按外部部门 ID 查详情</li>
 * </ul>
 *
 * @author wecom-integration 2026-08-29
 */
@Component
@Slf4j
public class WecomOrgChannel implements OrgChannel {

    private static final String BASE = "https://qyapi.weixin.qq.com/cgi-bin";

    @Autowired
    private WecomTokenHolder tokenHolder;

    @Override
    public List<ExternalOrg> listSubOrgs(String parentExdeptid) {
        String path = BASE + "/department/list?access_token=" + tokenHolder.getAccessToken();
        if (parentExdeptid != null && !parentExdeptid.isBlank()) {
            path += "&id=" + parentExdeptid;
        }
        JSONObject json = WecomHttpUtils.get(path);
        JSONArray arr = json.getJSONArray("department");
        if (arr == null || arr.isEmpty()) {
            return new ArrayList<>();
        }
        List<ExternalOrg> orgs = new ArrayList<>(arr.size());
        for (int i = 0; i < arr.size(); i++) {
            orgs.add(toExternalOrg(arr.getJSONObject(i)));
        }
        log.debug("WecomOrgChannel.listSubOrgs: parentExdeptid={}, count={}", parentExdeptid, orgs.size());
        return orgs;
    }

    @Override
    public ExternalOrg getOrg(String exdeptid) {
        String path = BASE + "/department/get?access_token=" + tokenHolder.getAccessToken()
                + "&id=" + exdeptid;
        JSONObject json = WecomHttpUtils.get(path);
        return toExternalOrg(json.getJSONObject("department"));
    }

    private ExternalOrg toExternalOrg(JSONObject obj) {
        ExternalOrg org = new ExternalOrg();
        org.setExdeptid(String.valueOf(obj.getIntValue("id")));
        org.setName(obj.getString("name"));
        int parentid = obj.getIntValue("parentid");
        org.setParentExdeptid(parentid == 0 ? null : String.valueOf(parentid));
        if (obj.containsKey("order")) {
            org.setOrder(obj.getInteger("order"));
        }
        return org;
    }
}
