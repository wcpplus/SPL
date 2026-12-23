package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfDataRegister;

import java.util.List;
import java.util.Map;

/**
 * 数据注册（P4-F1 建表；F6-1 补治理面语句）。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfDataRegisterMapper extends SuperMapper<PerfDataRegister> {

    /**
     * 坐标定位（uk_perf_pdr_biz 同谓词，排除 9 软删行）：F6-2 接收服务坐标闸复用。
     */
    @Select("SELECT * FROM PERF_DATA_REGISTER WHERE SUBJECTTYPE = #{subjectType} "
            + "AND INDID = #{indId} AND VALUEKEY = #{valueKey} AND STATE IN ('1','0')")
    List<PerfDataRegister> listByCoordinate(@Param("subjectType") String subjectType,
                                            @Param("indId") String indId,
                                            @Param("valueKey") String valueKey);

    /**
     * 坐标全状态定位（含 STATE=9 软删行）：uk 不含 STATE，软删行仍占物理唯一键，
     * 保存校验必须看见它们，否则冲突会以数据库原始异常抛给前端。
     */
    @Select("SELECT * FROM PERF_DATA_REGISTER WHERE SUBJECTTYPE = #{subjectType} "
            + "AND INDID = #{indId} AND VALUEKEY = #{valueKey}")
    List<PerfDataRegister> listByCoordinateAllStates(@Param("subjectType") String subjectType,
                                                     @Param("indId") String indId,
                                                     @Param("valueKey") String valueKey);

    /**
     * 僵尸对账（F6-1 仅指标值维度）：注册坐标在 perf_ivalue 无 STATE=1 匹配即僵尸。
     * 返回 Map 行（大写列 REGISTERID/REASON），service 聚合成 ID→原因列表。
     * 事件身份失效维度待 F6-2 PERF_VALUE.INJECT 身份登记后 UNION 补入。
     */
    @Select("SELECT r.ID AS REGISTERID, 'IVALUE_LOST' AS REASON "
            + "FROM PERF_DATA_REGISTER r "
            + "LEFT JOIN PERF_IVALUE i ON i.INDID = r.INDID AND i.VALUEKEY = r.VALUEKEY AND i.STATE = '1' "
            + "WHERE r.STATE IN ('1','0') AND i.ID IS NULL")
    List<Map<String, Object>> findZombieFlags();

    /**
     * F6-4 取数配置校验：按指标值坐标查全部启用注册行（不限主体类型，人/机构/公司可各一行）。
     * 7 型 EVALREF 不存主体类型，运行期由各注册行自身 SUBJECTTYPE 决定主体解析方式；
     * 空集=该计分值尚无数据源，保存期硬拦、启动校验 E7。
     */
    @Select("SELECT * FROM PERF_DATA_REGISTER WHERE INDID = #{indId} AND VALUEKEY = #{valueKey} "
            + "AND STATE = '1' ORDER BY SUBJECTTYPE ASC, REGKEY ASC")
    List<PerfDataRegister> listEnabledByIndAndValue(@Param("indId") String indId,
                                                    @Param("valueKey") String valueKey);

    /**
     * F6-2 按注册 key 定位启用行（STATE=1）：HTTP/Excel 统一入口，regKey 唯一索引直查。
     * 停用/删除态不命中，调用方再用 findActiveByRegKey 区分停用与未注册。
     */
    @Select("SELECT * FROM PERF_DATA_REGISTER WHERE REGKEY = #{regKey} AND STATE = '1' LIMIT 1")
    PerfDataRegister findEnabledByRegKey(@Param("regKey") String regKey);

    /**
     * F6-2 停用区分：同 regKey 的非删除态注册行（1/0），启用查询 miss 后据此判 REGISTER_DISABLED。
     */
    @Select("SELECT * FROM PERF_DATA_REGISTER WHERE REGKEY = #{regKey} AND STATE IN ('1','0') "
            + "ORDER BY STATE DESC LIMIT 1")
    PerfDataRegister findActiveByRegKey(@Param("regKey") String regKey);

    /**
     * F6-3 事件通用绑定：按事件身份（EVENTKEY，对象.动作）查全部启用注册行。
     * 一个外部事件可被多个注册行绑定，逐行按各自参数映射取值入池。
     * ORDER BY REGKEY 钉死返回顺序：LINENO 按列表序号赋值且参与批次体哈希，
     * 顺序漂移会让同事件重放误判 BATCH_CONFLICT（REGKEY 唯一索引，确定性排序）。
     */
    @Select("SELECT * FROM PERF_DATA_REGISTER WHERE EVENTKEY = #{eventKey} AND STATE = '1' ORDER BY REGKEY")
    List<PerfDataRegister> findEnabledByEventKey(@Param("eventKey") String eventKey);

    /**
     * F6-2 Excel 导入：按 ID 集合取启用注册行（模板范围校验用），空集由 Dao 短路不查库。
     */
    @Select({"<script>SELECT * FROM PERF_DATA_REGISTER WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>"})
    List<PerfDataRegister> findEnabledByIds(@Param("ids") List<String> ids);

    /**
     * 全表有效行按位次升序（FarmSortUtils 兄弟集；删除态不参与重排）。
     */
    @Select("SELECT * FROM PERF_DATA_REGISTER WHERE STATE IN ('1','0') "
            + "ORDER BY SORTCODE ASC, CTIME ASC")
    List<PerfDataRegister> findAllActive();

    /**
     * 治理面窄更新（白名单全字段 SET，null 原样生效）。
     * 通用 SuperDao.update 经 BeanMap 拷贝会跳过 null 字段，注册行 7 个可空治理字段
     * （EVENTKEY/三 PARAM/ALLOWEDUSERS/PUSHWINDOWDAYS/NOTE）有真实清空场景，故专用语句。
     * 坐标段（SUBJECTTYPE/INDID/VALUEKEY）与创建审计字段不在 SET 列。
     */
    @Update("UPDATE PERF_DATA_REGISTER SET "
            + "REGNAME = #{regname}, NOTE = #{note}, STATE = #{state}, SORTCODE = #{sortcode}, "
            + "RETAINDAYS = #{retaindays}, PUSHWINDOWDAYS = #{pushwindowdays}, ALLOWEDUSERS = #{allowedusers}, "
            + "EVENTKEY = #{eventkey}, VALUEPARAM = #{valueparam}, SUBJECTPARAM = #{subjectparam}, "
            + "DATEPARAM = #{dateparam}, INDKEY = #{indkey}, VALUETYPE = #{valuetype}, "
            + "MINVAL = #{minval}, MAXVAL = #{maxval}, SCALE = #{scale}, OPTIONSJSON = #{optionsjson}, "
            + "ETIME = #{etime}, EUSERKEY = #{euserkey} "
            + "WHERE ID = #{id}")
    int updateEditable(PerfDataRegister entity);
}
