package org.farm2.perf.service.impl;

import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.domain.ManagerLine;
import org.farm2.perf.domain.NameRow;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PersonProfile;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.perf.utils.PerfRaterDraw;
import org.farm2.perf.utils.PerfWindowMaterializer;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 周期启动规划器（P4-F1-4，详设 §5.2/§5.4）：prepare 预览与 start 落库共用同一套口径，
 * 杜绝"预览一套、启动一套"。
 *
 * <p>职责：考核对象解析（范围∪加人−剔除）、人员画像/上级批量装载、被引用 360 组候选解析
 * （每组只解析一次，离职 3/4 经 HR 单点分类器过滤）、逐 sheet 名单状态机与规模统计、
 * 窗口物化、start 期确定性抽签与台账规划。不做任何写库。
 *
 * @author farm2-perf
 */
@Component
public class PerfCyclePlanner {

    /** IN 查询/批量装载上限 */
    public static final int BATCH = 500;
    /** 黄标码 */
    public static final String FLAG_NO_MANAGER = "NO_MANAGER";
    public static final String FLAG_NO_MAIN_POST = "NO_MAIN_POST";
    public static final String FLAG_MULTI_MAIN_POST = "MULTI_MAIN_POST";
    /** 未中签系统原因（REASON；与人工回避靠 AUDITKEY='NONE'+本串区分） */
    public static final String REASON_NOT_DRAWN = "随机未中签";

    private final PerfScopeMapper scopeMapper;
    private final PerfScopeResolver scopeResolver;
    private final PerfRaterGroupDao perfRaterGroupDao;
    private final PerfEunitDao perfEunitDao;
    private final PerfGroupDao perfGroupDao;
    private final HrEmpStatusClassifier hrStatusClassifier;

    public PerfCyclePlanner(PerfScopeMapper scopeMapper,
                            PerfScopeResolver scopeResolver,
                            PerfRaterGroupDao perfRaterGroupDao,
                            PerfEunitDao perfEunitDao,
                            PerfGroupDao perfGroupDao,
                            HrEmpStatusClassifier hrStatusClassifier) {
        this.scopeMapper = scopeMapper;
        this.scopeResolver = scopeResolver;
        this.perfRaterGroupDao = perfRaterGroupDao;
        this.perfEunitDao = perfEunitDao;
        this.perfGroupDao = perfGroupDao;
        this.hrStatusClassifier = hrStatusClassifier;
    }

    /*--------------------------------- 规划产物 ---------------------------------*/

    /** 考核对象（一人一待建 sheet） */
    public static class Person {
        public String login;
        public String name;
        public String orgid = "NONE";
        public String orgname;
        public String postid = "NONE";
        public String postname;
        public String mgrkey = "NONE";
        public String mgrname;
        public boolean added;
        public boolean noMainPost;
        public boolean multiMainPost;
        public boolean noManager;
    }

    /** 被引用的 360 组与其候选、引用单元 */
    public static class RefGroup {
        public PerfRaterGroup group;
        public final List<RefUnit> refUnits = new ArrayList<>();
        /** 已排除离职（HR 3/4）的候选；本人在逐 sheet 时再剔除 */
        public final LinkedHashSet<String> candidates = new LinkedHashSet<>();
        //统计（逐 sheet 累加）
        public long freezeRows;
        public long etaskEstimate;
        public int shortageSheets;
    }

    /**
     * 6 型引用单元最小投影（F1-5）：启动链取自 live PerfEunit，花名册补建取自 CONFJSON
     * 快照的 Scheme.Unit，台账 fan-out 只需这三列，用投影统一两源。
     */
    public static class RefUnit {
        public final String unitId;
        public final String groupId;
        public final String failsafe;

        public RefUnit(String unitId, String groupId, String failsafe) {
            this.unitId = unitId;
            this.groupId = groupId;
            this.failsafe = failsafe;
        }
    }

    /** 待落库名单行（骨架由 Service 统一填充） */
    public static class RaterRow {
        public String sheetId;
        public String raterGroupId;
        public String candidateKey;
        public String candName;
        /** 1候选有效/2中签或圈定/3未中签 */
        public String lstate;
        public String reason;
    }

    /** 待落库台账行（FAILTYPE=4 候选不足下限，按引用单元 fan-out） */
    public static class FailRow {
        public String sheetId;
        public String groupId;
        public String unitId;
        public String failsafe;
        public String reason;
    }

    /** start 期物化产物 */
    public static class Material {
        public final List<RaterRow> raterRows = new ArrayList<>();
        public final List<FailRow> failRows = new ArrayList<>();
    }

    /** 完整规划（prepare/start 共用） */
    public static class Plan {
        public PerfProject project;
        public final List<Person> roster = new ArrayList<>();
        public final List<RefGroup> refGroups = new ArrayList<>();
        public final List<ConfSnapshot.Window> windows = new ArrayList<>();
        /** 项目全量组/单元（窗口/引用解析已查，避免重复 SQL） */
        public final List<PerfGroup> allGroups = new ArrayList<>();
        public final List<PerfEunit> allUnits = new ArrayList<>();
        public long freezeRows;
        public long etaskEstimate;
        public int resolveFailEstimate;
        public int noManagerCount;
        public int noMainPostCount;
        public int multiMainPostCount;
    }

    /*--------------------------------- 规划入口 ---------------------------------*/

    /**
     * 计算规划（只读）。
     *
     * @param project      考核项目
     * @param endDate      周期截止日（窗口物化基准 D）
     * @param finalLogins  最终考核对象登录名（服务端已完成 范围∪加人−剔除 校验后的集合，保序）
     * @param addedLogins  其中属于临时加人的子集（黄标用）
     */
    public Plan plan(PerfProject project, String endDate,
                     Collection<String> finalLogins, Set<String> addedLogins) {
        Plan plan = new Plan();
        plan.project = project;

        loadRoster(plan, finalLogins, addedLogins);
        loadRefGroupsAndCandidates(plan, project.getId());
        accumulateSheetStats(plan);
        loadWindows(plan, project.getId(), endDate);
        return plan;
    }

    /*--------------------------------- 花名册 ---------------------------------*/

    private void loadRoster(Plan plan, Collection<String> finalLogins, Set<String> addedLogins) {
        List<String> logins = new ArrayList<>(finalLogins);
        if (logins.isEmpty()) {
            return;
        }
        //画像（可能多行=多主岗；SQL 已按 STARTDATE DESC, ID 排序，取首行）
        Map<String, List<PersonProfile>> profiles = new LinkedHashMap<>();
        for (List<String> batch : partition(logins)) {
            for (PersonProfile p : scopeMapper.findPersonProfiles(batch)) {
                profiles.computeIfAbsent(p.getUserkey(), k -> new ArrayList<>()).add(p);
            }
        }
        //现行上级（同样多行取首）
        Map<String, ManagerLine> managers = new LinkedHashMap<>();
        for (List<String> batch : partition(logins)) {
            for (ManagerLine line : scopeMapper.findCurrentManagerLines(batch)) {
                managers.putIfAbsent(line.getUserkey(), line);
            }
        }
        //姓名全集：本人+上级（画像无行的加人也要名字）
        LinkedHashSet<String> nameKeys = new LinkedHashSet<>(logins);
        managers.values().forEach(m -> nameKeys.add(m.getManagerkey()));
        Map<String, String> nameMap = loadNames(nameKeys);

        for (String login : logins) {
            Person person = new Person();
            person.login = login;
            person.added = addedLogins != null && addedLogins.contains(login);
            List<PersonProfile> rows = profiles.get(login);
            if (rows == null || rows.isEmpty()) {
                //无在任主岗（临时加人）：机构/岗位 NONE；上级批量查询入参=全量名单（含加人），
                //此处批内无行=真无启用上级，不再逐人补查（审查 W1：补查必空属白付 SQL）
                person.noMainPost = true;
                person.name = nameMap.get(login);
                ManagerLine direct = managers.get(login);
                if (direct != null) {
                    person.mgrkey = direct.getManagerkey();
                    person.mgrname = nameMap.get(person.mgrkey);
                } else {
                    person.noManager = true;
                }
            } else {
                PersonProfile first = rows.get(0);
                person.name = first.getName() != null ? first.getName() : nameMap.get(login);
                person.orgid = nz(first.getOrgid());
                person.orgname = first.getOrgname();
                person.postid = nz(first.getPostid());
                person.postname = first.getPostname();
                if (rows.size() > 1) {
                    person.multiMainPost = true;
                }
                ManagerLine line = managers.get(login);
                if (line != null) {
                    person.mgrkey = line.getManagerkey();
                    person.mgrname = nameMap.get(person.mgrkey);
                } else {
                    person.noManager = true;
                }
            }
            plan.roster.add(person);
        }
        for (Person p : plan.roster) {
            if (p.noManager) {
                plan.noManagerCount++;
            }
            if (p.noMainPost) {
                plan.noMainPostCount++;
            }
            if (p.multiMainPost) {
                plan.multiMainPostCount++;
            }
        }
    }

    private Map<String, String> loadNames(Collection<String> keys) {
        Map<String, String> map = new LinkedHashMap<>();
        List<String> list = new ArrayList<>(new LinkedHashSet<>(keys));
        for (List<String> batch : partition(list)) {
            for (NameRow row : scopeMapper.findNameRows(batch)) {
                map.put(row.getUserkey(), row.getName());
            }
        }
        return map;
    }

    /*--------------------------------- 360 组与候选 ---------------------------------*/

    private void loadRefGroupsAndCandidates(Plan plan, String projectId) {
        //仅被 6 型单元引用的组需要冻结名单（未引用组不冻，详设 §5.4）
        Map<String, RefGroup> byGroup = new LinkedHashMap<>();
        List<PerfEunit> units = perfEunitDao.findAllByProject(projectId);
        plan.allUnits.addAll(units);
        for (PerfEunit unit : units) {
            if (!"6".equals(unit.getEvaltype())) {
                continue;
            }
            String rgid = PerfEvalRefUtils.raterGroupIdOf(unit.getEvalref());
            if (rgid == null) {
                continue;//悬空引用由 validator E7 拦截，启动时 error=0 不会到这
            }
            byGroup.computeIfAbsent(rgid, k -> {
                RefGroup rg = new RefGroup();
                rg.group = perfRaterGroupDao.findById(k);
                return rg;
            }).refUnits.add(new RefUnit(unit.getId(), unit.getGroupid(), unit.getFailsafe()));
        }
        //HR 状态单点分类（离职 3/退休 4 不进候选）；全量快照一次
        HrEmpStatusClassifier.Snapshot hrSnapshot = hrStatusClassifier.load();
        Map<String, String> hrStatus = hrSnapshot.statusCodes();

        for (RefGroup rg : byGroup.values()) {
            if (rg.group == null) {
                continue;//同上，E7 已拦
            }
            Set<String> raw = scopeResolver.resolveRaterScope(rg.group.getScopejson());
            for (String login : raw) {
                String code = hrStatus.get(login);
                if (!"3".equals(code) && !"4".equals(code)) {
                    rg.candidates.add(login);
                }
            }
            plan.refGroups.add(rg);
        }
    }

    /*--------------------------------- 逐 sheet 状态机/统计 ---------------------------------*/

    /** 纯统计（prepare/start 预检）：只算规模/不足，不抽签（抽签只需 start 出行时做一次） */
    private void accumulateSheetStats(Plan plan) {
        for (RefGroup rg : plan.refGroups) {
            rg.freezeRows = 0;
            rg.etaskEstimate = 0;
            rg.shortageSheets = 0;
            for (Person person : plan.roster) {
                int size = countCandidatesExcludingSelf(rg, person.login);
                boolean direct = "1".equals(rg.group.getPickmode());
                Integer n = rg.group.getRatercount();
                boolean draw = direct && n != null && n > 0 && size > n;
                rg.freezeRows += size;
                if (direct) {
                    //发卷有效票：抽签态=N，全员态=候选数；HR 圈定档待圈定，不估
                    int effective = draw ? n : size;
                    rg.etaskEstimate += (long) effective * rg.refUnits.size();
                    if (rg.group.getMinrater() != null && effective < rg.group.getMinrater()) {
                        rg.shortageSheets++;
                    }
                }
            }
            plan.freezeRows += rg.freezeRows;
            plan.etaskEstimate += rg.etaskEstimate;
            plan.resolveFailEstimate += rg.shortageSheets * rg.refUnits.size();
        }
    }

    /** 该 sheet 本组候选数（候选集−本人） */
    private int countCandidatesExcludingSelf(RefGroup rg, String selfLogin) {
        int count = 0;
        for (String candidate : rg.candidates) {
            if (!candidate.equals(selfLogin)) {
                count++;
            }
        }
        return count;
    }

    /**
     * start 期逐 sheet 计算（带真抽签）。统计已由 {@link #plan} 算好，这里只产出物，
     * 不重复累加 Plan 统计。
     */
    public Material materializeRows(Plan plan, String cycleId, Map<String, String> sheetIdByLogin) {
        return materializeForGroups(plan.refGroups, plan.roster, cycleId, sheetIdByLogin);
    }

    /**
     * 花名册补建（F1-5）：任意登录名集合的画像快照，复用启动同一套装载/黄标口径。
     */
    public List<Person> loadPersons(Collection<String> logins) {
        Plan scratch = new Plan();
        loadRoster(scratch, logins, Set.of());
        return scratch.roster;
    }

    /**
     * 花名册补建（F1-5）：以周期 CONFJSON 快照为源构造被引用 360 组——
     * 组参数（SCOPEJSON/PICKMODE/N/MINRATER）取冻结值，候选按冻结范围现算并过
     * HR 状态单点过滤（与启动同口径：补建时点的在职判定）。
     * 引用组快照段缺失（理论不可达：装配器必写）退化为仅 ID 占位，候选为空。
     */
    public List<RefGroup> refGroupsFromSnapshot(ConfSnapshot snapshot) {
        List<RefGroup> out = new ArrayList<>();
        if (snapshot == null || snapshot.getUnits() == null) {
            return out;
        }
        Map<String, ConfSnapshot.RaterGroup> frozen = new LinkedHashMap<>();
        if (snapshot.getRaterGroups() != null) {
            for (ConfSnapshot.RaterGroup rg : snapshot.getRaterGroups()) {
                frozen.put(rg.getId(), rg);
            }
        }
        Map<String, RefGroup> byGroup = new LinkedHashMap<>();
        for (Scheme.Unit unit : snapshot.getUnits()) {
            if (!"6".equals(unit.getEvaltype())) {
                continue;
            }
            String rgid = PerfEvalRefUtils.raterGroupIdOf(unit.getEvalref());
            if (rgid == null) {
                continue;
            }
            byGroup.computeIfAbsent(rgid, k -> {
                RefGroup rg = new RefGroup();
                rg.group = new PerfRaterGroup();
                ConfSnapshot.RaterGroup f = frozen.get(k);
                if (f != null) {
                    rg.group.setId(f.getId());
                    rg.group.setName(f.getName());
                    rg.group.setScopejson(f.getScopeJson());
                    rg.group.setPickmode(f.getPickMode());
                    rg.group.setRatercount(f.getRaterCount());
                    rg.group.setMinrater(f.getMinVotes());
                } else {
                    //快照段缺失（理论不可达：装配器必写；人工改库才会到）：ID 兜底成组名，
                    //候选为空、台账 reason 不出现"null"（审查 L3）
                    rg.group.setId(k);
                    rg.group.setName(k);
                }
                return rg;
            }).refUnits.add(new RefUnit(unit.getId(), unit.getGroupId(), unit.getFailsafe()));
        }
        HrEmpStatusClassifier.Snapshot hrSnapshot = hrStatusClassifier.load();
        Map<String, String> hrStatus = hrSnapshot.statusCodes();
        for (RefGroup rg : byGroup.values()) {
            Set<String> raw = scopeResolver.resolveRaterScope(rg.group.getScopejson());
            for (String login : raw) {
                String code = hrStatus.get(login);
                if (!"3".equals(code) && !"4".equals(code)) {
                    rg.candidates.add(login);
                }
            }
            out.add(rg);
        }
        return out;
    }

    /**
     * 逐 sheet 名单/台账产出内核（启动与花名册补建共用，F1-5 抽出）：
     * 确定性抽签（种子含真 cycleId/sheetId）、PICKMODE 三态、不足下限按引用单元 fan-out。
     */
    public Material materializeForGroups(List<RefGroup> refGroups, List<Person> persons,
                                         String cycleId, Map<String, String> sheetIdByLogin) {
        Material material = new Material();
        //候选姓名一次性装载
        LinkedHashSet<String> nameKeys = new LinkedHashSet<>();
        for (RefGroup rg : refGroups) {
            nameKeys.addAll(rg.candidates);
        }
        Map<String, String> nameMap = loadNames(nameKeys);

        for (RefGroup rg : refGroups) {
            boolean direct = "1".equals(rg.group.getPickmode());
            Integer n = rg.group.getRatercount();
            for (Person person : persons) {
                String sheetId = sheetIdByLogin.get(person.login);
                List<String> inSheet = new ArrayList<>(rg.candidates);
                inSheet.remove(person.login);
                inSheet.sort(String::compareTo);
                int size = inSheet.size();
                boolean draw = direct && n != null && n > 0 && size > n;
                List<String> winners = draw
                        ? PerfRaterDraw.winners(inSheet, n, cycleId, sheetId, rg.group.getId())
                        : null;
                Set<String> winnerSet = draw ? new LinkedHashSet<>(winners) : Set.of();
                int effective = !direct ? 0 : (draw ? n : size);

                for (String candidate : inSheet) {
                    RaterRow row = new RaterRow();
                    row.sheetId = sheetId;
                    row.raterGroupId = rg.group.getId();
                    row.candidateKey = candidate;
                    row.candName = nameMap.get(candidate);
                    if (!direct) {
                        row.lstate = "1";//HR 圈定：候选态等圈
                    } else if (draw) {
                        boolean won = winnerSet.contains(candidate);
                        row.lstate = won ? "2" : "3";
                        row.reason = won ? null : REASON_NOT_DRAWN;
                    } else {
                        row.lstate = "1";
                    }
                    material.raterRows.add(row);
                }
                //不足下限台账（仅直接发卷；按引用单元 fan-out）
                if (direct && rg.group.getMinrater() != null && effective < rg.group.getMinrater()) {
                    for (RefUnit unit : rg.refUnits) {
                        FailRow fail = new FailRow();
                        fail.sheetId = sheetId;
                        fail.groupId = unit.groupId;
                        fail.unitId = unit.unitId;
                        fail.failsafe = unit.failsafe;
                        fail.reason = "360评价人组「" + rg.group.getName() + "」有效评价人 "
                                + effective + " 人，少于最少有效票 " + rg.group.getMinrater() + " 人";
                        material.failRows.add(fail);
                    }
                }
            }
        }
        return material;
    }

    /*--------------------------------- 窗口 ---------------------------------*/

    /**
     * 评价窗口物化（F2c-2 单元化）：读 perf_eunit.WINDJSON 偏移→当天 000000/235959。
     * allGroups 装载保留（其他规划逻辑依赖）；每配窗单元一行 Window（unitId+冗余 groupId）。
     */
    private void loadWindows(Plan plan, String projectId, String endDate) {
        List<PerfGroup> groups = perfGroupDao.findAllByProject(projectId);
        plan.allGroups.addAll(groups);
        for (PerfEunit u : plan.allUnits) {
            if (u.getWindjson() == null || u.getWindjson().isBlank()) {
                continue;
            }
            PerfWindowMaterializer.MaterializedWindow mw =
                    PerfWindowMaterializer.materialize(endDate, u.getWindjson());
            ConfSnapshot.Window w = new ConfSnapshot.Window();
            w.setUnitId(u.getId());
            w.setGroupId(u.getGroupid());
            w.setWinBegin(mw.winBegin());
            w.setWinEnd(mw.winEnd());
            plan.windows.add(w);
        }
    }

    /*--------------------------------- 工具 ---------------------------------*/

    private static String nz(String v) {
        return v == null ? "NONE" : v;
    }

    /** 固定大小分批（subList 视图） */
    public static List<List<String>> partition(List<String> all) {
        List<List<String>> batches = new ArrayList<>();
        for (int from = 0; from < all.size(); from += BATCH) {
            batches.add(all.subList(from, Math.min(from + BATCH, all.size())));
        }
        return batches;
    }
}
