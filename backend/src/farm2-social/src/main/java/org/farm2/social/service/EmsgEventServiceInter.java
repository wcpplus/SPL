package org.farm2.social.service;

import org.farm2.social.domain.EmsgEvent;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**事件消息规则 
 * @author cbtg自动生成  2026-5-12 21:35:52 
 */
public interface EmsgEventServiceInter {

    public EmsgEvent insertEmsgEventEntity(EmsgEvent emsgEvent);

    public EmsgEvent editEmsgEventEntity(EmsgEvent emsgEvent);

    public void delEmsgEvent(String id);

    public EmsgEvent getEmsgEventById(String id);

    public List<EmsgEvent> getEmsgEvents(DataQuery query);

    public DataResult searchEmsgEvent(DataQuery query);

    public int getEmsgEventNum(DataQuery query);
    
    public int getNum(DataQuery query);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
