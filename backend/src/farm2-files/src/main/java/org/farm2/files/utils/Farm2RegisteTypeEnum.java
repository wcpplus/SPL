package org.farm2.files.utils;

/**
 * 附件注册类型
 * <p>
 * 命名约定：绑定业务实体的值以【目标数据库表名】命名（TYPE+APPID 构成指向该表的多态外键，
 * 见 RESOURCE_FILE_REGISTE 表）；非实体绑定的特殊标记值除外（NONE/TEST/FILE_VIEW_FILE）。
 */
public enum Farm2RegisteTypeEnum {
    /**
     * 附件预览替身（绑定 RESOURCE_FILE 行自身，转换管道内部使用）
     */
    FILE_VIEW_FILE,
    /**
     * 用户头像（绑定 FARM2_LOCAL_USER 表，appid=用户id）
     */
    FARM2_LOCAL_USER,
    /**
     * 资源文档（绑定 RESOURCE_DOC 表，appid=文档id）
     */
    RESOURCE_DOC,
    /**
     * 标签（绑定 SKC_TAG 表，appid=标签id）
     */
    SKC_TAG,
    /**
     * 知识分类（绑定 SKC_TYPE 表，appid=分类id）
     */
    SKC_TYPE,
    /**
     * 空引用，不需要传入ID
     */
    NONE,
    /**
     * 测试用，随便传入什么ID
     */
    TEST,
    /**
     * 知识（绑定 SKC_KNOW 表，appid=知识id）
     */
    SKC_KNOW,
    /**
     * 智能应用（绑定 AIFLOW_APP 表，appid=应用id）
     */
    AIFLOW_APP,
    /**
     * 系统参数图片（绑定 FARM2_AUTH_PARAMETER 表，appid=参数id；vtype=8 图片参数的参数值）
     */
    FARM2_AUTH_PARAMETER,
    /**
     * 员工档案值（绑定 HR_EMP_PROFILE_VALUE 表，appid=档案值行id；v0.5.0 档案附件字段）
     */
    HR_EMP_PROFILE_VALUE,
    /**
     * 流程实例（绑定 FLOW_INSTANCE 表，appid=流程实例id；M4.2 节点表单附件字段）
     */
    FLOW_INSTANCE,
    /**
     * 劳动合同（绑定 HR_CONTRACT 表，appid=合同行id；v0.16.0 合同台账行级附件）
     */
    HR_CONTRACT,
    /**
     * 评分票附件（绑定 PERF_SCORE 表，appid=评分行id；F3-3 附件型指标 valuetype=7，
     * 文件 ID 清单存评分行 VALUESJSON，随票保存注册、撤任务/删周期注销）
     */
    PERF_SCORE,
    /**
     * 共评组共填行附件（绑定 PERF_SHARED_SCORE 表，appid=共评行id；F7-S3 刀4，
     * 文件 ID 清单存共评行 VALUESJSON 附件型值槽，按槽差额注册/注销、删行动态级联整销）
     */
    PERF_SHARED_SCORE,
    /**
     * 申诉证据附件（绑定 PERF_APPEAL 表，appid=申诉单id；P5-R3a D4，
     * 锚点清单存 perf_appeal.EVIDENCEJSON，随工单只追加、只注销归属不物理删；
     * 与处理中改附件型指标的 PERF_SCORE 线相互独立，finish 内才做后者 rebalance）
     */
    PERF_APPEAL,
    ;
}
