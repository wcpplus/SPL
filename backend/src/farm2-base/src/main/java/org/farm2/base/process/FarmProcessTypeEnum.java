package org.farm2.base.process;

/**
 * 处理进度类型
 */
public enum FarmProcessTypeEnum {
    /**
     * 通用
     */
    NONE,
    /**
     * 上传附件
     */
    UPLOAD_FILE,
    /**
     * 预览文件转换
     */
    CONVERT_EXFILE,
    /**
     * 生成索引
     */
    CONVERT_INDEX,
    /**
     * 导入知识
     */
    IMPORT_KNOW,
    /**
     * 格式化知识标签（将自定义标签转为注册的系统标签，同时将失效的系统标签转为自定义标签）
     */
    FORMAT_KNOW_TAG,
    /**
     * 下载网页
     */
    WEBPAGE_DOWNLOAD,
    /**
     * 解析word
     */
    WEBPAGE_IMPORT_WORD,
    /**
     * 答题活动归档
     */
    WTS_BACKUP_ROOM,
    /**
     * 企业微信同步（v0.4.1 企微对接：拉取部门/人员到本地。key 加前缀 org:xxx / user:xxx 区分，1 枚举值多 key）
     */
    SYNC_WECOM,
    /**
     * 开放平台接入层手动拉取（v0.0.6 钉钉/企业微信统一口径接入层）
     */
    SYNC_OPEN_PLATFORM,
}
