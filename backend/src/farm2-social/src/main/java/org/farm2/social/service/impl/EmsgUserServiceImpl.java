package org.farm2.social.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.social.dao.EmsgUserDao;
import org.farm2.social.domain.EmsgUser;
import org.farm2.social.service.EmsgUserServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**
 * 事件消息接收人
 *
 * @author cbtg自动生成  2026-5-12 21:37:28
 */
@Service
@Slf4j
public class EmsgUserServiceImpl implements EmsgUserServiceInter {


    @Autowired
    private EmsgUserDao emsgUserDao;

    @Transactional
    @Override
    public EmsgUser insertEmsgUserEntity(EmsgUser emsgUser) {
        // 检查是否存在相同的 RECEIVERTYPE, RECEIVERKEY, EMSGEVENTID 组合
        if (isDuplicateEmsgUser(emsgUser)) {
            throw new FarmAppException("重复的消息接收者");
        }

        FarmDbFields.initInsertBean(emsgUser, FarmUserContextLoader.getCurrentUser());
        emsgUserDao.insert(emsgUser);
        return emsgUser;
    }

    @Transactional
    @Override
    public EmsgUser editEmsgUserEntity(EmsgUser emsgUser) {
        EmsgUser saveEmsgUser = getEmsgUserById(emsgUser.getId());
        FarmExceptionUtils.throwNullEx(saveEmsgUser, I18n.msg("事件消息接收人不存在:?", emsgUser.getId()));
        saveEmsgUser.setId(emsgUser.getId());
        saveEmsgUser.setReceivertype(emsgUser.getReceivertype());
        saveEmsgUser.setReceiverkey(emsgUser.getReceiverkey());
        saveEmsgUser.setEmsgeventid(emsgUser.getEmsgeventid());
        // 是否跳过操作人：1-跳过，0-不跳（默认，v0.9.0 起）
        saveEmsgUser.setSkipself(emsgUser.getSkipself());
        saveEmsgUser.setCtime(emsgUser.getCtime());
        saveEmsgUser.setCuserkey(emsgUser.getCuserkey());

        FarmDbFields.initUpdateBean(saveEmsgUser, FarmUserContextLoader.getCurrentUser());
        emsgUserDao.update(saveEmsgUser);
        return saveEmsgUser;
    }

    @Transactional
    @Override
    public EmsgUser getEmsgUserById(String id) {
        return emsgUserDao.findById(id);
    }

    @Override
    public List<EmsgUser> getEmsgUsers(DataQuery query) {
        return emsgUserDao.queryData(query.setCount(false)).getData(EmsgUser.class);
    }

    @Transactional
    @Override
    public DataResult searchEmsgUser(DataQuery query) {
        DataResult result = emsgUserDao.queryData(query);
        return result;
    }

    @Override
    public int getEmsgUserNum(DataQuery query) {
        return emsgUserDao.countData(query);
    }

    @Transactional
    @Override
    public void delEmsgUser(String id) {
        emsgUserDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return emsgUserDao.countData(query);
    }

    /**
     * 检查是否存在相同的 RECEIVERTYPE, RECEIVERKEY, EMSGEVENTID 组合
     *
     * @param emsgUser 要检查的事件消息接收人
     * @return true-存在重复，false-不存在重复
     */
    private boolean isDuplicateEmsgUser(EmsgUser emsgUser) {
        if (StringUtils.isBlank(emsgUser.getReceiverkey())) {
            List<EmsgUser> existingUsers = emsgUserDao.find(
                    DBRuleList.getInstance()
                            .add(new DBRule("RECEIVERTYPE", emsgUser.getReceivertype(), "="))
                            .add(new DBRule("EMSGEVENTID", emsgUser.getEmsgeventid(), "="))
                            .toList()
            );
            return !existingUsers.isEmpty();
        } else {
            List<EmsgUser> existingUsers = emsgUserDao.find(
                    DBRuleList.getInstance()
                            .add(new DBRule("RECEIVERTYPE", emsgUser.getReceivertype(), "="))
                            .add(new DBRule("RECEIVERKEY", emsgUser.getReceiverkey(), "="))
                            .add(new DBRule("EMSGEVENTID", emsgUser.getEmsgeventid(), "="))
                            .toList()
            );
            return !existingUsers.isEmpty();
        }
    }
}
