package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.skc.dao.SkcTagCategoryDao;
import org.farm2.skc.dao.SkcTagCategoryRelDao;
import org.farm2.skc.dao.SkcTagDao;
import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.service.*;
import org.farm2.tools.base.FarmCollectionUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/**
 * 标签类别
 *
 * @author cbtg自动生成  2025-9-4 19:15:40
 */
@Service
@Slf4j
public class SkcKnowPermissionServiceImpl implements SkcKnowPermissionServiceInter {
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private SkcKnowTypeServiceInter skcKnowTypeServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;

    @Transactional
    @Override
    public boolean getWriteAble(String userKey, String knowId) {
        if (StringUtils.isBlank(userKey) || StringUtils.isBlank(knowId)) {
            return false;
        }
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowId, true);
        if (know == null) {
            return false;
        }
        LocalUser user = localUserServiceImpl.getLocalUserByLoginName(userKey, true);
        if (user == null) {
            return false;
        }
        if (user.getType().equals("3")) {
            return true;
        }

        Set<String> writeTypes = skcPermissionServiceImpl.getUserWriteTypeids(userKey, true);
        List<String> knowTypes = skcKnowTypeServiceImpl.getKnowTypeIds(knowId);
        if (knowTypes.isEmpty()) {
            if (userKey.equals(know.getCuserkey())) {
                return true;
            }
        }
        Set<String> intersections = FarmCollectionUtils.getIntersection(writeTypes, knowTypes);
        return !intersections.isEmpty();
    }
}
