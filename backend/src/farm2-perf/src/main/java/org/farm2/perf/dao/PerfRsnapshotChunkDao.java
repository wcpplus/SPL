package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfRsnapshotChunk;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import java.util.Collection;
import java.util.List;

@Repository
public class PerfRsnapshotChunkDao extends SuperDao {
    @Autowired
    private PerfRsnapshotChunkMapper mapper;

    public void insert(PerfRsnapshotChunk entity) {
        insert(mapper, entity, "PERF_RSNAPSHOT_CHUNK", "ID");
    }

    public List<PerfRsnapshotChunk> listBySnapId(String snapId) {
        return mapper.listBySnapId(snapId);
    }

    public int deleteByOwner(String ownerKind, String ownerId) {
        return mapper.deleteByOwner(ownerKind, ownerId);
    }

    /** R3 块属主转移（取消/退回草稿留档），带旧属主谓词，返实际转移行数。 */
    public int reassignOwnerBySnapId(String snapId, String oldKind, String oldId,
                                     String newKind, String newId, String now) {
        return mapper.reassignOwnerBySnapId(snapId, oldKind, oldId, newKind, newId, now);
    }

    /** R3 草稿 GC：只删仍归本工单草稿的旧 SNAPID 块。 */
    public int deleteBySnapIdScoped(String snapId, String ownerKind, String ownerId) {
        return mapper.deleteBySnapIdScoped(snapId, ownerKind, ownerId);
    }

    /** R3 删除周期零残留断言：块表中实际存在的属主 ID 集合。 */
    public List<String> findOwnerIdsByKindsAndOwners(Collection<String> ownerKinds,
                                                     Collection<String> ownerIds) {
        return mapper.findOwnerIdsByKindsAndOwners(ownerKinds, ownerIds);
    }
}
