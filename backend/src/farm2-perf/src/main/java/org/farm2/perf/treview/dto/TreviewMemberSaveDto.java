package org.farm2.perf.treview.dto;

import lombok.Data;

import java.util.List;

/**
 * 圈人结果落库入参：把选定人员写入项目名单（uk 内软删行复活，不物理删）。
 *
 * @author farm2-perf
 */
@Data
public class TreviewMemberSaveDto {
    private String treviewId;
    /** 选定人员登录名列表 */
    private List<String> memberKeys;
    /** 入册方式：org/post/manager/manual/import */
    private String joinSource;
}
