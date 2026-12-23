package org.farm2.perf.service;

import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfValidateReport;
import org.farm2.perf.service.impl.PerfProjectPubstateServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 发布状态服务单测（PUB-1~PUB-10）：发布强制校验、已发布幂等、撤回无硬条件、touch 空值防护。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfProjectPubstateServiceImplTest {

    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfProjectValidator perfProjectValidator;

    @InjectMocks
    private PerfProjectPubstateServiceImpl service;

    private PerfProject draft;
    private PerfProject published;

    @BeforeEach
    void setUp() {
        draft = new PerfProject();
        draft.setId("p1");
        draft.setName("草稿项目");
        draft.setState("1");
        draft.setPubstate("0");

        published = new PerfProject();
        published.setId("p2");
        published.setName("已发布项目");
        published.setState("1");
        published.setPubstate("1");

        when(perfProjectDao.findById("p1")).thenReturn(draft);
        when(perfProjectDao.findById("p2")).thenReturn(published);
    }

    private PerfValidateReport report(int errors) {
        PerfValidateReport r = new PerfValidateReport();
        r.setErrorCount(errors);
        return r;
    }

    @Test
    void publish_draftWithNoErrors_setsPublished() {
        when(perfProjectValidator.validate("p1")).thenReturn(report(0));
        service.publish("p1");
        verify(perfProjectDao).updatePubstate("p1", "1");
    }

    @Test
    void publish_alreadyPublished_skipsUpdate() {
        when(perfProjectValidator.validate("p2")).thenReturn(report(0));
        service.publish("p2");
        //已发布幂等放行，不制造无意义写库
        verify(perfProjectDao, never()).updatePubstate(eq("p2"), any());
    }

    @Test
    void publish_validationErrors_throwsAndKeepsState() {
        when(perfProjectValidator.validate("p1")).thenReturn(report(3));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.publish("p1"));
        assertTrue(ex.getMessage().contains("3 个错误"));
        verify(perfProjectDao, never()).updatePubstate(eq("p1"), any());
    }

    @Test
    void publish_projectMissing_throws() {
        assertThrows(RuntimeException.class, () -> service.publish("missing"));
        verify(perfProjectDao, never()).updatePubstate(eq("missing"), any());
    }

    @Test
    void publish_logicallyDeleted_throws() {
        PerfProject deleted = new PerfProject();
        deleted.setId("p9");
        deleted.setState("9");
        when(perfProjectDao.findById("p9")).thenReturn(deleted);
        assertThrows(RuntimeException.class, () -> service.publish("p9"));
        verify(perfProjectDao, never()).updatePubstate(eq("p9"), any());
    }

    @Test
    void unpublish_setsDraftWithoutOtherConditions() {
        //PUB-7：撤回不设硬条件，即使有在跑周期也可撤（在跑周期吃快照，本测试只验状态翻转）
        service.unpublish("p2");
        verify(perfProjectDao).updatePubstate("p2", "0");
    }

    @Test
    void unpublish_projectMissing_throws() {
        assertThrows(RuntimeException.class, () -> service.unpublish("missing"));
    }

    @Test
    void touchToDraft_delegatesDao() {
        service.touchToDraft("p1");
        verify(perfProjectDao).touchDraft("p1");
    }

    @Test
    void touchToDraft_blankId_isNoop() {
        service.touchToDraft("");
        service.touchToDraft(null);
        verify(perfProjectDao, never()).touchDraft(any());
    }
}
