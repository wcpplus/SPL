package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.service.dto.KnowTypeDto;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 处理知识浏览时html中dom数据
 */
@Component
@Slf4j
public class WebKnowTypeService {
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;

    /**
     * 获得直接子分类，同时加载分类的知识量信息
     *
     * @param typeid
     * @param onlyContainKnowledge 是否只包含，含有知识的分类
     * @return
     */
    public List<KnowTypeDto> getSubtypeInfo(String typeid, boolean onlyContainKnowledge) {
        List<KnowTypeDto> typeInfos = new ArrayList<>();
        Set<String> userTypeIds = skcPermissionServiceImpl.getUserReadTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
        //后期可以考虑直接加载全部分类后在当前函数中处理
        if (StringUtils.isBlank(typeid)) {
            typeid = "NONE";
        }
        List<SkcType> types = skcTypeServiceImpl.getTypeByParentId(typeid, false);
        for (SkcType type : types) {
            KnowTypeDto kt = new KnowTypeDto();
            kt.setName(type.getName());
            kt.setSort(type.getSortcode());
            kt.setParentId(type.getParentid());
            kt.setTypeId(type.getId());
            // 本分类直接知识数（数据库口径，不含子分类），不受下方展示模式参数影响：供前端区分"索引未同步"与"知识在子分类"两种空态
            kt.setDirectKnowNum(type.getKnownum());
            if (FarmParameter.getInstance().getStringParameter("farm2.config.business.type.num").equals("1")) {
                kt.setKnowNum(skcTypeServiceImpl.getAllKnowNum(type.getId()));
                kt.setMoreKnow(false);
            } else {
                kt.setKnowNum(type.getKnownum());
                kt.setMoreKnow(skcTypeServiceImpl.getAllKnowNum(type.getId()) > type.getKnownum());
            }
            if ((!onlyContainKnowledge || kt.getKnowNum() > 0 || kt.isMoreKnow()) && !typeid.equals(kt.getTypeId())) {
                if (userTypeIds.contains(kt.getTypeId())) {
                    typeInfos.add(kt);
                }
            }
        }
        typeInfos.sort(new Comparator<KnowTypeDto>() {
            @Override
            public int compare(KnowTypeDto o1, KnowTypeDto o2) {
                return o1.getSort()-o2.getSort();
            }
        });
        return typeInfos;
    }

    /**
     * 获得分类所有上级路径上的分类列表
     *
     * @param typeId
     * @return
     */
    public List<KnowTypeDto> getTypePath(String typeId) {
        if (StringUtils.isBlank(typeId)) {
            typeId = "NONE";
        }
        List<KnowTypeDto> typeInfos = new ArrayList<>();
        SkcType rootType = skcTypeServiceImpl.getSkcTypeById(typeId);
        if (rootType != null) {
            List<String> pathids = FarmStringUtils.splitStringByLength(rootType.getTreecode(), 32);
            for (String id : pathids) {
                SkcType ctype = skcTypeServiceImpl.getSkcTypeById(id);
                KnowTypeDto kt = new KnowTypeDto();
                kt.setKnowNum(ctype.getKnownum());
                kt.setName(ctype.getName());
                kt.setParentId(ctype.getParentid());
                kt.setTypeId(ctype.getId());
                kt.setMoreKnow(skcTypeServiceImpl.getAllKnowNum(ctype.getId()) > ctype.getKnownum());
                typeInfos.add(kt);
            }
        }
        return typeInfos;
    }

    public List<WebTypeDto> getUserKnowViewTypes(String knowid, boolean b, Boolean cacheAble) {
        Set<String> userReadTypeids = skcPermissionServiceImpl.getUserReadTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
        List<WebTypeDto> types = skcTypeServiceImpl.getKnowViewTypes(knowid, true, cacheAble)
                .stream().filter(type -> userReadTypeids.contains(type.getId())).toList();
        return types;
    }
}
