package org.farm2.skc.service;

import jakarta.validation.Valid;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcKnowFile;
import org.farm2.skc.domain.SkcKnowVersion;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.SkcKnowVersionDto;
import org.farm2.skc.dto.web.IndexTagsDto;
import org.farm2.skc.dto.web.WebKnowDto;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.jsoup.nodes.Document;

import java.util.List;
import java.util.Set;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
public interface SkcKnowServiceInter {

    public SkcKnow insertSkcKnowEntity(SkcKnow skcKnow);

    public SkcKnow editSkcKnowEntity(SkcKnow skcKnow);

    public void delSkcKnowByLogic(String id);

    public void delSkcKnowByPhysics(String id);

    public SkcKnow getSkcKnowById(String id);

    public SkcKnow getSkcKnowById(String id, boolean byCache);

    public List<SkcKnow> getSkcKnows(DataQuery query);

    public DataResult searchSkcKnow(DataQuery query);

    public int getSkcKnowNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 绑定知识标签
     *
     * @param know
     * @param tags
     */
    public void bindTags(SkcKnow know, List<WebTagDto> tags, boolean isDelAlltags);

    /**
     * 设置附件的应用标记(比如标记为图片)
     *
     * @param kfile
     */
    public void initFileMark(SkcKnowFile kfile);

    /**
     * 创建知识（前台）
     *
     * @param webKnowDto [Text[ 附件格式匹配http://127.0.0.1:8080/farm2/api/files/download/661a5f482d9e466eadb20d8fb647a075]
     *                   ,title,describe,tags,]
     * @return
     */
    public SkcKnow creatKnow(WebKnowDto webKnowDto, boolean isAudit);


    /**
     * 初始化检索号
     *
     * @param know
     */
    public void initSNO(SkcKnow know);

    /**
     * 知识原文本的读取，请不要做任何修饰
     *
     * @param know
     * @return
     */
    public String getKnowText(SkcKnow know, String versionId, boolean isByCache);

    /**
     * 从html中提取附件列表，同时替换html中的附件URL
     *
     * @param doc
     * @return
     */
    public List<SkcKnowFile> getFilesByHtml(Document doc);

    public String getKnowText(SkcKnow know, boolean isByCache);

    /**
     * 获取格式化的HTML
     *
     * @param know
     * @return
     */
    public String getKnowHtml(SkcKnow know);

    /**
     * 获取版本格式化的HTML
     *
     * @param know
     * @param versionId
     * @return
     */
    public String getKnowHtml(SkcKnow know, String versionId);

    /**
     * 修改知识（正文和属性）
     *
     * @param webKnowDto
     * @return
     */
    public SkcKnow editKnow(@Valid WebKnowDto webKnowDto, boolean isAudit);

    /**
     * 获得知识失效的附件ID
     *
     * @param know
     * @return
     */
    public List<String> getInvalidVersionFileIds(SkcKnow know);

    /**
     * 获取前端显示的标签
     *
     * @param know
     * @return
     */
    public List<WebTagDto> getKnowTagDtos(SkcKnow know, boolean isByCache);

    public List<WebTagDto> getKnowTagDtos(String knowid, boolean isByCache);

    public List<SkcTag> getKnowTags(String knowid);

    /**
     * 获得挂有指定标签的所有知识id（跨全分类）。
     * 用于分类知识列表按标签过滤：调用方将结果与分类知识id集合取交集。
     * 不单独做知识状态过滤——分类知识集合本身已含 STATE='1' 过滤，交集后自然收敛。
     *
     * @param tagkey 标签key
     * @return 知识id集合
     */
    public Set<String> getKnowIdsByTagKey(String tagkey);


    public IndexTagsDto getKnowIndexTags(SkcKnow know, boolean isByCache);

    /**
     * 获得预览图的id
     *
     * @param knowid 知识id
     * @return
     */
    public List<String> getImgView(String knowid);

    /**
     * 获得我的知识数量
     *
     * @param userKey
     * @return
     */
    public int getKnowNumByUser(String userKey);

    /**
     * 获得知识当前版本附件
     *
     * @param knowid
     * @param key    附件类型，可以为空，为空时返回所有
     * @return
     */
    public List<String> getKnowFiles(String knowid, String key);

    /**
     * 通过同步id查询知识
     *
     * @param syncid 同步id
     * @return
     */
    public SkcKnow getSkcKnowBySyncId(String syncid);

    public long getknowAllNum();

    /**
     * 获得知识的分类数量
     *
     * @param knowid
     * @return
     */
    public int getTypeNum(String knowid);

    /**
     * 获得知识的标签数量
     *
     * @param knowid
     * @return
     */
    public int getTagNum(String knowid);

    /**
     * 恢复逻辑删除的知识
     *
     * @param ids
     */
    public void reAble(List<String> ids);

    /**
     * 批量设置知识归属人（创建人 + 可选作者）。
     * <p>
     * 默认仅修改 CUSERKEY/CUSERNAME；{@code changeAuthor=true} 时同步改 AUTHOR。
     * EUSERKEY/EUSERNAME <b>不</b>动（保留"最后修改人"审计链）。
     * 后端按 {@code loginname} 反查 LocalUser.name 写入 CUSERNAME，避免前端串改姓名。
     * <p>
     * 发 1 条 SKC_OBJ·UPDATE 事件（决策：避开 KNOW·UPDATE 触发的全文索引/AI 切片/缓存等重型处理）。
     *
     * @param ids          知识 id 集合
     * @param loginname    新归属人 LOGINNAME
     * @param changeAuthor 是否同步改 AUTHOR
     * @return 实际更新行数
     */
    public int changeOwner(List<String> ids, String loginname, boolean changeAuthor);

    /**
     * 获得标签下的知识
     *
     * @param tagkey
     * @return
     */
    public List<String> getTagKnows(String tagkey);

    /**
     * 批量获得知识
     *
     * @param subids
     * @return
     */
    public List<SkcKnow> getSkcKnowByIds(List<String> subids);

    Integer getKnowVersionNum(String id);

    /**
     * 仅更新知识属性（标题分类标签等）
     *
     * @param webKnowDto
     * @return
     */
    public SkcKnow editKnowAttrs(WebKnowDto webKnowDto);

    /**
     * 获得知识版本信息
     *
     * @param knowid
     * @return
     */
    public List<SkcKnowVersionDto> getKnowVersions(String knowid);

    /**
     * 由版本id获取知识
     *
     * @param versionId
     * @return
     */
    public SkcKnow getSkcKnowByVersionId(String versionId);

    /**
     * 获得用户创建的知识数量
     *
     * @param currentUserKey
     * @return
     */
    public int getUserKnowNum(String currentUserKey);

    /**
     * 获得最新知识
     *
     * @param num
     * @return
     */
    public List<String> getNewKnowids(int num);


    /**
     * 获得版本信息
     *
     * @param versionid
     * @return
     */
    public SkcKnowVersion getKnowVersion(String versionid);

    public List<WebTagDto> getKnowTagDtos(List<String> tagkeys);

    /**
     * 修改版本为拒绝状态
     *
     * @param versionId
     */
    public void rejectKnowVersion(String versionId);

    /**
     * 修改版本为当前版本（配合审核流程）
     *
     * @param versionId
     */
    public void passKnowVersion(String versionId);

    /**
     * 通过查询号检索知识
     *
     * @param sno
     * @return
     */
    public SkcKnow getknowBySno(int sno);

    /**
     * 直接修改一个版本，不生成新的版本（一般用于审核人辅助修改版本）
     *
     * @param webKnowDto
     */
    public void editVersion(@Valid WebKnowDto webKnowDto);

    /**
     * 将一个知识设置为待审核状态【暂时未使用】
     *
     * @param knowid
     */
    public void setAudit(String knowid);

    /**
     * 在wcp知识导入后，重写站内知识引用超链接
     *
     * @param knowId
     */
    public void reWriteKnowLinkByImportWcp(String knowId);

    /**
     * 获得一组分类下的知识id集合
     *
     * @param typeIds
     * @return
     */
    public List<String> getKnowIdsByTypes(List<String> typeIds);
}
