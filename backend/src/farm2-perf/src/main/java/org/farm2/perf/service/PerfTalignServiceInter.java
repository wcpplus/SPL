package org.farm2.perf.service;

import org.farm2.perf.domain.PerfTalign;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

/**
 * 目标对齐关系
 *
 * @author farm2-perf
 */
public interface PerfTalignServiceInter {

    /** 新建对齐（横向协同自动写双向两行，同事务；重复双向预检） */
    public PerfTalign insertPerfTalignEntity(PerfTalign entity);

    /** 删除对齐（横向协同联动删反向行） */
    public void delPerfTalign(String id);

    public PerfTalign getPerfTalignById(String id);

    public DataResult searchPerfTalign(DataQuery query);

    public int getPerfTalignNum(DataQuery query);
}
