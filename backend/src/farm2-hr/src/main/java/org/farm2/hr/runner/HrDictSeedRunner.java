package org.farm2.hr.runner;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.constant.HrDictSeedConstants;
import org.farm2.hr.constant.HrDictSeedConstants.DictItemSeed;
import org.farm2.hr.constant.HrDictSeedConstants.DictSeed;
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
 * HR 内置字典启动自供给：合同类型（HR_CONTRACT_TYPE）、证件类型（HR_ID_TYPE）。
 *
 * <p>背景：两本字典的种子原写在 v0.4.1 旧迁移 SQL 中，v1.0.0 增量 SQL 改走 versions 通道后
 * 未搬运，重建库会整体缺失——合同台账创建窗下拉"无数据"，且后端保存校验拒收所有合同类型。
 * 改由启动期幂等供给，与 perf 的 PerfKeyeventDictRunner 同模式。
 *
 * <p>ApplicationRunner 运行在请求线程外、没有登录上下文，而字典两表 CUSERKEY/EUSERKEY 必填、
 * DicEntity.TYPE 与 DicType.ENTITYID 同样 Mandatory，故开跑先合成 SYSTEM(type=9) 身份并显式赋值
 * 必填字段，finally 清理线程上下文。
 *
 * <p>失败隔离：单本字典同步 try/catch，一本失败只告警不影响另一本；整体异常不拖垮应用启动。
 * 天然幂等——所有写入先查存在性做差集，重启 N 次不产生重复；管理员手工加的字典项保留不删。
 *
 * @author farm2-hr
 */
@Component
@Slf4j
public class HrDictSeedRunner implements ApplicationRunner {

    private final DicEntityServiceInter dicEntityService;
    private final DicTypeServiceInter dicTypeService;

    public HrDictSeedRunner(DicEntityServiceInter dicEntityService,
                            DicTypeServiceInter dicTypeService) {
        this.dicEntityService = dicEntityService;
        this.dicTypeService = dicTypeService;
    }

    @Override
    public void run(ApplicationArguments args) {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(HrDictSeedConstants.SYSTEM_LOGIN);
        synth.setName(HrDictSeedConstants.SYSTEM_NAME);
        synth.setType(HrDictSeedConstants.SYSTEM_TYPE);
        FarmUserContextLoader.put(synth);
        try {
            for (DictSeed seed : HrDictSeedConstants.ALL_DICTS) {
                try {
                    syncOneDictionary(seed);
                } catch (Exception e) {
                    //单本字典失败隔离：不影响另一本供给，也绝不阻启动
                    log.warn("HR 字典[{}]启动自供给失败: {}", seed.entityKey(), e.getMessage());
                }
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 单本字典幂等同步：实体缺失则建，字典项按 key 差集补齐。包内可见便于单测直接驱动。
     */
    void syncOneDictionary(DictSeed seed) {
        DicEntity entity = dicEntityService.getDicEntityByKeyId(seed.entityKey());
        if (entity == null) {
            entity = new DicEntity();
            entity.setKeyid(seed.entityKey());
            entity.setName(seed.entityName());
            //框架默认值逻辑已注释，TYPE 必须显式给值（pdm Mandatory）
            entity.setType(HrDictSeedConstants.DICT_ENTITY_TYPE);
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
        for (DictItemSeed item : seed.items()) {
            if (existingKeys.contains(item.key())) {
                sort++;
                continue;
            }
            DicType dicType = new DicType();
            dicType.setEntityid(entity.getId());
            dicType.setKeyid(item.key());
            dicType.setName(item.name());
            //清单声明顺序即字典排序；service 内 doSort 会消化同号并重排
            dicType.setSortcode(sort);
            dicTypeService.insertDicTypeEntity(dicType);
            sort++;
        }
    }
}
