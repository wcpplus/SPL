package org.farm2.luser.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.luser.dao.LocalContactsDao;
import org.farm2.luser.domain.LocalContacts;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.dto.ContactCollectResult;
import org.farm2.luser.dto.LocalContactDto;
import org.farm2.luser.enums.ContactType;
import org.farm2.luser.service.LocalContactsServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户联系方式服务实现。
 * <p>
 * 写路径统一按用户行锁（lockByLoginname，FOR UPDATE）串行——手工维护、档案窗对账、
 * 流程动作收集并发互踩以此收口；去重/首选互斥不建 DB 唯一约束（软删行不占坑，
 * 照 hr_contract 口径），全部在锁内应用层保证。不变量：有有效行的类型组必有且仅有一个首选。
 *
 * @author SPL
 */
@Service
public class LocalContactsServiceImpl implements LocalContactsServiceInter {

    /** 无来源占位（照 hr_contract.SRCKEY 口径） */
    public static final String NONE = "NONE";

    /** 允许前端传入的查询规则 key（固定列名白名单，值一律参数化；其余拒绝） */
    private static final Set<String> ALLOWED_KEYS = Set.of("DEFAULT", "LOGINNAME", "MODEL", "CONTACT", "NOTE");

    /** 排序白名单（join 富化列 USERNAME 不可排序） */
    private static final Set<String> SORTABLE_FIELDS =
            Set.of("ID", "CTIME", "ETIME", "LOGINNAME", "MODEL", "CONTACT", "ISPRIMARY", "NOTE", "STATE");

    private final LocalContactsDao localContactsDao;
    private final LocalUserDao localUserDao;

    public LocalContactsServiceImpl(LocalContactsDao localContactsDao, LocalUserDao localUserDao) {
        this.localContactsDao = localContactsDao;
        this.localUserDao = localUserDao;
    }

    // ==================== 查询 ====================

    @Override
    public DataResult searchContacts(DataQuery query) {
        //LOGINNAME 必须带 A. 别名：JOIN 的 B（FARM2_LOCAL_USER）也有 LOGINNAME，裸列名二义；
        //白名单遍历时顺带取出，保留原比较符（独立页高级查询用 like，员工管理面板用 =）
        String loginname = null;
        String loginnameCompara = "=";
        for (QueryRule rule : query.getRules()) {
            if (!(rule instanceof DBRule dbRule)) {
                continue;
            }
            if (!ALLOWED_KEYS.contains(dbRule.getKey())) {
                throw new RuntimeException(I18n.msg("联系方式不支持的查询条件:?", dbRule.getKey()));
            }
            if ("LOGINNAME".equals(dbRule.getKey()) && dbRule.getValue() != null) {
                loginname = String.valueOf(dbRule.getValue());
                loginnameCompara = StringUtils.defaultIfBlank(dbRule.getCompara(), "=");
            }
        }
        query.removeRule("LOGINNAME");
        if (StringUtils.isNotBlank(loginname)) {
            query.addRule(new DBRule("A.LOGINNAME", loginname.trim(), loginnameCompara));
        }
        query.getSorts().removeIf(sort -> sort.getField() == null
                || !SORTABLE_FIELDS.contains(sort.getField().toUpperCase()));
        //默认修改时间倒序（新维护在前；用户未点表头排序时分页顺序稳定）
        query.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        query.setRuleAsSql("default",
                " and (A.LOGINNAME like ? or A.CONTACT like ? or B.NAME like ?)", FarmDbLikeModel.ALL);
        query.addRule(new DBRule("A.STATE", "1", "="));
        DataResult result = localContactsDao.searchPage(query);
        for (Map<String, Object> row : result.getData()) {
            Object model = row.get("MODEL");
            if (model != null) {
                ContactType type = parseType(String.valueOf(model));
                row.put("MODELNAME", type == null ? "" : type.getLabel());
            }
        }
        return result;
    }

    @Override
    public LocalContacts getById(String id) {
        return localContactsDao.findById(id);
    }

    @Override
    public List<LocalContactDto> listByLoginname(String loginname) {
        List<LocalContactDto> list = new ArrayList<>();
        for (LocalContacts row : localContactsDao.findActiveByLoginname(loginname)) {
            list.add(toDto(row));
        }
        return list;
    }

    // ==================== 手工写路径 ====================

    @Override
    @Transactional
    public LocalContacts createContact(LocalContactDto dto) {
        if (StringUtils.isBlank(dto.getLoginname())) {
            throw new RuntimeException(I18n.msg("请选择用户"));
        }
        String loginname = dto.getLoginname().trim();
        lockUser(loginname);
        ContactType type = parseTypeStrict(dto.getModel());
        String value = validateValue(type, dto.getContact());
        if (localContactsDao.findDup(loginname, type.name(), value, null) != null) {
            throw new RuntimeException(I18n.msg("该用户已存在相同的?:?", type.getLabel(), value));
        }
        boolean groupEmpty = countByModel(localContactsDao.findActiveByLoginname(loginname), type.name()) == 0;
        LocalContacts entity = new LocalContacts();
        entity.setLoginname(loginname);
        entity.setModel(type.name());
        entity.setContact(value);
        entity.setNote(StringUtils.trimToEmpty(dto.getNote()));
        entity.setSrckey(NONE);
        entity.setIsprimary(groupEmpty || "1".equals(dto.getIsprimary()) ? "1" : "0");
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        localContactsDao.insert(entity);
        if ("1".equals(entity.getIsprimary())) {
            localContactsDao.demotePrimary(loginname, type.name(), entity.getId());
        }
        return entity;
    }

    @Override
    @Transactional
    public LocalContacts updateContact(LocalContactDto dto) {
        LocalContacts looked = localContactsDao.findById(dto.getId());
        FarmExceptionUtils.throwNullEx(looked, I18n.msg("联系方式不存在:?", dto.getId()));
        lockUser(looked.getLoginname());
        //锁后重读：防止"锁外读到有效行、拿锁期间已被软删"的陈旧实体把已删行复活
        LocalContacts db = localContactsDao.findById(dto.getId());
        FarmExceptionUtils.throwNullEx(db, I18n.msg("联系方式不存在:?", dto.getId()));
        if ("9".equals(db.getState())) {
            throw new RuntimeException(I18n.msg("联系方式已删除:?", dto.getId()));
        }
        String oldModel = db.getModel();
        ContactType type = parseTypeStrict(dto.getModel());
        String value = validateValue(type, dto.getContact());
        if (localContactsDao.findDup(db.getLoginname(), type.name(), value, db.getId()) != null) {
            throw new RuntimeException(I18n.msg("该用户已存在相同的?:?", type.getLabel(), value));
        }
        //白名单复制：归属 LOGINNAME 与来源 SRCKEY 不可经编辑覆写
        db.setModel(type.name());
        db.setContact(value);
        db.setNote(StringUtils.trimToEmpty(dto.getNote()));
        db.setIsprimary("1".equals(dto.getIsprimary()) ? "1" : "0");
        FarmDbFields.initUpdateBean(db, FarmUserContextLoader.getCurrentUser());
        localContactsDao.update(db);
        if ("1".equals(db.getIsprimary())) {
            localContactsDao.demotePrimary(db.getLoginname(), type.name(), db.getId());
        }
        //类型可能改变：新旧两组都保证有首选（用户取消唯一首选时自动落到最早行）
        ensurePrimary(db.getLoginname(), oldModel);
        if (!oldModel.equals(type.name())) {
            ensurePrimary(db.getLoginname(), type.name());
        }
        return db;
    }

    @Override
    @Transactional
    public void deleteContact(String id) {
        LocalContacts looked = localContactsDao.findById(id);
        FarmExceptionUtils.throwNullEx(looked, I18n.msg("联系方式不存在:?", id));
        //锁后重读（同 updateContact）；账号仍存在才加锁校验，孤儿行允许直接软删
        LocalUser user = localUserDao.lockByLoginname(looked.getLoginname());
        LocalContacts db = localContactsDao.findById(id);
        if (db == null || "9".equals(db.getState())) {
            return;
        }
        softDelete(db);
        if (user != null) {
            ensurePrimary(db.getLoginname(), db.getModel());
        }
    }

    @Override
    @Transactional
    public void batchDelete(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        //先收集全部有效行，按登录名排序后统一顺序加锁（跨用户批量并发删除防交叉等锁死锁）
        List<LocalContacts> targets = new ArrayList<>();
        for (String id : ids) {
            LocalContacts row = localContactsDao.findById(id);
            if (row != null && !"9".equals(row.getState())) {
                targets.add(row);
            }
        }
        List<String> loginnames = targets.stream().map(LocalContacts::getLoginname).distinct().sorted().toList();
        //按固定顺序加锁；锁不到=账号已物理删除（v0.17 前历史孤儿行），其组不维护首选
        Set<String> existingUsers = new HashSet<>();
        for (String loginname : loginnames) {
            if (localUserDao.lockByLoginname(loginname) != null) {
                existingUsers.add(loginname);
            }
        }
        Set<String> touchedGroups = new HashSet<>();
        for (LocalContacts looked : targets) {
            LocalContacts db = localContactsDao.findById(looked.getId());
            if (db == null || "9".equals(db.getState())) {
                continue;
            }
            softDelete(db);
            if (existingUsers.contains(db.getLoginname())) {
                touchedGroups.add(db.getLoginname() + "|" + db.getModel());
            }
        }
        for (String key : touchedGroups) {
            String[] parts = key.split("\\|", 2);
            ensurePrimary(parts[0], parts[1]);
        }
    }

    // ==================== 流程批量收集（幂等） ====================

    @Override
    @Transactional
    public ContactCollectResult collect(String loginname, List<LocalContactDto> items, String srckey) {
        ContactCollectResult result = new ContactCollectResult();
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException(I18n.msg("联系方式收集缺少目标用户"));
        }
        lockUser(loginname);
        //幂等：同流程实例已收集过 → 整体跳过回带已有行
        if (StringUtils.isNotBlank(srckey) && !NONE.equals(srckey)) {
            List<LocalContacts> existed = localContactsDao.findBySrckey(srckey);
            if (!existed.isEmpty()) {
                result.setIdempotentHit(true);
                for (LocalContacts row : existed) {
                    result.getExistingIds().add(row.getId());
                }
                return result;
            }
        }
        //现值快照（同事务锁内读）：组空判断与同值去重的依据
        List<LocalContacts> snapshot = localContactsDao.findActiveByLoginname(loginname);
        for (LocalContactDto item : items) {
            ContactType type = parseTypeStrict(item.getModel());
            String value = validateValue(type, item.getContact());
            boolean dup = snapshot.stream().anyMatch(r ->
                    type.name().equals(r.getModel()) && value.equals(r.getContact()));
            if (dup) {
                result.getSkippedModels().add(type.name());
                continue;
            }
            boolean groupEmpty = countByModel(snapshot, type.name()) == 0;
            LocalContacts entity = new LocalContacts();
            entity.setLoginname(loginname);
            entity.setModel(type.name());
            entity.setContact(value);
            entity.setNote(StringUtils.trimToEmpty(item.getNote()));
            entity.setIsprimary(groupEmpty ? "1" : "0");
            entity.setSrckey(StringUtils.defaultIfBlank(srckey, NONE));
            FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
            localContactsDao.insert(entity);
            snapshot.add(entity);
            result.getCreatedIds().add(entity.getId());
        }
        return result;
    }

    // ==================== 档案窗全量对账 ====================

    @Override
    @Transactional
    public void applyByUser(String loginname, List<LocalContactDto> items) {
        //null=本次保存不触碰联系方式（流程保存/其他调用方的行为不变）
        if (items == null) {
            return;
        }
        lockUser(loginname);
        List<LocalContacts> existing = localContactsDao.findActiveByLoginname(loginname);
        Map<String, LocalContacts> existingById = new LinkedHashMap<>();
        for (LocalContacts row : existing) {
            existingById.put(row.getId(), row);
        }
        //1. 入参逐项校验 + 归属校验 + 同组首选至多一个
        Set<String> incomingIds = new HashSet<>();
        Map<String, Integer> primaryCountByModel = new LinkedHashMap<>();
        for (LocalContactDto item : items) {
            if (StringUtils.isNotBlank(item.getId())) {
                LocalContacts owned = existingById.get(item.getId());
                if (owned == null || !loginname.equals(owned.getLoginname())) {
                    throw new RuntimeException(I18n.msg("联系方式行不属于该用户或已失效:?", item.getId()));
                }
                incomingIds.add(item.getId());
            }
            ContactType type = parseTypeStrict(item.getModel());
            item.setContact(validateValue(type, item.getContact()));
            item.setModel(type.name());
            if ("1".equals(item.getIsprimary())) {
                int n = primaryCountByModel.getOrDefault(type.name(), 0) + 1;
                if (n > 1) {
                    throw new RuntimeException(I18n.msg("同一类型只能有一个首选联系方式:?", type.getLabel()));
                }
                primaryCountByModel.put(type.name(), n);
            }
        }
        //2. 缺失旧行软删
        Set<String> touchedModels = new HashSet<>();
        for (LocalContacts row : existing) {
            touchedModels.add(row.getModel());
            if (!incomingIds.contains(row.getId())) {
                softDelete(row);
            }
        }
        //3. 更新/新增（将删行已置 9，同值查重不会撞到它们）
        for (LocalContactDto item : items) {
            String typeCode = item.getModel();
            String value = item.getContact();
            touchedModels.add(typeCode);
            String label = ContactType.valueOf(typeCode).getLabel();
            if (StringUtils.isNotBlank(item.getId()) && existingById.containsKey(item.getId())) {
                LocalContacts db = existingById.get(item.getId());
                if (localContactsDao.findDup(loginname, typeCode, value, db.getId()) != null) {
                    throw new RuntimeException(I18n.msg("该用户已存在相同的?:?", label, value));
                }
                db.setModel(typeCode);
                db.setContact(value);
                db.setNote(StringUtils.trimToEmpty(item.getNote()));
                db.setIsprimary("1".equals(item.getIsprimary()) ? "1" : "0");
                FarmDbFields.initUpdateBean(db, FarmUserContextLoader.getCurrentUser());
                localContactsDao.update(db);
            } else {
                if (localContactsDao.findDup(loginname, typeCode, value, null) != null) {
                    throw new RuntimeException(I18n.msg("该用户已存在相同的?:?", label, value));
                }
                LocalContacts entity = new LocalContacts();
                entity.setLoginname(loginname);
                entity.setModel(typeCode);
                entity.setContact(value);
                entity.setNote(StringUtils.trimToEmpty(item.getNote()));
                entity.setIsprimary("1".equals(item.getIsprimary()) ? "1" : "0");
                entity.setSrckey(NONE);
                FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
                localContactsDao.insert(entity);
                item.setId(entity.getId());
            }
        }
        //4. 首选互斥落库（声明首选的行降格同组他行），随后每组保证恰好一个首选
        for (LocalContactDto item : items) {
            if ("1".equals(item.getIsprimary())) {
                localContactsDao.demotePrimary(loginname, item.getModel(), item.getId());
            }
        }
        for (String model : touchedModels) {
            ensurePrimary(loginname, model);
        }
    }

    // ==================== 级联 ====================

    @Override
    @Transactional
    public void cascadeDeleteByLoginname(String loginname) {
        //先持用户行锁（与各写入口同锁点），堵"级联之后、用户行删除之前并发新增"的漏删窗口
        localUserDao.lockByLoginname(loginname);
        //物理清理（随用户物理删除同事务；逻辑删用户走 reassign 改名跟随，不走这里）
        localContactsDao.delete(DBRule.getInstance("LOGINNAME", loginname, "=").getRules());
    }

    @Override
    @Transactional
    public void reassignByLoginname(String oldLoginname, String newLoginname) {
        if (StringUtils.isBlank(oldLoginname) || StringUtils.isBlank(newLoginname)
                || oldLoginname.equals(newLoginname)) {
            return;
        }
        localContactsDao.reassignLoginname(oldLoginname, newLoginname);
    }

    // ==================== 内部工具 ====================

    private void softDelete(LocalContacts db) {
        db.setState("9");
        FarmDbFields.initUpdateBean(db, FarmUserContextLoader.getCurrentUser());
        localContactsDao.update(db);
    }

    /**
     * 组内保证有且仅有一个首选：已有首选不动；全为普通时把最早行（查询按 CTIME 升序）置首选；
     * 组内无行不处理。
     */
    private void ensurePrimary(String loginname, String model) {
        List<LocalContacts> rows = localContactsDao.findActiveByLoginname(loginname).stream()
                .filter(r -> model.equals(r.getModel()))
                .toList();
        if (rows.isEmpty() || rows.stream().anyMatch(r -> "1".equals(r.getIsprimary()))) {
            return;
        }
        //进入此分支时组内全部为 0，只需把最早行升首选（无其他首选需降格）
        LocalContacts first = rows.get(0);
        first.setIsprimary("1");
        FarmDbFields.initUpdateBean(first, FarmUserContextLoader.getCurrentUser());
        localContactsDao.update(first);
    }

    private long countByModel(List<LocalContacts> rows, String model) {
        return rows.stream().filter(r -> model.equals(r.getModel())).count();
    }

    private LocalContactDto toDto(LocalContacts row) {
        LocalContactDto dto = new LocalContactDto();
        dto.setId(row.getId());
        dto.setLoginname(row.getLoginname());
        dto.setModel(row.getModel());
        ContactType type = parseType(row.getModel());
        dto.setModelLabel(type == null ? row.getModel() : type.getLabel());
        dto.setContact(row.getContact());
        dto.setIsprimary(row.getIsprimary());
        dto.setNote(row.getNote());
        dto.setSrckey(row.getSrckey());
        return dto;
    }

    /** 用户行锁 + 存在校验（FOR UPDATE，写路径按用户串行） */
    private LocalUser lockUser(String loginname) {
        LocalUser user = localUserDao.lockByLoginname(loginname);
        FarmExceptionUtils.throwNullEx(user, I18n.msg("用户不存在:?", loginname));
        return user;
    }

    /** 类型解析：非法码返回 null（展示容错） */
    private ContactType parseType(String code) {
        try {
            return ContactType.fromCode(code);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 类型解析：非法码严格抛业务错误（写路径 fail-closed） */
    private ContactType parseTypeStrict(String code) {
        ContactType type = parseType(code);
        if (type == null) {
            throw new RuntimeException(I18n.msg("联系方式类型不合法:?", code));
        }
        return type;
    }

    /** 值非空 + 去空白 + 按类型正则校验 */
    private String validateValue(ContactType type, String raw) {
        String value = StringUtils.trimToNull(raw);
        if (value == null) {
            throw new RuntimeException(I18n.msg("请填写联系方式值"));
        }
        if (!type.isValid(value)) {
            throw new RuntimeException(I18n.msg("?格式不正确:?", type.getLabel(), value));
        }
        return value;
    }
}
