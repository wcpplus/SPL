package org.farm2.files.service;

import org.farm2.files.domain.ResourceDocFile;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**富文档附件 
 * @author cbtg自动生成  2026-1-23 15:12:29 
 */
public interface ResourceDocFileServiceInter {

    public ResourceDocFile insertResourceDocFileEntity(ResourceDocFile resourceDocFile);

    public ResourceDocFile editResourceDocFileEntity(ResourceDocFile resourceDocFile);

    public void delResourceDocFile(String id);

    public ResourceDocFile getResourceDocFileById(String id);

    public List<ResourceDocFile> getResourceDocFiles(DataQuery query);

    public DataResult searchResourceDocFile(DataQuery query);

    public int getResourceDocFileNum(DataQuery query);
    
    public int getNum(DataQuery query);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
