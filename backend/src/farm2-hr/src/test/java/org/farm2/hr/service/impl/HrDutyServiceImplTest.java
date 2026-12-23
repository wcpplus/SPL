package org.farm2.hr.service.impl;

import org.farm2.hr.dao.HrDutyDao;
import org.farm2.hr.dao.HrJobGradeDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrDuty;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F2a-1 职务批量查询：ID→职务 Map 装配、缺失键缺席、空入参短路不查库。
 */
@ExtendWith(MockitoExtension.class)
class HrDutyServiceImplTest {

    @Mock
    private HrDutyDao hrDutyDao;
    @Mock
    private HrPositionDao hrPositionDao;
    @Mock
    private HrJobGradeDao hrJobGradeDao;
    @InjectMocks
    private HrDutyServiceImpl service;

    private HrDuty duty(String id, String name) {
        HrDuty d = new HrDuty();
        d.setId(id);
        d.setName(name);
        return d;
    }

    @Test
    void findDutiesByIds_mapsAndAbsentKeySkipped() {
        when(hrDutyDao.findByIds(any())).thenReturn(List.of(duty("d1", "总监"), duty("d2", "经理")));

        Map<String, HrDuty> r = service.findDutiesByIds(List.of("d1", "d2", "d3"));

        assertEquals(2, r.size());
        assertEquals("总监", r.get("d1").getName());
        assertNull(r.get("d3"), "缺失/已删 ID 不在 Map 中");
    }

    @Test
    void findDutiesByIds_emptyInputShortCircuit() {
        assertTrue(service.findDutiesByIds(List.of()).isEmpty());
        verify(hrDutyDao, never()).findByIds(any());
    }
}
