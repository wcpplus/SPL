package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 门户合同到期列表一行（合同台账共源查询，小驼峰）。只取弹窗展示所需列。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalContractRowDto {

    /** 合同附件（扫描件；行内“预览合同”用，无附件为空列表） */
    private List<PortalContractFileDto> files;


    /** 员工登录名（合同 USERKEY；行内“用户详情”据此取人） */
    private String userkey;
    private String empName;
    private String orgName;
    /** 无主岗为 null（台账富化占位 “—” 归一为 null） */
    private String positionName;
    private String ctTypeName;
    private String ctNo;
    /** yyyyMMdd */
    private String ctStart;
    /** yyyyMMdd；无固定期限台账为 'NONE'，门户行归一为 null */
    private String ctEnd;
    /** 距到期剩余天数；无固定期限为 null */
    private Integer daysLeft;
    /** 到期状态档：2=30 天内 / 3=60 天内（互斥，服务端按当天现算） */
    private String expireStatus;
}
