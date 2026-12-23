package org.farm2.social.service;

import org.farm2.social.domain.EmsgUser;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**事件消息接收人 
 * @author cbtg自动生成  2026-5-12 21:37:28 
 */
public interface EmsgUserServiceInter {

    public EmsgUser insertEmsgUserEntity(EmsgUser emsgUser);

    public EmsgUser editEmsgUserEntity(EmsgUser emsgUser);

    public void delEmsgUser(String id);

    public EmsgUser getEmsgUserById(String id);

    public List<EmsgUser> getEmsgUsers(DataQuery query);

    public DataResult searchEmsgUser(DataQuery query);

    public int getEmsgUserNum(DataQuery query);
    
    public int getNum(DataQuery query);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
