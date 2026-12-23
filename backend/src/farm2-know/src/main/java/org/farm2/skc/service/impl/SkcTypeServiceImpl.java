package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.skc.dao.*;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.domain.SkcKnowType;
import org.farm2.skc.domain.SkcTypeTag;
import org.farm2.skc.dto.SkcTypeTreeNode;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.enums.FarmPermAppModelEnum;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.Objects;

/**
 * 知识分类
 *
 * @author cbtg自动生成  2025-4-1 10:04:12
 */
@Service
@Slf4j
public class SkcTypeServiceImpl implements SkcTypeServiceInter {
    @Autowired
    private SkcKnowTypeDao skcKnowTypeDao;
    @Autowired
    private SkcTagDao skcTagDao;
    @Autowired
    private SkcTypeDao skcTypeDao;
    @Autowired
    private SkcTypeTagDao skcTypeTagDao;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;

    @Transactional
    @Override
    public SkcType insertSkcTypeEntity(SkcType skcType) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = skcType.getSortcode();
        FarmDbFields.initInsertBean(skcType, FarmUserContextLoader.getCurrentUser());
        if (skcType.getKnownum() == null) {
            skcType.setKnownum(0);
        }
        if (skcType.getSortmodel() == null) {
            skcType.setSortmodel("");
        }
        if (skcType.getViewmodel() == null) {
            skcType.setViewmodel("");
        }

        //FarmBeanUtils.runFunctionByBlank(skcType.getType(), "1", skcType::setType);
        skcTypeDao.insert(skcType);
        //[tree：树形结构使用]
        initTreeCode(skcType.getId());
        // initTreeCode 只把 treecode 更新到了 DB，需回写到当前返回对象，否则调用方拿到 treecode=null
        SkcType withTreecode = skcTypeDao.findById(skcType.getId());
        if (withTreecode != null) {
            skcType.setTreecode(withTreecode.getTreecode());
        }
        // 插入后按用户指定的sortcode位置重排，避免sort重复；未指定时自动追加末尾
        if (userSortcode != null && userSortcode >= 1) {
            doSort(skcType.getId(), skcType.getParentid(), userSortcode);
        } else {
            // 未指定排序位：追加到同级末尾（doSort 越界自动收敛到末尾，同时把存量乱序/重号一并重排修复）
            doSort(skcType.getId(), skcType.getParentid(), skcTypeDao.findByParentId(skcType.getParentid()).size());
        }
        resourceFileServiceImpl.submit(skcType.getImgid(), Farm2RegisteTypeEnum.SKC_TYPE, skcType.getId());
        //查询上级节点的所以权限//复制到本级别
        skcPermissionServiceImpl.copyPermissionTo(skcType.getParentid(), skcType.getId(), skcType.getName(), FarmPermAppModelEnum.TYPE);

        return skcType;
    }

    @Transactional
    @Override
    public SkcType editSkcTypeEntity(SkcType skcType) {
        SkcType saveSkcType = getSkcTypeById(skcType.getId());
        resourceFileServiceImpl.cancel(saveSkcType.getImgid(), Farm2RegisteTypeEnum.SKC_TYPE, saveSkcType.getId());
        FarmExceptionUtils.throwNullEx(saveSkcType, I18n.msg("知识分类不存在:?", skcType.getId()));
        
        // 检查sortcode或parentId是否发生变化
        boolean needResort = !Objects.equals(saveSkcType.getSortcode(), skcType.getSortcode()) 
                          || !Objects.equals(saveSkcType.getParentid(), skcType.getParentid());
        
        saveSkcType.setId(skcType.getId());
        saveSkcType.setCtime(skcType.getCtime());
        saveSkcType.setEtime(skcType.getEtime());
        saveSkcType.setEuserkey(skcType.getEuserkey());
        saveSkcType.setCuserkey(skcType.getCuserkey());
        saveSkcType.setState(skcType.getState());
        saveSkcType.setNote(skcType.getNote());
        saveSkcType.setName(skcType.getName());
        saveSkcType.setSortcode(skcType.getSortcode());
        saveSkcType.setParentid(skcType.getParentid());
        saveSkcType.setTreecode(skcType.getTreecode());
        saveSkcType.setKnownum(skcType.getKnownum());
        saveSkcType.setSortmodel(skcType.getSortmodel());
        saveSkcType.setViewmodel(skcType.getViewmodel());
        saveSkcType.setStylekey(skcType.getStylekey());
        saveSkcType.setImgid(skcType.getImgid());
        FarmDbFields.initUpdateBean(saveSkcType, FarmUserContextLoader.getCurrentUser());
        skcTypeDao.update(saveSkcType);
        resourceFileServiceImpl.submit(saveSkcType.getImgid(), Farm2RegisteTypeEnum.SKC_TYPE, saveSkcType.getId());

        // 只有在sortcode或parentId变化时才重新排序
        if (needResort && skcType.getSortcode() != null) {
            doSort(skcType.getId(), skcType.getParentid(), skcType.getSortcode());
        }
        
        return saveSkcType;
    }

    @Transactional
    @Override
    public SkcType getSkcTypeById(String id) {
        return skcTypeDao.findById(id);
    }

    @Override
    public List<SkcType> getSkcTypes(DataQuery query) {
        return skcTypeDao.queryData(query.setCount(false)).getData(SkcType.class);
    }


    @Transactional
    @Override
    public DataResult searchSkcType(DataQuery query) {
        DataResult result = skcTypeDao.queryData(query);
        return result;
    }

    @Override
    public int getSkcTypeNum(DataQuery query) {
        return skcTypeDao.countData(query);
    }


    @Transactional
    @Override
    public void delSkcType(String id) {
        /*[tree：树形结构使用]*/
        if (skcTypeDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        SkcType type = skcTypeDao.findById(id);
        resourceFileServiceImpl.cancel(type.getImgid(), Farm2RegisteTypeEnum.SKC_TYPE, type.getId());
        //删除知识分类
        skcKnowTypeDao.delete(DBRuleList.getInstance().add(new DBRule("TYPEID", id, "=")).toList());
        //删除分类标签
        skcTypeTagDao.delete(DBRuleList.getInstance().add(new DBRule("TYPEID", id, "=")).toList());

        //删除分类的全部授权（通用数据权限服务）
        skcPermissionServiceImpl.delSkcPermissionsByAppid(id);
        skcTypeDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return skcTypeDao.countData(query);
    }

    /*[tree：树形结构使用]
    @Transactional
    @Override*/
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SkcType node = getSkcTypeById(sourceId);
            if (!"NONE".equals(targetId)) {
                SkcType target = getSkcTypeById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            skcTypeDao.update(node);
            // 构造所有树TREECODE
            List<SkcType> list = skcTypeDao.findSubNodes(sourceId);
            for (SkcType treenode : list) {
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
        SkcType node = skcTypeDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(skcTypeDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        skcTypeDao.update(node);
    }

    /* [tree：树形结构使用]
    @Transactional
    @Override*/
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SkcType node = skcTypeDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            skcTypeDao.update(node);
        }
    }

    @Override
    public List<WebTypeDto> getKnowViewTypes(String knowid, boolean loadPath, boolean byCache) {
        if (knowid == null) {
            return new ArrayList<>();
        }
        String cacheKey = FarmCaches.getKey(knowid, loadPath ? "true" : "false");
        if (byCache) {
            if (FarmCaches.getInstance().isCacheData(cacheKey, FarmCacheKeys.KNOW_SHOW_TYPES)) {
                List<WebTypeDto> types = FarmCaches.getInstance().getCacheData(cacheKey, FarmCacheKeys.KNOW_SHOW_TYPES);
                return types;
            }
        }
        List<WebTypeDto> wtype = new ArrayList<>();
        List<SkcKnowType> typeknows = skcKnowTypeDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", knowid, "=")).toList());
        Set<String> set = new HashSet<>();
        for (SkcKnowType tk : typeknows) {
            set.add(tk.getTypeid());
        }
        for (String typeid : set) {
            SkcType type = byCache ? FarmCaches.getInstance().getCacheData(typeid, FarmCacheKeys.TYPE, key -> skcTypeDao.findById(key)) : skcTypeDao.findById(typeid);
            if (type != null) {
                WebTypeDto wtd = new WebTypeDto();
                wtd.setName(type.getName());
                wtd.setId(type.getId());
                if (loadPath) {
                    wtd.setAllPath(getAllpath(type));
                }
                wtype.add(wtd);
            }
        }
        FarmCaches.getInstance().putCacheData(cacheKey, wtype, FarmCacheKeys.KNOW_SHOW_TYPES);
        return wtype;
    }

    @Override
    public Map<String, List<String>> getKnowTypeNames(List<String> knowids) {
        Map<String, List<String>> knowTypeNames = new HashMap<>();
        if (knowids == null || knowids.isEmpty()) {
            return knowTypeNames;
        }
        List<SkcKnowType> typeknows = skcKnowTypeDao.find(DBRuleList.getInstance()
                .add(new WhereInRule("KNOWID", new HashSet<>(knowids))).toList());
        //分类走TYPE缓存按id批量解析名称（分类数量有限，缓存命中后近似零成本）
        Map<String, String> typeNames = new HashMap<>();
        for (SkcKnowType tk : typeknows) {
            typeNames.computeIfAbsent(tk.getTypeid(), typeid -> {
                SkcType type = FarmCaches.getInstance().getCacheData(typeid, FarmCacheKeys.TYPE, key -> skcTypeDao.findById(key));
                return type != null ? type.getName() : null;
            });
        }
        for (SkcKnowType tk : typeknows) {
            String name = typeNames.get(tk.getTypeid());
            if (name != null) {
                List<String> names = knowTypeNames.computeIfAbsent(tk.getKnowid(), key -> new ArrayList<>());
                if (!names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return knowTypeNames;
    }

    @Override
    public List<SkcType> getSubTypes(String typeid) {
        return skcTypeDao.getSubTypes(typeid);
    }

    @Override
    public List<SkcType> getTypeByParentId(String parentId, boolean isCache) {
        return FarmCaches.getInstance().getCacheData(parentId, FarmCacheKeys.TYPES_BY_PARENT_ID, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                return skcTypeDao.find(DBRuleList.getInstance().add(new DBRule("PARENTID", parentId, "=")).add(new DBRule("STATE", "1", "=")).toList());
            }
        }, isCache);
    }

    @Transactional
    @Override
    public void reLoadKnowNum(String typeid) {
        int num = skcKnowTypeDao.countData(DBRuleList.getInstance().add(new DBRule("TYPEID", typeid, "=")).toList());
        SkcType type = skcTypeDao.findById(typeid);
        type.setKnownum(num);
        skcTypeDao.update(type);
    }

    @Override
    public int getAllKnowNum(String typeid) {
        return getAllKnowNum(typeid, null);
    }

    public int getAllKnowNum(String typeid, Set<String> typeidDic) {
        SkcType type = skcTypeDao.findById(typeid);
        String treeCode = type.getTreecode();
        List<SkcType> types = skcTypeDao.find(DBRuleList.getInstance().add(new DBRule("TREECODE", treeCode, "like")).toList());
        if (typeidDic == null) {
            int totalNum = types.stream()
                    .mapToInt(node -> node.getKnownum()) // 提取 price 属性
                    .sum();
            return totalNum;
        } else {
            int totalNum = types.stream().filter(node -> typeidDic.contains(node.getId()))
                    .mapToInt(node -> node.getKnownum()) // 提取 price 属性
                    .sum();
            return totalNum;
        }
    }

    @Override
    public List<String> getTypeKnowIds(String typeid) {
        List<String> list = skcKnowTypeDao.getKnowidsByType(typeid);
        return list;
    }

    @Override
    public List<WebTagDto> getTypeKnowTags(String typeid) {
        List<Map<String, Object>> rows = skcKnowTypeDao.getKnowTagsByType(typeid);
        List<WebTagDto> tags = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            // 不同数据库返回的列名大小写不一致（MySQL 按别名原样、Oracle/达梦大写、PostgreSQL 小写），
            // 统一转成大小写不敏感 Map 读取，保证迁移数据库时无需改代码
            Map<String, Object> ci = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            ci.putAll(row);
            String tagkey = (String) ci.get("tagkey");
            if (StringUtils.isBlank(tagkey)) {
                continue;
            }
            WebTagDto tag = new WebTagDto();
            tag.setTagkey(tagkey);
            String title = (String) ci.get("title");
            tag.setName(StringUtils.isNotBlank(title) ? title : tagkey);
            tag.setType((String) ci.get("type"));
            Object num = ci.get("num");
            tag.setKnowNum(num == null ? 0 : ((Number) num).intValue());
            tags.add(tag);
        }
        // 安全上限：单分类的标签通常只有几十个；SQL 已按知识数降序，截断只会丢弃最冷门的标签
        if (tags.size() > 100) {
            log.warn("分类[{}]下知识标签数超过100，仅返回使用频次最高的100个", typeid);
            tags = tags.subList(0, 100);
        }
        return tags;
    }

    @Override
    public List<WebTagDto> getTypeTags(List<String> typeids) {
        int n = 0;
        Map<String, WebTagDto> tags = new HashMap<>();
        for (String typeId : typeids) {
            n++;
            if (n > 30) {
                break;
            }
            for (WebTagDto tag : getTypeTags(typeId)) {
                tags.put(tag.getTagkey(), tag);
            }
        }
        return tags.values().stream().toList();
    }

    @Override
    public List<WebTagDto> getTypeTags(String typeId) {
        SkcType type = skcTypeDao.findById(typeId);
        // 分类可能已被删除（如检索索引中残留的旧分类id），失效id静默跳过，不影响其他有效分类的查询
        if (type == null) {
            log.warn("查询分类标签时分类不存在，已跳过，typeId={}", typeId);
            return new ArrayList<>();
        }
        Map<String, WebTagDto> tags = new HashMap<>();
        if (StringUtils.isBlank(type.getTreecode())) {
            return new ArrayList<>();
        }
        for (String stypeid : FarmStringUtils.splitStringByLength(type.getTreecode(), 32)) {
            List<SkcTypeTag> typetags = skcTypeTagDao.find(DBRuleList.getInstance().add(new DBRule("TYPEID", stypeid, "=")).toList());
            for (SkcTypeTag typeTag : typetags) {
                SkcTag tag = skcTagDao.findById(typeTag.getTagid());
                WebTagDto wtag = new WebTagDto("2", tag.getName(), tag.getTagkey());
                tags.put(wtag.getTagkey(), wtag);
            }
        }
        return tags.values().stream().toList();
    }

    @Override
    public int getTagsNum(String typeid) {
        return skcTypeTagDao.countData(DBRuleList.getInstance().add(new DBRule("TYPEID", typeid, "=")).toList());
    }

    @Override
    public List<String> getKnowTypeIds(String knowId) {
        List<SkcKnowType> typeKnows = skcKnowTypeDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", knowId, "=")).toList());
        return typeKnows.stream().map(node -> node.getTypeid()).toList();
    }

    @Override
    public List<SkcType> getParents(String typeid) {
        return skcTypeDao.getParents(typeid);
    }

    @Override
    public List<WebTypeDto> getKnowViewTypes(List<String> typeids, boolean loadPath) {
        List<WebTypeDto> types = new ArrayList<>();
        for (String typeId : typeids) {
            if (StringUtils.isNotBlank(typeId.trim())) {
                SkcType type = skcTypeDao.findById(typeId);
                if (type != null) {
                    WebTypeDto wtd = new WebTypeDto();
                    wtd.setName(type.getName());
                    wtd.setId(type.getId());
                    if (loadPath) {
                        wtd.setAllPath(getAllpath(type));
                    }
                    types.add(wtd);
                }
            }
        }
        return types;
    }

    @Transactional
    @Override
    public List<WebTypeDto> getWebTypes(String typeids) {
        List<WebTypeDto> types = new ArrayList<>();
        for (String typeId : typeids.split(",")) {
            if (StringUtils.isNotBlank(typeId.trim())) {
                SkcType type = skcTypeDao.findById(typeId);
                if (type != null) {
                    WebTypeDto wtd = new WebTypeDto();
                    wtd.setName(type.getName());
                    wtd.setId(type.getId());
                    types.add(wtd);
                }
            }
        }
        return types;
    }

    private List<WebTypeDto> getAllpath(SkcType type) {
        List<WebTypeDto> path = new ArrayList<>();
        for (String typeid : FarmStringUtils.splitStringByLength(type.getTreecode(), 32)) {
            SkcType ttype = skcTypeDao.findById(typeid);
            if (ttype != null) {
                WebTypeDto wtd = new WebTypeDto();
                wtd.setName(ttype.getName());
                wtd.setId(ttype.getId());
                path.add(wtd);
            }
        }
        return path;
    }


    @Override
    public SkcType findSkcTypeByNameAndParent(String name, String parentId) {
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        name = name.trim();

        DBRuleList rules = DBRuleList.getInstance();
        rules.add(new DBRule("NAME", name, "="));

        if (parentId == null) {
            // 查找根节点：parentid 为 null 或 'NONE'（根据你的系统约定）
            // 假设根节点 parentid = "NONE"（常见设计），或 null
            // 这里按你系统实际来。从注释看，可能用 "NONE"
            rules.add(new DBRule("PARENTID", "NONE", "="));
        } else {
            rules.add(new DBRule("PARENTID", parentId, "="));
        }

        List<SkcType> list = skcTypeDao.find(rules.toList());
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    public List<SkcType> getTypes(List<String> typeIds) {
        return skcTypeDao.find(DBRuleList.getInstance().add(new WhereInRule("ID", new HashSet<>(typeIds))).toList());
    }

    /**
     * 获得所有完整路径的分类（凡是父节点都不要，只要叶子节点）
     *
     * @return
     */
    @Override
    public List<WebTypeDto> getAllFullPath() {
        // 1. 查询数据库中所有的分类数据
        List<SkcType> allTypes = skcTypeDao.findAll();
        if (allTypes.isEmpty()) {
            return List.of(); // 无数据时返回空列表
        }
        // 2. 构建 id -> SkcType 的映射，便于后续快速查找父节点
        Map<String, SkcType> typeMap = new HashMap<>();
        for (SkcType type : allTypes) {
            typeMap.put(type.getId(), type);
        }
        // 3. 收集所有作为“父节点”的 ID（即被其他节点引用为 parentid 的 ID）
        // 注意：根节点的 parentid 为 "NONE"，不计入父节点集合
        Set<String> parentIds = new HashSet<>();
        for (SkcType type : allTypes) {
            if (!"NONE".equals(type.getParentid())) {
                parentIds.add(type.getParentid());
            }
        }
        // 4. 遍历所有分类，找出“叶子节点”：
        //    叶子节点 = 其 ID 没有被任何其他节点当作 parentid 引用
        List<WebTypeDto> leafNodes = new ArrayList<>();
        for (SkcType type : allTypes) {
            if (!parentIds.contains(type.getId())) {
                WebTypeDto dto = new WebTypeDto();
                dto.setId(type.getId());
                dto.setName(type.getName());
                // 获取从根节点到当前叶子节点的完整路径（如：/服装/男装/T恤）
                dto.setAllPath(getAllpath(type));
                leafNodes.add(dto);
            }
        }
        return leafNodes;
    }

    @Override
    public WebTypeDto getWebTypeDto(String id) {
        if (StringUtils.isBlank(id)) {
            return null;
        }
        SkcType type = skcTypeDao.findById(id);
        if (type != null) {
            WebTypeDto dto = new WebTypeDto();
            dto.setId(type.getId());
            dto.setName(type.getName());
            dto.setAllPath(getAllpath(type));
            return dto;
        }
        return null;
    }

    @Transactional
    @Override
    public void doSort(String id, String parentId, Integer sort) {
        // 参数校验
        if (StringUtils.isBlank(id) || StringUtils.isBlank(parentId) || sort == null) {
            throw new RuntimeException("参数不能为空");
        }
        //同级子节点为重排作用域，位次制重排走统一工具
        List<SkcType> siblings = skcTypeDao.findByParentId(parentId);
        FarmSortUtils.doSort(siblings, id, sort, SkcType::getId, SkcType::getSortcode,
                SkcType::setSortcode, skcTypeDao::update);
    }

    @Transactional
    @Override
    public List<SkcType> createTypeTree(String baseParentId, List<SkcTypeTreeNode> nodes) {
        List<SkcType> result = new ArrayList<>();
        if (nodes == null || nodes.isEmpty()) {
            return result;
        }
        assertParentExists(baseParentId);
        for (SkcTypeTreeNode node : nodes) {
            if (node != null && StringUtils.isNotBlank(node.getName())) {
                createNodeAndChildren(baseParentId, node, result);
            }
        }
        return result;
    }

    /**
     * 父分类必须存在（根 "NONE" 除外），否则 insertSkcTypeEntity 内部拼 treecode 时会对 null 父节点 NPE。
     */
    private void assertParentExists(String parentId) {
        if (StringUtils.isBlank(parentId) || "NONE".equals(parentId)) {
            return;
        }
        if (skcTypeDao.findById(parentId) == null) {
            throw new RuntimeException("父分类不存在:" + parentId);
        }
    }

    /**
     * 递归创建单个节点及其子树：同 parentId 下按 name 幂等判重，命中复用，未命中创建后继续递归 children。
     * 所有触达的节点（含子节点）都按前序顺序加入 {@code sink}。
     */
    private void createNodeAndChildren(String parentId, SkcTypeTreeNode node, List<SkcType> sink) {
        String name = node.getName().trim();
        SkcType type = findSkcTypeByNameAndParent(name, parentId);
        if (type == null) {
            SkcType entity = new SkcType();
            entity.setName(name);
            entity.setParentid(parentId);
            entity.setNote(StringUtils.trimToNull(node.getNote()));
            entity.setState(StringUtils.isBlank(node.getState()) ? "1" : node.getState().trim());
            entity.setSortcode(node.getSortcode());
            type = insertSkcTypeEntity(entity);
        }
        sink.add(type);
        if (node.getChildren() != null) {
            for (SkcTypeTreeNode child : node.getChildren()) {
                if (child != null && StringUtils.isNotBlank(child.getName())) {
                    createNodeAndChildren(type.getId(), child, sink);
                }
            }
        }
    }

    @Override
    public int countKnowTypeRefs(String typeid) {
        return skcKnowTypeDao.countData(
                DBRuleList.getInstance().add(new DBRule("TYPEID", typeid, "=")).toList());
    }
}
