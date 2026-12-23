package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.service.domain.SortFields;
import org.farm2.service.dto.SearchTypeKnowDto;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;

/**
 * 知识查询
 */
@Component
@Slf4j
public class WebKnowSearchService {

    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private WebKnowDomService webKnowDomService;

    /**
     * 查询分类知识
     *
     * @param query
     * @return
     */
    public DataResult searchTypeKnows(SearchTypeKnowDto query) {
        if (query.getPagesize() > 50) {
            query.setPagesize(50);
        }
        if (query.getPage() == 0) {
            query.setPage(1);
        }
        SkcType type = skcTypeServiceImpl.getSkcTypeById(query.getTypeid());
        Set<String> knowids = new HashSet<>();
        //加载分类的所有知识（仅当前分类，不含子分类）
        Set<String> typeknowIds = getTypeKnowIds(type.getId());
        knowids.addAll(typeknowIds);
        // knownum 记录分类知识总数，必须在标签过滤之前校正，否则会被过滤后的数量污染
        if (type.getKnownum() != knowids.size()) {
            type.setKnownum(knowids.size());
            skcTypeServiceImpl.editSkcTypeEntity(type);
        }
        //标签过滤：分类知识集合 ∩ 挂有该标签的知识集合。交集作用于分类下全部知识而非当前页，
        //因此过滤效果跨分页；getKnowIdsByTagKey 不做状态过滤，与已含 STATE='1' 的分类集合交集后自然收敛
        if (StringUtils.isNotBlank(query.getTagkey())) {
            knowids.retainAll(skcKnowServiceImpl.getKnowIdsByTagKey(query.getTagkey()));
        }
        return buildPageResult(knowids, query);
    }

    /**
     * 查询分类及其全部子分类（整棵子树）下的知识：合并去重后按统一口径排序分页，
     * 取到的是整棵子树真正最新的 N 条，而非各子分类分别取数拼凑。
     * 分类读权限由调用方（Controller）校验：父分类可读不代表子分类均可读，
     * readableTypeIds 为用户全部可读分类集合，无权限的后代分类不参与聚合。
     *
     * @param query            typeid=根分类；sortModel/page/pagesize 口径同 searchTypeKnows
     * @param readableTypeIds 当前用户有阅读权限的全部分类 id
     */
    public DataResult searchTreeTypeKnows(SearchTypeKnowDto query, Set<String> readableTypeIds) {
        if (query.getPagesize() > 50) {
            query.setPagesize(50);
        }
        if (query.getPage() == 0) {
            query.setPage(1);
        }
        Set<String> knowids = new HashSet<>(getTypeKnowIds(query.getTypeid()));
        //全部后代分类（TREECODE like 物化路径，一次取整棵子树），逐个按阅读权限过滤后聚合
        List<SkcType> subTypes = skcTypeServiceImpl.getSubTypes(query.getTypeid());
        for (SkcType subType : subTypes) {
            if (readableTypeIds.contains(subType.getId())) {
                knowids.addAll(getTypeKnowIds(subType.getId()));
            }
        }
        if (StringUtils.isNotBlank(query.getTagkey())) {
            knowids.retainAll(skcKnowServiceImpl.getKnowIdsByTagKey(query.getTagkey()));
        }
        return buildPageResult(knowids, query);
    }

    /**
     * 知识 id 集合 → 按 ETIME 倒序（或标题升序）排序 → 分页 → 组装行数据。
     * searchTypeKnows（仅当前分类）与 searchTreeTypeKnows（整棵子树）共用。
     */
    private DataResult buildPageResult(Set<String> knowids, SearchTypeKnowDto query) {
        //排序
        List<SortFields> sortKnow = getSortFields(knowids).stream().sorted(new Comparator<SortFields>() {
            @Override
            public int compare(SortFields o1, SortFields o2) {
                if (query.getSortModel() != null && query.getSortModel().equals("ETIME")) {
                    return o2.getEtime().compareTo(o1.getEtime());
                }
                return o1.getTitle().compareTo(o2.getTitle());
            }
        }).toList();
        //分页
        int pagesize = query.getPagesize();
        int page = query.getPage();
        DataResult result = new DataResult(new ArrayList<>(), page, pagesize, sortKnow.size());
        int startNum = result.getStartNum();
        int endNum = result.getEndNum();
        result.setData(sortKnow.subList(startNum, endNum).stream().map(new Function<SortFields, Map<String, Object>>() {
            @Override
            public Map<String, Object> apply(SortFields sortFields) {
                return getKnowData(sortFields.getId());
            }
        }).toList());
        return result;
    }


    /**
     * 加载分类下的知识id
     *
     * @param typeid
     * @return
     */
    private Set<String> getTypeKnowIds(String typeid) {
        Set<String> knowIds = new HashSet<>(skcTypeServiceImpl.getTypeKnowIds(typeid));
        return knowIds;
    }

    private Map<String, Object> getKnowData(String knowid) {
        Map<String, Object> map = new HashMap<>();
        SkcKnow know = FarmCaches.getInstance().getCacheData(knowid, FarmCacheKeys.KNOW, key -> skcKnowServiceImpl.getSkcKnowById(key));
        map.put(DocumentTitleEnum.title.name(), know.getTitle());
        if (StringUtils.isNotBlank(know.getDocdescribe())) {
            map.put(DocumentTitleEnum.text.name(), Farm2HtmlUtils.getTextByHtml(know.getDocdescribe(), 128, false));
        } else {
            map.put(DocumentTitleEnum.text.name(), Farm2HtmlUtils.getTextByHtml(skcKnowServiceImpl.getKnowText(know, true), 128, false));
        }
        map.put(DocumentTitleEnum.etime.name(), know.getEtime());
        map.put(DocumentTitleEnum.knowId.name(), know.getId());
        map.put(DocumentTitleEnum.userName.name(), know.getAuthor());
        map.put(DocumentTitleEnum.model.name(), IndexModelEnum.KNOW_DOC.name());
        map = webKnowDomService.loadViewImg(map);
        map.put(DocumentTitleEnum.tags.name(), skcKnowServiceImpl.getKnowTagDtos(know, true));
        return map;
    }


    /**
     * 加载知识排序字段
     *
     * @param knowids
     * @return
     */
    private List<SortFields> getSortFields(Set<String> knowids) {
        List<SortFields> sorts = new ArrayList<>();
        for (String knowId : knowids) {
            // FarmCaches.getInstance().getCacheData(knowId, FarmCacheKeys.ONLINE_USER)
            SkcKnow know = FarmCaches.getInstance().getCacheData(knowId, FarmCacheKeys.KNOW, key -> skcKnowServiceImpl.getSkcKnowById(key));
            SortFields sort = new SortFields();
            sort.setEtime(know.getEtime());
            sort.setTitle(know.getTitle());
            sort.setId(know.getId());
            sorts.add(sort);
        }
        return sorts;
    }


}
