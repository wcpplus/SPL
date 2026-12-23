package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.auth.dto.MenusDto;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.service.inter.FarmUserServiceInter;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent 工具：我的后台功能菜单（内部工具名沿用 perf_user_menus，避免已有的节点勾选配置失效）。
 *
 * <p>2026-12-03 由"仅绩效菜单"扩展为当前账号全部 FRAME 域 /system 后台菜单：
 * 用户机构、流程中心、系统设置、绩效等。只取当前登录人菜单树（getUserMenus 按 login+domain 缓存），
 * 不调用无用户条件的 getAllMenus。关键词同时匹配祖先菜单名，如"用户机构"命中后其下
 * "用户管理/机构管理"都会返回。
 *
 * <p>返回 markdown 链接，供模型原样拼进回答；前端 ai_msg 对 /system 链接统一做胶囊与 SPA 跳转。
 */
public class PerfUserMenusTool implements AiAgentTool {

    private static final String FRAME_DOMAIN = "FRAME";
    private static final String SYSTEM_PREFIX = "/system/";
    private static final int MENU_LIMIT = 20;

    private final FarmUserServiceInter userService;

    public PerfUserMenusTool(FarmUserServiceInter userService) {
        this.userService = userService;
    }

    @Override
    public String name() {
        return "perf_user_menus";
    }

    @Override
    public String displayName() {
        return "我的功能菜单";
    }

    @Override
    public String description() {
        return "查询当前登录用户本人有权限的后台功能菜单（用户机构、流程中心、系统设置、绩效等），"
                + "返回菜单名称与 /system 路径，用于引导用户前往具体功能。"
                + "当用户说\"我要管理用户/机构、去哪配角色、我的申请、填评价、看考核结果、提申诉\"等"
                + "功能导航问题时使用。必须传 keyword（用户意图中的功能名，如 用户、角色、申请、评价）；"
                + "不传则只列前 20 个菜单。返回项必须以 [菜单名](路径) 的 markdown 链接形式原样放入回答，"
                + "不得改成裸路径或反引号；只返回本人已授权菜单，未列出的功能不要编造路径。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"keyword\":{\"type\":\"string\",\"description\":\"功能名关键词，如 用户、机构、角色、申请、评价、申诉\"}"
                + "}}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        String login = PerfAgentToolSupport.loginname(ctx);
        if (login == null) {
            return PerfAgentToolSupport.NEED_LOGIN;
        }
        FarmUserContext user = ctx.getCurrentUser();
        String keyword = PerfAgentToolSupport.argString(argsJson, "keyword");
        List<MenusDto> menus = userService.getUserMenus(user, FRAME_DOMAIN);
        List<MenuEntry> matches = new ArrayList<>();
        collect(menus, new ArrayList<>(), keyword, matches);
        if (matches.isEmpty()) {
            return "未查询到您有权限的后台功能菜单"
                    + (StringUtils.isBlank(keyword) ? "。" : "（关键词「" + keyword + "」），请更换关键词或联系管理员授权。");
        }
        StringBuilder sb = new StringBuilder("您可用的后台功能菜单（请在回答中原样使用 markdown 链接）：\n");
        int limit = Math.min(MENU_LIMIT, matches.size());
        for (int i = 0; i < limit; i++) {
            MenuEntry entry = matches.get(i);
            sb.append("- [").append(entry.label()).append("](").append(entry.path()).append(")\n");
        }
        if (matches.size() > limit) {
            sb.append("（另有 ").append(matches.size() - limit)
                    .append(" 个菜单未列出；请用更精确的 keyword 重新查询。）\n");
        }
        sb.append("（口径：仅当前账号 FRAME 后台已授权的 /system 菜单；APP 域门户入口不在此列。）");
        return sb.toString();
    }

    /**
     * 递归拍平。ancestorNames 参与关键词匹配但不改变叶子路径；
     * 父级菜单名命中时，其所有后代都会因为 label 含祖先名而被一并选中。
     */
    private static void collect(List<MenusDto> nodes, List<String> ancestorNames,
                                String keyword, List<MenuEntry> matches) {
        if (nodes == null) {
            return;
        }
        String kw = StringUtils.trimToEmpty(keyword).toLowerCase();
        for (MenusDto node : nodes) {
            if (node == null) {
                continue;
            }
            String name = StringUtils.defaultIfBlank(node.getName(), node.getMenukey());
            List<String> labels = new ArrayList<>(ancestorNames);
            if (StringUtils.isNotBlank(name)) {
                labels.add(name);
            }
            String path = StringUtils.trimToNull(node.getMenukey());
            if (path != null && path.startsWith(SYSTEM_PREFIX)) {
                String fullLabel = String.join(" / ", labels);
                if (StringUtils.isBlank(kw)
                        || fullLabel.toLowerCase().contains(kw)
                        || path.toLowerCase().contains(kw)) {
                    matches.add(new MenuEntry(path, StringUtils.defaultIfBlank(fullLabel, path)));
                }
            }
            collect(node.getChildren(), labels, keyword, matches);
        }
    }

    private record MenuEntry(String path, String label) {
    }
}
