package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.dao.RoleActionsDao;
import org.farm2.auth.dao.RoleDao;
import org.farm2.auth.dao.UserRoleDao;
import org.farm2.auth.domain.Role;
import org.farm2.auth.domain.UserRole;
import org.farm2.auth.dto.MenusDto;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmRole;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.auth.dao.ActionsDao;
import org.farm2.auth.domain.Actions;
import org.farm2.auth.service.ActionsServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.base.FarmStringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 系统权限
 *
 * @author cbtg自动生成  2025-1-6 11:01:26
 */
@Service
@Slf4j
public class ActionsServiceImpl implements ActionsServiceInter {
    @Autowired
    private RoleActionsDao roleActionsDao;
    @Autowired
    private UserRoleDao userRoleDao;
    @Autowired
    private ActionsDao actionsDao;
    @Autowired
    private RoleDao roleDao;
    @Autowired
    private FarmParameter farmParameter;
    @Transactional
    @Override
    public Actions insertActionsEntity(Actions actions) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = actions.getSortcode();
        FarmDbFields.initInsertBean(actions, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(actions.getType(), "1", actions::setType);
        Actions parentActions = actionsDao.findById(actions.getParentid());
        if (StringUtils.isBlank(actions.getDomain())) {
            if (parentActions != null) {
                actions.setDomain(parentActions.getDomain());
            } else {
                if (actions.getParentid().equals("NONE")) {
                    actions.setParentid("APP");
                }
                actions.setDomain(actions.getParentid());
            }
        }
        //菜单图标仅一级 FRAME 目录接受（domain 在此之前已派生完毕），其余层级/APP 域提交忽略置空
        actions.setIcon(resolveMenuIcon(actions.getIcon(), actions.getParentid(), actions.getDomain()));
        actionsDao.insert(actions);
        //[tree：树形结构使用]
        initTreeCode(actions.getId());
        // 插入后按用户指定的sortcode位置重排，避免sort重复；未指定时自动追加末尾
        if (userSortcode != null && userSortcode >= 1) {
            doSort(actions.getId(), actions.getParentid(), userSortcode);
        } else {
            // 未指定排序位：追加到同级末尾（doSort 越界自动收敛到末尾，同时把存量乱序/重号一并重排修复）
            doSort(actions.getId(), actions.getParentid(), actionsDao.findByParentId(actions.getParentid()).size());
        }
        clearConcreteActionsCache();
        return actions;
    }

    @Transactional
    @Override
    public Actions editActionsEntity(Actions actions) {
        Actions saveActions = getActionsById(actions.getId());
        FarmExceptionUtils.throwNullEx(saveActions, I18n.msg("系统权限不存在:?", actions.getId()));
        // sortcode 是否变化（决定更新后是否需要重排）
        boolean needResort = !Objects.equals(saveActions.getSortcode(), actions.getSortcode());
        saveActions.setState(actions.getState());
        saveActions.setNote(actions.getNote());
        saveActions.setName(actions.getName());
        saveActions.setSortcode(actions.getSortcode());
        saveActions.setMenukey(actions.getMenukey());
        saveActions.setType(actions.getType());
        saveActions.setActions(actions.getActions());
        saveActions.setDomain(actions.getDomain());
        //菜单图标仅一级 FRAME 目录接受（parentid 不可编辑，以库内现存值为准；domain 表单隐藏，取提交值兜底现存值）
        String effectiveDomain = StringUtils.defaultIfBlank(actions.getDomain(), saveActions.getDomain());
        String menuIcon = resolveMenuIcon(actions.getIcon(), saveActions.getParentid(), effectiveDomain);
        //通用 update 跳过 null 字段：清除图标/二级节点提交 icon 被忽略时，旧值需专用语句置 NULL
        boolean needClearIcon = menuIcon == null && saveActions.getIcon() != null;
        saveActions.setIcon(menuIcon);
        FarmDbFields.initUpdateBean(saveActions, FarmUserContextLoader.getCurrentUser());
        actionsDao.update(saveActions);
        if (needClearIcon) {
            actionsDao.clearIcon(saveActions.getId());
        }
        // sortcode 变化时按指定位置重排同级兄弟节点，避免排序重复
        if (needResort && actions.getSortcode() != null) {
            doSort(actions.getId(), saveActions.getParentid(), actions.getSortcode());
        }
        clearConcreteActionsCache();
        return saveActions;
    }

    /**
     * [tree：树形结构使用]
     * 将指定节点插入到同级目标排序位（sort 从1开始），其余兄弟节点依次让位，同级从1开始重新编号，保证排序号不重号
     */
    private void doSort(String id, String parentId, Integer sort) {
        if (StringUtils.isBlank(id) || StringUtils.isBlank(parentId) || sort == null) {
            throw new RuntimeException("参数不能为空");
        }
        List<Actions> siblings = actionsDao.findByParentId(parentId);
        FarmSortUtils.doSort(siblings, id, sort, Actions::getId, Actions::getSortcode,
                Actions::setSortcode, actionsDao::update);
    }

    @Transactional
    @Override
    public Actions getActionsById(String id) {
        return actionsDao.findById(id);
    }

    @Override
    public List<Actions> getActionss(DataQuery query) {
        return actionsDao.queryData(query.setCount(false)).getData(Actions.class);
    }


    @Transactional
    @Override
    public DataResult searchActions(DataQuery query) {
        DataResult result = actionsDao.queryData(query);
        return result;
    }

    @Override
    public int getActionsNum(DataQuery query) {
        return actionsDao.countData(query);
    }


    @Transactional
    @Override
    public void delActions(String id) {
        /*[tree：树形结构使用]*/
        if ( actionsDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        roleActionsDao.delete(DBRule.getInstance("ACTIONSID", id, "=").getRules());
        actionsDao.deleteById(id);
        clearConcreteActionsCache();
    }

    @Override
    public int getNum(DataQuery query) {
        return actionsDao.countData(query);
    }

    /*[tree：树形结构使用]
    @Transactional
    @Override*/
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            Actions node = getActionsById(sourceId);
            if (!"NONE".equals(targetId)) {
                Actions target = getActionsById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            //一级菜单图标只允许挂在 FRAME 根下；移到其他位置时清空，避免脏值残留（二级菜单不渲染图标）
            boolean needClearIcon = !"FRAME".equals(targetId) && node.getIcon() != null;
            if (needClearIcon) {
                node.setIcon(null);
            }
            actionsDao.update(node);
            if (needClearIcon) {
                actionsDao.clearIcon(node.getId());
            }
            // 构造所有树TREECODE
            List<Actions> list = actionsDao.findSubNodes(sourceId);
            for (Actions treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }

    /**
     * [tree：树形结构使用]
     * 构造treecode字段
     *
     * @param treeNodeId
     */
    private void initTreeCode(String treeNodeId) {
        Actions node = actionsDao.findById(treeNodeId);
        if (node.getParentid().equals("FRAME") || node.getParentid().equals("APP")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(actionsDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        actionsDao.update(node);
    }

    /* [tree：树形结构使用]
    @Transactional
    @Override*/
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            Actions node = actionsDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            actionsDao.update(node);
        }
    }

    @Override
    public List<MenusDto> getMenusByUserKey(String loginname, String domain) {
        //加载用户角色（含 farm2.config.permission.default.roles 虚拟默认角色，仅合并权限不写 user_role）
        List<String> roleIds = withDefaultRoleIds(userRoleDao.findRoleIdsByUserKey(loginname));
        //加载用户菜单
        List<String> actionIds = roleActionsDao.findByRoleIds(roleIds);
        //菜单
        List<Actions> dbactions = actionsDao.findByActionIds(actionIds);
        //当前有的菜单
        Set<String> haveIds = new HashSet<>();
        //有效菜单（可用且domain符合要求）
        List<Actions> actions = new ArrayList<>();
        for (Actions action : dbactions) {
            if (action.getState().equals("1") && action.getDomain().equals(domain) && action.getType().equals("1")) {
                actions.add(action);
                haveIds.add(action.getId());
            }
        }
        //需要重新查询的菜单
        List<String> queryIds = new ArrayList<>();
        //迭代菜单节点，补齐缺失的上级节点
        for (Actions node : actions) {
            List<String> ids = FarmStringUtils.splitStringByLength(node.getTreecode(), 32);
            for (String id : ids) {
                if (!haveIds.contains(id)) {
                    queryIds.add(id);
                }
            }
        }
        //再迭代已授权的权限节点（type=2）补齐其祖先菜单：
        //拥有某菜单下任意权限即应看到该菜单。原实现此处只迭代菜单节点，
        //导致只勾选权限节点时菜单起点为空、祖先补齐为空，前台菜单不显示
        for (Actions node : dbactions) {
            if (node.getType().equals("2") && node.getDomain().equals(domain)) {
                List<String> ids = FarmStringUtils.splitStringByLength(node.getTreecode(), 32);
                for (String id : ids) {
                    if (!haveIds.contains(id)) {
                        queryIds.add(id);
                    }
                }
            }
        }
        //补充没有的上级菜单（权限节点自身 ID 也会进入 queryIds，按类型过滤掉，
        //否则 getMenus 会把权限节点当成菜单渲染）
        for (Actions node : actionsDao.findByActionIds(queryIds)) {
            if ("1".equals(node.getType())) {
                actions.add(node);
            }
        }
        //汇总后构造上下级关系
        List<MenusDto> menus = getMenus(actions, domain);
        //farm2.config.permission.default.menus
        {
            if (domain.equals("APP")) {
                List<String> defaultMenuKeys = farmParameter.getStringListParameter("farm2.config.permission.default.menus");
                Set<String> menuKeys = menus.stream().map(node -> node.getMenukey()).collect(Collectors.toSet());
                for (String defaultMenukey : defaultMenuKeys) {
                    if (!menuKeys.contains(defaultMenukey) && !defaultMenukey.equals("NONE")) {
                        Actions action = actionsDao.findBykey(defaultMenukey);
                        if (action != null) {
                            MenusDto menu = new MenusDto();
                            menu.setId(action.getId());
                            menu.setName(action.getName());
                            menu.setMenukey(action.getMenukey());
                            menu.setSortcode(action.getSortcode());
                            menu.setChildren(new ArrayList<>());
                            menus.add(menu);
                        }
                    }
                }
            }
        }
        //构造Menus
        return menus;
    }

    @Override
    public List<MenusDto> getAllMenus(String domain) {
        //菜单
        List<Actions> dbactions = actionsDao.findAll();
        //有效菜单（可用且domain符合要求）
        List<Actions> actions = new ArrayList<>();
        for (Actions action : dbactions) {
            if (action.getState().equals("1") && action.getDomain().equals(domain) && action.getType().equals("1")) {
                actions.add(action);
            }
        }
        //迭代菜单，补齐缺失的上级节点
        //汇总后构造上下级关系
        List<MenusDto> menus = getMenus(actions, domain);
        //构造Menus
        return menus;
    }

    @Override
    public List<String> getActionsKeysByUserKey(String loginname) {
        //加载用户角色（含 farm2.config.permission.default.roles 虚拟默认角色，仅合并权限不写 user_role）
        List<String> roleIds = withDefaultRoleIds(userRoleDao.findRoleIdsByUserKey(loginname));
        //加载用户菜单
        List<String> actionIds = roleActionsDao.findByRoleIds(roleIds);
        //加载默认菜单
        actionIds.addAll(actionsDao.findByMenuKeys(farmParameter.getStringListParameter("farm2.config.permission.default.menus")));
        //菜单
        List<Actions> dbactions = actionsDao.findByActionIds(actionIds.stream().distinct().toList());
        Set<String> actions = new HashSet<>();
        for (Actions action : dbactions) {
            if (action.getActions() != null) {
                for (String actionKey : action.getActions().replace("，", ",").split(",")) {
                    if (StringUtils.isNotBlank(actionKey)) {
                        actions.add(actionKey.trim());
                    }
                }
            }
        }
        return new ArrayList(actions);
    }

    /**
     * 在用户实际角色 ID 上合并“默认授权角色”（系统参数 farm2.config.permission.default.roles，
     * 角色 KEYID 逗号分隔）。虚拟合并：只影响菜单树与动作权限装配，不写 user_role 表；
     * 因此直接按 user_role 判定的业务逻辑（如流程发起范围的角色匹配）不感知默认角色。
     * 参数为 NONE/空/含无效 KEYID 时跳过对应项；用户已有角色去重。
     */
    private List<String> withDefaultRoleIds(List<String> userRoleIds) {
        List<String> merged = new ArrayList<>(userRoleIds);
        for (Role role : resolveDefaultRoles()) {
            if (!merged.contains(role.getId())) {
                merged.add(role.getId());
            }
        }
        return merged;
    }

    @Override
    public List<FarmRole> getVirtualDefaultRoles(String loginname) {
        Set<String> ownedRoleIds = new HashSet<>(userRoleDao.findRoleIdsByUserKey(loginname));
        List<FarmRole> virtual = new ArrayList<>();
        for (Role role : resolveDefaultRoles()) {
            //已直接关联的默认角色不算虚拟角色，避免展示重复
            if (!ownedRoleIds.contains(role.getId())) {
                virtual.add(new FarmRole(role.getKeyid(), role.getName(), role.getId()));
            }
        }
        return virtual;
    }

    /**
     * 解析系统参数 farm2.config.permission.default.roles（角色 KEYID 逗号分隔）为角色实体，
     * NONE/空/无效 KEYID 跳过，重复 KEYID 去重。菜单权限装配与虚拟角色展示共用此口径。
     */
    private List<Role> resolveDefaultRoles() {
        List<Role> roles = new ArrayList<>();
        Set<String> resolvedIds = new HashSet<>();
        List<String> defaultRoleKeys = farmParameter.getStringListParameter("farm2.config.permission.default.roles");
        for (String key : defaultRoleKeys) {
            if (StringUtils.isBlank(key) || "NONE".equalsIgnoreCase(key.trim())) {
                continue;
            }
            List<Role> found = roleDao.findByKeyid(key.trim());
            if (!found.isEmpty() && resolvedIds.add(found.get(0).getId())) {
                roles.add(found.get(0));
            }
        }
        return roles;
    }

    /**
     * 全局缓存 subKey（具体权限点全集全局唯一）
     */
    private static final String CONCRETE_CACHE_KEY = "GLOBAL";

    @Override
    public Set<String> getConcreteActionKeys() {
        return FarmCaches.getInstance().getCacheData(
                CONCRETE_CACHE_KEY, FarmCacheKeys.CONCRETE_ACTIONS, key -> {
                    Set<String> points = new HashSet<>();
                    //仅权限节点(type=2)、可用(STATE=1)参与定义
                    DataQuery query = new DataQuery().setPageSizeAll()
                            .addRule(new DBRule("TYPE", "2", "="))
                            .addRule(new DBRule("STATE", "1", "="));
                    for (Actions node : actionsDao.queryData(query).getData(Actions.class)) {
                        if (StringUtils.isBlank(node.getActions())) {
                            continue;
                        }
                        for (String actionKey : node.getActions().replace("，", ",").split(",")) {
                            String k = actionKey.trim();
                            //通配 key 不算"具体定义"
                            if (StringUtils.isNotBlank(k) && !k.contains("*")) {
                                points.add(k.toUpperCase());
                            }
                        }
                    }
                    return points;
                });
    }

    /**
     * 清具体权限点全集缓存（权限树增删改后调用）
     */
    private void clearConcreteActionsCache() {
        FarmCaches.getInstance().removeCacheData(CONCRETE_CACHE_KEY, FarmCacheKeys.CONCRETE_ACTIONS);
    }

    @Transactional
    @Override
    public void initTreeCode() {
        //检索全部数据
        List<Actions> actions = actionsDao.findAll();
        Set<String> currentParentIds = new HashSet<>();
        Set<String> nextParentIds = new HashSet<>();
        currentParentIds.add("FRAME");
        currentParentIds.add("APP");
        int level = 0;
        //第一步查询parentid为FRAME或APP
        while (currentParentIds.size() > 0 && level < 10) {
            level++;
            nextParentIds.clear();
            for (Actions action : actions) {
                //然后逐步添加子分类进来
                if (currentParentIds.contains(action.getParentid())) {
                    initTreeCode(action.getId());
                    nextParentIds.add(action.getId());
                }
            }
            currentParentIds = new HashSet<>(nextParentIds);
        }
    }

    /**
     * 菜单图标落库口径：仅一级后台目录（DOMAIN=FRAME 且 PARENTID=FRAME）接受图标名；
     * 其余层级/APP 域一律置空。值仅允许字母开头的字母/数字组件名（≤64，PascalCase），
     * 非法值静默丢弃（通用表单可能对任意节点提交该字段，不构成业务错误）。
     */
    private String resolveMenuIcon(String icon, String parentid, String domain) {
        if (!"FRAME".equals(domain) || !"FRAME".equals(parentid)) {
            return null;
        }
        if (StringUtils.isBlank(icon)) {
            return null;
        }
        String value = icon.trim();
        return value.matches("^[A-Za-z][A-Za-z0-9]{0,63}$") ? value : null;
    }

    private List<MenusDto> getMenus(List<Actions> data, String domain) {
        if (data == null || data.isEmpty()) {
            return new ArrayList<MenusDto>(); // 如果输入数据为空，返回空列表
        }
        // 创建一个映射来保存所有节点，以便根据ID快速查找
        Map<String, MenusDto> nodeMap = new HashMap<>();
        // 第一次遍历：创建所有节点并添加到映射中
        for (Actions item : data) {
            if (item.getDomain().equals(domain)) {
                MenusDto menu = new MenusDto();
                menu.setId(item.getId());
                menu.setName(item.getName());
                menu.setMenukey(item.getMenukey());
                menu.setSortcode(item.getSortcode());
                //图标仅一级节点（parentid=虚拟根）映射，二级不复制，口径干净
                menu.setIcon(item.getParentid().equals(domain) ? item.getIcon() : null);
                menu.setChildren(new ArrayList<>());
                nodeMap.put(item.getId(), menu); // 将节点放入映射中
            }
        }

        // 第二次遍历：为每个节点分配父节点，并将子节点加入父节点的children列表中
        List<MenusDto> rootNodes = new ArrayList<>(); // 用于存储顶级节点
        for (Actions item : data) {
            if (item.getDomain().equals(domain)) {
                // 如果parentId为空或在rootParent中，则该节点为顶级节点
                if (item.getParentid().equals(domain)) {
                    rootNodes.add(nodeMap.get(item.getId())); // 添加到顶级节点列表
                } else {
                    // 查找父节点并将当前节点作为其子节点
                    MenusDto parentNode = nodeMap.get(item.getParentid());
                    if (parentNode != null) {
                        if (parentNode.getChildren() == null) {
                            parentNode.setChildren(new ArrayList<>());
                        }
                        parentNode.getChildren().add(nodeMap.get(item.getId()));
                    }
                }
            }
        }
        // 对每个节点的子节点按照sortKey进行排序
        for (MenusDto node : nodeMap.values()) {
            if (node.getChildren() != null) {
                node.getChildren().sort(new Comparator<MenusDto>() {
                    @Override
                    public int compare(MenusDto o1, MenusDto o2) {
                        return o1.getSortcode() - o2.getSortcode();
                    }
                });
            }
        }

        rootNodes.sort(new Comparator<MenusDto>() {
            @Override
            public int compare(MenusDto o1, MenusDto o2) {
                return o1.getSortcode() - o2.getSortcode();
            }
        });

        return rootNodes; // 返回顶级节点列表
    }
}
