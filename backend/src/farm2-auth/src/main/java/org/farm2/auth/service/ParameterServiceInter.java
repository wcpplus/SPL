package org.farm2.auth.service;

import org.farm2.auth.domain.Parameter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 系统参数
 *
 * @author cbtg自动生成  2025-1-8 10:39:16
 */
public interface ParameterServiceInter {

    public Parameter insertParameterEntity(Parameter parameter);

    public Parameter editParameterEntity(Parameter parameter);

    public void delParameter(String id);

    public Parameter getParameterById(String id);

    public List<Parameter> getParameters(DataQuery query);

    public DataResult searchParameter(DataQuery query);

    public int getParameterNum(DataQuery query);

    public int getNum(DataQuery query);

    public List<Parameter> getParametersBySourcetype(String sourcetype);

    /**
     * 全部参数（启动时 XML 同步用：建索引不能只取 sourcetype=1，否则被标过期的同 key 会被再插一条）
     *
     * @return 全部参数
     */
    public List<Parameter> getAllParameters();

    /**
     * 物理删除参数（仅用于启动时清理同 key 的历史重复行）
     *
     * @param id 参数ID
     */
    public void purgeParameter(String id);

    public void editSourceType(String id, String number);

    public void editParameterVal(String key, String val, String note);

    public void editParameterVal(String key, String val);

    public Parameter getParameterByKey(String key);

    /**
     * 启动兜底：认领所有 vtype=8 图片参数值中的附件（登记功能上线前上传的历史图片仍是临时态，会被回收）
     */
    public void registAllImageParamFiles();

    /**
     * 是否可以被修改
     *
     * @param key
     * @param isAble
     */
    public void editAble(String key, boolean isAble);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
