package org.farm2.perf.treview.service;

import org.farm2.perf.domain.PersonProfile;
import org.farm2.perf.treview.domain.PerfTreviewMember;
import org.farm2.perf.treview.dto.TreviewImportDto;
import org.farm2.perf.treview.dto.TreviewMemberSaveDto;

import java.util.List;

/**
 * 盘点成员/圈人服务（四圈法解析、名单落库、周期导入）。
 *
 * @author farm2-perf
 */
public interface PerfTreviewMemberServiceInter {

    /**
     * 四圈法解析预览（不落库）：机构子树 ∪ 岗位 ∪ 汇报线下链 ∪ 手动，过账号启用弱闸后富化画像。
     * 撤"在任主岗交集闸"（与离职保留 TR-18 冲突），保留 union + enabledOnly。
     */
    List<PersonProfile> resolveScope(String scopeJson);

    /** 圈人结果落库（uk 内软删行复活，不物理删）；返回写入（含复活）人数 */
    int saveMembers(TreviewMemberSaveDto dto, String login);

    /** 在名单成员（STATE=1） */
    List<PerfTreviewMember> listMembers(String treviewId);

    /** 周期导入（TR-31 正式参与人直导，交集/并集，重复导入只增不删）；返回新增人数 */
    int importParticipants(TreviewImportDto dto, String login);

    /** 移除成员（草稿态软删 STATE=0，留痕保留；重新加入可复活） */
    void removeMember(String treviewId, String memberKey, String login);

    /** 批量移除成员（多选删除，草稿态软删），返回移除人数 */
    int batchRemoveMembers(TreviewMemberSaveDto dto, String login);
}
