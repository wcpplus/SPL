package org.farm2.perf.runner;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 特殊处理原因字典自供给（PERF_EXEMPT_TYPE）：把三项内置原因幂等同步到字典表。
 *
 * <p>背景：该字典种子原只写在 versions/v0.0.5-v0.0.6 增量 SQL 中，标准部署靠打包合并进主 SQL
 * 尚能覆盖，但只拿仓库基线 SQL 建库、或字典被误删时无法自愈——花名册特殊处理下拉只剩代码内置的
 * 「0 正常/4 其他」，后端还会拒收任何自定义原因。改由启动期供给，与 PerfKeyeventDictRunner 同模式，
 * 与增量 SQL 双供给不冲突（按 KEYID 差集，天然不重复）。
 *
 * <p>内置三项与增量 SQL 种子严格对齐：1=试用期不定档、2=病事假超半年、3=立案未结；
 * 「0 正常」为引擎语义锚点、「4 其他」为系统兜底项，两者只活在代码里（PerfSheetServiceImpl
 * SYSTEM_EXEMPT_TYPES），恒合法且不入库。管理员手工新增的原因保留不删，后端按字典集合认其合法。
 *
 * <p>ApplicationRunner 运行在请求线程外、没有登录上下文，而字典两表 CUSERKEY/EUSERKEY 必填、
 * DicEntity.TYPE 与 DicType.ENTITYID 同样 Mandatory，故开跑先合成 SYSTEM(type=9) 身份并显式赋值
 * 必填字段，finally 清理线程上下文。
 *
 * <p>失败隔离：同步全程 try/catch，字典供给失败只告警不阻启动；天然幂等——所有写入先查存在性
 * 做差集，重启 N 次不产生重复；管理员手工加的字典项保留不删。
 *
 * @author farm2-perf
 */
@Component
@Slf4j
public class PerfExemptDictRunner implements ApplicationRunner {

    private record Seed(String key, String name) {
    }

    /** 内置三项（key/name 与 v0.0.5-v0.0.6 增量 SQL 种子一致；0/4 为代码内置键不在此列） */
    private static final List<Seed> BUILTIN_REASONS = List.of(
            new Seed("1", "试用期不定档"),
            new Seed("2", "病事假超半年"),
            new Seed("3", "立案未结")
    );

    private final DicEntityServiceInter dicEntityService;
    private final DicTypeServiceInter dicTypeService;

    public PerfExemptDictRunner(DicEntityServiceInter dicEntityService,
                                DicTypeServiceInter dicTypeService) {
        this.dicEntityService = dicEntityService;
        this.dicTypeService = dicTypeService;
    }

    @Override
    public void run(ApplicationArguments args) {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(PerfProcessConstants.SYSTEM_LOGIN);
        synth.setName(PerfProcessConstants.SYSTEM_NAME);
        synth.setType(PerfProcessConstants.SYSTEM_TYPE);
        FarmUserContextLoader.put(synth);
        try {
            syncDictionary();
        } catch (Exception e) {
            //绝不能拖垮应用启动；字典缺失时前端下拉还有 0/4 两项内置兜底
            log.warn("特殊处理原因字典自供给失败: {}", e.getMessage());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** 同步逻辑包内可见，便于单测直接驱动 */
    void syncDictionary() {
        DicEntity entity = dicEntityService.getDicEntityByKeyId(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY);
        if (entity == null) {
            entity = new DicEntity();
            entity.setKeyid(PerfProcessConstants.EXEMPT_DICT_ENTITY_KEY);
            entity.setName(PerfProcessConstants.EXEMPT_DICT_ENTITY_NAME);
            //框架默认值逻辑已注释，TYPE 必须显式给值（pdm Mandatory）
            entity.setType(PerfProcessConstants.DICT_ENTITY_TYPE);
            dicEntityService.insertDicEntityEntity(entity);
        }

        //全量拉取避 DataQuery 默认 10 条截断；同实体下 KEYID 唯一，按码做差集
        List<DicType> existing = dicTypeService.getDicTypes(DataQuery.getInstance()
                .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                .setCount(false).setPageSizeAll());
        Set<String> existingKeys = new HashSet<>();
        for (DicType item : existing) {
            existingKeys.add(item.getKeyid());
        }

        int sort = 1;
        for (Seed seed : BUILTIN_REASONS) {
            if (existingKeys.contains(seed.key())) {
                sort++;
                continue;
            }
            DicType dicType = new DicType();
            dicType.setEntityid(entity.getId());
            dicType.setKeyid(seed.key());
            dicType.setName(seed.name());
            //清单声明顺序即字典排序；service 内 doSort 会消化同号并重排
            dicType.setSortcode(sort);
            dicTypeService.insertDicTypeEntity(dicType);
            sort++;
        }
    }
}
