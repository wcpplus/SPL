package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 适用范围 JSON（P4-F1 三维化）：POSTSCOPE（项目级考核范围）与 360 评价人组 SCOPEJSON 同构。
 * <pre>
 * {"posts":[{"id","name"}], "orgs":[...], "roles":[...], "users":["loginname"]}
 * </pre>
 * 岗位=主兼岗在任、机构=treecode 子树、角色=角色成员（启用过滤），并集去重；
 * users=指定 loginname（仅 360 组允许，POSTSCOPE 不带此维）；全空/null=全员。
 * 旧裸数组形态 [{id,name}] 兼容归入 posts（P2 时期 POSTSCOPE 形态）。
 * 解析期只校形状并按 id 去重；岗位/机构/角色/账号存在性由服务端批量反查。
 *
 * @author farm2-perf
 */
public class PerfScopeJsonUtils {

    /** 三维键（{id,name} 列表） */
    public static final List<String> DIMENSIONS = List.of("posts", "orgs", "roles");

    private PerfScopeJsonUtils() {
    }

    /** 归一化结果：四维 id/login 清单（供存在性批量反查与范围解析） */
    public record ScopeParts(List<String> posts, List<String> orgs,
                             List<String> roles, List<String> users) {
        public boolean isEmpty() {
            return posts.isEmpty() && orgs.isEmpty() && roles.isEmpty() && users.isEmpty();
        }
    }

    /**
     * 校验并规范化范围 JSON；空白/空数组/四维全空返回 null（=全员）。
     *
     * @param raw        原始 JSON（对象或旧裸数组）
     * @param label      字段中文名（异常提示用，如"考核范围"/"候选范围"）
     * @param allowUsers 是否允许 users 指定人维（360 组 true，POSTSCOPE false）
     */
    public static String normalizeScope(String raw, String label, boolean allowUsers) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        JSONObject o;
        JSONArray legacyArr = null;
        try {
            String trimmed = raw.trim();
            if (trimmed.startsWith("[")) {
                //旧裸数组=posts 维
                legacyArr = JSON.parseArray(trimmed);
                o = new JSONObject();
                o.put("posts", legacyArr);
            } else {
                o = JSON.parseObject(trimmed);
            }
        } catch (Exception e) {
            throw new RuntimeException(label + "不是合法 JSON");
        }
        if (o == null) {
            return null;
        }
        if (!allowUsers && o.containsKey("users")) {
            throw new RuntimeException(label + "不支持指定人维度");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        boolean any = false;
        for (String dim : DIMENSIONS) {
            JSONArray arr = o.getJSONArray(dim);
            if (arr == null || arr.isEmpty()) {
                continue;
            }
            List<Map<String, String>> entries = normalizeIdName(arr, label, dimLabel(dim));
            if (!entries.isEmpty()) {
                out.put(dim, entries);
                any = true;
            }
        }
        if (allowUsers) {
            JSONArray users = o.getJSONArray("users");
            if (users != null && !users.isEmpty()) {
                List<String> logins = new ArrayList<>();
                Set<String> seen = new LinkedHashSet<>();
                for (int i = 0; i < users.size(); i++) {
                    String login = users.getString(i);
                    if (login == null || login.isBlank()) {
                        throw new RuntimeException(label + "指定人第 " + (i + 1) + " 项登录名为空");
                    }
                    login = login.trim();
                    if (login.length() > 64) {
                        throw new RuntimeException(label + "指定人第 " + (i + 1) + " 项登录名超长");
                    }
                    if (seen.add(login)) {
                        logins.add(login);
                    }
                }
                if (!logins.isEmpty()) {
                    out.put("users", logins);
                    any = true;
                }
            }
        }
        return any ? JSON.toJSONString(out) : null;
    }

    /** 解析归一化后的范围 JSON 为四维清单；null 入参返回四维全空（全员由调用方另判） */
    public static ScopeParts extract(String normalized) {
        List<String> empty = List.of();
        if (normalized == null || normalized.isBlank()) {
            return new ScopeParts(empty, empty, empty, empty);
        }
        JSONObject o = JSON.parseObject(normalized);
        return new ScopeParts(
                idsOf(o, "posts"), idsOf(o, "orgs"), idsOf(o, "roles"),
                loginsOf(o));
    }

    private static List<String> idsOf(JSONObject o, String dim) {
        JSONArray arr = o.getJSONArray(dim);
        if (arr == null) {
            return List.of();
        }
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item != null) {
                ids.add(item.getString("id"));
            }
        }
        return ids;
    }

    private static List<String> loginsOf(JSONObject o) {
        JSONArray arr = o.getJSONArray("users");
        return arr == null ? List.of() : arr.toJavaList(String.class);
    }

    private static List<Map<String, String>> normalizeIdName(JSONArray arr, String label, String dimLabel) {
        List<Map<String, String>> entries = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item == null) {
                throw new RuntimeException(label + dimLabel + "第 " + (i + 1) + " 项格式不合法");
            }
            String id = item.getString("id");
            String name = item.getString("name");
            if (id == null || id.isBlank() || name == null || name.isBlank()) {
                throw new RuntimeException(label + dimLabel + "第 " + (i + 1) + " 项缺少 id/name");
            }
            //岗位/机构为 32 位 UUID；角色维存业务键 KEYID（varchar(256)），统一按 256 收口
            if (id.length() > 256) {
                throw new RuntimeException(label + dimLabel + "第 " + (i + 1) + " 项 id 超长");
            }
            if (seen.add(id.trim())) {
                entries.add(Map.of("id", id.trim(), "name", name.trim()));
            }
        }
        return entries;
    }

    private static String dimLabel(String dim) {
        return switch (dim) {
            case "posts" -> "岗位";
            case "orgs" -> "机构";
            case "roles" -> "角色";
            default -> dim;
        };
    }
}
