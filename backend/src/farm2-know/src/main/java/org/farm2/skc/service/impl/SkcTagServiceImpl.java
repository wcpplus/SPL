package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.EventLog;
import org.farm2.auth.face.FarmParameter;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.EventInternalKeys;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.skc.dao.*;
import org.farm2.skc.domain.*;
import org.farm2.skc.dto.SkcTagCategoryDto;
import org.farm2.skc.dto.SkcTagDto;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.enums.FarmTagLevelEnum;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTagCategoryRelServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 系统标签
 *
 * @author cbtg自动生成  2025-2-11 15:32:01
 */
@Service
@Slf4j
public class SkcTagServiceImpl implements SkcTagServiceInter {
    @Autowired
    private SkcTagDao skcTagDao;
    @Autowired
    private SkcKnowTagDao skcKnowTagDao;
    @Autowired
    private SkcTypeTagDao skcTypeTagDao;
    @Autowired
    private SkcTagTypeDao skcTagTypeDao;
    @Autowired
    private SkcTagCategoryRelDao skcTagCategoryRelDao;
    @Autowired
    private SkcTagCategoryDao skcTagCategoryDao;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private SkcTagCategoryRelServiceInter skcTagCategoryRelServiceImpl;
    @Autowired
    private EventLogServiceInter eventLogServiceImpl;

    @Transactional
    @Override
    public SkcTag insertSkcTagEntity(SkcTag skcTag) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = skcTag.getSortcode();
        FarmDbFields.initInsertBean(skcTag, FarmUserContextLoader.getCurrentUser());
        FarmBeanUtils.runFunctionByBlank(skcTag.getHaspop(), "0", skcTag::setHaspop);
        FarmBeanUtils.runFunctionByBlank(skcTag.getHastemt(), "0", skcTag::setHastemt);
        FarmBeanUtils.runFunctionByBlank(skcTag.getTagkey(), FarmStringUtils.convertToPinyin(skcTag.getName()), skcTag::setTagkey);
        skcTagDao.insert(skcTag);
        resourceFileServiceImpl.submit(skcTag.getImgid(), Farm2RegisteTypeEnum.SKC_TAG, skcTag.getId());

        // 插入后按用户指定的sortcode位置重排，避免sort重复；未指定时自动追加末尾
        if (userSortcode != null && userSortcode >= 1) {
            doSort(skcTag.getId(), userSortcode);
        } else {
            // 未指定排序位：追加到末尾（doSort 越界自动收敛到末尾，同时把存量乱序/重号一并重排修复）
            doSort(skcTag.getId(), skcTagDao.findAll().size());
        }
        Farm2Events.builder(F2EObjectT.TAG, skcTag.getId(), F2EActionT.ADD).emit();
        return skcTag;
    }

    @Transactional
    @Override
    public SkcTag editSkcTagEntity(SkcTag skcTag) {
        SkcTag saveSkcTag = getSkcTagById(skcTag.getId());
        resourceFileServiceImpl.cancel(saveSkcTag.getImgid(), Farm2RegisteTypeEnum.SKC_TAG, saveSkcTag.getId());
        FarmExceptionUtils.throwNullEx(saveSkcTag, I18n.msg("系统标签不存在:?", skcTag.getId()));
        // sortcode 是否变化（决定更新后是否需要重排）
        boolean needResort = !Objects.equals(saveSkcTag.getSortcode(), skcTag.getSortcode());
        saveSkcTag.setId(skcTag.getId());
        saveSkcTag.setCtime(skcTag.getCtime());
        saveSkcTag.setEtime(skcTag.getEtime());
        saveSkcTag.setEuserkey(skcTag.getEuserkey());
        saveSkcTag.setCuserkey(skcTag.getCuserkey());
        saveSkcTag.setState(skcTag.getState());
        saveSkcTag.setNote(skcTag.getNote());
        saveSkcTag.setName(skcTag.getName());
        saveSkcTag.setTagkey(skcTag.getTagkey());
        saveSkcTag.setSortcode(skcTag.getSortcode());
        saveSkcTag.setHaspop(skcTag.getHaspop());
        saveSkcTag.setHastemt(skcTag.getHastemt());
        saveSkcTag.setImgid(skcTag.getImgid());
        FarmDbFields.initUpdateBean(saveSkcTag, FarmUserContextLoader.getCurrentUser());
        skcTagDao.update(saveSkcTag);
        resourceFileServiceImpl.submit(saveSkcTag.getImgid(), Farm2RegisteTypeEnum.SKC_TAG, saveSkcTag.getId());
        // sortcode 变化时按指定位置重排，避免排序重复
        if (needResort && skcTag.getSortcode() != null) {
            doSort(skcTag.getId(), skcTag.getSortcode());
        }
        Farm2Events.builder(F2EObjectT.TAG, skcTag.getId(), F2EActionT.UPDATE).emit();
        return saveSkcTag;
    }

    /**
     * 将指定记录插入到目标排序位（sort 从1开始），其余记录依次让位，全表从1开始重新编号，保证排序号不重号
     */
    private void doSort(String id, Integer sort) {
        List<SkcTag> nodes = skcTagDao.findAll();
        FarmSortUtils.doSort(nodes, id, sort, SkcTag::getId, SkcTag::getSortcode,
                SkcTag::setSortcode, skcTagDao::update);
    }

    @Transactional
    @Override
    public SkcTag getSkcTagById(String id) {
        return skcTagDao.findById(id);
    }

    @Override
    public List<SkcTag> getSkcTags(DataQuery query) {
        return skcTagDao.queryData(query.setCount(false)).getData(SkcTag.class);
    }


    @Transactional
    @Override
    public DataResult searchSkcTag(DataQuery query) {
        DataResult result = skcTagDao.queryData(query);
        return result;
    }

    @Override
    public int getSkcTagNum(DataQuery query) {
        return skcTagDao.countData(query);
    }


    @Transactional
    @Override
    public void delSkcTag(String id) {
        /*[tree：树形结构使用]
        if ( skcTagDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        SkcTag tag = skcTagDao.findById(id);
        resourceFileServiceImpl.cancel(tag.getImgid(), Farm2RegisteTypeEnum.SKC_TAG, tag.getId());
        //internal 携带 tagkey：标签分块以 tagkey 为 appid 存储，删除事件处理时标签行已不存在、
        //无法反查（见 EventChunkHandle TAG 分支与 EventInternalKeys.TAGKEY）
        Farm2Events.builder(F2EObjectT.TAG, id, F2EActionT.DELETE)
                .internal(EventInternalKeys.TAGKEY, tag.getTagkey())
                .emit();
        //删除分类标签
        skcTypeTagDao.delete(DBRuleList.getInstance().add(new DBRule("TAGID", id, "=")).toList());
        //删除知识标签
        skcKnowTagDao.delete(DBRuleList.getInstance().add(new DBRule("TAGKEY", tag.getTagkey(), "=")).toList());
        //删除标签分类
        skcTagTypeDao.delete(DBRuleList.getInstance().add(new DBRule("TAGKEY", tag.getTagkey(), "=")).toList());
        //删除标签类别
        skcTagCategoryRelDao.delete(DBRuleList.getInstance().add(new DBRule("TAGID", id, "=")).toList());
        skcTagDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return skcTagDao.countData(query);
    }


    /* [tree：树形结构使用]
    @Transactional
    @Override*/
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SkcTag node = skcTagDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            skcTagDao.update(node);
        }
    }

    @Override
    public List<SkcTag> getTags(String key) {
        DBRuleList rules = DBRuleList.getInstance();
        if (StringUtils.isNotBlank(key)) {
            rules.add(new DBRule("NAME", key, "like"));
        }
        List<SkcTag> tags = skcTagDao.find(rules.toList());
        if (tags.size() > 30) {
            return tags.subList(0, 30);
        } else {
            return tags;
        }
    }

    @Override
    public SkcTag getTagsByName(String name) {
        if (StringUtils.isBlank(name)) {
            return null;
        }
        List<SkcTag> tags = skcTagDao.find(DBRuleList.getInstance().add(new DBRule("NAME", name, "=")).toList());
        if (tags.size() > 0) {
            return tags.get(0);
        } else {
            return null;
        }
    }

    @Transactional
    @Override
    public void toSystag(List<String> knowTagIds) {
        Map<String, SkcTag> dic = new HashMap<>();
        for (String id : knowTagIds) {
            SkcKnowTag skcTag = skcKnowTagDao.findById(id);
            String title = skcTag.getTitle().trim();
            if (dic.get(title) == null) {
                SkcTag tag = skcTagDao.queryOne(DBRuleList.getInstance().add(new DBRule("NAME", title, "=")).toList());
                if (tag == null) {
                    tag = new SkcTag();
                    tag.setName(title);
                    tag.setTagkey(FarmStringUtils.convertToPinyin(title));
                    tag.setSortcode(1);
                    tag.setState("1");
                    insertSkcTagEntity(tag);
                }
                dic.put(title, tag);
            }
            SkcTag systag = dic.get(title);
            skcTag.setTagkey(systag.getTagkey());
            skcTag.setType("2");
            skcKnowTagDao.update(skcTag);
        }
    }

    @Transactional
    @Override
    public void replaceTags(List<String> knowTagIds, String tagTitle) {
        SkcTag systag = getTagsByName(tagTitle.trim());
        for (String id : knowTagIds) {
            SkcKnowTag skcTag = skcKnowTagDao.findById(id);
            if (systag == null) {
                skcTag.setTitle(tagTitle);
                skcTag.setTagkey(tagTitle);
                skcTag.setType("3");
            } else {
                skcTag.setTitle(systag.getName());
                skcTag.setTagkey(systag.getTagkey());
                skcTag.setType("2");
            }
            skcTag.setCtime(FarmTimeTool.getTimeDate14());
            skcKnowTagDao.update(skcTag);
        }
    }

    @Override
    public FarmProcessKey reFormatAllKnow() {
        FarmProcessKey key = new FarmProcessKey(FarmProcessTypeEnum.FORMAT_KNOW_TAG.name(), FarmProcessTypeEnum.FORMAT_KNOW_TAG);
        FarmProcessUtils.setProcess(key.getKey(), key.getType(), "标签格式化中....");
        new Thread(() -> {
            //处理的tag数量
            int tagNum = 0;
            try {
                Map<String, SkcTag> sysTagDic = getTagDic();
                DataQuery query = new DataQuery();
                query.setPageSize(100);
                query.setPage(1);
                DataResult result = skcKnowTagDao.queryData(query);
                //记录重复知识标签数量
                Set<String> knowTagNumDic = new HashSet<>();
                //要删除的重复knowtagid
                Set<String> delTagIds = new HashSet<>();
                for (int page = 1; page <= result.getTotalPage(); page++) {
                    FarmProcessUtils.setProcess(key.getKey(), key.getType(), page * 100 / result.getTotalPage(), "标签格式化中....");
                    query.setPage(page);
                    List<Map<String, Object>> datas = skcKnowTagDao.queryData(query).getData();
                    for (Map<String, Object> knowTag : datas) {
                        try {
                            tagNum++;
                            String id = (String) knowTag.get("ID");
                            // String tagkey = (String) knowTag.get("TAGKEY");
                            String type = (String) knowTag.get("TYPE");
                            String title = ((String) knowTag.get("TITLE")).trim();
                            //格式化全部标签，删除失效的系统标签,转换已经注册的自定义标签为系统标签
                            // "1": "系统绑定",    "2": "系统可选",  "3": "自定义", "4": "特殊标签",
                            if (type.equals("1") || type.equals("2")) {
                                //系统标签
                                if (sysTagDic.get(title.toUpperCase()) == null) {
                                    SkcKnowTag ktag = skcKnowTagDao.findById(id);
                                    ktag.setType("3");
                                    ktag.setTagkey(title);
                                    ktag.setCtime(FarmTimeTool.getTimeDate14());
                                    skcKnowTagDao.update(ktag);
                                }
                            }
                            if (type.equals("3")) {
                                //自定义标签
                                if (sysTagDic.get(title.toUpperCase()) != null) {
                                    SkcKnowTag ktag = skcKnowTagDao.findById(id);
                                    ktag.setType("2");
                                    ktag.setTagkey(sysTagDic.get(title.toUpperCase()).getTagkey());
                                    ktag.setCtime(FarmTimeTool.getTimeDate14());
                                    skcKnowTagDao.update(ktag);
                                }
                            }
                            String knowTagId = ((String) knowTag.get("TITLE")).trim() + ((String) knowTag.get("KNOWID")).trim();
                            if (!knowTagNumDic.add(knowTagId.toLowerCase())) {
                                //如果已经包含就删除
                                delTagIds.add(id);
                            }
                        } catch (Exception e) {
                            log.error("标签格式化条目处理失败", e);
                        }
                    }
                    for (String knowTagid : delTagIds) {
                        //删除重复知识标签
                        skcKnowTagDao.deleteById(knowTagid);
                    }
                }
            } finally {
                FarmProcessUtils.setProcess(key.getKey(), key.getType(), 100, tagNum + "条标签格式化完成");
            }
        }).start();
        return key;
    }

    @Override
    public Map<String, SkcTag> getTagDic() {
        List<SkcTag> tags = skcTagDao.findAll();
        Map<String, SkcTag> dic = new HashMap<>();
        for (SkcTag tag : tags) {
            dic.put(tag.getName().toUpperCase(), tag);
        }
        return dic;
    }

    /**
     * 计算标签下的知识量
     *
     * @param tagTitle
     * @return
     */
    @Override
    public int getTagKnowNumByTitle(String tagTitle) {
        Integer num = FarmCaches.getInstance().getCacheData(tagTitle, FarmCacheKeys.TAG_KNOW_NUM);
        if (num == null) {
            num = skcKnowTagDao.countData(new DataQuery().addRule(new DBRule("TITLE", tagTitle, "=")));
            FarmCaches.getInstance().putCacheData(tagTitle, num, FarmCacheKeys.TAG_KNOW_NUM);
        }
        return num;
    }

    @Override
    public int getTagKnowNumByKey(String tagKey) {
        Integer num = FarmCaches.getInstance().getCacheData(tagKey, FarmCacheKeys.TAG_KNOW_NUM);
        if (num == null) {
            num = skcKnowTagDao.countData(new DataQuery().addRule(new DBRule("TAGKEY", tagKey, "=")));
            FarmCaches.getInstance().putCacheData(tagKey, num, FarmCacheKeys.TAG_KNOW_NUM);
        }
        return num;
    }

    @Override
    public int getBindTypeNum(String tagid) {
        return skcTypeTagDao.countData(DBRuleList.getInstance().add(new DBRule("TAGID", tagid, "=")).toList());
    }

    @Override
    public SkcTag getTagByNameOrKey(String keyOrName) {

        if (FarmCaches.getInstance().isCacheData(keyOrName, FarmCacheKeys.TAG)) {
            return FarmCaches.getInstance().getCacheData(keyOrName, FarmCacheKeys.TAG);
        }


        if (StringUtils.isBlank(keyOrName)) {
            FarmCaches.getInstance().putCacheData(keyOrName, null, FarmCacheKeys.TAG);
            return null;
        }
        List<SkcTag> tags = skcTagDao.find(DBRuleList.getInstance().add(new DBRule("TAGKEY", keyOrName, "=")).toList());
        if (tags.size() > 0) {
            FarmCaches.getInstance().putCacheData(keyOrName, tags.get(0), FarmCacheKeys.TAG);
            return tags.get(0);
        } else {
            tags = skcTagDao.find(DBRuleList.getInstance().add(new DBRule("name", keyOrName, "=")).toList());
            if (tags.size() > 0) {
                FarmCaches.getInstance().putCacheData(keyOrName, tags.get(0), FarmCacheKeys.TAG);
                return tags.get(0);
            }
        }
        FarmCaches.getInstance().putCacheData(keyOrName, null, FarmCacheKeys.TAG);
        return null;
    }

    @Override
    public SkcTag getTagByKey(String tagKey, boolean isCache) {
        if (StringUtils.isBlank(tagKey)) {
            return null;
        }
        return FarmCaches.getInstance().getCacheData(tagKey, FarmCacheKeys.TAG, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                List<SkcTag> tags = skcTagDao.find(DBRuleList.getInstance().add(new DBRule("TAGKEY", tagKey, "=")).toList());
                if (!tags.isEmpty()) {
                    return tags.get(0);
                } else {
                    return null;
                }
            }
        }, isCache);
    }

    @Transactional
    @Override
    public List<WebTagDto> getWebTags(String tagkeys) {
        if (StringUtils.isBlank(tagkeys)) {
            return List.of();
        }
        List<WebTagDto> syslist = new ArrayList<>();
        for (String tagkey : tagkeys.split(",")) {
            if (StringUtils.isNotBlank(tagkey.trim())) {
                SkcTag tag = getTagByKey(tagkey, true);
                if (tag != null) {
                    WebTagDto dto = new WebTagDto();
                    dto.setType("2");
                    dto.setName(tag.getName());
                    dto.setTagkey(tag.getTagkey());
                    //填充标签分级（与标签分级判定同源，带缓存），供前端按分级配色
                    FarmTagLevelEnum level = resolveTagLevel(tag.getId(), true);
                    dto.setTaglevel(level == null ? null : level.name());
                    syslist.add(dto);
                } else {
                    WebTagDto dto = new WebTagDto();
                    dto.setType("3");
                    dto.setName(tagkey);
                    dto.setTagkey(tagkey);
                    syslist.add(dto);
                }
            }
        }
        return syslist;
    }

    @Override
    public Set<String> getTagTypeids(String tagKey, boolean isByCache) {
        if (FarmCaches.getInstance().isCacheData(tagKey, FarmCacheKeys.TYPE_TAG)) {
            return FarmCaches.getInstance().getCacheData(tagKey, FarmCacheKeys.TYPE_TAG);
        } else {
            SkcTag tag = getTagByNameOrKey(tagKey);
            if (tag == null) {
                return Set.of();
            }
            List<SkcTypeTag> types = skcTypeTagDao.find(DBRuleList.getInstance().add(new DBRule("TAGID", tag.getId(), "=")).toList());
            Set<String> typeids = types.stream().map(node -> node.getTypeid()).collect(Collectors.toSet());
            FarmCaches.getInstance().putCacheData(tagKey, typeids, FarmCacheKeys.TYPE_TAG);
            return typeids;
        }
    }

    @Override
    public List<SkcTag> getCategoryTags(String categoryid) {
        List<SkcTag> tags = new ArrayList<>();
        Set<String> tagids = skcTagCategoryRelDao.find(DBRuleList.getInstance().add(new DBRule("CATEGORYID", categoryid, "=")).toList()).stream().map(node -> node.getTagid()).collect(Collectors.toSet());
        for (String tagid : tagids) {
            tags.add(skcTagDao.findById(tagid));
        }
        return tags;
    }

    @Override
    public Map<String, WebTagDto> getTagAndCatgorys(Set<String> tagkeys) {
        // 1. 查询标签
        List<SkcTag> tags = skcTagDao.find(
                DBRuleList.getInstance()
                        .add(new WhereInRule("TAGKEY", tagkeys))
                        .toList()
        );
        // 2. 查询标签-分类关联关系
        Set<String> tagIds = tags.stream()
                .map(node -> node.getId())
                .collect(Collectors.toSet());
        List<SkcTagCategoryRel> tagCategoryRelations = new ArrayList<>();
        if (!tagIds.isEmpty()) {
            tagCategoryRelations = skcTagCategoryRelDao.find(
                    DBRuleList.getInstance()
                            .add(new WhereInRule("TAGID", tagIds))
                            .toList()
            );
        }
        Map<String, List<String>> tagCategoryMap = tagCategoryRelations.stream()
                .collect(Collectors.groupingBy(
                        node -> node.getTagid(),
                        Collectors.mapping(
                                node -> node.getCategoryid(),
                                Collectors.toList()
                        )
                ));
        // 3. 扁平化提取所有 category ID
        Set<String> categoryIds = new HashSet<>();
        for (List<String> list : tagCategoryMap.values()) {
            categoryIds.addAll(list);
        }
        // 4. 查询分类实体
        Map<String, SkcTagCategory> categories = new HashMap<>();
        if (!categoryIds.isEmpty()) {
            List<SkcTagCategory> categoryList = skcTagCategoryDao.find(
                    DBRuleList.getInstance()
                            .add(new WhereInRule("ID", categoryIds))
                            .toList()
            );
            for (SkcTagCategory cat : categoryList) {
                categories.put(cat.getId(), cat);
            }
        }
        // 5. 组装最终结果
        Map<String, WebTagDto> dtoMap = new HashMap<>();
        for (SkcTag tag : tags) {
            WebTagDto tdto = FarmBeanUtils.copyProperties(tag, new WebTagDto());
            // 安全获取该 tag 对应的分类 ID 列表（可能为空）
            List<String> categoryIdList = tagCategoryMap.get(tag.getId());
            if (categoryIdList == null) {
                categoryIdList = new ArrayList<>();
            }
            // 转换为 SkcTagCategoryDto 列表，跳过不存在的分类
            List<SkcTagCategoryDto> categoryDtos = new ArrayList<>();
            for (String catId : categoryIdList) {
                SkcTagCategory cat = categories.get(catId);
                if (cat != null) {
                    SkcTagCategoryDto dto = FarmBeanUtils.copyProperties(cat, new SkcTagCategoryDto());
                    categoryDtos.add(dto);
                }
                // 如果 cat == null，说明数据不一致，选择忽略（或记录日志）
            }
            tdto.setCategorys(categoryDtos);
            dtoMap.put(tdto.getTagkey(), tdto);
        }
        return dtoMap;
    }

    @Override
    public Map<String, List<SkcTagCategoryDto>> getCategorysByTagIds(Set<String> tagIds) {
        Map<String, List<SkcTagCategoryDto>> result = new HashMap<>();
        if (tagIds == null || tagIds.isEmpty()) {
            return result;
        }
        // 1. 批量查询标签-类别关联
        List<SkcTagCategoryRel> relations = skcTagCategoryRelDao.find(
                DBRuleList.getInstance().add(new WhereInRule("TAGID", tagIds)).toList());
        // 2. 批量查询类别实体
        Set<String> categoryIds = relations.stream().map(SkcTagCategoryRel::getCategoryid).collect(Collectors.toSet());
        Map<String, SkcTagCategory> categoryMap = new HashMap<>();
        if (!categoryIds.isEmpty()) {
            for (SkcTagCategory cat : skcTagCategoryDao.find(
                    DBRuleList.getInstance().add(new WhereInRule("ID", categoryIds)).toList())) {
                categoryMap.put(cat.getId(), cat);
            }
        }
        // 3. 按标签组装类别列表（关联的类别已不存在时跳过）
        for (SkcTagCategoryRel relation : relations) {
            SkcTagCategory cat = categoryMap.get(relation.getCategoryid());
            if (cat != null) {
                result.computeIfAbsent(relation.getTagid(), key -> new ArrayList<>())
                        .add(FarmBeanUtils.copyProperties(cat, new SkcTagCategoryDto()));
            }
        }
        return result;
    }

    @Override
    public List<WebTagDto> getWebTagsByIds(Set<String> tagIds) {
        List<WebTagDto> syslist = new ArrayList<>();
        for (String tagId : tagIds) {
            if (StringUtils.isNotBlank(tagId.trim())) {
                SkcTag tag = getSkcTagById(tagId);
                if (tag != null) {
                    WebTagDto dto = new WebTagDto();
                    dto.setType("2");
                    dto.setName(tag.getName());
                    dto.setTagkey(tag.getTagkey());
                    syslist.add(dto);
                }
            }
        }
        return syslist;
    }

    @Override
    public List<SkcTagDto> getTagByCategorys(List<String> categoryIds) {
        List<SkcTagCategoryRel> tcs = skcTagCategoryRelDao.find(DBRuleList.getInstance().add(new WhereInRule("CATEGORYID", new HashSet<>(categoryIds))).toList());
        List<SkcTag> tags = skcTagDao.find(DBRuleList.getInstance().add(new WhereInRule("ID", tcs.stream().map(SkcTagCategoryRel::getTagid).collect(Collectors.toSet()))).toList());
        return tags.stream().map(node -> FarmBeanUtils.copyProperties(node, new SkcTagDto())).collect(Collectors.toList());
    }

    @Override
    public FarmTagLevelEnum resolveTagLevel(String tagId, boolean isByCache) {
        if (StringUtils.isBlank(tagId)) {
            return null;
        }
        if (isByCache && FarmCaches.getInstance().isCacheData(tagId, FarmCacheKeys.TAG_LEVEL)) {
            String cached = FarmCaches.getInstance().getCacheData(tagId, FarmCacheKeys.TAG_LEVEL);
            // 空串代表"已算过且不入图"，避免缓存穿透
            return FarmTagLevelEnum.parse(cached);
        }
        FarmTagLevelEnum level = computeTagLevel(tagId);
        FarmCaches.getInstance().putCacheData(tagId, level == null ? "" : level.name(), FarmCacheKeys.TAG_LEVEL);
        return level;
    }

    /**
     * 计算标签分型：取标签所有关联类别中已分级者的最高优先级分型
     */
    private FarmTagLevelEnum computeTagLevel(String tagId) {
        // 1. 标签关联的类别id
        List<SkcTagCategoryRel> relations = skcTagCategoryRelDao.find(
                DBRuleList.getInstance().add(new DBRule("TAGID", tagId, "=")).toList());
        if (relations.isEmpty()) {
            return null;
        }
        Set<String> categoryIds = relations.stream()
                .map(SkcTagCategoryRel::getCategoryid)
                .collect(Collectors.toSet());
        // 2. 查类别，取已分级者的最高优先级分型
        List<SkcTagCategory> categories = skcTagCategoryDao.find(
                DBRuleList.getInstance().add(new WhereInRule("ID", categoryIds)).toList());
        FarmTagLevelEnum best = null;
        for (SkcTagCategory category : categories) {
            FarmTagLevelEnum level = FarmTagLevelEnum.parse(category.getTaglevel());
            if (level != null && (best == null || level.getPriority() < best.getPriority())) {
                best = level;
            }
        }
        return best;
    }

    @Transactional
    @Override
    public List<SkcTag> batchCreateTags(List<String> names, String categoryId) {
        List<SkcTag> result = new ArrayList<>();
        if (names == null || names.isEmpty()) {
            return result;
        }
        // 与后台 /more 批量创建保持一致的名称长度上限
        int maxSize = 20;
        int sort = 1;
        for (String raw : names) {
            if (StringUtils.isBlank(raw)) {
                continue;
            }
            String name = raw.trim();
            if (name.length() > maxSize) {
                throw new RuntimeException("批量创建标签时，名称不超过" + maxSize + "个字符");
            }
            SkcTag tag = findOrCreateTag(name, StringUtils.isNotBlank(categoryId) ? List.of(categoryId) : null);
            result.add(tag);
        }
        return result;
    }

    @Transactional
    @Override
    public SkcTag findOrCreateTag(String name, List<String> categoryIds) {
        if (StringUtils.isBlank(name)) {
            throw new RuntimeException("标签名称不能为空");
        }
        name = name.trim();
        if (name.length() > 20) {
            throw new RuntimeException("标签名称不超过20个字符");
        }
        // 去重/过滤空白类别
        Set<String> validCatIds = categoryIds == null ? Set.of()
                : categoryIds.stream().filter(StringUtils::isNotBlank).map(String::trim).collect(Collectors.toSet());

        SkcTag tag = null;
        if (!validCatIds.isEmpty()) {
            // 指定了类别：在任一类别下已存在同名标签即复用（命中后补绑其余类别）
            for (String cid : validCatIds) {
                for (SkcTag t : getCategoryTags(cid)) {
                    if (t != null && name.equals(t.getName())) {
                        tag = t;
                        break;
                    }
                }
                if (tag != null) {
                    break;
                }
            }
        } else {
            // 未指定类别：按名称全局判重
            tag = getTagsByName(name);
        }

        if (tag == null) {
            tag = new SkcTag();
            tag.setName(name);
            tag.setTagkey(FarmStringUtils.convertToPinyin(name));
            tag.setState("1");
            tag = insertSkcTagEntity(tag);
        }
        // 补绑尚不存在的类别归属（bind 内部先删后插、天然幂等）
        for (String cid : validCatIds) {
            skcTagCategoryRelServiceImpl.bind(tag.getId(), cid);
        }
        return tag;
    }

    @Override
    public int countKnowTagRefs(String tagKey) {
        return skcKnowTagDao.countData(
                DBRuleList.getInstance().add(new DBRule("TAGKEY", tagKey, "=")).toList());
    }
}
