package org.farm2.perf.runner;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PerfTalentTagDictRunnerTest {

    @Mock private DicEntityServiceInter dicEntityService;
    @Mock private DicTypeServiceInter dicTypeService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void missingEntityAndPartialItems_createsOnlyDifference() {
        PerfTalentTagDictRunner runner = new PerfTalentTagDictRunner(dicEntityService, dicTypeService);
        when(dicEntityService.getDicEntityByKeyId(PerfTreviewConstants.TALENT_TAG_DICT)).thenReturn(null);
        doAnswer(invocation -> {
            DicEntity entity = invocation.getArgument(0);
            entity.setId("dict-entity");
            assertEquals("PERF_TALENT_TAG", entity.getKeyid());
            assertEquals("1", entity.getType());
            assertEquals("SYSTEM", FarmUserContextLoader.getCurrentUser().getLoginname());
            return entity;
        }).when(dicEntityService).insertDicEntityEntity(any());
        DicType existing = new DicType();
        existing.setKeyid("CORE_TALENT");
        when(dicTypeService.getDicTypes(any())).thenReturn(List.of(existing));

        runner.run(null);

        ArgumentCaptor<DicType> items = ArgumentCaptor.forClass(DicType.class);
        verify(dicTypeService, times(3)).insertDicTypeEntity(items.capture());
        assertEquals(List.of("MANAGEMENT_SUCCESSOR", "PROFESSIONAL_BACKBONE", "NEEDS_IMPROVEMENT"),
                items.getAllValues().stream().map(DicType::getKeyid).toList());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void dictionaryFailure_doesNotBlockStartupAndClearsIdentity() {
        PerfTalentTagDictRunner runner = new PerfTalentTagDictRunner(dicEntityService, dicTypeService);
        when(dicEntityService.getDicEntityByKeyId(PerfTreviewConstants.TALENT_TAG_DICT))
                .thenThrow(new RuntimeException("数据库不可用"));

        assertDoesNotThrow(() -> runner.run(null));

        verify(dicTypeService, never()).insertDicTypeEntity(any());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
