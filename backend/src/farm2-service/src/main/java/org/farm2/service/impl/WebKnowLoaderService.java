package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.lucene.search.Sort;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.service.domain.SortKnow;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcKnowTagServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * 构造知识查询缓存服务
 */
@Component
@Slf4j
public class WebKnowLoaderService {
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcKnowTagServiceInter skcKnowTagServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;

    @Transactional
    public List<SortKnow> getTagKnows(SkcTag tag) {
        Set<String> myKnowIds = skcPermissionServiceImpl.getUserReadKnowids(FarmUserContextLoader.getCurrentUserKey(), true);
        List<String> knowIds = skcKnowTagServiceImpl.getSkcKnowTags(DataQuery.getInstance()
                .addRule(new DBRule("TAGKEY", tag.getTagkey(), "="))
                .addSort(new DBSort("tagtypesort", DBSort.SORT_TYPE.DESC))
                .setPageSize(500)).stream().filter(node -> myKnowIds.contains(node.getKnowid())).map(node -> node.getKnowid()).distinct().toList();
        List<SortKnow> knows = getKnows(knowIds);
        return knows;
    }

    @Transactional
    public SortKnow getKnow(String knowid) {
        List<SortKnow> knows = getKnows(List.of(knowid));
        if (knows.size() > 0) {
            return knows.get(0);
        } else {
            return null;
        }
    }

    @Transactional
    public List<SortKnow> getKnows(List<String> knowids) {
        List<SortKnow> knows = new ArrayList<>();
        List<String> needLoadKnowids = new ArrayList<>();
        //从缓存获得
        for (String knowid : knowids) {
            if (FarmCaches.getInstance().isCacheData(knowid, FarmCacheKeys.SORT_KNOW)) {
                //已经缓存的知识直接取出
                SortKnow sknow = FarmCaches.getInstance().getCacheData(knowid, FarmCacheKeys.SORT_KNOW);
                if (sknow != null) {
                    knows.add(sknow);
                }
            } else {
                //没有缓存的知识准备缓存
                needLoadKnowids.add(knowid);
            }
        }
        //从数据库加载
        for (List<String> subIds : FarmStringUtils.splitList(needLoadKnowids, 100)) {
            List<SkcKnow> subKnows = skcKnowServiceImpl.getSkcKnowByIds(subIds);
            for (SkcKnow node : subKnows) {
                if (!node.getState().equals("1")) {
                    continue;
                }
                SortKnow sknow = new SortKnow(node.getId(), node.getTitle(), node.getEtime());
                FarmCaches.getInstance().putCacheData(node.getId(), sknow, FarmCacheKeys.SORT_KNOW);
                knows.add(sknow);
            }
        }
        return knows;
    }

    // 获得最新知识ID列表
    public List<String> getNewKnowids(int num, boolean isByCache) {
        // 防御：非正数直接返回空列表
        if (num <= 0) {
            return Collections.emptyList();
        }

        FarmCachesCreator creator = new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                List<String> result = skcKnowServiceImpl.getNewKnowids(num);
                // 确保不缓存 null，避免后续 NPE
                return result != null ? result : Collections.emptyList();
            }
        };

        String cacheKey = String.valueOf(num); // 比 "" + num 更规范

        if (isByCache) {
            Object cached = FarmCaches.getInstance().getCacheData(cacheKey, FarmCacheKeys.KNOW_NEW_IDS, creator);
            // 安全类型转换
            if (cached instanceof List) {
                @SuppressWarnings("unchecked")
                List<String> list = (List<String>) cached;
                return list;
            }
            return Collections.emptyList();
        } else {
            Object result = creator.handle(FarmCaches.getNoneKey());
            if (result instanceof List) {
                @SuppressWarnings("unchecked")
                List<String> list = (List<String>) result;
                return list;
            }
            return Collections.emptyList();
        }
    }
}
