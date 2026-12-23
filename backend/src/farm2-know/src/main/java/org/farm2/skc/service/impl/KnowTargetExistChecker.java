package org.farm2.skc.service.impl;

import org.farm2.skc.dao.SkcKnowDao;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.social.service.SocialTargetExistChecker;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 知识（F2EObjectT.KNOW）目标存在性校验器。
 *
 * <p>供社交后台（书签管理）判断书签绑定的知识是否已被删除。只要 SKC_KNOW 中存在该
 * ID 的记录即视为存在（不区分开放/禁用/待审核/归档），仅被物理删除的知识才判失效。</p>
 *
 * <p>本类放在 farm2-skc-know，使 farm2-social 不反向依赖知识模块。</p>
 */
@Component
public class KnowTargetExistChecker implements SocialTargetExistChecker {

    @Autowired
    private SkcKnowDao skcKnowDao;

    @Override
    public String supportAppModel() {
        return "KNOW";
    }

    @Override
    public Set<String> findExistingIds(Collection<String> appIds) {
        if (appIds == null || appIds.isEmpty()) {
            return new HashSet<>();
        }
        Set<String> ids = appIds.stream()
                .filter(s -> s != null && !s.isBlank())
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return new HashSet<>();
        }
        List<SkcKnow> knows = skcKnowDao.find(
                DBRuleList.getInstance().add(new WhereInRule("ID", ids)).toList());
        return knows.stream()
                .map(SkcKnow::getId)
                .collect(Collectors.toSet());
    }
}
