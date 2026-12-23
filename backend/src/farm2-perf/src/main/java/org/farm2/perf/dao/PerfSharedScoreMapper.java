package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfSharedScore;

import java.util.List;

/**
 * 共评组当前值（F7 共评组，perf_shared_score）。
 *
 * <p>S1 定义层落地接口骨架；S2 增正式侧 Provider 只读查询；
 * S3 增共同锁锁读、冻结守卫条件更新、动态行删除等写语句。
 * 所有写旁路共享 §4.3 共同锁，冻结冲突靠条件更新行数显式暴露，不用静默 IF 覆盖吞错。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfSharedScoreMapper extends SuperMapper<PerfSharedScore> {

    /**
     * S2 正式侧 Provider 取共填当前值：该考核表全部共评行（每 4 型组×指标×动态行一条）。
     * 固定排序保证动态行塌缩输入确定：组→指标→动态行→创建序。
     */
    @Select("SELECT * FROM PERF_SHARED_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "ORDER BY GROUPID, INDKEY, DYNID, CTIME, ID")
    List<PerfSharedScore> listBySheet(@Param("sheetId") String sheetId);

    /** F7-S4 进度看板：周期内全部共评行（固定序，服务层内存按 组/考核表/指标 聚合） */
    @Select("SELECT * FROM PERF_SHARED_SCORE WHERE STATE = '1' AND CYCLEID = #{cycleId} "
            + "ORDER BY GROUPID, SHEETID, INDKEY, DYNID, CTIME, ID")
    List<PerfSharedScore> listByCycle(@Param("cycleId") String cycleId);

    /**
     * S3 共同锁：按业务键锁单行（事务内 FOR UPDATE，必须在 @Transactional 中调用）。
     * 行不存在返 null，由调用方在锁内决定 INSERT。
     */
    @Select("SELECT * FROM PERF_SHARED_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND GROUPID = #{groupId} AND INDKEY = #{indkey} AND DYNID = #{dynId} FOR UPDATE")
    PerfSharedScore lockByBiz(@Param("sheetId") String sheetId, @Param("groupId") String groupId,
                              @Param("indkey") String indkey, @Param("dynId") String dynId);

    /**
     * S3 共同锁：锁本考核表全部共评行（保存/关窗/强停按集合锁时用，固定序防死锁）。
     */
    @Select("SELECT * FROM PERF_SHARED_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "ORDER BY ID FOR UPDATE")
    List<PerfSharedScore> lockBySheet(@Param("sheetId") String sheetId);

    /** S3 插入共评行（调用方保证已在共同锁内、状态闸通过） */
    @Insert("INSERT INTO PERF_SHARED_SCORE (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,CUSERNAME,EUSERNAME,"
            + "STATE,NOTE,CYCLEID,SHEETID,GROUPID,INDKEY,DYNID,VALUESJSON,MODJSON,FROZEN,FREEZETIME,"
            + "SRCTYPE,SRCIDS) VALUES "
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.cusername},"
            + "#{it.eusername},#{it.state},#{it.note},#{it.cycleid},#{it.sheetid},#{it.groupid},"
            + "#{it.indkey},#{it.dynid},#{it.valuesjson},#{it.modjson},#{it.frozen},#{it.freezetime},"
            + "#{it.srctype},#{it.srcids})")
    int insertRow(@Param("it") PerfSharedScore row);

    /**
     * S3 冻结守卫条件更新：仅未定格行可写，返 0 行=定格冲突（调用方转业务异常，不静默吞）。
     * F7-S4：同刷 SRCTYPE/SRCIDS——人工保存覆盖系统槽后行级来源列按 MODJSON 重算结果落库。
     */
    @Update("UPDATE PERF_SHARED_SCORE SET VALUESJSON = #{it.valuesjson}, MODJSON = #{it.modjson}, "
            + "SRCTYPE = #{it.srctype}, SRCIDS = #{it.srcids}, "
            + "ETIME = #{it.etime}, EUSERKEY = #{it.euserkey}, EUSERNAME = #{it.eusername} "
            + "WHERE ID = #{it.id} AND STATE = '1' AND FROZEN = '0'")
    int updateValuesIfNotFrozen(@Param("it") PerfSharedScore row);

    /** S3 动态行删除（第一位单元删行；同样带冻结守卫，返 0=定格冲突） */
    @Delete("DELETE FROM PERF_SHARED_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND GROUPID = #{groupId} AND INDKEY = #{indkey} AND DYNID = #{dynId} AND FROZEN = '0'")
    int deleteDynamicRow(@Param("sheetId") String sheetId, @Param("groupId") String groupId,
                         @Param("indkey") String indkey, @Param("dynId") String dynId);

    /**
     * F7-S4 系统取数窄更新：仅未定格行可写，同时刷新值/痕迹/行级来源列，
     * 返 0 行=定格冲突（调用方转业务异常，不静默吞）。人工保存仍走 updateValuesIfNotFrozen。
     */
    @Update("UPDATE PERF_SHARED_SCORE SET VALUESJSON = #{it.valuesjson}, MODJSON = #{it.modjson}, "
            + "SRCTYPE = #{it.srctype}, SRCIDS = #{it.srcids}, ETIME = #{it.etime}, "
            + "EUSERKEY = #{it.euserkey}, EUSERNAME = #{it.eusername} "
            + "WHERE ID = #{it.id} AND STATE = '1' AND FROZEN = '0'")
    int updateSystemRow(@Param("it") PerfSharedScore row);

    /**
     * F7-S4 系统撤槽后清理空壳静态行（DYNID='NONE'）：仅未定格行可删，
     * 动态行系统取数首刀不支持，不会走到本语句。
     */
    @Delete("DELETE FROM PERF_SHARED_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} "
            + "AND GROUPID = #{groupId} AND INDKEY = #{indkey} AND DYNID = 'NONE' AND FROZEN = '0'")
    int deleteStaticRowIfNotFrozen(@Param("sheetId") String sheetId, @Param("groupId") String groupId,
                                   @Param("indkey") String indkey);

    /** P5 校准冻行窄更新，不整组解冻 */
    @Update("UPDATE PERF_SHARED_SCORE SET VALUESJSON=#{it.valuesjson}, ETIME=#{now}, EUSERKEY=#{editor}, "
            + "EUSERNAME=#{editorName} WHERE ID=#{it.id} AND SHEETID=#{it.sheetid} AND STATE='1' "
            + "AND ETIME=#{expectedEtime}")
    int updateCalibrationValues(@Param("it") PerfSharedScore row, @Param("expectedEtime") String expectedEtime,
                                @Param("now") String now, @Param("editor") String editor,
                                @Param("editorName") String editorName);

    @Delete("DELETE FROM PERF_SHARED_SCORE WHERE ID=#{id} AND SHEETID=#{sheetId} AND STATE='1'")
    int deleteCalibrationById(@Param("id") String id, @Param("sheetId") String sheetId);

    /** S3 末窗/强停/手动关闭定格：按 cycle+group 批量冻结（冻结 SQL 走 (CYCLEID,GROUPID) 索引） */
    @Update("UPDATE PERF_SHARED_SCORE SET FROZEN = '1', FREEZETIME = #{now}, ETIME = #{now} "
            + "WHERE STATE = '1' AND CYCLEID = #{cycleId} AND GROUPID = #{groupId} AND FROZEN = '0'")
    int freezeByCycleGroup(@Param("cycleId") String cycleId, @Param("groupId") String groupId,
                           @Param("now") String now);

    /** S3 重开解冻：按 sheet+group（手动关闭按 sheet 冻结的逆操作） */
    @Update("UPDATE PERF_SHARED_SCORE SET FROZEN = '0', FREEZETIME = NULL, ETIME = #{now} "
            + "WHERE STATE = '1' AND SHEETID = #{sheetId} AND GROUPID = #{groupId} AND FROZEN = '1'")
    int unfreezeBySheetGroup(@Param("sheetId") String sheetId, @Param("groupId") String groupId,
                             @Param("now") String now);

    /*--------------------------------- 刀5a 定格旁路锁集合 ---------------------------------*/

    /**
     * 刀5a 关窗冻结锁集合：该 cycle+group 下实际持有共评行的考核表（DISTINCT 普通查询，
     * 调用方随后按 SHEETID 升序逐表显式 FOR UPDATE，不在本语句加锁）。
     */
    @Select("SELECT DISTINCT SHEETID FROM PERF_SHARED_SCORE WHERE STATE = '1' "
            + "AND CYCLEID = #{cycleId} AND GROUPID = #{groupId} ORDER BY SHEETID")
    List<String> listSheetIdsByCycleGroup(@Param("cycleId") String cycleId,
                                          @Param("groupId") String groupId);

    /** 刀5a 强停冻结锁集合：该 cycle 下实际持有共评行的全部考核表（SHEETID 升序） */
    @Select("SELECT DISTINCT SHEETID FROM PERF_SHARED_SCORE WHERE STATE = '1' "
            + "AND CYCLEID = #{cycleId} ORDER BY SHEETID")
    List<String> listSheetIdsByCycle(@Param("cycleId") String cycleId);

    /** 刀5a 强停：该周期持有共评行的全部共评组（GROUPID 升序，只冻真正写过数据的组） */
    @Select("SELECT DISTINCT GROUPID FROM PERF_SHARED_SCORE WHERE STATE = '1' "
            + "AND CYCLEID = #{cycleId} ORDER BY GROUPID")
    List<String> listGroupIdsByCycle(@Param("cycleId") String cycleId);

    /** 刀5a 手动再关闭定格：按 sheet 冻结全部未冻共评行（跨组，条件 FROZEN='0' 幂等） */
    @Update("UPDATE PERF_SHARED_SCORE SET FROZEN = '1', FREEZETIME = #{now}, ETIME = #{now} "
            + "WHERE STATE = '1' AND SHEETID = #{sheetId} AND FROZEN = '0'")
    int freezeBySheet(@Param("sheetId") String sheetId, @Param("now") String now);

    /**
     * S3 周期/考核表级联清理（删除走专门旁路，与评分表同口径物理删）。
     * 审查 N3：刻意不带 STATE 谓词——级联语义是整表物理清空，且当前无任何写路径把共评行置
     * STATE=9；附件注销清单 listIdsByCycle/Sheet 限定活行，因文件注册只可能挂在活行上，口径自洽。
     */
    @Delete("DELETE FROM PERF_SHARED_SCORE WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    @Delete("DELETE FROM PERF_SHARED_SCORE WHERE SHEETID = #{sheetId}")
    int deleteBySheetId(@Param("sheetId") String sheetId);

    /*--------------------------------- 刀5c 级联清理附件先销清单 ---------------------------------*/

    /** 刀5c 删周期前取全行 ID（逐行 cancelByApp 注销附件归属，ID 序确定） */
    @Select("SELECT ID FROM PERF_SHARED_SCORE WHERE STATE = '1' AND CYCLEID = #{cycleId} ORDER BY ID")
    List<String> listIdsByCycle(@Param("cycleId") String cycleId);

    /** 刀5c 移表前取全行 ID */
    @Select("SELECT ID FROM PERF_SHARED_SCORE WHERE STATE = '1' AND SHEETID = #{sheetId} ORDER BY ID")
    List<String> listIdsBySheet(@Param("sheetId") String sheetId);
}
