package org.farm2.perf.dto;

import lombok.Data;

/**
 * 发布前校验单条发现（F6-1，详设 §十）：error（阻断级）/warning（提醒级）共用本结构，
 * 由报告的 errors/warnings 两个列表区分级别。
 *
 * @author farm2-perf
 */
@Data
public class PerfValidateFinding {

    /** 规则码：E1~E12 错误 / W1~W10 提醒（W9 推后未实现） */
    private String code;

    /** 中文人话消息（多数直接取自保存期同源校验的异常文本） */
    private String message;

    /** 定位锚点（前端据此选树节点+滚到卡片） */
    private Loc loc;

    public PerfValidateFinding(String code, String message, Loc loc) {
        this.code = code;
        this.message = message;
        this.loc = loc;
    }

    /**
     * 定位：type=project/group/unit/gitem/ref；
     * groupId/groupName 为所属评价组（unit/gitem/ref 前端选树节点用），组级以上为自身。
     */
    @Data
    public static class Loc {
        /** project / group / unit / gitem / ref */
        private String type;
        /** 实体 ID（project 级=项目 ID） */
        private String id;
        /** 展示名（组名/单元名/指标名/被引项目名） */
        private String name;
        /** 业务 key（grpkey/unitkey/indkey/prokey，可空） */
        private String key;
        /** 所属组 ID（unit/gitem/ref 定位树节点用） */
        private String groupId;
        /** 所属组名 */
        private String groupName;

        public static Loc project(String id, String name) {
            Loc loc = new Loc();
            loc.type = "project";
            loc.id = id;
            loc.name = name;
            return loc;
        }

        public static Loc group(org.farm2.perf.domain.PerfGroup g) {
            Loc loc = new Loc();
            loc.type = "group";
            loc.id = g.getId();
            loc.name = g.getName();
            loc.key = g.getGrpkey();
            loc.groupId = g.getId();
            loc.groupName = g.getName();
            return loc;
        }

        public static Loc unit(org.farm2.perf.domain.PerfEunit u,
                               org.farm2.perf.domain.PerfGroup owner) {
            Loc loc = new Loc();
            loc.type = "unit";
            loc.id = u.getId();
            loc.name = u.getName();
            loc.key = u.getUnitkey();
            if (owner != null) {
                loc.groupId = owner.getId();
                loc.groupName = owner.getName();
            }
            return loc;
        }

        public static Loc gitem(org.farm2.perf.domain.PerfGitem gi,
                                org.farm2.perf.domain.PerfIndicator ind,
                                org.farm2.perf.domain.PerfGroup owner) {
            Loc loc = new Loc();
            loc.type = "gitem";
            loc.id = gi.getId();
            loc.name = ind == null ? gi.getIndid() : ind.getName();
            loc.key = ind == null ? null : ind.getIndkey();
            if (owner != null) {
                loc.groupId = owner.getId();
                loc.groupName = owner.getName();
            }
            return loc;
        }

        public static Loc ref(org.farm2.perf.domain.PerfGroupRefproject row,
                              org.farm2.perf.domain.PerfProject refProject,
                              org.farm2.perf.domain.PerfGroup owner) {
            Loc loc = new Loc();
            loc.type = "ref";
            loc.id = row.getId();
            loc.name = refProject == null ? row.getRefprojectid() : refProject.getName();
            loc.key = refProject == null ? null : refProject.getProkey();
            if (owner != null) {
                loc.groupId = owner.getId();
                loc.groupName = owner.getName();
            }
            return loc;
        }
    }
}
