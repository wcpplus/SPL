package org.farm2.luser.service.impl;

import org.farm2.luser.dao.LocalContactsDao;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalContacts;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.ContactCollectResult;
import org.farm2.luser.dto.LocalContactDto;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.QueryRule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 联系方式 Service 单测：首选自动/互斥、类型与格式校验、同值去重、
 * 流程收集幂等与跳过、档案窗全量对账、级联物理删。
 *
 * <p>Dao 以内存 backing list 模拟（insert 加入、update 改同引用、findActive 过滤 STATE=1、
 * demotePrimary 改首选标记），保证 ensurePrimary 读到的是"当前"状态。
 *
 * @author SPL
 */
@MockitoSettings(strictness = Strictness.LENIENT)
class LocalContactsServiceImplTest {

    @Mock private LocalContactsDao dao;
    @Mock private LocalUserDao localUserDao;

    private LocalContactsServiceImpl service;
    private final List<LocalContacts> rows = new ArrayList<>();
    private int seq = 0;

    @BeforeEach
    void setUp() {
        service = new LocalContactsServiceImpl(dao, localUserDao);
        when(localUserDao.lockByLoginname(anyString())).thenReturn(new LocalUser());
        when(dao.findActiveByLoginname("qa01")).thenAnswer(inv ->
                //新集合（collect 会 add）但共享元素引用（软删/降格对入参实体的修改可见）
                new ArrayList<>(rows.stream().filter(r -> "1".equals(r.getState())).toList()));
        //第 4 参 excludeId：新增场景生产代码传 null（Dao 层才转 UUID），用 nullable 匹配
        lenient().when(dao.findDup(eq("qa01"), anyString(), anyString(),
                org.mockito.ArgumentMatchers.nullable(String.class))).thenAnswer(inv -> {
            String model = inv.getArgument(1, String.class);
            String contact = inv.getArgument(2, String.class);
            String excludeId = inv.getArgument(3, String.class);
            return rows.stream()
                    .filter(r -> "1".equals(r.getState()) && model.equals(r.getModel())
                            && contact.equals(r.getContact()) && !r.getId().equals(excludeId))
                    .findFirst().orElse(null);
        });
        org.mockito.Mockito.lenient().when(dao.findById(anyString())).thenAnswer(inv -> rows.stream()
                .filter(r -> inv.getArgument(0, String.class).equals(r.getId())).findFirst().orElse(null));
        org.mockito.Mockito.lenient().when(dao.demotePrimary(eq("qa01"), anyString(), anyString()))
                .thenAnswer(inv -> {
                    String model = inv.getArgument(1, String.class);
                    String excludeId = inv.getArgument(2, String.class);
                    int n = 0;
                    for (LocalContacts r : rows) {
                        if ("1".equals(r.getState()) && model.equals(r.getModel())
                                && "1".equals(r.getIsprimary()) && !r.getId().equals(excludeId)) {
                            r.setIsprimary("0");
                            n++;
                        }
                    }
                    return n;
                });
        //insert 是 void 方法：用 doAnswer；lenient 因部分失败分支用例不产生插入
        lenient().doAnswer(inv -> {
            LocalContacts e = inv.getArgument(0, LocalContacts.class);
            if (e.getId() == null) {
                e.setId("row" + (++seq));
            }
            rows.add(e);
            return null;
        }).when(dao).insert(any(LocalContacts.class));
    }

    private LocalContactDto dto(String model, String contact) {
        LocalContactDto d = new LocalContactDto();
        d.setLoginname("qa01");
        d.setModel(model);
        d.setContact(contact);
        return d;
    }

    private LocalContacts existing(String id, String model, String contact, String primary) {
        LocalContacts c = new LocalContacts();
        c.setId(id);
        c.setState("1");
        c.setLoginname("qa01");
        c.setModel(model);
        c.setContact(contact);
        c.setIsprimary(primary);
        c.setSrckey("NONE");
        rows.add(c);
        return c;
    }

    @Test
    void updateRejectsSoftDeletedRowAfterLock() {
        //锁外读到有效行，拿锁期间已被另一事务软删：锁后重读为 9 → 拒绝，不复活
        LocalContacts row = existing("rowA", "MOBILE", "13800000001", "1");
        org.mockito.Mockito.when(localUserDao.lockByLoginname("qa01")).thenReturn(new LocalUser());
        //findById 第一次（锁外）有效，第二次（锁后）返回已软删副本
        LocalContacts deleted = new LocalContacts();
        deleted.setId("rowA");
        deleted.setState("9");
        deleted.setLoginname("qa01");
        deleted.setModel("MOBILE");
        org.mockito.Mockito.when(dao.findById("rowA")).thenReturn(row, deleted);
        LocalContactDto d = dto("MOBILE", "13800000002");
        d.setId("rowA");
        assertThrows(RuntimeException.class, () -> service.updateContact(d));
        org.mockito.Mockito.verify(dao, never()).update(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void deleteAllowsOrphanRowWhenUserMissing() {
        //v0.17 前物理删账号留下的孤儿行：账号不存在也允许软删，免只能动库
        LocalContacts orphan = existing("rowOrphan", "MOBILE", "13800000001", "1");
        org.mockito.Mockito.when(localUserDao.lockByLoginname("qa01")).thenReturn(null);
        service.deleteContact("rowOrphan");
        assertEquals("9", orphan.getState());
    }

    @Test
    void reassignFollowsRenamedLoginname() {
        service.reassignByLoginname("qa01", "qa01_deadbeefdeadbeef");
        org.mockito.Mockito.verify(dao).reassignLoginname("qa01", "qa01_deadbeefdeadbeef");
    }

    @Test
    void reassignIgnoresBlankAndSameName() {
        service.reassignByLoginname("qa01", "qa01");
        service.reassignByLoginname("", "x");
        org.mockito.Mockito.verify(dao, never()).reassignLoginname(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void cascadeLocksUserBeforePhysicalDelete() {
        service.cascadeDeleteByLoginname("qa01");
        org.mockito.Mockito.verify(localUserDao).lockByLoginname("qa01");
        org.mockito.Mockito.verify(dao).delete(org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void batchDeleteLocksUsersInSortedOrder() {
        //两个用户各一行：锁按登录名固定顺序（b 在 a 前），防跨用户批量并发交叉等锁
        LocalContacts a = existing("rowA", "MOBILE", "13800000001", "1");
        a.setLoginname("zzz");
        LocalContacts b = existing("rowB", "EMAIL", "a@b.com", "1");
        b.setLoginname("aaa");
        //非 qa01 用户的有效行查询返回空（补首选无行可补）
        org.mockito.Mockito.when(dao.findActiveByLoginname(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(new ArrayList<>());
        service.batchDelete(List.of("rowA", "rowB"));
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(localUserDao);
        inOrder.verify(localUserDao).lockByLoginname("aaa");
        inOrder.verify(localUserDao).lockByLoginname("zzz");
        assertEquals("9", a.getState());
        assertEquals("9", b.getState());
    }

    // ==================== 台账查询：JOIN 别名 ====================

    @Test
    void searchPrefixesLoginnameAliasAndKeepsCompara() {
        //JOIN FARM2_LOCAL_USER 后裸 LOGINNAME 二义；须改写 A.LOGINNAME，比较符保留（= 与 like）
        org.mockito.Mockito.when(dao.searchPage(org.mockito.ArgumentMatchers.any(org.farm2.tools.db.DataQuery.class)))
                .thenAnswer(inv -> new org.farm2.tools.db.DataResult(new ArrayList<>(), 0));

        org.farm2.tools.db.DataQuery q1 = org.farm2.tools.db.DataQuery.getInstance();
        q1.addRule(new DBRule("LOGINNAME", "qa01", "="));
        service.searchContacts(q1);
        DBRule r1 = captorLoginnameRule();
        org.junit.jupiter.api.Assertions.assertEquals("qa01", r1.getValue());
        org.junit.jupiter.api.Assertions.assertEquals("=", r1.getCompara());

        org.farm2.tools.db.DataQuery q2 = org.farm2.tools.db.DataQuery.getInstance();
        q2.addRule(new DBRule("LOGINNAME", "qa", "like"));
        service.searchContacts(q2);
        org.junit.jupiter.api.Assertions.assertEquals("LIKE", captorLoginnameRule().getCompara());
    }

    private DBRule captorLoginnameRule() {
        ArgumentCaptor<org.farm2.tools.db.DataQuery> cap = ArgumentCaptor.forClass(org.farm2.tools.db.DataQuery.class);
        org.mockito.Mockito.verify(dao, org.mockito.Mockito.atLeastOnce()).searchPage(cap.capture());
        return (DBRule) cap.getValue().getRules().stream()
                .filter(r -> r instanceof DBRule d && "A.LOGINNAME".equals(d.getKey()))
                .findFirst().orElseThrow(() -> new AssertionError("缺少 A.LOGINNAME 规则"));
    }

    // ==================== 手工新增 ====================

    @Test
    void createFirstOfGroupBecomesPrimary() {
        LocalContacts saved = service.createContact(dto("MOBILE", "13800000001"));
        assertEquals("1", saved.getIsprimary(), "组内首条自动首选");
        assertEquals("NONE", saved.getSrckey());
        verify(dao).insert(saved);
    }

    @Test
    void createSecondStaysNonPrimary() {
        existing("rowA", "MOBILE", "13800000001", "1");
        LocalContacts saved = service.createContact(dto("MOBILE", "13900000002"));
        assertEquals("0", saved.getIsprimary());
    }

    @Test
    void createDeclaredPrimaryDemotesOthers() {
        existing("rowA", "MOBILE", "13800000001", "1");
        LocalContactDto d = dto("MOBILE", "13900000002");
        d.setIsprimary("1");
        service.createContact(d);
        //新行 ID 由 FarmDbFields.initInsertBean 生成，只验证同组降格被触发（excludeId 非空=新行自身）
        verify(dao).demotePrimary(eq("qa01"), eq("MOBILE"), anyString());
    }

    @Test
    void createRejectsDuplicateValue() {
        existing("rowA", "MOBILE", "13800000001", "1");
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.createContact(dto("MOBILE", "13800000001")));
        assertTrue(ex.getMessage().contains("已存在"));
    }

    @Test
    void createRejectsBadModelAndFormat() {
        assertThrows(RuntimeException.class, () -> service.createContact(dto("WEIBO", "x")));
        assertThrows(RuntimeException.class,
                () -> service.createContact(dto("MOBILE", "12345")), "手机号格式非法应拒绝");
        assertThrows(RuntimeException.class,
                () -> service.createContact(dto("EMAIL", "not-an-email")));
    }

    @Test
    void createRejectsMissingUser() {
        when(localUserDao.lockByLoginname("qa01")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.createContact(dto("MOBILE", "13800000001")));
    }

    // ==================== 修改/删除 ====================

    @Test
    void deletePrimaryPromotesAnotherRow() {
        existing("rowA", "MOBILE", "13800000001", "1");
        LocalContacts second = existing("rowB", "MOBILE", "13900000002", "0");
        service.deleteContact("rowA");
        assertEquals("9", rows.get(0).getState(), "首选行软删");
        assertEquals("1", second.getIsprimary(), "同组剩余最早行自动补首选");
    }

    @Test
    void updateMissingThrows() {
        LocalContactDto d = dto("MOBILE", "13800000001");
        d.setId("nope");
        assertThrows(RuntimeException.class, () -> service.updateContact(d));
    }

    @Test
    void updateCannotChangeOwner() {
        LocalContacts row = existing("rowA", "MOBILE", "13800000001", "1");
        LocalContactDto d = dto("MOBILE", "13800000002");
        d.setId("rowA");
        d.setLoginname("attacker");
        service.updateContact(d);
        assertEquals("qa01", row.getLoginname(), "归属用户不可经编辑覆写");
        assertEquals("13800000002", row.getContact());
    }

    // ==================== 流程收集 ====================

    @Test
    void collectInsertsMappedTypesAndFirstIsPrimary() {
        when(dao.findBySrckey("FLW:ins1")).thenReturn(List.of());
        ContactCollectResult result =
                service.collect("qa01", List.of(dto("MOBILE", "13800000001"), dto("EMAIL", "a@b.com")), "FLW:ins1");
        assertEquals(2, result.getCreatedIds().size());
        LocalContacts mobile = rows.stream().filter(r -> "MOBILE".equals(r.getModel())).findFirst().orElseThrow();
        assertEquals("1", mobile.getIsprimary());
        assertEquals("FLW:ins1", mobile.getSrckey());
    }

    @Test
    void collectSkipsSameValueAndDoesNotStealPrimary() {
        existing("rowA", "MOBILE", "13800000001", "1");
        when(dao.findBySrckey("FLW:ins2")).thenReturn(List.of());
        ContactCollectResult result = service.collect("qa01",
                List.of(dto("MOBILE", "13800000001"), dto("MOBILE", "13900000002")), "FLW:ins2");
        assertEquals(1, result.getCreatedIds().size());
        assertEquals(List.of("MOBILE"), result.getSkippedModels());
        LocalContacts second = rows.stream().filter(r -> "13900000002".equals(r.getContact())).findFirst().orElseThrow();
        assertEquals("0", second.getIsprimary(), "组内已有首选，追加行不应抢占");
    }

    @Test
    void collectIsIdempotentBySrckey() {
        LocalContacts existed = existing("rowA", "MOBILE", "13800000001", "1");
        existed.setSrckey("FLW:ins3");
        when(dao.findBySrckey("FLW:ins3")).thenReturn(List.of(existed));
        ContactCollectResult result =
                service.collect("qa01", List.of(dto("MOBILE", "13800000001")), "FLW:ins3");
        assertTrue(result.isIdempotentHit());
        assertEquals(List.of("rowA"), result.getExistingIds());
        verify(dao, never()).insert(any());
    }

    @Test
    void collectRejectsBadFormat() {
        when(dao.findBySrckey("FLW:ins4")).thenReturn(List.of());
        assertThrows(RuntimeException.class,
                () -> service.collect("qa01", List.of(dto("MOBILE", "abc")), "FLW:ins4"));
    }

    // ==================== 档案窗全量对账 ====================

    @Test
    void applyNullDoesNothing() {
        existing("rowA", "MOBILE", "13800000001", "1");
        service.applyByUser("qa01", null);
        verify(dao, never()).update(any());
        verify(dao, never()).insert(any());
    }

    @Test
    void applyReconcilesUpdateInsertDelete() {
        LocalContacts mobile = existing("rowA", "MOBILE", "13800000001", "1");
        LocalContacts email = existing("rowB", "EMAIL", "a@b.com", "1");
        //更新手机值、保留手机行；新增 QQ；不带 email 行 → email 软删
        LocalContactDto upd = dto("MOBILE", "13800000003");
        upd.setId("rowA");
        upd.setIsprimary("1");
        LocalContactDto addQq = dto("QQ", "12345678");
        addQq.setIsprimary("1");
        service.applyByUser("qa01", List.of(upd, addQq));

        assertEquals("13800000003", mobile.getContact());
        assertEquals("9", email.getState(), "缺失旧行软删");
        assertEquals(3, rows.size());
        assertTrue(rows.stream().anyMatch(r -> "QQ".equals(r.getModel()) && "1".equals(r.getIsprimary())));
    }

    @Test
    void applyEmptyListClearsAll() {
        existing("rowA", "MOBILE", "13800000001", "1");
        existing("rowB", "EMAIL", "a@b.com", "1");
        service.applyByUser("qa01", List.of());
        assertTrue(rows.stream().allMatch(r -> "9".equals(r.getState())));
    }

    @Test
    void applyRejectsForeignRowId() {
        LocalContactDto foreign = dto("MOBILE", "13800000001");
        foreign.setId("someone-else-row");
        assertThrows(RuntimeException.class, () -> service.applyByUser("qa01", List.of(foreign)));
    }

    @Test
    void applyRejectsTwoPrimariesInSameModel() {
        existing("rowA", "MOBILE", "13800000001", "1");
        LocalContactDto d1 = dto("MOBILE", "13800000001");
        d1.setId("rowA");
        d1.setIsprimary("1");
        LocalContactDto d2 = dto("MOBILE", "13900000002");
        d2.setIsprimary("1");
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.applyByUser("qa01", List.of(d1, d2)));
        assertTrue(ex.getMessage().contains("首选"));
    }

    @Test
    void applyRejectsDuplicateIncoming() {
        existing("rowA", "MOBILE", "13800000001", "1");
        LocalContactDto d1 = dto("MOBILE", "13800000002");
        LocalContactDto d2 = dto("MOBILE", "13800000002");
        assertThrows(RuntimeException.class, () -> service.applyByUser("qa01", List.of(d1, d2)));
    }

    // ==================== 级联 ====================

    @Test
    void cascadePhysicallyDeletesByLoginname() {
        service.cascadeDeleteByLoginname("qa01");
        ArgumentCaptor<List<QueryRule>> captor = ArgumentCaptor.forClass(List.class);
        verify(dao).delete(captor.capture());
        assertEquals("LOGINNAME", ((DBRule) captor.getValue().get(0)).getKey());
    }
}
