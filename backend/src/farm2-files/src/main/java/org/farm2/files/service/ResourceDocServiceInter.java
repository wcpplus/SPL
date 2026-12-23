package org.farm2.files.service;

import org.farm2.files.domain.ResourceDoc;
import org.farm2.files.dto.ResourceDocDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 富文档
 *
 * @author cbtg自动生成  2026-1-23 15:12:38
 */
public interface ResourceDocServiceInter {

    // ==================== 业务方法（推荐使用） ====================

    /**
     * 一站式保存富文档（正文 + 附件关联）；同 appid 重复保存为更新语义
     */
    public ResourceDocDto save(ResourceDocDto doc);

    public String getHtmlById(String docid);

    /**
     * 按业务对象关联键读取 HTML 正文
     */
    public String getHtmlByAppId(String appid);

    /**
     * 按业务对象关联键删除（联动清理附件注册关系），删除业务对象时应同步调用
     */
    public void delResourceDocByAppid(String id);

    // ==================== 模板 CRUD（代码生成器保留，业务一般不直接调用） ====================

    public ResourceDoc insertResourceDocEntity(ResourceDoc resourceDoc);

    public ResourceDoc editResourceDocEntity(ResourceDoc resourceDoc);

    public void delResourceDoc(String id);

    public ResourceDoc getResourceDocById(String id);

    public List<ResourceDoc> getResourceDocs(DataQuery query);

    public DataResult searchResourceDoc(DataQuery query);

    public int getResourceDocNum(DataQuery query);

    public int getNum(DataQuery query);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
