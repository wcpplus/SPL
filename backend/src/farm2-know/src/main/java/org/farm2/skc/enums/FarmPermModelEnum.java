package org.farm2.skc.enums;


/**
 * 权限类型
 */
public enum FarmPermModelEnum {
    KNOW_READ("知识阅读"),
    KNOW_CREAT("知识发布"),
    FILE_VIEW("附件预览"),
    FILE_DOWNLOAD("附件下载"),
    KNOW_SHARE("知识分享"),
    TYPE_MNG("分类管理"),
    ;
    String title;

    private FarmPermModelEnum(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
