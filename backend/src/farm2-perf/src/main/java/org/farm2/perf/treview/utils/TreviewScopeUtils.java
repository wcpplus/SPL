package org.farm2.perf.treview.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 盘点圈人条件（SCOPESNAPJSON）解析。结构与考核范围 POSTSCOPE 不同：
 * 四维为 机构 orgs / 岗位 posts / 汇报线 managers（含仅直接下属开关）/ 手动 users，不含角色维。
 * <pre>
 * {"orgs":[{"id","name"}],"posts":[{"id","name"}],
 *  "managers":[{"managerKey","managerName","directOnly":true}],
 *  "users":["loginname"]}
 * </pre>
 *
 * @author farm2-perf
 */
public final class TreviewScopeUtils {

    private TreviewScopeUtils() {
    }

    /** 汇报线条件：主管 + 是否仅直接下属 */
    @Data
    public static class ManagerCond {
        private String managerKey;
        private String managerName;
        private boolean directOnly;
    }

    /** 解析后的四维条件 */
    public record ScopeParts(List<String> orgIds, List<String> postIds,
                             List<ManagerCond> managers, List<String> users) {
        public boolean isEmpty() {
            return orgIds.isEmpty() && postIds.isEmpty() && managers.isEmpty() && users.isEmpty();
        }
    }

    /** 解析圈人 JSON；空白/全空返回四维全空（调用方按"无任何条件"处理，盘点不允许空名单保存） */
    public static ScopeParts extract(String json) {
        List<String> empty = List.of();
        if (json == null || json.isBlank()) {
            return new ScopeParts(empty, empty, List.of(), empty);
        }
        JSONObject o;
        try {
            o = JSON.parseObject(json.trim());
        } catch (Exception e) {
            throw new RuntimeException("圈人条件不是合法 JSON");
        }
        if (o == null) {
            return new ScopeParts(empty, empty, List.of(), empty);
        }
        return new ScopeParts(idsOf(o, "orgs"), idsOf(o, "posts"), managersOf(o), loginsOf(o));
    }

    /** 归一化为落库字符串（去空白、按 key 去重，保持入参顺序） */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        JSONObject o;
        try {
            o = JSON.parseObject(raw.trim());
        } catch (Exception e) {
            throw new RuntimeException("圈人条件不是合法 JSON");
        }
        if (o == null) {
            return null;
        }
        JSONObject out = new JSONObject(new LinkedHashMap<>());
        putIdNameDim(out, o, "orgs");
        putIdNameDim(out, o, "posts");
        putManagers(out, o);
        putUsers(out, o);
        return out.isEmpty() ? null : JSON.toJSONString(out);
    }

    private static void putIdNameDim(JSONObject out, JSONObject o, String dim) {
        JSONArray arr = o.getJSONArray(dim);
        if (arr == null || arr.isEmpty()) {
            return;
        }
        Set<String> seen = new LinkedHashSet<>();
        JSONArray norm = new JSONArray();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String id = item.getString("id");
            String name = item.getString("name");
            if (id == null || id.isBlank() || name == null || name.isBlank()) {
                throw new RuntimeException("圈人条件" + dim + "第 " + (i + 1) + " 项缺少 id/name");
            }
            if (seen.add(id.trim())) {
                JSONObject one = new JSONObject(new LinkedHashMap<>());
                one.put("id", id.trim());
                one.put("name", name.trim());
                norm.add(one);
            }
        }
        if (!norm.isEmpty()) {
            out.put(dim, norm);
        }
    }

    private static void putManagers(JSONObject out, JSONObject o) {
        JSONArray arr = o.getJSONArray("managers");
        if (arr == null || arr.isEmpty()) {
            return;
        }
        Set<String> seen = new LinkedHashSet<>();
        JSONArray norm = new JSONArray();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String key = item.getString("managerKey");
            if (key == null || key.isBlank()) {
                throw new RuntimeException("圈人条件汇报线第 " + (i + 1) + " 项缺少主管");
            }
            if (seen.add(key.trim())) {
                JSONObject one = new JSONObject(new LinkedHashMap<>());
                one.put("managerKey", key.trim());
                one.put("managerName", item.getString("managerName"));
                one.put("directOnly", item.getBooleanValue("directOnly"));
                norm.add(one);
            }
        }
        if (!norm.isEmpty()) {
            out.put("managers", norm);
        }
    }

    private static void putUsers(JSONObject out, JSONObject o) {
        JSONArray arr = o.getJSONArray("users");
        if (arr == null || arr.isEmpty()) {
            return;
        }
        Set<String> seen = new LinkedHashSet<>();
        List<String> logins = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            String login = arr.getString(i);
            if (login == null || login.isBlank()) {
                throw new RuntimeException("圈人条件手动人员第 " + (i + 1) + " 项登录名为空");
            }
            if (seen.add(login.trim())) {
                logins.add(login.trim());
            }
        }
        if (!logins.isEmpty()) {
            out.put("users", new JSONArray(new ArrayList<>(logins)));
        }
    }

    private static List<String> idsOf(JSONObject o, String dim) {
        JSONArray arr = o.getJSONArray(dim);
        if (arr == null) {
            return List.of();
        }
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item != null && item.getString("id") != null) {
                ids.add(item.getString("id"));
            }
        }
        return ids;
    }

    private static List<ManagerCond> managersOf(JSONObject o) {
        JSONArray arr = o.getJSONArray("managers");
        if (arr == null) {
            return List.of();
        }
        List<ManagerCond> list = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item != null && item.getString("managerKey") != null) {
                ManagerCond cond = new ManagerCond();
                cond.setManagerKey(item.getString("managerKey"));
                cond.setManagerName(item.getString("managerName"));
                cond.setDirectOnly(item.getBooleanValue("directOnly"));
                list.add(cond);
            }
        }
        return list;
    }

    private static List<String> loginsOf(JSONObject o) {
        JSONArray arr = o.getJSONArray("users");
        return arr == null ? List.of() : arr.toJavaList(String.class);
    }
}
