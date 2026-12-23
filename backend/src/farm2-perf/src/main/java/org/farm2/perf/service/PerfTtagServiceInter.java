package org.farm2.perf.service;

import org.farm2.perf.domain.PerfTtag;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 目标标签
 *
 * @author farm2-perf
 */
public interface PerfTtagServiceInter {

    public PerfTtag insertPerfTtagEntity(PerfTtag entity);

    public PerfTtag editPerfTtagEntity(PerfTtag entity);

    public void delPerfTtag(String id);

    public PerfTtag getPerfTtagById(String id);

    public List<PerfTtag> getPerfTtags(DataQuery query);

    public DataResult searchPerfTtag(DataQuery query);

    public int getPerfTtagNum(DataQuery query);

    public int getNum(DataQuery query);

    /** 按传入 ids 顺序重排位次（1 起连续；未传入的行保持相对顺序排在其后） */
    public void sortPerfTtags(List<String> ids);
}
