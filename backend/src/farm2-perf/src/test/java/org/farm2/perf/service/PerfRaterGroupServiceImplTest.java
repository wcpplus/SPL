package org.farm2.perf.service;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.dto.PerfRaterGroupSaveDto;
import org.farm2.perf.service.impl.PerfRaterGroupServiceImpl;
import org.farm2.tools.db.commons.FarmUUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfRaterGroupServiceImpl 规则测试（P4-F1，Mockito 无 DB）：
 * 项目勾稽/同名 uk/范围四维存在性反查/人数抽签勾稽/末位排序/删除引用拦截。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRaterGroupServiceImplTest {

    @Mock
    private PerfRaterGroupDao perfRaterGroupDao;
    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfEunitDao perfEunitDao;
    @Mock
    private PerfProjectPubstateServiceInter pubstateService;

    @InjectMocks
    private PerfRaterGroupServiceImpl service;

    private final List<PerfRaterGroup> store = new ArrayList<>();

    @BeforeEach
    void setUp() {
        store.clear();
        PerfProject p = new PerfProject();
        p.setId("p1");
        p.setState("1");
        when(perfProjectDao.findById("p1")).thenReturn(p);
        when(perfProjectDao.findById("pGone")).thenReturn(null);

        doAnswer(inv -> {
            FarmUUID.to(inv.getArgument(0), "id");
            PerfRaterGroup rg = inv.getArgument(0);
            store.add(rg);
            return null;
        }).when(perfRaterGroupDao).insert(any());
        when(perfRaterGroupDao.findById(anyString())).thenAnswer(inv ->
                store.stream().filter(g -> inv.getArgument(0).equals(g.getId())).findFirst().orElse(null));
        when(perfRaterGroupDao.findByProject(anyString())).thenAnswer(inv ->
                store.stream().filter(g -> inv.getArgument(0).equals(g.getProjectid())).toList());
        when(perfRaterGroupDao.findByProjectAndName(anyString(), anyString())).thenAnswer(inv ->
                store.stream().filter(g -> inv.getArgument(0).equals(g.getProjectid())
                        && inv.getArgument(1).equals(g.getName())).findFirst().orElse(null));
        doAnswer(inv -> {
            store.removeIf(g -> inv.getArgument(0).equals(g.getId()));
            return null;
        }).when(perfRaterGroupDao).deleteById(anyString());
        //四类存在性反查默认"全部存在"
        when(perfProjectDao.countEnabledPositions(anyList()))
                .thenAnswer(inv -> inv.getArgument(0, List.class).size());
        when(perfProjectDao.countEnabledOrgs(anyList()))
                .thenAnswer(inv -> inv.getArgument(0, List.class).size());
        when(perfProjectDao.countEnabledRoles(anyList()))
                .thenAnswer(inv -> inv.getArgument(0, List.class).size());
        when(perfProjectDao.countEnabledUsers(anyList()))
                .thenAnswer(inv -> inv.getArgument(0, List.class).size());
        when(perfEunitDao.findAllByProject(anyString())).thenReturn(List.of());
    }

    private PerfRaterGroupSaveDto dto(String projectId, String name, String scopejson) {
        PerfRaterGroupSaveDto dto = new PerfRaterGroupSaveDto();
        dto.setProjectid(projectId);
        dto.setName(name);
        dto.setScopejson(scopejson);
        dto.setPickmode("1");
        return dto;
    }

    @Test
    void addSucceedsWithDefaultsAndTailSort() {
        PerfRaterGroup first = service.addGroup(dto("p1", "平级组", "{\"users\":[\"u1\"]}"));
        PerfRaterGroup second = service.addGroup(dto("p1", "下级组",
                "{\"posts\":[{\"id\":\"pos1\",\"name\":\"经理岗\"}],\"orgs\":[{\"id\":\"o1\",\"name\":\"中心\"}]}"));
        assertEquals(1, first.getSortcode());
        assertEquals(2, second.getSortcode());
        assertEquals("1", first.getPickmode());
        //默认不抽（N 空=全员）
        assertEquals(null, first.getRatercount());
        //归一化落库稳定形状
        assertEquals("u1", com.alibaba.fastjson2.JSON.parseObject(first.getScopejson())
                .getJSONArray("users").getString(0));
    }

    @Test
    void addRejectsMissingProject() {
        assertThrows(RuntimeException.class,
                () -> service.addGroup(dto("pGone", "组", "{\"users\":[\"u1\"]}")));
    }

    @Test
    void addRejectsDuplicateName() {
        service.addGroup(dto("p1", "平级组", "{\"users\":[\"u1\"]}"));
        assertThrows(RuntimeException.class,
                () -> service.addGroup(dto("p1", "平级组", "{\"users\":[\"u2\"]}")));
    }

    @Test
    void addRejectsEmptyScope() {
        assertThrows(RuntimeException.class,
                () -> service.addGroup(dto("p1", "空组", "{}")));
        assertThrows(RuntimeException.class,
                () -> service.addGroup(dto("p1", "空组2", "{\"posts\":[]}")));
    }

    @Test
    void addRejectsScopeWithDisabledReference() {
        //岗位存在性反查少 1 个
        when(perfProjectDao.countEnabledPositions(anyList())).thenReturn(0);
        assertThrows(RuntimeException.class,
                () -> service.addGroup(dto("p1", "组", "{\"posts\":[{\"id\":\"posX\",\"name\":\"岗\"}]}")));
        verify(perfRaterGroupDao, never()).insert(any());
    }

    @Test
    void raterCountAndMinVotesCrossCheck() {
        //N=0 非法值归一 null（=全员）
        PerfRaterGroupSaveDto d0 = dto("p1", "全员组", "{\"users\":[\"u1\"]}");
        d0.setRatercount(0);
        assertEquals(null, service.addGroup(d0).getRatercount());
        //最少有效票不能大于评价人数 N
        PerfRaterGroupSaveDto d = dto("p1", "抽样组", "{\"users\":[\"u1\",\"u2\"]}");
        d.setRatercount(3);
        d.setMinrater(5);
        assertThrows(RuntimeException.class, () -> service.addGroup(d));
        //合法：N=5，最少有效票 3
        d.setRatercount(5);
        d.setMinrater(3);
        PerfRaterGroup saved = service.addGroup(d);
        assertEquals(5, saved.getRatercount());
        assertEquals(3, saved.getMinrater());
    }

    @Test
    void nullCountMeansAllHandsInBothModes() {
        //直接发卷 N 空=全员
        PerfRaterGroupSaveDto d = dto("p1", "全员组", "{\"users\":[\"u1\"]}");
        PerfRaterGroup saved = service.addGroup(d);
        assertEquals(null, saved.getRatercount());
        //HR圈定 N 也空=不建议数量，HR 自行勾选
        PerfRaterGroupSaveDto d2 = dto("p1", "HR组", "{\"users\":[\"u1\"]}");
        d2.setPickmode("2");
        PerfRaterGroup saved2 = service.addGroup(d2);
        assertEquals("2", saved2.getPickmode());
        assertEquals(null, saved2.getRatercount());
        //HR圈定给 N=建议人数，同样落库
        PerfRaterGroupSaveDto d3 = dto("p1", "HR组带建议", "{\"users\":[\"u1\"]}");
        d3.setPickmode("2");
        d3.setRatercount(8);
        assertEquals(8, service.addGroup(d3).getRatercount());
        //最少有效票独立保留（有效票不足挂起）
        PerfRaterGroupSaveDto d4 = dto("p1", "带下限组", "{\"users\":[\"u1\"]}");
        d4.setMinrater(3);
        assertEquals(3, service.addGroup(d4).getMinrater());
    }

    @Test
    void editClearsRatersViaDedicatedUpdate() {
        PerfRaterGroup existing = service.addGroup(dto("p1", "旧组", "{\"users\":[\"u1\"]}"));
        existing.setMinrater(3);
        existing.setRatercount(8);
        //模拟已落库带人数的行（findById 桩读内存 store）
        PerfRaterGroupSaveDto d = dto("p1", "旧组", "{\"users\":[\"u1\"]}");
        service.editGroup(existing.getId(), d);//不传人数→两列清空
        verify(perfRaterGroupDao).clearRaters(existing.getId(), true, true);
    }

    @Test
    void deleteBlockedByType6Reference() {
        PerfRaterGroup rg = service.addGroup(dto("p1", "平级组", "{\"users\":[\"u1\"]}"));
        PerfEunit u6 = new PerfEunit();
        u6.setId("u6");
        u6.setProjectid("p1");
        u6.setEvaltype("6");
        u6.setEvalref("{\"raterGroupId\":\"" + rg.getId() + "\",\"name\":\"平级组\"}");
        u6.setName("互评");
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(u6));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteGroup(rg.getId()));
        assertEquals(true, ex.getMessage().contains("互评"));
        verify(perfRaterGroupDao, never()).deleteById(anyString());
    }

    @Test
    void deleteSucceedsAndRenumbers() {
        PerfRaterGroup g1 = service.addGroup(dto("p1", "组1", "{\"users\":[\"u1\"]}"));
        PerfRaterGroup g2 = service.addGroup(dto("p1", "组2", "{\"users\":[\"u2\"]}"));
        service.deleteGroup(g1.getId());
        verify(perfRaterGroupDao).deleteById(g1.getId());
        //删除后剩余组位次收编为 1
        assertEquals(1, g2.getSortcode());
    }
}
