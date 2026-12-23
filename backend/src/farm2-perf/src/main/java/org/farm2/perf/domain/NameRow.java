package org.farm2.perf.domain;

import lombok.Data;

/**
 * 登录名→姓名 批量投影（P4-F1-4）：考核对象加人（无主岗画像查不到姓名）、
 * 上级姓名、360 候选姓名冗余统一走本投影，只过启用账号闸。
 *
 * @author farm2-perf
 */
@Data
public class NameRow {
    private String userkey;
    private String name;
}
