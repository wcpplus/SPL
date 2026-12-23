package org.farm2.auth.face;

import org.farm2.auth.dto.MenusDto;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class FarmKeysUtils {
    public static List<MenusDto> filteFrameMenus(List<MenusDto> frameMenus) {
        Set<String> blackSubMenuKeys = new HashSet<>();
        //已裁剪模块的后台菜单一律屏蔽（菜单数据可能残留于数据库）
        blackSubMenuKeys.add("/system/templateknow");
        blackSubMenuKeys.add("/system/templateuser");
        blackSubMenuKeys.add("/system/fqatype");
        blackSubMenuKeys.add("/system/question");
        blackSubMenuKeys.add("/system/audittask");
        blackSubMenuKeys.add("/system/auditflow");
        blackSubMenuKeys.add("/system/viewsearch");
        blackSubMenuKeys.add("/system/tagrelation");
        blackSubMenuKeys.add("/system/graphpart");
        blackSubMenuKeys.add("/system/projmodel");
        blackSubMenuKeys.add("/system/projproject");
        blackSubMenuKeys.add("/system/projtask");
        if (!FarmParameter.getInstance().getBooleanParameter("farm2.config.column.head.show.know")) {
            blackSubMenuKeys.add("/system/skctype");
            blackSubMenuKeys.add("/system/skcknow");
            blackSubMenuKeys.add("/system/socialnote");
            blackSubMenuKeys.add("/system/socialbookmark");
        }
        List<MenusDto> ableMenus = new ArrayList<>();
        //过滤frameMenus,并生成新的ableMenus
        //1.所有在黑名单中的menu不要添加到可用菜单中ableMenus
        //2.没有子菜单的父菜单都不要添加到新的可用菜单中ableMenus
        //3.frameMenus不要修改以免影响缓存
        for (MenusDto menu : frameMenus) {
            MenusDto filteredMenu = filterMenu(menu, blackSubMenuKeys);
            if (filteredMenu != null) {
                ableMenus.add(filteredMenu);
            }
        }
        return ableMenus;
    }

    private static MenusDto filterMenu(MenusDto menu, Set<String> blackSubMenuKeys) {
        if (menu == null) {
            return null;
        }
        MenusDto newMenu = new MenusDto();
        newMenu.setId(menu.getId());
        newMenu.setName(menu.getName());
        newMenu.setSortcode(menu.getSortcode());
        newMenu.setMenukey(menu.getMenukey());
        newMenu.setDomain(menu.getDomain());
        newMenu.setIcon(menu.getIcon());
        if (menu.getChildren() != null && !menu.getChildren().isEmpty()) {
            List<MenusDto> filteredChildren = new ArrayList<>();
            for (MenusDto child : menu.getChildren()) {
                MenusDto filteredChild = filterMenu(child, blackSubMenuKeys);
                if (filteredChild != null) {
                    filteredChildren.add(filteredChild);
                }
            }
            if (!filteredChildren.isEmpty()) {
                newMenu.setChildren(filteredChildren);
            } else {
                return null;
            }
        } else {
            if (blackSubMenuKeys.contains(menu.getMenukey())) {
                return null;
            }
        }
        return newMenu;
    }
}
