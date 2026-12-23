package org.farm2.hr.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.form.service.impl.FormBuiltinOptions;
import org.farm2.form.service.impl.FormFieldType;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.dao.HrEmpProfileValueDao;
import org.farm2.hr.dto.HrProfileDistItemDto;
import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalUserListQuerySupport;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 员工管理查询实现。
 * 处理顺序：规则白名单校验（固定 key + PF_ 动态档案前缀）→ 取走 HR 维度/PF 规则 → 排序白名单
 * → 共享装配（STATE 强排/机构子树/关键字）→ 维度集合求交集翻译为 LOGINNAME IN → 共源用户查询
 * → 当前页 HR 富化（岗位/状态 + profileFields 动态档案列）。
 *
 * @author SPL
 */
@Service
public class HrEmpRosterServiceImpl implements HrEmpRosterServiceInter {

    private static final Logger log = LoggerFactory.getLogger(HrEmpRosterServiceImpl.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 允许前端传入的固定规则 key（PF_ 前缀动态 key 另行校验；其余一律拒绝，避免被当列名拼进 SQL） */
    private static final Set<String> ALLOWED_KEYS = Set.of(
            "DEFAULT", "ORGID",
            "HR_STATUS", "POSITIONID", "SERIESID", "LEVELID", "DUTYID",
            "ENTRYDATE_FROM", "ENTRYDATE_TO");

    /** 动态档案规则 key 前缀：PF_&lt;fieldkey&gt; / PF_&lt;fieldkey&gt;_FROM / PF_&lt;fieldkey&gt;_TO */
    private static final String PF_PREFIX = "PF_";
    private static final String PF_FROM_SUFFIX = "_FROM";
    private static final String PF_TO_SUFFIX = "_TO";

    /** 档案字段可筛选类型：文本/多行、数字、日期、字典单/多选、选项单/多选、机构、身份证、性别、学历 */
    private static final Set<String> PF_FILTERABLE_TYPES = Set.of(
            FormFieldType.TEXT, FormFieldType.TEXTAREA, FormFieldType.NUMBER, FormFieldType.DATE,
            FormFieldType.DIC_SINGLE, FormFieldType.DIC_MULTI,
            FormFieldType.OPTION_SINGLE, FormFieldType.OPTION_MULTI, FormFieldType.ORG_PICK,
            FormFieldType.ID_CARD, FormFieldType.GENDER, FormFieldType.EDUCATION,
            FormFieldType.BIRTHDAY, FormFieldType.NATIVE_PLACE);

    /** 档案字段可成列类型（与可筛选一致；附件/人员/岗位/静态/用户详情/明细列不成列） */
    private static final Set<String> PROFILE_COLUMN_TYPES = PF_FILTERABLE_TYPES;

    /** 值翻译类字段（字典/选项/内禀选项）：等值筛选为多值逗号串，任一命中 */
    private static final Set<String> PF_VALUE_TYPES = Set.of(
            FormFieldType.DIC_SINGLE, FormFieldType.DIC_MULTI,
            FormFieldType.OPTION_SINGLE, FormFieldType.OPTION_MULTI, FormFieldType.ORG_PICK,
            FormFieldType.GENDER, FormFieldType.EDUCATION, FormFieldType.NATIVE_PLACE);

    /** 区间类字段（数字/日期）：仅支持 FROM/TO 形态 */
    private static final Set<String> PF_RANGE_TYPES = Set.of(FormFieldType.NUMBER, FormFieldType.DATE,
            FormFieldType.BIRTHDAY);

    /** 可排序字段白名单：仅用户/机构 SQL 列；HR 富化列与动态列均为分页后内存补齐，排序会 unknown-column */
    private static final Set<String> SORTABLE_FIELDS = Set.of(
            "NAME", "LOGINNAME", "STATE", "TYPE", "CTIME", "LOGINTIME", "ORGNAME");

    /** 合法任职状态码（0 未入职为虚拟分类） */
    private static final Set<String> VALID_STATUS = Set.of("0", "1", "2", "3", "4");

    /** HR_STATUS 缺省值：未入职 + 试用 + 正式（新建账号未办入职的人默认可见，离职/退休需主动勾选） */
    private static final String DEFAULT_STATUS = "0,1,2";

    private final LocalUserServiceInter localUserService;
    private final LocalUserListQuerySupport localUserListQuerySupport;
    private final HrEmpStatusClassifier hrEmpStatusClassifier;
    private final HrEmpPositionDao hrEmpPositionDao;
    private final HrEmpPositionServiceInter hrEmpPositionService;
    private final HrEmpProfileValueDao hrEmpProfileValueDao;
    private final FormDefineServiceInter formDefineService;
    private final FormVersionServiceInter formVersionService;
    private final FormGroupDao formGroupDao;
    private final FormFieldDao formFieldDao;
    private final DicEntityServiceInter dicEntityService;
    private final DicTypeServiceInter dicTypeService;
    private final LocalOrgDao localOrgDao;

    public HrEmpRosterServiceImpl(LocalUserServiceInter localUserService,
                                  LocalUserListQuerySupport localUserListQuerySupport,
                                  HrEmpStatusClassifier hrEmpStatusClassifier,
                                  HrEmpPositionDao hrEmpPositionDao,
                                  HrEmpPositionServiceInter hrEmpPositionService,
                                  HrEmpProfileValueDao hrEmpProfileValueDao,
                                  FormDefineServiceInter formDefineService,
                                  FormVersionServiceInter formVersionService,
                                  FormGroupDao formGroupDao,
                                  FormFieldDao formFieldDao,
                                  DicEntityServiceInter dicEntityService,
                                  DicTypeServiceInter dicTypeService,
                                  LocalOrgDao localOrgDao) {
        this.localUserService = localUserService;
        this.localUserListQuerySupport = localUserListQuerySupport;
        this.hrEmpStatusClassifier = hrEmpStatusClassifier;
        this.hrEmpPositionDao = hrEmpPositionDao;
        this.hrEmpPositionService = hrEmpPositionService;
        this.hrEmpProfileValueDao = hrEmpProfileValueDao;
        this.formDefineService = formDefineService;
        this.formVersionService = formVersionService;
        this.formGroupDao = formGroupDao;
        this.formFieldDao = formFieldDao;
        this.dicEntityService = dicEntityService;
        this.dicTypeService = dicTypeService;
        this.localOrgDao = localOrgDao;
    }

    @Override
    public DataResult searchRoster(DataQuery query, List<String> profileFields) {
        return searchRoster(query, profileFields, null);
    }

    @Override
    public DataResult searchRoster(DataQuery query, List<String> profileFields,
                                   java.util.Collection<String> limitUserkeys) {
        //发布模板字段（PF 校验与动态列过滤共用；模板缺席时 PF/动态列全部失效但固定维度可用）
        Map<String, FormField> scalarFields = loadScalarFields();

        //1. 规则白名单（fail-closed）：固定 key 白名单 + PF_ 动态 key 单独收集校验
        Map<String, DBRule> pfRules = new LinkedHashMap<>();//key(含PF_前缀与_FROM/_TO) -> 原规则（保 value 与 compara）
        for (QueryRule rule : query.getRules()) {
            if (!(rule instanceof DBRule dbRule)) {
                continue;
            }
            if (dbRule.getKey().startsWith(PF_PREFIX)) {
                pfRules.put(dbRule.getKey(), dbRule);
                continue;
            }
            if (!ALLOWED_KEYS.contains(dbRule.getKey())) {
                throw new RuntimeException(I18n.msg("员工管理不支持的查询条件:?", dbRule.getKey()));
            }
        }

        //2. 取走 HR 维度规则（机构 ORGID/关键字 default 留给共享装配器；PF 规则随后统一翻译）
        String hrStatus = takeRule(query, "HR_STATUS");
        String positionId = takeRule(query, "POSITIONID");
        String seriesId = takeRule(query, "SERIESID");
        String levelId = takeRule(query, "LEVELID");
        String dutyId = takeRule(query, "DUTYID");
        String entryFrom = takeRule(query, "ENTRYDATE_FROM");
        String entryTo = takeRule(query, "ENTRYDATE_TO");
        pfRules.keySet().forEach(query::removeRule);

        //3. 排序白名单：富化列/动态列排序请求静默丢弃（前端也不挂 sortable，双保险）。
        //   用户表带机构 join（别名 B 也有 CTIME/STATE 等同名列），排序字段允许带主表别名 A. 防歧义
        query.getSorts().removeIf(sort -> sort.getField() == null
                || !SORTABLE_FIELDS.contains(stripMainAlias(sort.getField())));

        //4. 共享装配：强制排除 STATE=9、ORGID 子树、关键字、默认排序（ROLEID 员工管理不支持）
        localUserListQuerySupport.configure(query, true);

        //5. HR 维度 → userkey 集合，多维度交集
        HrEmpStatusClassifier.Snapshot snapshot = hrEmpStatusClassifier.load();
        Set<String> userkeys = new HashSet<>(snapshot.userkeysByStatuses(parseStatusCodes(hrStatus)));
        if (StringUtils.isNotBlank(positionId)) {
            userkeys.retainAll(hrEmpPositionDao.findUserKeysByPositionId(positionId.trim()));
        }
        if (StringUtils.isNotBlank(seriesId)) {
            userkeys.retainAll(hrEmpPositionDao.findUserKeysBySeriesId(seriesId.trim()));
        }
        if (StringUtils.isNotBlank(levelId)) {
            userkeys.retainAll(hrEmpPositionDao.findUserKeysByLevelId(levelId.trim()));
        }
        if (StringUtils.isNotBlank(dutyId)) {
            userkeys.retainAll(hrEmpPositionDao.findUserKeysByDutyId(dutyId.trim()));
        }
        if (StringUtils.isNotBlank(entryFrom) || StringUtils.isNotBlank(entryTo)) {
            userkeys.retainAll(snapshot.userkeysByEntryDate(
                    StringUtils.trimToNull(entryFrom), StringUtils.trimToNull(entryTo)));
        }
        //5.1 动态档案条件（PF_）翻译成集合并参与交集
        applyProfileFilters(userkeys, pfRules, scalarFields);
        //5.2 门户内部集合收敛（如本月离职预置；该集合不来自 HTTP 规则，仅服务端装配传入）
        if (limitUserkeys != null) {
            userkeys.retainAll(new HashSet<>(limitUserkeys));
        }
        //空集合由 WhereInRule 自动兜底为 IN ('NONE')；维度间 AND 交集，count 与数据共用同一 WHERE
        query.addRule(new WhereInRule("LOGINNAME", userkeys));

        //6. 共源用户查询（用户表 left join 机构表，物理分页 + count）
        DataResult result = localUserService.searchLocalUser(query);

        //7. 当前页 HR 富化（≤ pageSize 人；维度名 N+1 仅限本页）+ 动态档案列
        enrichRows(result, snapshot);
        enrichProfileColumns(result, profileFields, scalarFields);
        return result;
    }

    /**排序字段去主表别名 A. 后做白名单匹配（仅放行 A.，其他前缀剥离后自然失配被丢弃） */
    private static String stripMainAlias(String field) {
        String f = field.trim().toUpperCase();
        return f.startsWith("A.") ? f.substring(2) : f;
    }

    /** 当前发布模板的标量字段（fieldkey→定义，保持模板字段顺序；明细组列/不可成列类型已排除；模板缺席返回空 map） */
    private Map<String, FormField> loadScalarFields() {
        Map<String, FormField> result = new LinkedHashMap<>();
        FormVersion template = getPublishedTemplate();
        if (template == null) {
            return result;
        }
        Set<String> detailGroupIds = new HashSet<>();
        for (FormGroup group : formGroupDao.findByVersionid(template.getId())) {
            if ("2".equals(group.getGtype())) {
                detailGroupIds.add(group.getId());
            }
        }
        for (FormField field : formFieldDao.findByVersionid(template.getId())) {
            if (detailGroupIds.contains(field.getGroupid())
                    || !PROFILE_COLUMN_TYPES.contains(field.getFieldtype())) {
                continue;
            }
            result.put(field.getFieldkey(), field);
        }
        return result;
    }

    private FormVersion getPublishedTemplate() {
        org.farm2.form.domain.FormDefine define = formDefineService.getByKey("HR_EMP_PROFILE");
        if (define == null) {
            return null;
        }
        return formVersionService.getPublishedRow(define.getId());
    }

    /** PF_ 动态条件翻译：按 fieldkey 归组（等值/like 与 FROM/TO 共用一次查询），逐维度 retainAll 交集 */
    private void applyProfileFilters(Set<String> userkeys, Map<String, DBRule> pfRules,
                                     Map<String, FormField> scalarFields) {
        if (pfRules.isEmpty()) {
            return;
        }
        //fieldkey → {value(等值/like), from, to, compara}
        Map<String, PfCondition> conditions = new LinkedHashMap<>();
        for (Map.Entry<String, DBRule> entry : pfRules.entrySet()) {
            String key = entry.getKey();
            DBRule rule = entry.getValue();
            String raw = rule.getValue() == null ? null : String.valueOf(rule.getValue());
            String fieldkey;
            String kind;
            if (key.endsWith(PF_FROM_SUFFIX)) {
                fieldkey = key.substring(PF_PREFIX.length(), key.length() - PF_FROM_SUFFIX.length());
                kind = "FROM";
            } else if (key.endsWith(PF_TO_SUFFIX)) {
                fieldkey = key.substring(PF_PREFIX.length(), key.length() - PF_TO_SUFFIX.length());
                kind = "TO";
            } else {
                fieldkey = key.substring(PF_PREFIX.length());
                kind = "EQ";
            }
            FormField field = findByKeyIgnoreCase(scalarFields, fieldkey);
            if (field == null || !PF_FILTERABLE_TYPES.contains(field.getFieldtype())) {
                throw new RuntimeException(I18n.msg("员工管理不支持的档案查询条件:?", fieldkey));
            }
            PfCondition cond = conditions.computeIfAbsent(fieldkey, k -> new PfCondition(field));
            switch (kind) {
                case "EQ" -> {
                    cond.value = raw;
                    cond.compara = rule.getCompara();
                }
                case "FROM" -> cond.from = raw;
                default -> cond.to = raw;
            }
        }
        for (PfCondition cond : conditions.values()) {
            userkeys.retainAll(translateProfileFilter(cond));
        }
    }

    /** 单个 PF 条件 → 员工集合（类型与 compara 严格校验，不匹配直接拒绝） */
    private Set<String> translateProfileFilter(PfCondition cond) {
        String type = cond.field.getFieldtype();
        String where = "档案字段「" + cond.field.getName() + "」";
        if (PF_RANGE_TYPES.contains(type)) {
            boolean hasRange = StringUtils.isNotBlank(cond.from) || StringUtils.isNotBlank(cond.to);
            if (StringUtils.isNotBlank(cond.value) || !hasRange) {
                throw new RuntimeException(where + "为数字/日期类型，请使用区间条件（FROM/TO）");
            }
            List<String> keys = hrEmpProfileValueDao.findUserKeysByProfileRange(
                    cond.field.getFieldkey(), trimToNull(cond.from), trimToNull(cond.to));
            return new HashSet<>(keys);
        }
        if (StringUtils.isBlank(cond.value)) {
            throw new RuntimeException(where + "条件值不能为空");
        }
        if (PF_VALUE_TYPES.contains(type)) {
            if (!"=".equals(cond.compara)) {
                throw new RuntimeException(where + "请使用等值条件（=）");
            }
            List<String> values = new ArrayList<>();
            for (String part : cond.value.split(",")) {
                if (StringUtils.isNotBlank(part)) {
                    values.add(part.trim());
                }
            }
            return new HashSet<>(hrEmpProfileValueDao.findUserKeysByProfileValues(
                    cond.field.getFieldkey(), values));
        }
        //文本/多行：like 模糊
        if (!"LIKE".equals(cond.compara)) {
            throw new RuntimeException(where + "为文本类型，请使用模糊条件（like）");
        }
        return new HashSet<>(hrEmpProfileValueDao.findUserKeysByProfileText(
                cond.field.getFieldkey(), cond.value.trim()));
    }

    private String trimToNull(String value) {
        return StringUtils.isBlank(value) ? null : value.trim();
    }

    /** 按.fieldkey 查模板字段（DBRule 会把规则 key 大写化，模板 fieldkey 惯例小写，匹配不区分大小写） */
    private FormField findByKeyIgnoreCase(Map<String, FormField> fields, String key) {
        FormField hit = fields.get(key);
        if (hit != null) {
            return hit;
        }
        for (Map.Entry<String, FormField> entry : fields.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** 取规则值并从查询移除（HR 维度 key 不能流入用户表 SQL） */
    private String takeRule(DataQuery query, String key) {
        Object value = query.getRuleValue(key);
        query.removeRule(key);
        return value == null ? null : String.valueOf(value);
    }

    /** HR_STATUS 逗号串解析；缺失/空串/全部非法时回退默认 未入职+试用+正式 */
    private Set<String> parseStatusCodes(String raw) {
        Set<String> codes = new HashSet<>();
        if (StringUtils.isNotBlank(raw)) {
            for (String part : raw.split(",")) {
                String code = part.trim();
                if (VALID_STATUS.contains(code)) {
                    codes.add(code);
                }
            }
        }
        if (codes.isEmpty()) {
            for (String c : DEFAULT_STATUS.split(",")) {
                codes.add(c);
            }
        }
        return codes;
    }

    /** 当前页富化：岗位/维度名走 currentmains（本页），状态/入职日走分类快照（全员口径） */
    private void enrichRows(DataResult result, HrEmpStatusClassifier.Snapshot snapshot) {
        List<Map<String, Object>> rows = result.getData();
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<String> pageKeys = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object loginname = row.get("LOGINNAME");
            if (loginname != null && !"null".equals(String.valueOf(loginname))) {
                pageKeys.add(String.valueOf(loginname));
            }
        }
        //当前主岗（无主岗员工不出现）
        Map<String, Map<String, Object>> mains = new HashMap<>();
        if (!pageKeys.isEmpty()) {
            for (Map<String, Object> m : hrEmpPositionService.getCurrentMainsInfo(pageKeys)) {
                Object userkey = m.get("USERKEY");
                if (userkey != null) {
                    mains.put(String.valueOf(userkey), m);
                }
            }
        }
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.get("LOGINNAME"));
            Map<String, Object> main = mains.get(key);
            row.put("POSITIONID", main == null ? null : main.get("POSITIONID"));
            row.put("POSITIONNAME", main == null ? "—" : normalizeName(main.get("POSITIONNAME")));
            row.put("SERIESNAME", main == null ? "" : StringUtils.defaultString(String.valueOf(main.get("SERIESNAME"))));
            row.put("LEVELNAME", main == null ? "" : StringUtils.defaultString(String.valueOf(main.get("LEVELNAME"))));
            row.put("DUTYNAME", main == null ? "" : StringUtils.defaultString(String.valueOf(main.get("DUTYNAME"))));
            //任职状态：未入职无 STATUSCODE；推定单独打标，前端显示"正式(推定)"
            row.put("STATUSCODE", snapshot.statusCodes().get(key));
            row.put("STATUSINFERRED", snapshot.inferredKeys().contains(key));
            row.put("ENTRYDATE", snapshot.entryDates().get(key));
        }
    }

    /** 动态档案列富化：一次 EAV 批量查询 pivot 成行内 fieldkey 原值（小写）；字典/选项/机构翻译为名称 */
    private void enrichProfileColumns(DataResult result, List<String> profileFields,
                                      Map<String, FormField> scalarFields) {
        if (profileFields == null || profileFields.isEmpty()) {
            return;
        }
        List<Map<String, Object>> rows = result.getData();
        if (rows == null || rows.isEmpty()) {
            return;
        }
        //合法动态列（模板外/类型不允许的 fieldkey 忽略容错：模板删字段后旧偏好不报错）
        List<String> validKeys = new ArrayList<>();
        Map<String, FormField> columnFields = new LinkedHashMap<>();
        for (String fieldkey : profileFields) {
            FormField field = scalarFields.get(fieldkey);
            if (field != null && PROFILE_COLUMN_TYPES.contains(field.getFieldtype())) {
                validKeys.add(fieldkey);
                columnFields.put(fieldkey, field);
            } else {
                log.debug("员工管理动态列忽略（不在发布模板或类型不允许）:{}", fieldkey);
            }
        }
        if (validKeys.isEmpty()) {
            return;
        }
        List<String> pageKeys = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object loginname = row.get("LOGINNAME");
            if (loginname != null && !"null".equals(String.valueOf(loginname))) {
                pageKeys.add(String.valueOf(loginname));
            }
        }
        //userkey -> (fieldkey -> 按SEQ顺序的原始值列表)
        Map<String, Map<String, List<String>>> pivot = new HashMap<>();
        for (Map<String, Object> valueRow : hrEmpProfileValueDao.findActiveByUserkeysAndFieldkeys(pageKeys, validKeys)) {
            Object userkey = valueRow.get("USERKEY");
            Object fieldkey = valueRow.get("FIELDKEY");
            Object value = valueRow.get("VALUE");
            if (userkey == null || fieldkey == null || value == null) {
                continue;
            }
            pivot.computeIfAbsent(String.valueOf(userkey), k -> new HashMap<>())
                    .computeIfAbsent(String.valueOf(fieldkey), k -> new ArrayList<>())
                    .add(String.valueOf(value));
        }
        //翻译器（请求内缓存）：字典 keyid→名称（与档案 getDicItemKeys 同一 DicType 数据源）、选项 value→label、机构 id→名称
        Map<String, Map<String, String>> dicNameByDicid = new HashMap<>();
        Map<String, String> orgNames = new HashMap<>();
        for (Map<String, Object> row : rows) {
            String userkey = String.valueOf(row.get("LOGINNAME"));
            Map<String, List<String>> userValues = pivot.getOrDefault(userkey, Map.of());
            for (Map.Entry<String, FormField> entry : columnFields.entrySet()) {
                FormField field = entry.getValue();
                List<String> raws = userValues.get(entry.getKey());
                row.put(entry.getKey(), renderProfileValue(field, raws, dicNameByDicid, orgNames));
            }
        }
    }

    /** 档案单元格值翻译：字典/选项→名称，机构→机构名，多值（6/12）→名称列表；翻译失败落原值不抛错（容错） */
    private Object renderProfileValue(FormField field, List<String> raws,
                                      Map<String, Map<String, String>> dicNameByDicid,
                                      Map<String, String> orgNames) {
        if (raws == null || raws.isEmpty()) {
            return null;
        }
        String type = field.getFieldtype();
        if (FormFieldType.DIC_SINGLE.equals(type) || FormFieldType.DIC_MULTI.equals(type)) {
            Map<String, String> names = dicNameByDicid.computeIfAbsent(field.getDicid(), this::loadDicNames);
            return translateList(raws, names);
        }
        if (FormFieldType.OPTION_SINGLE.equals(type) || FormFieldType.OPTION_MULTI.equals(type)) {
            Map<String, String> labels = optionLabels(field);
            return translateList(raws, labels);
        }
        if (FormFieldType.ORG_PICK.equals(type)) {
            List<String> out = new ArrayList<>(raws.size());
            for (String orgid : raws) {
                out.add(orgNames.computeIfAbsent(orgid, id -> {
                    LocalOrg org = localOrgDao.findById(id);
                    return org == null ? id : org.getName();
                }));
            }
            return out.size() == 1 ? out.get(0) : out;
        }
        if (FormFieldType.isBuiltinOptionType(type)) {
            //性别/学历：内禀固定选项 code→名称（翻译失败落原值）
            return translateList(raws, org.farm2.form.service.impl.FormBuiltinOptions.getOptions(type).stream()
                    .collect(java.util.stream.Collectors.toMap(
                            org.farm2.form.service.impl.FormBuiltinOptions.OptionItem::value,
                            org.farm2.form.service.impl.FormBuiltinOptions.OptionItem::label)));
        }
        //文本/多行/数字/日期/身份证：原值直出（日期 yyyyMMdd 由前端格式化）
        return raws.size() == 1 ? raws.get(0) : raws;
    }

    /** 多值字段翻译（单值类型只传一行，返回单值；字典缺失/项缺失落原值） */
    private Object translateList(List<String> raws, Map<String, String> names) {
        List<String> out = new ArrayList<>(raws.size());
        for (String raw : raws) {
            out.add(names.getOrDefault(raw, raw));
        }
        return out.size() == 1 ? out.get(0) : out;
    }

    /** 字典 keyid→名称映射（与档案校验 getDicItemKeys 同链路：getDicEntityByKeyId → getDicTypes(ENTITYID)） */
    private Map<String, String> loadDicNames(String dicid) {
        Map<String, String> names = new HashMap<>();
        try {
            DicEntity entity = dicEntityService.getDicEntityByKeyId(dicid);
            if (entity == null) {
                return names;
            }
            for (DicType item : dicTypeService.getDicTypes(DataQuery.getInstance()
                    .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                    .setCount(false).setPageSizeAll()/*字典项可能>10*/)) {
                names.put(item.getKeyid(), item.getName());
            }
        } catch (Exception e) {
            log.warn("员工管理动态列字典加载失败（落原值显示） dicid={}:{}", dicid, e.getMessage());
        }
        return names;
    }

    /** 内置选项 value→label 映射（解析字段 OPTIONS JSON；解析失败返回空映射落原值） */
    private Map<String, String> optionLabels(FormField field) {
        Map<String, String> labels = new HashMap<>();
        String raw = field.getOptions();
        if (raw == null || raw.isBlank()) {
            return labels;
        }
        try {
            List<Map<String, Object>> options = MAPPER.readValue(raw, MAPPER.getTypeFactory()
                    .constructCollectionType(List.class, Map.class));
            for (Map<String, Object> option : options) {
                Object value = option.get("value");
                if (value != null) {
                    labels.put(String.valueOf(value), String.valueOf(option.getOrDefault("label", value)));
                }
            }
        } catch (Exception e) {
            log.warn("员工管理动态列选项解析失败（落原值显示） fieldkey={}", field.getFieldkey());
        }
        return labels;
    }

    @Override
    public RosterProfileFieldsDto getProfileFields() {
        RosterProfileFieldsDto dto = new RosterProfileFieldsDto();
        dto.setFields(new ArrayList<>());
        FormVersion template = getPublishedTemplate();
        if (template == null) {
            return dto;
        }
        dto.setVersion(String.valueOf(template.getVersion()));
        //按模板字段顺序输出，含筛选项下拉所需的字典项/选项清单
        for (FormField field : loadScalarFields().values()) {
            RosterProfileFieldsDto.Item item = new RosterProfileFieldsDto.Item();
            item.setFieldkey(field.getFieldkey());
            item.setName(field.getName());
            item.setFieldtype(field.getFieldtype());
            item.setRequired("1".equals(field.getIsrequired()));
            item.setValidLen(field.getValidlen());
            item.setValidReg(field.getValidreg());
            if (FormFieldType.OPTION_SINGLE.equals(field.getFieldtype())
                    || FormFieldType.OPTION_MULTI.equals(field.getFieldtype())) {
                List<RosterProfileFieldsDto.Option> options = new ArrayList<>();
                for (Map.Entry<String, String> e : optionLabels(field).entrySet()) {
                    RosterProfileFieldsDto.Option option = new RosterProfileFieldsDto.Option();
                    option.setValue(e.getKey());
                    option.setLabel(e.getValue());
                    options.add(option);
                }
                item.setOptions(options);
            }
            if (FormFieldType.isBuiltinOptionType(field.getFieldtype())) {
                //性别/学历：内禀选项按与 11/12 同构的 options 结构下发，筛选下拉/Excel 模板下拉与名称反查自动复用
                List<RosterProfileFieldsDto.Option> options = new ArrayList<>();
                for (org.farm2.form.service.impl.FormBuiltinOptions.OptionItem o
                        : org.farm2.form.service.impl.FormBuiltinOptions.getOptions(field.getFieldtype())) {
                    RosterProfileFieldsDto.Option option = new RosterProfileFieldsDto.Option();
                    option.setValue(o.value());
                    option.setLabel(o.label());
                    options.add(option);
                }
                item.setOptions(options);
            }
            if (FormFieldType.DIC_SINGLE.equals(field.getFieldtype())
                    || FormFieldType.DIC_MULTI.equals(field.getFieldtype())) {
                List<RosterProfileFieldsDto.DicItem> dicItems = new ArrayList<>();
                loadDicNames(field.getDicid()).forEach((keyid, name) -> {
                    RosterProfileFieldsDto.DicItem di = new RosterProfileFieldsDto.DicItem();
                    di.setKeyid(keyid);
                    di.setName(name);
                    dicItems.add(di);
                });
                item.setDicItems(dicItems);
            }
            dto.getFields().add(item);
        }
        return dto;
    }

    @Override
    public List<HrProfileDistItemDto> distByBuiltinField(
            String fieldtype, Collection<String> activeUserkeys) {
        //空 fieldtype 或非内禀选项类型=该维度不存在（返回 null 让调用方隐藏图表），检查须先于循环内 equals
        if (fieldtype == null || !FormBuiltinOptions.supports(fieldtype)) {
            return null;
        }
        //模板中该内禀选项类型的首个字段；未配置同上返回 null
        FormField target = null;
        for (FormField field : loadScalarFields().values()) {
            if (fieldtype.equals(field.getFieldtype())) {
                target = field;
                break;
            }
        }
        if (target == null) {
            return null;
        }
        //每用户取首个非空值行（空值行不占名额，与生日扫描器同口径；多 SEQ 行防重复计数），
        //按在职集合过滤后按 code 计数；null=全量，空集合=零人（全部计 0，不得退化为全量）
        Set<String> scope = activeUserkeys == null ? null : new HashSet<>(activeUserkeys);
        Map<String, String> valueByUser = new LinkedHashMap<>();
        for (Map<String, Object> row : hrEmpProfileValueDao.findActiveValuesByFieldkey(target.getFieldkey())) {
            String userkey = String.valueOf(row.get("USERKEY"));
            if (scope != null && !scope.contains(userkey)) {
                continue;
            }
            Object rawValue = row.get("VALUE");
            if (rawValue == null || String.valueOf(rawValue).isBlank()) {
                continue;
            }
            valueByUser.putIfAbsent(userkey, String.valueOf(rawValue));
        }
        Map<String, Integer> counts = new HashMap<>();
        for (String value : valueByUser.values()) {
            counts.merge(value, 1, Integer::sum);
        }
        //按选项定义顺序输出；未知 code（历史脏值）排最后落原值；末尾追加"未填"桶
        List<HrProfileDistItemDto> items = new ArrayList<>();
        Set<String> known = new HashSet<>();
        for (FormBuiltinOptions.OptionItem o : FormBuiltinOptions.getOptions(fieldtype)) {
            known.add(o.value());
            items.add(new HrProfileDistItemDto(o.value(), o.label(), counts.getOrDefault(o.value(), 0)));
        }
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (!known.contains(e.getKey())) {
                items.add(new HrProfileDistItemDto(e.getKey(), e.getKey(), e.getValue()));
            }
        }
        //未填：范围内总人数 - 有值人数（空值行不入 valueByUser；activeUserkeys 为 null 时无范围基数，不追加未填桶）
        if (scope != null) {
            int unfilled = Math.max(0, scope.size() - valueByUser.size());
            if (unfilled > 0) {
                items.add(new HrProfileDistItemDto("", "未填", unfilled));
            }
        }
        return items;
    }

    /** 岗位名为空/「无」统一显示 —（与 LocalUserHrInfoFaceImpl 口径一致） */
    private String normalizeName(Object name) {
        if (name == null) {
            return "—";
        }
        String text = String.valueOf(name);
        return (text.isBlank() || "无".equals(text)) ? "—" : text;
    }

    /** 单个档案字段的 PF 条件（同一 fieldkey 的等值与 FROM/TO 归并到一处） */
    private static class PfCondition {
        final FormField field;
        String value;
        String compara = "=";
        String from;
        String to;

        PfCondition(FormField field) {
            this.field = field;
        }
    }
}
