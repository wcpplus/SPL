package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfRsnapshotChunkDao;
import org.farm2.perf.dao.PerfRversionDao;
import org.farm2.perf.dao.PerfRversionItemDao;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * 物理删除周期时的 P5 结果域级联清理；强停不走这里。
 *
 * <p>R3d 刀2 起，清理后做 VERSION 属主快照块零残留断言（详设 §9.10 第 1 条）：
 * 本周期所有版本块按属主删净后，chunk 表不得再查到这些属主，否则整笔回滚。
 */
@Component
public class PerfResultVersionCleanupService {

    /** chunk 属主类型：结果版本（与 perf_appeal 的 APPEAL/LOG 属主并列） */
    private static final String OWNER_KIND_VERSION = "VERSION";

    private final PerfRversionDao versionDao;
    private final PerfRversionItemDao itemDao;
    private final PerfRsnapshotChunkDao chunkDao;

    public PerfResultVersionCleanupService(PerfRversionDao versionDao, PerfRversionItemDao itemDao,
                                           PerfRsnapshotChunkDao chunkDao) {
        this.versionDao = versionDao;
        this.itemDao = itemDao;
        this.chunkDao = chunkDao;
    }

    public void deleteAllByCycle(String cycleId) {
        List<String> versionIds = versionDao.listIdsByCycle(cycleId);
        for (String versionId : versionIds) {
            chunkDao.deleteByOwner(OWNER_KIND_VERSION, versionId);
        }
        itemDao.deleteByCycle(cycleId);
        versionDao.deleteByCycle(cycleId);
        if (!versionIds.isEmpty()) {
            List<String> leftover =
                    chunkDao.findOwnerIdsByKindsAndOwners(Set.of(OWNER_KIND_VERSION), versionIds);
            if (!leftover.isEmpty()) {
                throw new RuntimeException("删除周期失败：结果版本快照块残留，属主ID=" + leftover);
            }
        }
    }
}
