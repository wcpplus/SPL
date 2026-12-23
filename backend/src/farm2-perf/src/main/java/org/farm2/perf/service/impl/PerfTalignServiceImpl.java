package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfTalignDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.domain.PerfTalign;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.service.PerfTalignServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 目标对齐关系
 * <p>
 * 核心规则（P1-详设 §3.3）：SRCID≠DSTID；两目标均须存在且启用；
 * 重复建双向预检（不裸撞 uk）；横向协同自动写双向两行、删除联动删反向行；
 * 同一对目标允许纵向+横向并存（R13）。
 *
 * @author farm2-perf
 */
@Service
@Slf4j
public class PerfTalignServiceImpl implements PerfTalignServiceInter {

    @Autowired
    private PerfTalignDao perfTalignDao;
    @Autowired
    private PerfTargetDao perfTargetDao;

    @Transactional
    @Override
    public PerfTalign insertPerfTalignEntity(PerfTalign entity) {
        if (entity.getSrcid().equals(entity.getDstid())) {
            throw new RuntimeException("目标不能与自己建立对齐关系");
        }
        if (!"1".equals(entity.getAligntype()) && !"2".equals(entity.getAligntype())) {
            throw new RuntimeException("非法的对齐类型(须为1纵向承接/2横向协同):" + entity.getAligntype());
        }
        //两目标均须存在且启用
        checkTargetAlive(entity.getSrcid());
        checkTargetAlive(entity.getDstid());
        //重复建双向预检（纵向/横向均不允许同向或反向重复；纵横并存允许——R13）
        if (perfTalignDao.findByPair(entity.getSrcid(), entity.getDstid(), entity.getAligntype()) != null
                || perfTalignDao.findByPair(entity.getDstid(), entity.getSrcid(), entity.getAligntype()) != null) {
            throw new RuntimeException(
                    "两目标间已存在该类型的对齐关系（" + ("1".equals(entity.getAligntype()) ? "纵向承接" : "横向协同") + "）");
        }
        // 审计字段自动填充，禁止手工赋值
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        perfTalignDao.insert(entity);
        if ("2".equals(entity.getAligntype())) {
            //横向协同=联合署名：自动写反向行（同事务）
            PerfTalign reverse = new PerfTalign();
            reverse.setSrcid(entity.getDstid());
            reverse.setDstid(entity.getSrcid());
            reverse.setAligntype("2");
            FarmDbFields.initInsertBean(reverse, FarmUserContextLoader.getCurrentUser());
            perfTalignDao.insert(reverse);
        }
        return entity;
    }

    @Transactional
    @Override
    public void delPerfTalign(String id) {
        PerfTalign row = getPerfTalignById(id);
        FarmExceptionUtils.throwNullEx(row, I18n.msg("对齐关系不存在:?", id));
        //横向协同：联动删反向行（双向两行同生共灭）
        if ("2".equals(row.getAligntype())) {
            PerfTalign reverse = perfTalignDao.findByPair(row.getDstid(), row.getSrcid(), "2");
            if (reverse != null) {
                perfTalignDao.deleteById(reverse.getId());
            }
        }
        perfTalignDao.deleteById(id);
    }

    @Override
    public PerfTalign getPerfTalignById(String id) {
        return perfTalignDao.findById(id);
    }

    @Override
    public DataResult searchPerfTalign(DataQuery query) {
        return perfTalignDao.queryData(query);
    }

    @Override
    public int getPerfTalignNum(DataQuery query) {
        return perfTalignDao.countData(query);
    }

    /** 目标存在且启用校验 */
    private void checkTargetAlive(String targetId) {
        PerfTarget target = perfTargetDao.findById(targetId);
        FarmExceptionUtils.throwNullEx(target, I18n.msg("目标不存在:?", targetId));
        if (!"1".equals(target.getState())) {
            throw new RuntimeException("目标「" + target.getName() + "」已禁用，不能建立对齐关系");
        }
    }
}
