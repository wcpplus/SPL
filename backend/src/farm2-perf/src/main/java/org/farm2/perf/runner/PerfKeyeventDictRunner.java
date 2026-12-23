package org.farm2.perf.runner;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfKeyeventType;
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
 * 关键事件类型字典自供给（F4，D-89；审查 M2 定型）。
 *
 * <p>启动时把 {@link PerfKeyeventType} 五值幂等同步到字典表（实体 PERF_KEYEVENT_TYPE），
 * 前端下拉读字典、后端枚举兜底强校验。ApplicationRunner 运行在请求线程外、没有登录上下文，
 * 而字典两表 CUSERKEY/EUSERKEY 必填、DicEntity.TYPE 与 DicType.ENTITYID 同样 Mandatory，
 * 故开跑先合成 SYSTEM(type=9) 身份并显式赋值必填字段，finally 清理线程上下文。
 *
 * <p>失败隔离：同步全程 try/catch，字典供给失败只告警不阻启动（前端还有枚举兜底）；
 * 天然幂等——所有写入先查存在性做差集，重启 N 次不产生重复；管理员手工加的字典项保留不删
 * （后端不认其为合法事件码即可，避免 Runner 删用户数据）。
 *
 * @author farm2-perf
 */
@Component
@Slf4j
public class PerfKeyeventDictRunner implements ApplicationRunner {

    private final DicEntityServiceInter dicEntityService;
    private final DicTypeServiceInter dicTypeService;

    public PerfKeyeventDictRunner(DicEntityServiceInter dicEntityService,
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
            //身份已装配，走到这里的都是真实异常；绝不能拖垮应用启动
            log.warn("F4 关键事件类型字典自供给失败，前端将使用枚举兜底: {}", e.getMessage());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** 同步逻辑包内可见，便于单测直接驱动 */
    void syncDictionary() {
        DicEntity entity = dicEntityService.getDicEntityByKeyId(PerfProcessConstants.DICT_ENTITY_KEY);
        if (entity == null) {
            entity = new DicEntity();
            entity.setKeyid(PerfProcessConstants.DICT_ENTITY_KEY);
            entity.setName(PerfProcessConstants.DICT_ENTITY_NAME);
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
        for (PerfKeyeventType type : PerfKeyeventType.all()) {
            if (existingKeys.contains(type.getCode())) {
                sort++;
                continue;
            }
            DicType dicType = new DicType();
            dicType.setEntityid(entity.getId());
            dicType.setKeyid(type.getCode());
            dicType.setName(type.getLabel());
            //枚举声明顺序即字典排序；service 内 doSort 会消化同号并重排
            dicType.setSortcode(sort);
            dicTypeService.insertDicTypeEntity(dicType);
            sort++;
        }
    }
}
