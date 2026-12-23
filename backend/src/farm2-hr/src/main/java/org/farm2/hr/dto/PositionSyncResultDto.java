package org.farm2.hr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 岗位默认角色同步计划/执行结果（dryRun 与执行同构，前端预览与结果展示共用）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class PositionSyncResultDto {

    /** 当前在岗用户数（口径与 EMPNUM 一致） */
    private int userNum;

    /** 添加的角色绑定数 */
    private int addCount;

    /** 清理的角色绑定数（fill 模式恒 0） */
    private int removeCount;

    /** true=仅为计划未执行 */
    private boolean dryRun;

    private List<UserSyncDetail> details = new ArrayList<>();

    @Data
    @NoArgsConstructor
    public static class UserSyncDetail {

        private String userkey;

        /** 用户显示名（本地用户不存在时为 userkey） */
        private String username;

        /** 该用户涉及的选中岗位名（去重，多岗位在岗聚合展示用） */
        private List<String> positionNames = new ArrayList<>();

        /** 将添加的角色 */
        private List<RoleBrief> addRoles = new ArrayList<>();

        /** 将清理的角色（fill 模式恒空） */
        private List<RoleBrief> removeRoles = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    public static class RoleBrief {

        private String id;

        private String name;
    }
}
