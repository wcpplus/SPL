package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfRsnapshotChunk;
import java.util.Collection;
import java.util.List;

@Mapper
public interface PerfRsnapshotChunkMapper extends SuperMapper<PerfRsnapshotChunk> {
    @Select("SELECT * FROM PERF_RSNAPSHOT_CHUNK WHERE SNAPID=#{snapId} AND STATE='1' ORDER BY CHUNKNO")
    List<PerfRsnapshotChunk> listBySnapId(@Param("snapId") String snapId);

    @Delete("DELETE FROM PERF_RSNAPSHOT_CHUNK WHERE OWNERKIND=#{ownerKind} AND OWNERID=#{ownerId}")
    int deleteByOwner(@Param("ownerKind") String ownerKind, @Param("ownerId") String ownerId);

    /**
     * R3 块属主转移（M3）：取消/退回时把草稿块从工单项（APPEAL+appealId）转给日志项
     * （LOG+logId）留档。WHERE 带旧属主谓词防误转——块已被 GC 或已转移时返 0，调用方可辨。
     */
    @Update("UPDATE PERF_RSNAPSHOT_CHUNK SET OWNERKIND=#{newKind}, OWNERID=#{newId}, ETIME=#{now} "
            + "WHERE SNAPID=#{snapId} AND STATE='1' AND OWNERKIND=#{oldKind} AND OWNERID=#{oldId}")
    int reassignOwnerBySnapId(@Param("snapId") String snapId,
                              @Param("oldKind") String oldKind, @Param("oldId") String oldId,
                              @Param("newKind") String newKind, @Param("newId") String newId,
                              @Param("now") String now);

    /**
     * R3 草稿 GC（M3）：只删仍归本工单草稿（OWNERKIND+OWNERID 双谓词）的旧 SNAPID 块，
     * 已转移给日志留档的块不受影响。保存时序钉死：插新块→草稿更新成功→按旧 SNAPID 作用域删除。
     */
    @Delete("DELETE FROM PERF_RSNAPSHOT_CHUNK WHERE SNAPID=#{snapId} "
            + "AND OWNERKIND=#{ownerKind} AND OWNERID=#{ownerId}")
    int deleteBySnapIdScoped(@Param("snapId") String snapId,
                             @Param("ownerKind") String ownerKind, @Param("ownerId") String ownerId);

    /**
     * R3 删除周期零残留断言（M3）：给定属主类型（APPEAL/LOG）与本周期申诉 ID 集合，
     * 返块表中实际存在的属主 ID；空集合由服务层短路，禁止拼非法 IN ()。
     */
    @Select("<script>SELECT DISTINCT OWNERID FROM PERF_RSNAPSHOT_CHUNK WHERE STATE='1' "
            + "AND OWNERKIND IN <foreach collection='ownerKinds' item='k' open='(' separator=',' close=')'>#{k}</foreach> "
            + "AND OWNERID IN <foreach collection='ownerIds' item='o' open='(' separator=',' close=')'>#{o}</foreach>"
            + "</script>")
    List<String> findOwnerIdsByKindsAndOwners(@Param("ownerKinds") Collection<String> ownerKinds,
                                              @Param("ownerIds") Collection<String> ownerIds);
}
