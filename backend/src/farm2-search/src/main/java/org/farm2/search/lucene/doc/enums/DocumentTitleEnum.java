package org.farm2.search.lucene.doc.enums;

public enum DocumentTitleEnum {
    /// ---------
    fileId, //附件id
    id,//id
    knowId,//知识id
    questionId,
    model,//被索引对象类型
    text,//正文
    title,//标题
    appId,//应用id
    //-------
    tagTitles,//标签名称
    tagKeys,//标签id
    tags,//tag对象封装
    //------
    typeTitles,//分类的路径title，多个逗号分隔
    typeIds,//分类id，多个逗号分隔
    //------
    userKey,//作者编号
    userName,//作者姓名
    etime,//更新时间
    imgs,//预览图
    fileIcons,//附件文件预览图标/首图，其实是传出的extendFileId

    embedding_index,//分段序号
    embedding_size,//分段总数
    embedding_vector,//向量
}
