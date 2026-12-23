package org.farm2.luser.service;

import org.farm2.luser.dto.ContactCollectResult;
import org.farm2.luser.dto.LocalContactDto;
import org.farm2.luser.domain.LocalContacts;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 用户联系方式服务（IAM 域，v0.17.0 从 farm2-external 归位）。
 * <p>
 * 所有写路径按用户行锁（LocalUserDao.lockByLoginname，FOR UPDATE）串行；
 * 同登录名同类型至多一条首选、同类型同值有效行不重复，均在锁内应用层保证。
 *
 * @author SPL
 */
public interface LocalContactsServiceInter {

    /** 台账分页查询（JOIN 用户姓名，仅有效行） */
    DataResult searchContacts(DataQuery query);

    LocalContacts getById(String id);

    /** 手工新增（SRCKEY=NONE）；组内首条自动首选 */
    LocalContacts createContact(LocalContactDto dto);

    /** 手工修改（白名单字段；归属用户不可改） */
    LocalContacts updateContact(LocalContactDto dto);

    /** 软删（STATE=9）；删首选后同组自动补首选 */
    void deleteContact(String id);

    /** 批量软删 */
    void batchDelete(List<String> ids);

    /** 按登录名查有效联系方式（首选在前），供档案视图/用户详情聚合 */
    List<LocalContactDto> listByLoginname(String loginname);

    /**
     * 流程批量收集（幂等）：同 srckey 已收集则整体跳过；逐条按类型校验，
     * 同类型同值已存在则跳过该条，组内首条自动首选。
     *
     * @param loginname 目标用户
     * @param items     类型→值（仅含流程映射了的类型）
     * @param srckey    幂等锚（FLW:实例ID）
     */
    ContactCollectResult collect(String loginname, List<LocalContactDto> items, String srckey);

    /**
     * 档案窗全量对账（与档案字段同事务调用）：
     * null=不动；空列表=清空；有 id 的归属校验后更新，无 id 新增，缺失的旧行软删，组首选自动维护。
     */
    void applyByUser(String loginname, List<LocalContactDto> items);

    /** 用户物理删除时级联物理清理（持用户行锁后调用） */
    void cascadeDeleteByLoginname(String loginname);

    /** 账号逻辑删除改名时，联系方式归属跟随改名（防同名新账号附身旧 PII，保物理级联可清理） */
    void reassignByLoginname(String oldLoginname, String newLoginname);
}
