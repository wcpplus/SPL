package org.farm2.perf.runner;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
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
 * 人才标签字典自供给（P6-1 第三刀）：只补缺失的默认四项，不覆盖管理员改名，
 * 不删除管理员新增项；停用项仍在库中，不会被重复插入。内置项若被物理删除会在下次启动补回。
 *
 * @author farm2-perf
 */
@Component
@Slf4j
public class PerfTalentTagDictRunner implements ApplicationRunner {

    private record Seed(String key, String name) {
    }

    private static final List<Seed> DEFAULT_TAGS = List.of(
            new Seed("CORE_TALENT", "核心人才"),
            new Seed("MANAGEMENT_SUCCESSOR", "管理后备"),
            new Seed("PROFESSIONAL_BACKBONE", "专业骨干"),
            new Seed("NEEDS_IMPROVEMENT", "待改进")
    );

    private final DicEntityServiceInter dicEntityService;
    private final DicTypeServiceInter dicTypeService;

    public PerfTalentTagDictRunner(DicEntityServiceInter dicEntityService,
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
            // 字典供给失败不能拖垮整个应用启动；贴标保存时仍会按字典强校验并拒绝。
            log.warn("P6-1 人才标签字典自供给失败: {}", e.getMessage());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    void syncDictionary() {
        DicEntity entity = dicEntityService.getDicEntityByKeyId(PerfTreviewConstants.TALENT_TAG_DICT);
        if (entity == null) {
            entity = new DicEntity();
            entity.setKeyid(PerfTreviewConstants.TALENT_TAG_DICT);
            entity.setName("人才标签");
            entity.setType("1");
            dicEntityService.insertDicEntityEntity(entity);
        }
        List<DicType> existing = dicTypeService.getDicTypes(DataQuery.getInstance()
                .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                .setCount(false).setPageSizeAll());
        Set<String> keys = new HashSet<>();
        for (DicType item : existing) {
            keys.add(item.getKeyid());
        }
        int sort = 1;
        for (Seed seed : DEFAULT_TAGS) {
            if (!keys.contains(seed.key())) {
                DicType item = new DicType();
                item.setEntityid(entity.getId());
                item.setKeyid(seed.key());
                item.setName(seed.name());
                item.setSortcode(sort);
                dicTypeService.insertDicTypeEntity(item);
            }
            sort++;
        }
    }
}
