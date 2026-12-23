package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.service.domain.SortKnow;
import org.farm2.service.dto.KnowTypeDto;
import org.farm2.service.dto.TagTreeNodeDto;
import org.farm2.skc.domain.SkcKnowTag;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.domain.SkcTagType;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcKnowTagServiceInter;
import org.farm2.skc.service.SkcTagTypeServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 处理与标签相关的服务
 */
@Component
@Slf4j
public class WebKnowTagService {
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private SkcTagTypeServiceInter skcTagTypeServiceImpl;
    @Autowired
    private SkcKnowTagServiceInter skcKnowTagServiceImpl;
    /**
     * 构造标签知识树
     *
     * @param tag
     * @param knows
     * @return
     */
    public List<TagTreeNodeDto> loadTreeKnows(SkcTag tag, List<SortKnow> knows) {
        List<TagTreeNodeDto> list = new ArrayList<>();
        Map<String, TagTreeNodeDto> dic = new HashMap<>();
        String ROOT_ID = "NONE";
        {
            //添加根节点
            TagTreeNodeDto ROOT = new TagTreeNodeDto(ROOT_ID, ROOT_ID, tag.getName(), 1, 1);
            list.add(ROOT);
            dic.put(ROOT.getId(), ROOT);
        }
        {
            //查询标签所有分类
            List<SkcTagType> types = skcTagTypeServiceImpl.getTypesByTagKey(tag.getTagkey());
            types.sort((n1, n2) -> n1.getTreecode().length() - n2.getTreecode().length());
            for (SkcTagType type : types) {
                TagTreeNodeDto parentNode = dic.get(type.getParentid());
                TagTreeNodeDto currentNode = new TagTreeNodeDto(type.getId(), type.getParentid(), type.getName(), type.getTreecode().length() / 32 + 1, type.getSortcode());
                dic.put(currentNode.getId(), currentNode);
                parentNode.getChildren().add(currentNode);
            }
        }
        //<知识id，知识标签信息>
        Map<String, TagTreeNodeDto> tagKnowDic = new HashMap<>();
        {
            //提取标签知识的排序和分类
            List<TagTreeNodeDto> tagknows = skcKnowTagServiceImpl.getSkcKnowTags(DataQuery.getInstance()
                    .addRule(new DBRule("TAGKEY", tag.getTagkey(), "="))
                    .addSort(new DBSort("tagtypesort", DBSort.SORT_TYPE.DESC))
                    .setPageSize(500)).stream().map(node -> new TagTreeNodeDto(node.getKnowid(), node.getTagtypeid(), "none", 9, node.getTagtypesort() == null ? 999 : node.getTagtypesort())).distinct().toList();
            //存到字典中后续组合时用
            for (TagTreeNodeDto node : tagknows) {
                tagKnowDic.put(node.getId(), node);
            }
        }
        for (SortKnow node : knows) {
            //挂载知识
            TagTreeNodeDto tagknow = tagKnowDic.get(node.getId());
            String parentId = ROOT_ID;
            if (tagknow != null && StringUtils.isNotBlank(tagknow.getParentId())) {
                parentId = tagknow.getParentId();
            }
            if (tagknow == null) {
                tagknow = new TagTreeNodeDto(node.getId(), ROOT_ID, node.getTitle(), 9, 999);
            } else {
                tagknow.setLabel(node.getTitle());
            }
            if (StringUtils.isBlank(tagknow.getParentId())) {
                tagknow.setParentId(parentId);
            }
            //挂载知识
            if (dic.containsKey(parentId)) {
                dic.get(parentId).getChildren().add(tagknow);
            } else {
                dic.get(ROOT_ID).getChildren().add(tagknow);
            }
        }
        //排序
        for (TagTreeNodeDto node : dic.values()) {
            node.getChildren().sort((n1, n2) -> n1.getSort() != n2.getSort() ? (n1.getSort() - n2.getSort()) : (n1.getLabel().compareTo(n2.getLabel())));
        }
        return list;
    }
}
