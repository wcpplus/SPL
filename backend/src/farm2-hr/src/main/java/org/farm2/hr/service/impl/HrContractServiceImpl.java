package org.farm2.hr.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.files.dao.ResourceFileRegisteDao;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ResourceFileRegiste;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.hr.constant.HrDictSeedConstants;
import org.farm2.hr.dao.HrContractDao;
import org.farm2.hr.dao.HrContractRemindDao;
import org.farm2.hr.domain.HrContract;
import org.farm2.hr.dto.HrContractExpire30dDto;
import org.farm2.hr.service.HrContractServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 劳动合同台账实现。
 * 写路径统一按员工行锁（lockByLoginname，照 saveProfile 先例）串行化——并发窗口
 * （台账登记 vs 员工管理弹窗 vs 流程动作）以此收口，不建 (USERKEY,CTNO) 唯一索引。
 * 空值口径：CTEND/CTTERMINATE/SRCKEY 一律 'NONE' 占位（'NONE' 字典序沉底保证临期排序）。
 * 解除/撤销与提醒队列联动：解除→待发 0→9；解除撤销→取消行 9→0 复活（已发行不动）。
 *
 * @author farm2-hr
 */
@Service
public class HrContractServiceImpl implements HrContractServiceInter {

    private static final Logger log = LoggerFactory.getLogger(HrContractServiceImpl.class);

    /** 无值占位（照 hr_emp_position.ENDDATE 先例） */
    public static final String NONE = "NONE";

    /** 允许前端传入的固定规则 key（其余一律拒绝，避免被当列名拼进 SQL） */
    private static final Set<String> ALLOWED_KEYS = Set.of(
            "DEFAULT", "USERKEY", "ORGID", "CTTYPE",
            "CTEND_FROM", "CTEND_TO", "CTTERMINATE_FROM", "CTTERMINATE_TO",
            "EXPIRE_STATUS", "HR_STATUS");

    /** 排序白名单（join 富化列不在 SQL，排序会 unknown-column） */
    private static final Set<String> SORTABLE_FIELDS = Set.of("CTEND", "CTSTART", "CTNO", "CTIME");

    /** EXPIRE_STATUS 合法档位：1 生效中/2 30天内/3 60天内/4 已到期/5 已解除/6 无固定期限（互斥） */
    private static final Set<String> VALID_EXPIRE_STATUS = Set.of("1", "2", "3", "4", "5", "6");

    /** HR_STATUS 合法状态码（与名册口径一致，0 未入职为虚拟分类） */
    private static final Set<String> VALID_STATUS = Set.of("0", "1", "2", "3", "4");

    /** HR_STATUS 缺省：未入职+试用+正式（与员工管理一致） */
    private static final String DEFAULT_STATUS = "0,1,2";

    private static final DateTimeFormatter STRICT_DAY =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HrContractDao hrContractDao;
    private final HrContractRemindDao hrContractRemindDao;
    private final LocalUserDao localUserDao;
    private final LocalOrgDao localOrgDao;
    private final DicEntityServiceInter dicEntityService;
    private final DicTypeServiceInter dicTypeService;
    private final HrEmpStatusClassifier hrEmpStatusClassifier;
    private final ResourceFileServiceInter resourceFileService;
    private final ResourceFileRegisteDao resourceFileRegisteDao;
    private final HrEmpPositionServiceInter hrEmpPositionService;

    public HrContractServiceImpl(HrContractDao hrContractDao,
                                 HrContractRemindDao hrContractRemindDao,
                                 LocalUserDao localUserDao,
                                 LocalOrgDao localOrgDao,
                                 DicEntityServiceInter dicEntityService,
                                 DicTypeServiceInter dicTypeService,
                                 HrEmpStatusClassifier hrEmpStatusClassifier,
                                 ResourceFileServiceInter resourceFileService,
                                 ResourceFileRegisteDao resourceFileRegisteDao,
                                 HrEmpPositionServiceInter hrEmpPositionService) {
        this.hrContractDao = hrContractDao;
        this.hrContractRemindDao = hrContractRemindDao;
        this.localUserDao = localUserDao;
        this.localOrgDao = localOrgDao;
        this.dicEntityService = dicEntityService;
        this.dicTypeService = dicTypeService;
        this.hrEmpStatusClassifier = hrEmpStatusClassifier;
        this.resourceFileService = resourceFileService;
        this.resourceFileRegisteDao = resourceFileRegisteDao;
        this.hrEmpPositionService = hrEmpPositionService;
    }

    // ==================== 写路径 ====================

    @Override
    @Transactional
    public HrContract insertContractEntity(HrContract entity) {
        lockEmployee(entity.getUserkey());
        normalize(entity);
        validate(entity, null);
        if (StringUtils.isBlank(entity.getSrckey())) {
            entity.setSrckey(NONE);
        }
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        hrContractDao.insert(entity);
        //附件注册：新行按 CTFILES 逐文件 submit（锚=合同行 ID）
        submitFiles(entity.getId(), entity.getCtfiles());
        return entity;
    }

    @Override
    @Transactional
    public HrContract editContractEntity(HrContract entity) {
        HrContract db = hrContractDao.findById(entity.getId());
        FarmExceptionUtils.throwNullEx(db, I18n.msg("合同不存在:?", entity.getId()));
        String oldTerminate = db.getCtterminate();
        //白名单复制：行归属 USERKEY 不可改（编辑入口员工锁定）；来源 SRCKEY 不可经编辑覆写
        db.setCttype(entity.getCttype());
        db.setCtno(entity.getCtno());
        db.setCtstart(entity.getCtstart());
        db.setCtend(entity.getCtend());
        db.setCtterminate(entity.getCtterminate());
        db.setCtnote(entity.getCtnote());
        //附件：null=前端未提交不动；其余（含 "[]"）=显式设置（移动语义统一在 update 后收口）
        boolean filesTouched = entity.getCtfiles() != null;
        if (filesTouched) {
            db.setCtfiles(StringUtils.trimToNull(entity.getCtfiles()));
        }
        lockEmployee(db.getUserkey());
        normalize(db);
        validate(db, db.getId());
        FarmDbFields.initUpdateBean(db, FarmUserContextLoader.getCurrentUser());
        hrContractDao.update(db);
        //附件注册移动：旧注册整体注销（保留文件的旧注册同样注销防悬空累积）→ 新值逐文件 submit
        if (filesTouched) {
            resourceFileService.cancelByApp(Farm2RegisteTypeEnum.HR_CONTRACT, db.getId());
            submitFiles(db.getId(), db.getCtfiles());
        }
        //解除/撤销与提醒队列联动：解除→待发取消；解除撤销→取消行复活（已发行不重发）
        boolean nowTerminated = !NONE.equals(db.getCtterminate());
        boolean wasTerminated = oldTerminate != null && !NONE.equals(oldTerminate);
        if (nowTerminated && !wasTerminated) {
            hrContractRemindDao.cancelPending(db.getId());
        } else if (!nowTerminated && wasTerminated) {
            hrContractRemindDao.reviveCancelled(db.getId());
        }
        return db;
    }

    @Override
    @Transactional
    public void delContract(String id) {
        HrContract db = hrContractDao.findById(id);
        FarmExceptionUtils.throwNullEx(db, I18n.msg("合同不存在:?", id));
        db.setState("9");
        FarmDbFields.initUpdateBean(db, FarmUserContextLoader.getCurrentUser());
        hrContractDao.update(db);
        hrContractRemindDao.cancelPending(id);
        //附件归属整体注销（文件有其他归属时仍 active，引用计数语义）
        resourceFileService.cancelByApp(Farm2RegisteTypeEnum.HR_CONTRACT, id);
    }

    @Override
    public HrContract getContractById(String id) {
        return hrContractDao.findById(id);
    }

    @Override
    public List<HrContract> getContracts(DataQuery query) {
        return hrContractDao.queryData(query.setCount(false)).getData(HrContract.class);
    }

    @Override
    public int getContractNum(DataQuery query) {
        return hrContractDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrContractDao.countData(query);
    }

    // ==================== 台账查询 ====================

    @Override
    public DataResult searchContract(DataQuery query) {
        //1. 规则白名单（fail-closed）
        for (QueryRule rule : query.getRules()) {
            if (rule instanceof DBRule dbRule && !ALLOWED_KEYS.contains(dbRule.getKey())) {
                throw new RuntimeException(I18n.msg("合同台账不支持的查询条件:?", dbRule.getKey()));
            }
        }
        //2. 取走维度规则（default 关键字留给 setRuleAsSql；维度不能以裸列名流入 SQL）
        String cttype = takeRule(query, "CTTYPE");
        String endFrom = takeRule(query, "CTEND_FROM");
        String endTo = takeRule(query, "CTEND_TO");
        String termFrom = takeRule(query, "CTTERMINATE_FROM");
        String termTo = takeRule(query, "CTTERMINATE_TO");
        String expireStatus = takeRule(query, "EXPIRE_STATUS");
        String hrStatus = takeRule(query, "HR_STATUS");
        String orgid = takeRule(query, "ORGID");
        String userkey = takeRule(query, "USERKEY");

        //3. 排序白名单 + 默认 CTEND 升序（'NONE' 字典序沉底，临期在前）
        query.getSorts().removeIf(sort -> sort.getField() == null
                || !SORTABLE_FIELDS.contains(sort.getField().toUpperCase()));
        query.addDefaultSort(new DBSort("CTEND", DBSort.SORT_TYPE.ASC));

        //4. 基础规则：有效合同强排
        query.addRule(new DBRule("A.STATE", "1", "="));
        if (StringUtils.isNotBlank(userkey)) {
            query.addRule(new DBRule("A.USERKEY", userkey.trim(), "="));
        }
        if (StringUtils.isNotBlank(orgid)) {
            LocalOrg org = localOrgDao.findById(orgid.trim());
            FarmExceptionUtils.throwNullEx(org, I18n.msg("机构不存在:?", orgid));
            query.addRule(new SqlRule(" and (C.TREECODE like ?)", org.getTreecode() + "%"));
        }
        if (StringUtils.isNotBlank(cttype)) {
            query.addRule(new WhereInRule("A.CTTYPE", new HashSet<>(splitValues(cttype))));
        }
        //到期/解除日区间：显式排除 'NONE' 占位行（'N'>'9'，裸 >= 会误命中无固定期限）
        if (StringUtils.isNotBlank(endFrom) || StringUtils.isNotBlank(endTo)) {
            query.addRule(new SqlRule(" and A.CTEND<>?", NONE));
        }
        if (StringUtils.isNotBlank(endFrom)) {
            query.addRule(new DBRule("A.CTEND", endFrom.trim(), ">="));
        }
        if (StringUtils.isNotBlank(endTo)) {
            query.addRule(new DBRule("A.CTEND", endTo.trim(), "<="));
        }
        if (StringUtils.isNotBlank(termFrom) || StringUtils.isNotBlank(termTo)) {
            query.addRule(new SqlRule(" and A.CTTERMINATE<>?", NONE));
        }
        if (StringUtils.isNotBlank(termFrom)) {
            query.addRule(new DBRule("A.CTTERMINATE", termFrom.trim(), ">="));
        }
        if (StringUtils.isNotBlank(termTo)) {
            query.addRule(new DBRule("A.CTTERMINATE", termTo.trim(), "<="));
        }
        //EXPIRE_STATUS 六档互斥条件段（多选=OR；today 服务端算）
        if (StringUtils.isNotBlank(expireStatus)) {
            query.addRule(buildExpireStatusRule(expireStatus));
        }
        //HR_STATUS：状态分类器单点圈集合（与员工管理共源；默认 0,1,2）
        Set<String> userkeys = new HashSet<>(hrEmpStatusClassifier.load()
                .userkeysByStatuses(parseStatusCodes(hrStatus)));
        query.addRule(new WhereInRule("A.USERKEY", userkeys));

        //5. join 联查（合同 A × 用户 B × 机构 C，物理分页 + count 共 WHERE）
        DataResult result = hrContractDao.queryData(query);
        //6. 当前页富化：字典翻译/主岗位/剩余天数/状态档/附件元数据
        enrichRows(result);
        return result;
    }

    @Override
    public DataResult searchMyContracts(String loginname, DataQuery query) {
        //1. 自助通道防越权：前端规则整体丢弃（含可能伪造的 USERKEY/ORGID），身份只认登录上下文
        query.getRules().clear();
        //2. 排序白名单（与台账同口径），默认 CTSTART 降序（详情窗最新合同在前）
        query.getSorts().removeIf(sort -> sort.getField() == null
                || !SORTABLE_FIELDS.contains(sort.getField().toUpperCase()));
        query.addDefaultSort(new DBSort("CTSTART", DBSort.SORT_TYPE.DESC));
        //3. 强制条件：有效行 + 本人；不走 HR_STATUS 分类器，离职/退休员工同样可见本人合同
        query.addRule(new DBRule("A.STATE", "1", "="));
        query.addRule(new DBRule("A.USERKEY", loginname, "="));
        //4. 同一条 join 联查 + 同一套富化（字典名/状态档/附件元数据），返回行与台账同构
        DataResult result = hrContractDao.queryData(query);
        enrichRows(result);
        return result;
    }

    // ==================== 富化 ====================

    /** 当前页富化（≤ pageSize 行）：CTTYPENAME 字典名、POSITIONNAME 主岗、DAYSLEFT、EXPIRESTATUS、FILES 附件元数据 */
    private void enrichRows(DataResult result) {
        List<Map<String, Object>> rows = result.getData();
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Map<String, String> typeNames = loadContractTypeNames();
        //主岗位（本页员工，照名册 enrichRows 口径）
        Map<String, Map<String, Object>> mains = new HashMap<>();
        List<String> pageKeys = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object key = row.get("USERKEY");
            if (key != null && !"null".equals(String.valueOf(key))) {
                pageKeys.add(String.valueOf(key));
            }
        }
        if (!pageKeys.isEmpty()) {
            for (Map<String, Object> m : hrEmpPositionService.getCurrentMainsInfo(pageKeys)) {
                Object userkey = m.get("USERKEY");
                if (userkey != null) {
                    mains.put(String.valueOf(userkey), m);
                }
            }
        }
        //附件注册行一次批量反解（TYPE=HR_CONTRACT，APPID IN 本页行 ID）
        Map<String, List<Map<String, Object>>> filesByRow = resolveFilesByRowIds(rows);
        String today = today();
        for (Map<String, Object> row : rows) {
            row.put("CTTYPENAME", typeNames.getOrDefault(String.valueOf(row.get("CTTYPE")), ""));
            Map<String, Object> main = mains.get(String.valueOf(row.get("USERKEY")));
            Object positionName = main == null ? null : main.get("POSITIONNAME");
            row.put("POSITIONNAME", positionName == null ? "—" : String.valueOf(positionName));
            row.put("EXPIRESTATUS", expireStatusCode(String.valueOf(row.get("CTEND")),
                    String.valueOf(row.get("CTTERMINATE")), today));
            row.put("DAYSLEFT", daysLeft(String.valueOf(row.get("CTEND")),
                    String.valueOf(row.get("CTTERMINATE")), today));
            row.put("FILES", filesByRow.getOrDefault(String.valueOf(row.get("ID")), List.of()));
        }
    }

    /** 批量附件反解：注册行 (TYPE=HR_CONTRACT, APPID IN 行ids) → 文件元数据按行分组（只回 STATE=1 正式文件） */
    private Map<String, List<Map<String, Object>>> resolveFilesByRowIds(List<Map<String, Object>> rows) {
        Map<String, List<Map<String, Object>>> filesByRow = new HashMap<>();
        Set<String> rowIds = new HashSet<>();
        for (Map<String, Object> row : rows) {
            Object id = row.get("ID");
            if (id != null) {
                rowIds.add(String.valueOf(id));
            }
        }
        if (rowIds.isEmpty()) {
            return filesByRow;
        }
        for (ResourceFileRegiste registe : resourceFileRegisteDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("TYPE", Farm2RegisteTypeEnum.HR_CONTRACT.name(), "="))
                        .addRule(new WhereInRule("APPID", rowIds))
                        .setCount(false).setPageSizeAll())
                .getData(ResourceFileRegiste.class)) {
            ResourceFile file = resourceFileService.getResourceFileById(registe.getFileid(), false);
            if (file == null || !"1".equals(file.getState())) {
                continue;
            }
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("id", file.getId());
            node.put("title", file.getTitle());
            node.put("filename", file.getFilename());
            node.put("exname", file.getExname());
            node.put("filesize", file.getFilesize());
            filesByRow.computeIfAbsent(registe.getAppid(), k -> new ArrayList<>()).add(node);
        }
        return filesByRow;
    }

    /** 单行附件反解（详情端点回显用） */
    @Override
    public List<Map<String, Object>> resolveRowFiles(String rowId) {
        Map<String, Object> row = new HashMap<>();
        row.put("ID", rowId);
        return resolveFilesByRowIds(List.of(row)).getOrDefault(rowId, List.of());
    }

    /** 按来源键查有效合同行（D10 动作幂等锚） */
    @Override
    public HrContract getContractBySrckey(String srckey) {
        return hrContractDao.findBySrckey(srckey);
    }

    @Override
    public HrContractExpire30dDto countExpiringUsers30d(Collection<String> activeUserKeys) {
        if (activeUserKeys == null || activeUserKeys.isEmpty()) {
            return new HrContractExpire30dDto(0, null);
        }
        String today = today();
        Map<String, Object> row = hrContractDao.countExpiring30d(today, plusDays(today, 30), activeUserKeys);
        Object nearest = row.get("NEAREST");
        return new HrContractExpire30dDto(
                row.get("CNT") == null ? 0 : ((Number) row.get("CNT")).intValue(),
                nearest == null ? null : String.valueOf(nearest));
    }

    @Override
    public int countExpiringContracts60d(Collection<String> activeUserKeys) {
        if (activeUserKeys == null || activeUserKeys.isEmpty()) {
            return 0;
        }
        String today = today();
        return hrContractDao.countExpiring60dByContract(today, plusDays(today, 60), activeUserKeys);
    }

    /** 状态档现算（与 buildExpireStatusRule 六档互斥口径一致）：1生效中/2 30天内/3 60天内/4已到期/5已解除/6无固定期限 */
    private String expireStatusCode(String ctend, String ctterminate, String today) {
        if (!NONE.equals(ctterminate)) {
            return "5";
        }
        if (NONE.equals(ctend)) {
            return "6";
        }
        if (ctend.compareTo(today) <= 0) {
            return "4";
        }
        if (ctend.compareTo(plusDays(today, 30)) <= 0) {
            return "2";
        }
        if (ctend.compareTo(plusDays(today, 60)) <= 0) {
            return "3";
        }
        return "1";
    }

    /** 剩余天数（已解除/无固定期限为 null） */
    private Long daysLeft(String ctend, String ctterminate, String today) {
        if (!NONE.equals(ctterminate) || NONE.equals(ctend)) {
            return null;
        }
        return ChronoUnit.DAYS.between(LocalDate.parse(today, DateTimeFormatter.BASIC_ISO_DATE),
                LocalDate.parse(ctend, DateTimeFormatter.BASIC_ISO_DATE));
    }

    /** 合同类型字典 keyid→名称（与档案校验同链路；加载失败返回空映射落原值显示） */
    private Map<String, String> loadContractTypeNames() {
        Map<String, String> names = new HashMap<>();
        try {
            DicEntity entity = dicEntityService.getDicEntityByKeyId(HrDictSeedConstants.DICT_CONTRACT_TYPE);
            if (entity == null) {
                return names;
            }
            for (DicType item : dicTypeService.getDicTypes(DataQuery.getInstance()
                    .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                    .setCount(false).setPageSizeAll())) {
                names.put(item.getKeyid(), item.getName());
            }
        } catch (Exception e) {
            log.warn("[合同台账] 类型字典加载失败（落原值显示）: {}", e.getMessage());
        }
        return names;
    }

    /** 附件注册：CTFILES JSON 数组逐文件 submit（锚=合同行 ID；submit 自带删旧插新幂等） */
    private void submitFiles(String rowId, String ctfiles) {
        for (String fileid : parseFileIds(ctfiles)) {
            resourceFileService.submit(fileid, Farm2RegisteTypeEnum.HR_CONTRACT, rowId);
        }
    }

    /** CTFILES JSON 数组解析：null/空白=无附件；非 JSON 数组格式抛业务错误（fail-closed） */
    private List<String> parseFileIds(String ctfiles) {
        if (StringUtils.isBlank(ctfiles) || "[]".equals(ctfiles.trim())) {
            return List.of();
        }
        try {
            List<?> raw = MAPPER.readValue(ctfiles, List.class);
            List<String> ids = new ArrayList<>();
            for (Object item : raw) {
                if (item != null && StringUtils.isNotBlank(String.valueOf(item))) {
                    ids.add(String.valueOf(item).trim());
                }
            }
            return ids;
        } catch (Exception e) {
            throw new RuntimeException(I18n.msg("合同附件数据格式错误（须为文件id的JSON数组）"));
        }
    }

    /**
     * EXPIRE_STATUS 六档互斥条件段（参数化防注入）：
     * 5 已解除 > 6 无固定 > 4 已到期(<=today) > 2 30天内 > 3 60天内 > 1 生效中。
     * 档 1-4 一律带 CTTERMINATE='NONE'（v0.19 门户批修复）：已解除合同富化显档 5，
     * 筛选 1-4 档不得再把它捞出，保证筛选与展示口径一致。
     */
    private SqlRule buildExpireStatusRule(String raw) {
        String today = today();
        String day30 = plusDays(today, 30);
        String day60 = plusDays(today, 60);
        List<String> segs = new ArrayList<>();
        List<String> paras = new ArrayList<>();
        for (String code : splitValues(raw)) {
            if (!VALID_EXPIRE_STATUS.contains(code)) {
                throw new RuntimeException(I18n.msg("合同状态条件不合法:?", code));
            }
            switch (code) {
                case "1" -> {
                    segs.add("(A.CTEND<>? AND A.CTTERMINATE=? AND A.CTEND>?)");
                    paras.add(NONE);
                    paras.add(NONE);
                    paras.add(day60);
                }
                case "2" -> {
                    segs.add("(A.CTEND<>? AND A.CTTERMINATE=? AND A.CTEND>? AND A.CTEND<=?)");
                    paras.add(NONE);
                    paras.add(NONE);
                    paras.add(today);
                    paras.add(day30);
                }
                case "3" -> {
                    segs.add("(A.CTEND<>? AND A.CTTERMINATE=? AND A.CTEND>? AND A.CTEND<=?)");
                    paras.add(NONE);
                    paras.add(NONE);
                    paras.add(day30);
                    paras.add(day60);
                }
                case "4" -> {
                    segs.add("(A.CTEND<>? AND A.CTTERMINATE=? AND A.CTEND<=?)");
                    paras.add(NONE);
                    paras.add(NONE);
                    paras.add(today);
                }
                case "5" -> {
                    segs.add("(A.CTTERMINATE<>?)");
                    paras.add(NONE);
                }
                default -> {
                    segs.add("(A.CTEND=? AND A.CTTERMINATE=?)");
                    paras.add(NONE);
                    paras.add(NONE);
                }
            }
        }
        return new SqlRule(" and (" + String.join(" or ", segs) + ")", paras);
    }

    // ==================== 校验与归一 ====================

    /** 员工行锁 + 存在校验（FOR UPDATE，照 saveProfile 口径，按员工串行化写路径） */
    private LocalUser lockEmployee(String userkey) {
        LocalUser emp = localUserDao.lockByLoginname(userkey);
        FarmExceptionUtils.throwNullEx(emp, I18n.msg("员工不存在:?", userkey));
        return emp;
    }

    /** 空值归一：CTEND/CTTERMINATE 空白→'NONE'；各字段 trim */
    private void normalize(HrContract entity) {
        entity.setCttype(StringUtils.trimToEmpty(entity.getCttype()));
        entity.setCtno(StringUtils.trimToEmpty(entity.getCtno()));
        entity.setCtstart(StringUtils.trimToEmpty(entity.getCtstart()));
        entity.setCtend(NONE.equals(StringUtils.trimToEmpty(entity.getCtend())) || StringUtils.isBlank(entity.getCtend())
                ? NONE : entity.getCtend().trim());
        entity.setCtterminate(NONE.equals(StringUtils.trimToEmpty(entity.getCtterminate())) || StringUtils.isBlank(entity.getCtterminate())
                ? NONE : entity.getCtterminate().trim());
        entity.setCtnote(StringUtils.trimToEmpty(entity.getCtnote()));
    }

    /** 行级校验：编号同员工唯一/日期历法/先后关系/字典项合法（excludeId 编辑场景排除自身） */
    private void validate(HrContract entity, String excludeId) {
        if (StringUtils.isBlank(entity.getCtno())) {
            throw new RuntimeException(I18n.msg("请填写合同编号"));
        }
        if (StringUtils.isBlank(entity.getCttype())) {
            throw new RuntimeException(I18n.msg("请选择合同类型"));
        }
        String start = entity.getCtstart();
        if (StringUtils.isBlank(start) || !isValidDay(start)) {
            throw new RuntimeException(I18n.msg("签订/起始日期须为8位真实日历日期(yyyyMMdd)"));
        }
        if (!NONE.equals(entity.getCtend())) {
            if (!isValidDay(entity.getCtend())) {
                throw new RuntimeException(I18n.msg("到期日期须为8位真实日历日期(yyyyMMdd)"));
            }
            if (entity.getCtend().compareTo(start) < 0) {
                throw new RuntimeException(I18n.msg("到期日期不能早于签订/起始日期"));
            }
        }
        if (!NONE.equals(entity.getCtterminate())) {
            if (!isValidDay(entity.getCtterminate())) {
                throw new RuntimeException(I18n.msg("解除/终止日期须为8位真实日历日期(yyyyMMdd)"));
            }
            if (entity.getCtterminate().compareTo(start) < 0) {
                throw new RuntimeException(I18n.msg("解除/终止日期不能早于签订/起始日期"));
            }
        }
        if (!isValidDicItem(entity.getCttype())) {
            throw new RuntimeException(I18n.msg("合同类型不在字典 HR_CONTRACT_TYPE 的合法项中:?", entity.getCttype()));
        }
        String dup = hrContractDao.findDupId(entity.getUserkey(), entity.getCtno(), excludeId);
        if (dup != null) {
            throw new RuntimeException(I18n.msg("该员工已存在同编号的合同:?", entity.getCtno()));
        }
    }

    /** 8 位真实日历校验（STRICT，照档案 validateDate 口径） */
    private boolean isValidDay(String day) {
        if (day == null || day.length() != 8) {
            return false;
        }
        try {
            LocalDate.parse(day, STRICT_DAY);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 字典项合法：实体缺失（配置问题）或项缺失均视为不合法（fail-closed，早暴露） */
    private boolean isValidDicItem(String keyid) {
        try {
            DicEntity entity = dicEntityService.getDicEntityByKeyId(HrDictSeedConstants.DICT_CONTRACT_TYPE);
            if (entity == null) {
                log.warn("[合同台账] 字典 HR_CONTRACT_TYPE 不存在，请联系管理员配置");
                return false;
            }
            for (DicType item : dicTypeService.getDicTypes(DataQuery.getInstance()
                    .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                    .setCount(false).setPageSizeAll())) {
                if (item.getKeyid().equals(keyid)) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            log.warn("[合同台账] 字典校验异常: {}", e.getMessage());
            return false;
        }
    }

    // ==================== 工具 ====================

    /** 取规则值并从查询移除（维度 key 不能以裸列名流入 SQL） */
    private String takeRule(DataQuery query, String key) {
        Object value = query.getRuleValue(key);
        query.removeRule(key);
        return value == null ? null : String.valueOf(value);
    }

    /** 逗号串拆值（去空白），空串返回空列表 */
    private List<String> splitValues(String raw) {
        List<String> values = new ArrayList<>();
        for (String part : raw.split(",")) {
            if (StringUtils.isNotBlank(part)) {
                values.add(part.trim());
            }
        }
        return values;
    }

    /** HR_STATUS 解析；缺失/全非法回退默认 未入职+试用+正式（与名册一致） */
    private Set<String> parseStatusCodes(String raw) {
        Set<String> codes = new HashSet<>();
        if (StringUtils.isNotBlank(raw)) {
            for (String part : raw.split(",")) {
                if (VALID_STATUS.contains(part.trim())) {
                    codes.add(part.trim());
                }
            }
        }
        if (codes.isEmpty()) {
            codes.addAll(List.of(DEFAULT_STATUS.split(",")));
        }
        return codes;
    }

    private static String today() {
        return LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    private static String plusDays(String yyyymmdd, int days) {
        return LocalDate.parse(yyyymmdd, DateTimeFormatter.BASIC_ISO_DATE)
                .plusDays(days)
                .format(DateTimeFormatter.BASIC_ISO_DATE);
    }
}
