package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ex.FarmFilePath;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.skc.dao.*;
import org.farm2.skc.domain.*;
import org.farm2.skc.dto.SkcKnowVersionDto;
import org.farm2.skc.dto.web.IndexTagsDto;
import org.farm2.skc.dto.web.WebKnowDto;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.enums.FarmKnowFileMarkEnum;
import org.farm2.skc.enums.FarmTagLevelEnum;
import org.farm2.skc.enums.KnowFileTypeEnum;
import org.farm2.skc.enums.KnowModelEnum;
import org.farm2.skc.enums.KnowStateEnum;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.skc.service.SkcKnowTypeServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.skc.utils.Farm2HtmlFileUtils;
import org.farm2.social.domain.SocialInfo;
import org.farm2.social.service.SocialInfoServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.*;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@Service
@Slf4j
public class SkcKnowServiceImpl implements SkcKnowServiceInter {
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private SkcKnowVersionDao skcKnowVersionDao;
    @Autowired
    private SkcKnowFileDao skcKnowFileDao;
    @Autowired
    private SkcKnowDao skcKnowDao;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private SkcKnowTagDao skcKnowTagDao;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcKnowTypeServiceInter skcKnowTypeServiceImpl;
    @Autowired
    private SkcKnowTypeDao skcTypeKnowDao;
    @Autowired
    private SocialInfoServiceInter socialInfoServiceImpl;
    @Autowired
    private SkcTagDao skcTagDao;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;

    private static final String KNOW_MAIN_DOC_FILE_HTML_EXNAME = ".html";


    @Transactional
    @Override
    public SkcKnow insertSkcKnowEntity(SkcKnow skcKnow) {
        FarmDbFields.initInsertBean(skcKnow, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(skcKnow.getType(), "1", skcKnow::setType);
        skcKnowDao.insert(skcKnow);
        Farm2Events.builder(F2EObjectT.KNOW, skcKnow.getId(), F2EActionT.ADD).emit();
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return skcKnow;
    }

    @Transactional
    @Override
    public SkcKnow editSkcKnowEntity(SkcKnow skcKnow) {
        SkcKnow saveSkcKnow = getSkcKnowById(skcKnow.getId());
        FarmExceptionUtils.throwNullEx(saveSkcKnow, I18n.msg("知识不存在:?", skcKnow.getId()));
        saveSkcKnow.setId(skcKnow.getId());
        saveSkcKnow.setTitle(skcKnow.getTitle());
        saveSkcKnow.setDocdescribe(skcKnow.getDocdescribe());
        saveSkcKnow.setKnowmodel(skcKnow.getKnowmodel());
        saveSkcKnow.setAuthor(skcKnow.getAuthor());
        saveSkcKnow.setPubtime(skcKnow.getPubtime());
        saveSkcKnow.setSource(skcKnow.getSource());
        saveSkcKnow.setState(skcKnow.getState());
        saveSkcKnow.setCtime(skcKnow.getCtime());
        saveSkcKnow.setEtime(skcKnow.getEtime());
        saveSkcKnow.setCusername(skcKnow.getCusername());
        saveSkcKnow.setCuserkey(skcKnow.getCuserkey());
        saveSkcKnow.setEusername(skcKnow.getEusername());
        saveSkcKnow.setEuserkey(skcKnow.getEuserkey());
        saveSkcKnow.setPcontent(skcKnow.getPcontent());
        saveSkcKnow.setRuninfoid(skcKnow.getRuninfoid());
        saveSkcKnow.setSyncid(skcKnow.getSyncid());
        saveSkcKnow.setVersionid(skcKnow.getVersionid());
        saveSkcKnow.setSno(skcKnow.getSno());
        saveSkcKnow.setValiditys(skcKnow.getValiditys() == null ? null : skcKnow.getValiditys().replace("NONE", ""));
        saveSkcKnow.setValiditye(skcKnow.getValiditye() == null ? null : skcKnow.getValiditye().replace("NONE", ""));

        FarmDbFields.initUpdateBean(saveSkcKnow, FarmUserContextLoader.getCurrentUser());
        skcKnowDao.update(saveSkcKnow);
        Farm2Events.builder(F2EObjectT.KNOW, saveSkcKnow.getId(), F2EActionT.UPDATE)
                .objectOwner(saveSkcKnow.getCuserkey()).emit();
        return saveSkcKnow;
    }

    @Transactional
    @Override
    public SkcKnow getSkcKnowById(String id) {
        return skcKnowDao.findById(id);
    }

    @Transactional
    @Override
    public SkcKnow getSkcKnowById(String id, boolean byCache) {
        SkcKnow ksfile = FarmCaches.getInstance().getCacheData(id, FarmCacheKeys.KNOW);
        if (ksfile == null) {
            ksfile = skcKnowDao.findById(id);
            FarmCaches.getInstance().putCacheData(id, ksfile, FarmCacheKeys.KNOW);
        }
        return ksfile;
    }


    @Override
    public List<SkcKnow> getSkcKnows(DataQuery query) {
        return skcKnowDao.queryData(query.setCount(false)).getData(SkcKnow.class);
    }


    @Transactional
    @Override
    public DataResult searchSkcKnow(DataQuery query) {
        DataResult result = skcKnowDao.queryData(query);
        return result;
    }

    @Override
    public int getSkcKnowNum(DataQuery query) {
        return skcKnowDao.countData(query);
    }


    @Transactional
    @Override
    public void delSkcKnowByLogic(String id) {
        SkcKnow know = skcKnowDao.findById(id);
        know.setState("9");
        skcKnowDao.update(know);
        //注册事件
        Farm2Events.builder(F2EObjectT.KNOW, id, F2EActionT.DELETE).emit();
    }


    @Transactional
    @Override
    public void delSkcKnowByPhysics(String id) {
        SkcKnow know = skcKnowDao.findById(id);
        if (!know.getState().equals("9")) {
            throw new RuntimeException("请先逻辑删除知识：" + know.getTitle());
        }
        //删除分类
        skcTypeKnowDao.delete(DBRuleList.getInstance().add(new DBRule("KNOWID", id, "=")).toList());
        //删除版本
        skcKnowVersionDao.delete(DBRuleList.getInstance().add(new DBRule("KNOWID", id, "=")).toList());
        //删除标签
        skcKnowTagDao.delete(DBRuleList.getInstance().add(new DBRule("KNOWID", id, "=")).toList());
        //删除附件关联信息
        List<SkcKnowFile> kfiles = skcKnowFileDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", id, "=")).toList());
        for (SkcKnowFile kfile : kfiles) {
            resourceFileServiceImpl.cancel(kfile.getFileid(), Farm2RegisteTypeEnum.SKC_KNOW, id);
            skcKnowFileDao.deleteById(kfile.getId());
        }
        skcKnowDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return skcKnowDao.countData(query);
    }


    /**
     * 从html中提取知识附件
     *
     * @return
     */
    @Override
    public List<SkcKnowFile> getFilesByHtml(Document doc) {
        return Farm2HtmlFileUtils.getFilesByHtml(doc).getFiles();
    }

    @Override
    public String getKnowText(SkcKnow know, boolean isByCache) {
        return getKnowText(know, know.getVersionid(), isByCache);
    }

    @Override
    public String getKnowText(SkcKnow know, String versionId, boolean isByCache) {
        return getKnowText(know.getId(), versionId, isByCache);
    }

    private String getKnowText(String knowId, String versionId, boolean isByCache) {
        String key = FarmCaches.getKey(knowId, versionId);
        if (isByCache && FarmCaches.getInstance().isCacheData(key, FarmCacheKeys.KNOW_TEXT)) {
            return FarmCaches.getInstance().getCacheData(key, FarmCacheKeys.KNOW_TEXT);
        } else {
            String text = "";
            List<SkcKnowFile> files = skcKnowFileDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", knowId, "=")).add(new DBRule("TYPE", KnowFileTypeEnum.MAIN_DOC.getKey(), "=")).add(new DBRule("VERSIONID", versionId, "=")).toList());
            if (files.size() > 0) {
                FarmFilePath filePath = resourceFileServiceImpl.getFilePath(resourceFileServiceImpl.getResourceFileById(files.get(0).getFileid(), true));
                try {
                    text = Farm2FileUtils.readText(filePath.getFile());
                } catch (IOException e) {
                    log.error("读取知识正文文件失败", e);
                    return e.getMessage();
                }
            }
            FarmCaches.getInstance().putCacheData(key, text, FarmCacheKeys.KNOW_TEXT);
            return text;
        }
    }

    @Override
    public String getKnowHtml(SkcKnow know) {
        return getKnowHtml(know, know.getVersionid());
    }

    @Override
    public String getKnowHtml(SkcKnow know, String versionId) {
        String text = getKnowText(know, versionId, false);
        Document htmldoc = Jsoup.parse(text);
        Elements videos = htmldoc.getElementsByTag("video");
        for (Element video : videos) {
            video.attr("controls", "true");
        }
        return htmldoc.html();
    }

    /**
     * 创建一个文档附件（保存知识主文档）
     *
     * @param title
     * @param html
     * @return
     */
    private ResourceFile creatKnowFile(String title, String html) {
        ResourceFile rfile = resourceFileServiceImpl.saveFile(title + KNOW_MAIN_DOC_FILE_HTML_EXNAME, html);
        return rfile;
    }

    private SkcKnowVersion creatVersion(WebKnowDto know, String knowid, String note, boolean isAudit) {
        SkcKnowVersion version = new SkcKnowVersion();
        FarmDbFields.initInsertBean(version, FarmUserContextLoader.getCurrentUser());
        if (StringUtils.isBlank(knowid)) {
            version.setKnowid("NONE");
        } else {
            version.setKnowid(knowid);
        }
        version.setPcontent(note);
        version.setValiditys(know.getValiditys());
        version.setValiditye(know.getValiditye());
        version.setState(isAudit ? "3" : "2");
        version.setTitle(know.getTitle());
        version.setDocdescribe(know.getDocdescribe());
        if (know.getTypes() != null) {
            version.setTypeids(know.getTypes().stream().map(node -> node.getId()).collect(Collectors.joining(",")));
        } else {
            if (StringUtils.isNotBlank(knowid)) {
                version.setTypeids(skcTypeServiceImpl.getKnowTypeIds(knowid).stream().collect(Collectors.joining(",")));
            }
        }
        version.setTagkeys(know.getTags().stream().map(node -> node.getTagkey()).collect(Collectors.joining(",")));
        skcKnowVersionDao.insert(version);
        return version;
    }

    /**
     * 绑定知识标签
     *
     * @param know
     * @param tags
     */
    @Transactional
    @Override
    public void bindTags(SkcKnow know, List<WebTagDto> tags, boolean isDelAlltags) {
        // null 防御：当前所有调用方都不会传 null，但方法签名允许——
        // 统一收敛为空列表，避免下方 stream/循环处踩 NPE。
        if (tags == null) {
            tags = List.of();
        }
        // cdtag 守门：与 /api/wtag/tags(WebTagController) 的过滤策略保持一致——
        // 当系统参数 farm2.config.permission.cdtag.able=false 时，静默丢弃传入列表中的 type=3 自定义标签。
        // 目的：避免"前端旧页面缓存 + 服务端开关被临时关掉"或绕过弹窗直调保存接口，导致自定义标签数据脏入。
        // 静默丢弃而非抛错，保持与既有回填接口一致的宽容策略；系统标签(type=2)不受影响。
        if (!tags.isEmpty()
                && !FarmParameter.getInstance().getBooleanParameter("farm2.config.permission.cdtag.able")) {
            tags = tags.stream().filter(t -> t != null && !"3".equals(t.getType())).toList();
        }
        List<SkcKnowTag> otags = skcKnowTagDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", know.getId(), "=")).toList());
        //删除的标签
        Set<String> delTagKeys = new HashSet<>(otags.stream()
                .map(node -> node.getTagkey())
                .collect(Collectors.toSet()));
        //新增的标签
        Set<String> addTagKeys = new HashSet<>(tags.stream()
                .map(node -> node.getTagkey())
                .collect(Collectors.toSet()));
        delTagKeys.removeAll(tags.stream()
                .map(node -> node.getTagkey())
                .collect(Collectors.toSet()));
        addTagKeys.removeAll(otags.stream()
                .map(node -> node.getTagkey())
                .collect(Collectors.toSet()));
        //删除标签
        if (isDelAlltags) {
            for (String tagkey : delTagKeys) {
                skcKnowTagDao.delete(DBRuleList.getInstance().add(new DBRule("TAGKEY", tagkey, "=")).add(new DBRule("KNOWID", know.getId(), "=")).toList());
            }
        }
        //添加标签
        for (WebTagDto wtag : tags) {
            if (addTagKeys.contains(wtag.getTagkey())) {
                SkcKnowTag tag = new SkcKnowTag();
                FarmDbFields.initInsertBean(tag, FarmUserContextLoader.getCurrentUser());
                tag.setNote(wtag.getName());
                tag.setKnowid(know.getId());
                tag.setTagkey(wtag.getTagkey());
                tag.setType(wtag.getType());
                tag.setTitle(wtag.getName());
                skcKnowTagDao.insert(tag);
            }
        }
        //刷新缓存
        for (String key : delTagKeys.addAll(addTagKeys) ? delTagKeys : delTagKeys) {
            Farm2Events.builder(F2EObjectT.TAG, key, F2EActionT.REFRESH).emit();
        }
    }

    /**
     * 设置附件的应用标记(比如标记为图片)
     *
     * @param kfile
     */
    @Override
    public void initFileMark(SkcKnowFile kfile) {
        ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(kfile.getFileid(), true);
        if (rfile == null) {
            throw new RuntimeException("附件不存在或已被清理，请重新上传图片后再提交，fileid=" + kfile.getFileid());
        }
        if (Farm2FileUtils.isImg(rfile.getExname())) {
            File file = resourceFileServiceImpl.getFile(rfile);
            if (Farm2FileUtils.viewImg(file, rfile.getExname())) {
                String mark = kfile.getMark();
                if (mark == null) {
                    mark = FarmKnowFileMarkEnum.viewImg.getKey();
                } else {
                    mark = mark.replace(FarmKnowFileMarkEnum.viewImg.getKey(), "");
                    mark = mark + FarmKnowFileMarkEnum.viewImg.getKey();
                }
                kfile.setMark(mark);
            }
        }
        kfile.setExname(rfile.getExname());
    }

    @Transactional
    @Override
    public SkcKnow creatKnow(WebKnowDto webKnowDto, boolean isAudit) {
        List<SkcKnowFile> sfiles = new ArrayList<>();
        String html = webKnowDto.getText();
        Document doc = Jsoup.parse(html);
        sfiles.addAll(getFilesByHtml(doc));
        FarmDbFields.initField(webKnowDto, "editPop", "");
        //添加一个俩转义方法（如果系统中引用了skc的预览图一律在修改前转成附件链接）
        Farm2HtmlFileUtils.convertSysImgUrl(doc);
        {//创建附件
            ResourceFile mianFile = creatKnowFile(webKnowDto.getTitle(), doc.html());
            sfiles.add(new SkcKnowFile(mianFile.getId(), KnowFileTypeEnum.MAIN_DOC));
        }
        //创建版本
        SkcKnowVersion version = creatVersion(webKnowDto, null, "初次创建", isAudit);
        //创建知识
        SkcKnow know = new SkcKnow();
        {
            FarmDbFields.initInsertBean(know, FarmUserContextLoader.getCurrentUser());
            know.setAuthor(FarmUserContextLoader.getCurrentUser().getName());
            know.setDocdescribe(webKnowDto.getDocdescribe());
            if (StringUtils.isNotBlank(webKnowDto.getValiditys()) && !webKnowDto.getValiditys().equals("NONE")) {
                know.setValiditys(webKnowDto.getValiditys());
            }
            if (StringUtils.isNotBlank(webKnowDto.getValiditye()) && !webKnowDto.getValiditye().equals("NONE")) {
                know.setValiditye(webKnowDto.getValiditye());
            }
            know.setKnowmodel(KnowModelEnum.DOC_KNOW.getKey());
            FarmBeanUtils.runFunctionByBlank(know.getEditpop(), "1", know::setEditpop);
            FarmBeanUtils.runFunctionByBlank(know.getSyncid(), webKnowDto.getSyncid(), know::setSyncid);
            know.setPubtime(FarmTimeTool.getTimeDate14());
            know.setRuninfoid("NONE");
            if (isAudit) {
                know.setState(KnowStateEnum.WAIT_AUDIT.getKey());
            } else {
                know.setState(KnowStateEnum.ABLE.getKey());
            }
            know.setTitle(webKnowDto.getTitle());
            know.setEditpop(webKnowDto.getEditPop());
            FarmBeanUtils.runFunctionByBlank(know.getSyncid(), version.getId(), know::setSyncid);
            know.setVersionid(version.getId());
            skcKnowDao.insert(know);
        }
        for (SkcKnowFile kfile : sfiles) {
            kfile.setVersionid(version.getId());
            kfile.setKnowid(know.getId());
            initFileMark(kfile);
            skcKnowFileDao.insert(kfile);
            resourceFileServiceImpl.submit(kfile.getFileid(), Farm2RegisteTypeEnum.SKC_KNOW, know.getId());
        }
        //绑定知识标签
        {
            bindTags(know, webKnowDto.getTags(), true);
        }
        {//关联分类
            if (webKnowDto.getTypes() != null) {
                skcKnowTypeServiceImpl.bindKnowTypes(know.getId(), webKnowDto.getTypes().stream().map((node) -> {
                    return node.getId();
                }).toList());
            }
        }
        version.setKnowid(know.getId());
        skcKnowVersionDao.update(version);
        if (!isAudit) {
            //注册事件
            Farm2Events.builder(F2EObjectT.KNOW, know.getId(), F2EActionT.ADD).emit();
        }
        return know;
    }

    @Transactional
    @Override
    public void initSNO(SkcKnow know) {
        //检查是否有检索号
        if (know.getSno() == null && StringUtils.isNotBlank(know.getId())) {
            SkcKnow updateKnow = skcKnowDao.findById(know.getId());
            if (updateKnow != null && updateKnow.getSno() == null) {
                //生成检索号
                Integer max = skcKnowDao.getMaxIntValue("SNO");
                if (max == null) {
                    max = 0;
                }
                //保存检索号
                updateKnow.setSno(max + 1);
                skcKnowDao.update(updateKnow);
            }
        }
    }

    @Transactional
    @Override
    public SkcKnow editKnow(WebKnowDto webKnowDto, boolean isAudit) {
        SkcKnow know = skcKnowDao.findById(webKnowDto.getId());
        List<SkcKnowFile> sfiles = new ArrayList<>();
        String html = webKnowDto.getText();
        Document doc = Jsoup.parse(html);
        //添加一个俩转义方法（如果系统中引用了skc的预览图一律在修改前转成附件链接）
        Farm2HtmlFileUtils.convertSysImgUrl(doc);
        sfiles.addAll(getFilesByHtml(doc));
        {//创建附件
            ResourceFile mianFile = creatKnowFile(webKnowDto.getTitle(), doc.html());
            sfiles.add(new SkcKnowFile(mianFile.getId(), KnowFileTypeEnum.MAIN_DOC));
        }
        //创建版本
        SkcKnowVersion version = creatVersion(webKnowDto, webKnowDto.getId(), webKnowDto.getVersionNote(), isAudit);
        if (isAudit) {
            SkcKnow newKnow = new SkcKnow();
            FarmBeanUtils.copyProperties(know, newKnow);
            know = newKnow;
            //返回待审核版本
            know.setVersionid(version.getId());
        }
        if (!isAudit) {
            //更新知识属性
            know = editKnowAttrs(webKnowDto);
            //更新知识版本
            know.setVersionid(version.getId());
            skcKnowDao.update(know);
            SocialInfo info = socialInfoServiceImpl.loadInfo(F2EObjectT.KNOW, know.getId(), false);
            info.setVersionnum(getKnowVersionNum(know.getId()));
            socialInfoServiceImpl.editSocialInfoEntity(info);
        }
        for (SkcKnowFile kfile : sfiles) {
            kfile.setVersionid(version.getId());
            kfile.setKnowid(know.getId());
            initFileMark(kfile);
            skcKnowFileDao.insert(kfile);
            resourceFileServiceImpl.submit(kfile.getFileid(), Farm2RegisteTypeEnum.SKC_KNOW, know.getId());
        }
        if (!isAudit) {
            //注册事件
            Farm2Events.builder(F2EObjectT.KNOW, know.getId(), F2EActionT.UPDATE)
                    .objectOwner(know.getCuserkey()).emit();
        }
        return know;
    }

    @Override
    public Integer getKnowVersionNum(String knowid) {
        int num = skcKnowVersionDao.countData(DBRuleList.getInstance().add(new DBRule("KNOWID", knowid, "=")).add(new DBRule("STATE", "2", "=")).toList());
        return num;
    }

    /**
     * 更新知识属性（标题/描述/效期/标签/分类）。
     * <p>
     * 注意：本方法**不发送** KNOW.UPDATE 事件 —— 它既是对外入口也被 {@link #editKnow} /
     * {@link #passKnowVersion} 内部复用，若在此发送会导致一次业务操作重复发两次事件
     * （进而造成积分重复、消息重复、索引重复重建）。事件由各调用方在流程结束后自行发送。
     */
    @Transactional
    @Override
    public SkcKnow editKnowAttrs(WebKnowDto webKnowDto) {
        //更新知识
        SkcKnow know = skcKnowDao.findById(webKnowDto.getId());
        {
            FarmDbFields.initUpdateBean(know, FarmUserContextLoader.getCurrentUser());
            know.setDocdescribe(webKnowDto.getDocdescribe());
            know.setTitle(webKnowDto.getTitle());
            if (StringUtils.isNotBlank(webKnowDto.getValiditys())) {
                if (webKnowDto.getValiditys().equals("NONE")) {
                    know.setValiditys("");
                } else {
                    know.setValiditys(webKnowDto.getValiditys());
                }
            }
            if (StringUtils.isNotBlank(webKnowDto.getValiditye())) {
                if (webKnowDto.getValiditye().equals("NONE")) {
                    know.setValiditye("");
                } else {
                    know.setValiditye(webKnowDto.getValiditye());
                }
            }
            if (StringUtils.isNotBlank(webKnowDto.getEditPop())) {
                know.setEditpop(webKnowDto.getEditPop());
            } else {
                know.setEditpop("1");//1继承分类，0本人
            }
            skcKnowDao.update(know);
        }
        //绑定知识标签
        {
            bindTags(know, webKnowDto.getTags(), true);
        }
        {//关联分类
            if (webKnowDto.getTypes() != null) {
                skcKnowTypeServiceImpl.bindKnowTypes(know.getId(), webKnowDto.getTypes().stream().map((node) -> {
                    return node.getId();
                }).toList());
            }
        }
        //事件由调用方发送（见本方法注释），此处不 emit，避免重复
        return know;
    }

    @Transactional
    @Override
    public List<SkcKnowVersionDto> getKnowVersions(String knowid) {
        SkcKnow know = skcKnowDao.findById(knowid);
        List<SkcKnowVersion> versions = skcKnowVersionDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", knowid, "=")).add(new DBRule("STATE", "2", "=")).toList());
        versions.sort((n1, n2) -> n2.getCtime().compareTo(n1.getCtime()));
        List<SkcKnowVersionDto> dtos = versions.stream().map((node) -> {
            SkcKnowVersionDto dto = new SkcKnowVersionDto();
            dto.setId(node.getId());
            dto.setCtime(node.getCtime());
            dto.setCuserkey(node.getCuserkey());
            dto.setCusername(node.getCusername());
            dto.setState(node.getState());
            dto.setPcontent(node.getPcontent());
            if (know.getVersionid().equals(node.getId())) {
                dto.setCurrent(true);
            } else {
                dto.setCurrent(false);
            }
            return dto;
        }).toList();
        return dtos;
    }

    @Transactional
    @Override
    public SkcKnow getSkcKnowByVersionId(String versionId) {
        SkcKnowVersion version = skcKnowVersionDao.findById(versionId);
        if (version == null) {
            throw new RuntimeException("当前版本不存在:" + versionId);
        }
        return skcKnowDao.findById(version.getKnowid());
    }

    @Override
    public int getUserKnowNum(String currentUserKey) {
        return skcKnowDao.countData(DBRuleList.getInstance()
                .add(new DBRule("CUSERKEY", currentUserKey, "="))
                .add(new DBRule("STATE", "1", "="))
                .toList());
    }

    @Transactional
    @Override
    public List<String> getNewKnowids(int num) {
        return skcKnowDao.getNewKnowids(num);
    }

    @Override
    public SkcKnowVersion getKnowVersion(String versionid) {
        return skcKnowVersionDao.findById(versionid);
    }

    @Override
    public List<WebTagDto> getKnowTagDtos(List<String> tagkeys) {
        List<WebTagDto> dTos = new ArrayList<>();
        for (String tagKey : tagkeys) {
            if (StringUtils.isNotBlank(tagKey.trim())) {
                SkcTag wTag = skcTagServiceImpl.getTagByNameOrKey(tagKey);
                WebTagDto dTo = new WebTagDto();
                if (wTag != null) {
                    dTo.setName(wTag.getName());
                    dTo.setType("2");
                    dTo.setTagkey(wTag.getTagkey());
                    //填充标签分级（与标签分级判定同源，带缓存），供前端按分级配色
                    FarmTagLevelEnum level = skcTagServiceImpl.resolveTagLevel(wTag.getId(), true);
                    dTo.setTaglevel(level == null ? null : level.name());
                } else {
                    dTo.setName(tagKey);
                    dTo.setType("3");
                    dTo.setTagkey(tagKey);
                }
                dTos.add(dTo);
            }
        }
        return dTos;
    }

    @Transactional
    @Override
    public void rejectKnowVersion(String versionId) {
        //修改版本 4审核拒绝
        SkcKnowVersion version = skcKnowVersionDao.findById(versionId);
        if (version == null) {
            throw new RuntimeException("知识版本不存在，请手动刷新以更新页面。");
        }
        version.setState("4");
        skcKnowVersionDao.update(version);
        //修复知识 4审核拒绝
        SkcKnow know = skcKnowDao.findById(version.getKnowid());
        if (know.getState().equals("2")) {
            //只有初始版本被拒绝才修改知识状态
            know.setState("4");
            skcKnowDao.update(know);
        }
    }

    @Override
    public void passKnowVersion(String versionId) {
        SkcKnowVersion version = skcKnowVersionDao.findById(versionId);
        if (version == null) {
            throw new RuntimeException("知识版本不存在，请手动刷新以更新页面。");
        }
        //启用版本 1开放
        version.setState("2");
        skcKnowVersionDao.update(version);
        WebKnowDto knowDto = new WebKnowDto();
        knowDto.setId(version.getKnowid());
        knowDto.setTitle(version.getTitle());
        knowDto.setDocdescribe(version.getDocdescribe());
        knowDto.setTypes(skcTypeServiceImpl.getWebTypes(version.getTypeids()));
        knowDto.setTags(skcTagServiceImpl.getWebTags(version.getTagkeys()));
        editKnowAttrs(knowDto);
        SkcKnow know = skcKnowDao.findById(version.getKnowid());
        //知识处于待审核(2)或初次创建被拒绝(4)：本次通过属于"首次创建通过"；
        //知识原本已开放(1)：本次通过属于"修改通过"
        boolean firstPublish = know.getState().equals(KnowStateEnum.WAIT_AUDIT.getKey()) || know.getState().equals("4");
        if (firstPublish) {
            //启用知识 1开放
            know.setState(KnowStateEnum.ABLE.getKey());
        }
        know.setVersionid(version.getId());
        know.setEusername(version.getCusername());
        know.setEuserkey(version.getCuserkey());
        know.setValiditys(version.getValiditys());
        know.setValiditye(version.getValiditye());
        skcKnowDao.update(know);
        SocialInfo info = socialInfoServiceImpl.loadInfo(F2EObjectT.KNOW, know.getId(), false);
        info.setVersionnum(getKnowVersionNum(know.getId()));
        socialInfoServiceImpl.editSocialInfoEntity(info);
        //注册事件（editKnowAttrs 不再 emit，由本方法负责发送）：
        //首次创建通过发 ADD（KNOW.ADD 积分规则此时才生效），修改通过发 UPDATE；
        //动作人为版本提交人而非当前审核人，与免审核创建/修改事件的动作人保持一致
        F2EActionT actionT = firstPublish ? F2EActionT.ADD : F2EActionT.UPDATE;
        Farm2Events.builder(F2EObjectT.KNOW, know.getId(), actionT)
                .objectOwner(know.getCuserkey()).operatorLoginName(version.getCuserkey()).emit();
    }

    @Transactional
    @Override
    public SkcKnow getknowBySno(int sno) {
        List<SkcKnow> knows = skcKnowDao.find(DBRuleList.getInstance().add(new DBRule("SNO", sno, "="))
                .add(new DBRule("STATE", "1", "=")).toList());
        if (knows.size() > 0) {
            return knows.get(0);
        }
        return null;
    }

    @Transactional
    @Override
    public void editVersion(WebKnowDto webKnowDto) {
        if (StringUtils.isBlank(webKnowDto.getVersionid())) {
            throw new IllegalArgumentException("版本ID不能为空");
        }
        // 1. 获取要编辑的版本
        SkcKnowVersion version = skcKnowVersionDao.findById(webKnowDto.getVersionid());
        if (version == null) {
            throw new RuntimeException("版本不存在: " + webKnowDto.getVersionid());
        }

        // 2. 解析 HTML 内容，提取附件
        String html = webKnowDto.getText();
        Document doc = Jsoup.parse(html);
        //添加一个俩转义方法（如果系统中引用了skc的预览图一律在修改前转成附件链接）
        Farm2HtmlFileUtils.convertSysImgUrl(doc);
        // 3. 创建新的主文档文件
        ResourceFile mainFile = creatKnowFile(webKnowDto.getTitle(), doc.html());
        // 4. 删除旧的 MAIN_DOC 类型附件（当前版本）
        // 删除旧主文档
        cancelAndDeleteKnowFiles(version.getId(), version.getKnowid(), KnowFileTypeEnum.MAIN_DOC.getKey());
        // 5. 插入新的主文档附件
        SkcKnowFile newMainFile = new SkcKnowFile(mainFile.getId(), KnowFileTypeEnum.MAIN_DOC);
        newMainFile.setVersionid(version.getId());
        newMainFile.setKnowid(version.getKnowid());
        initFileMark(newMainFile);
        skcKnowFileDao.insert(newMainFile);
        resourceFileServiceImpl.submit(mainFile.getId(), Farm2RegisteTypeEnum.SKC_KNOW, version.getKnowid());

        // 6. 更新其他附件（从 HTML 中提取）
        List<SkcKnowFile> htmlFiles = getFilesByHtml(doc);
        cancelAndDeleteKnowFiles(version.getId(), version.getKnowid(), null);
        if (!htmlFiles.isEmpty()) {
            // 3. 插入新解析出的附件
            for (SkcKnowFile file : htmlFiles) {
                file.setVersionid(version.getId());
                file.setKnowid(version.getKnowid());
                initFileMark(file);
                skcKnowFileDao.insert(file);
                resourceFileServiceImpl.submit(file.getFileid(), Farm2RegisteTypeEnum.SKC_KNOW, version.getKnowid());
            }
        }

        // 7. 更新版本元数据
        version.setTitle(webKnowDto.getTitle());
        version.setDocdescribe(webKnowDto.getDocdescribe());
        version.setPcontent(webKnowDto.getVersionNote()); // 备注

        // 更新类型和标签
        if (webKnowDto.getTypes() != null) {
            version.setTypeids(webKnowDto.getTypes().stream()
                    .map(WebTypeDto::getId)
                    .filter(StringUtils::isNotBlank)
                    .collect(Collectors.joining(",")));
        }
        if (webKnowDto.getTags() != null) {
            version.setTagkeys(webKnowDto.getTags().stream()
                    .map(WebTagDto::getTagkey)
                    .filter(StringUtils::isNotBlank)
                    .collect(Collectors.joining(",")));
        }

        // 更新操作人信息
        version.setEtime(FarmTimeTool.getTimeDate14());
        version.setEusername(Objects.requireNonNull(FarmUserContextLoader.getCurrentUser()).getName());
        version.setEuserkey(FarmUserContextLoader.getCurrentUserKey());
        version.setValiditye(webKnowDto.getValiditye());
        version.setValiditys(webKnowDto.getValiditys());
        //version.setPcontent("版本修改");
        // 8. 保存更新
        skcKnowVersionDao.update(version);
        // 9. 清除相关缓存（如果有必要）
        Farm2Events.builder(F2EObjectT.KNOW_VERSION, version.getId(), F2EActionT.UPDATE)
                .objectOwner(version.getCuserkey()).emit();
    }

    @Override
    public void setAudit(String knowid) {
        SkcKnow know = skcKnowDao.findById(knowid);
        know.setState("2");
        skcKnowDao.update(know);
    }

    /**
     * 重写知识正文中的旧版超链接（knowview/webdoc/view/Pubxxx.html）为新版链接（/knowview/真实ID）
     *
     * @param knowid 当前知识ID
     */
    @Override
    @Transactional
    public void reWriteKnowLinkByImportWcp(String knowid) {
        if (StringUtils.isBlank(knowid)) {
            return;
        }

        SkcKnow know = skcKnowDao.findById(knowid);
        if (know == null || StringUtils.isBlank(know.getVersionid())) {
            return;
        }

        // 1. 获取当前知识的HTML文本（不走缓存）
        String htmlText = getKnowText(know, know.getVersionid(), false);
        if (StringUtils.isBlank(htmlText)) {
            return;
        }

        Document doc = Jsoup.parse(htmlText);

        boolean modified = false;

        // 2. 遍历所有 <a> 标签
        for (Element a : doc.getElementsByTag("a")) {
            String href = a.attr("href");
            if (StringUtils.isBlank(href)) {
                continue;
            }

            // 3. 匹配旧版链接格式：knowview/webdoc/view/Pub<syncid>.html
            // 示例: knowview/webdoc/view/Pub2c95809094eec46c019c2de449314b87.html
            if (href.matches(".*webdoc/view/Pub([a-zA-Z0-9]+)\\.html.*")) {
                // 4. 提取 syncid
                String syncid = href.replaceAll(".*webdoc/view/Pub([a-zA-Z0-9]+)\\.html.*", "$1");
                // 5. 根据 syncid 查找新系统中的知识
                SkcKnow targetKnow = this.getSkcKnowBySyncId(syncid);
                if (targetKnow != null && StringUtils.isNotBlank(targetKnow.getId())) {
                    // 6. 替换为新链接：/knowview/<new_know_id>
                    String newHref = "/knowview/" + targetKnow.getId();
                    a.attr("href", newHref);
                    modified = true;
                    log.debug("Rewrite link: {} -> {}", href, newHref);
                }
            }
        }

        // 7. 如果有修改，更新主文档文件
        if (modified) {
            // 获取当前主文档文件记录
            List<SkcKnowFile> mainFiles = skcKnowFileDao.find(
                    DBRuleList.getInstance()
                            .add(new DBRule("KNOWID", knowid, "="))
                            .add(new DBRule("VERSIONID", know.getVersionid(), "="))
                            .add(new DBRule("TYPE", KnowFileTypeEnum.MAIN_DOC.getKey(), "="))
                            .toList()
            );

            if (!mainFiles.isEmpty()) {
                String fileId = mainFiles.get(0).getFileid();
                ResourceFile oldFile = resourceFileServiceImpl.getResourceFileById(fileId, true);
                if (oldFile != null) {
                    // 8. 更新 ResourceFile 的内容（覆盖原HTML）
                    resourceFileServiceImpl.updateFileContent(oldFile.getId(), doc.html());
                    log.info("Updated knowledge links for knowId: {}", knowid);
                }
            }
        }
    }

    @Override
    public List<String> getKnowIdsByTypes(List<String> typeIds) {
        List<SkcKnowType> ktypes = skcTypeKnowDao.find(DBRuleList.getInstance().add(new WhereInRule("TYPEID", new HashSet<>(typeIds))).toList());
        return ktypes.stream().map(SkcKnowType::getKnowid).collect(Collectors.toList());
    }

    /**
     * 根据指定条件注销并删除知识版本关联的附件记录（SkcKnowFile）。
     * <p>
     * 该方法会：
     * 1. 查询符合条件的附件记录；
     * 2. 对每个附件调用 resourceFileService.cancel()，解除资源文件的业务引用；
     * 3. 删除对应的 SkcKnowFile 数据库记录。
     * <p>
     * 注意：此操作会真实释放资源引用，确保 ResourceFile 的引用计数正确，
     * 避免存储泄漏。必须与 submit() 成对使用。
     *
     * @param versionId 知识版本 ID，用于限定要清理的附件所属版本
     * @param knowId    知识 ID，用于资源注销时的业务标识
     * @param fileType  附件类型：
     *                  - 若不为 null，则只处理指定类型的附件（如 MAIN_DOC）；
     *                  - 若为 null，则处理所有非 MAIN_DOC 类型的附件（即 HTML 提取的图片、视频等）
     */
    private void cancelAndDeleteKnowFiles(String versionId, String knowId, String fileType) {
        DBRuleList rules = DBRuleList.getInstance()
                .add(new DBRule("VERSIONID", versionId, "="))
                .add(new DBRule("KNOWID", knowId, "="));

        if (fileType != null) {
            rules.add(new DBRule("TYPE", fileType, "="));
        } else {
            rules.add(new DBRule("TYPE", KnowFileTypeEnum.MAIN_DOC.getKey(), "!="));
        }

        List<SkcKnowFile> files = skcKnowFileDao.find(rules.toList());
        for (SkcKnowFile file : files) {
            resourceFileServiceImpl.cancel(file.getFileid(), Farm2RegisteTypeEnum.SKC_KNOW, knowId);
            skcKnowFileDao.deleteById(file.getId());
        }
    }

    @Override
    public List<String> getInvalidVersionFileIds(SkcKnow know) {
        //找到知识所有附件
        List<SkcKnowFile> skfiles = skcKnowFileDao.
                find(DBRuleList.getInstance().add(new DBRule("KNOWID", know.getId(), "=")).toList());
        Set<String> all = new HashSet<>();
        all.addAll(skfiles.stream().map(b -> b.getFileid()).toList());
        //找到当前附件
        Set<String> version = new HashSet<>();
        version.addAll(skfiles.stream().filter(b -> (b.getVersionid().equals(know.getVersionid()))).map(b -> b.getFileid()).toList());
        //所有的去掉当前的
        all.removeAll(version);
        return all.stream().toList();
    }

    @Override
    public List<WebTagDto> getKnowTagDtos(SkcKnow know, boolean isByCache) {
        return getKnowTagDtos(know.getId(), isByCache);
    }

    public List<WebTagDto> getKnowTagDtos(String knowId, boolean isByCache) {
        if (isByCache && FarmCaches.getInstance().isCacheData(knowId, FarmCacheKeys.KNOW_TAGS)) {
            return FarmCaches.getInstance().getCacheData(knowId, FarmCacheKeys.KNOW_TAGS);
        } else {
            List<WebTagDto> dTos = new ArrayList<>();
            List<SkcKnowTag> tags = skcKnowTagDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", knowId, "=")).toList());
            for (SkcKnowTag wTag : tags) {
                WebTagDto dTo = new WebTagDto();
                dTo.setName(wTag.getTitle());
                dTo.setType(wTag.getType());
                if (!dTo.getType().equals("2")) {
                    dTo.setType("3");
                }
                dTo.setTagkey(wTag.getTagkey());
                dTo.setKnowNum(0);
                //填充标签分级（与标签分级判定同源，带缓存），供前端按分级配色
                if ("2".equals(dTo.getType())) {
                    SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(wTag.getTagkey());
                    if (tag != null) {
                        FarmTagLevelEnum level = skcTagServiceImpl.resolveTagLevel(tag.getId(), true);
                        dTo.setTaglevel(level == null ? null : level.name());
                    }
                }
                dTos.add(dTo);
            }
            FarmCaches.getInstance().putCacheData(knowId, dTos, FarmCacheKeys.KNOW_TAGS);
            return dTos;
        }
    }

    @Override
    public List<SkcTag> getKnowTags(String knowId) {
        List<SkcTag> dTos = new ArrayList<>();
        List<SkcKnowTag> tags = skcKnowTagDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", knowId, "=")).toList());
        for (SkcKnowTag wTag : tags) {
            SkcTag tag = skcTagDao.findByKey(wTag.getTagkey());
            if (tag != null) {
                dTos.add(tag);
            }
        }
        return dTos;
    }

    @Override
    public Set<String> getKnowIdsByTagKey(String tagkey) {
        if (StringUtils.isBlank(tagkey)) {
            return new HashSet<>();
        }
        // 跨全分类查询挂有该标签的知识；不做 STATE 过滤——调用方（分类知识列表）
        // 会与分类知识集合（getKnowidsByType 已含 STATE='1'）取交集，无效知识自然被排除
        return skcKnowTagDao.find(DBRuleList.getInstance().add(new DBRule("TAGKEY", tagkey, "=")).toList())
                .stream().map(SkcKnowTag::getKnowid).collect(Collectors.toSet());
    }


    @Override
    public IndexTagsDto getKnowIndexTags(SkcKnow know, boolean isByCache) {
        List<WebTagDto> tags = getKnowTagDtos(know, isByCache);
        // keys 与 titles 必须按下标一一对齐：检索侧 LuceneHighlighter.aggregateTags 用同下标把
        // tagKeys 配到 tagTitles 上以填充 ResultTag.key，供前端结构化 tagKeys 下钻。
        // 历史上仅 type=1/2 拼 key、type=3(含被 getKnowTagDtos 归并的系统绑定标签)只拼 title，
        // 导致 keys/titles 数量不一致、下标错位。这里每个带 tagkey 的标签都同时写 key 与 title。
        StringBuffer keys = new StringBuffer();
        StringBuffer titles = new StringBuffer();
        for (WebTagDto tag : tags) {
            if (tag.getTagkey() == null || tag.getTagkey().isBlank()) {
                continue;
            }
            keys.append(",").append(tag.getTagkey());
            titles.append(",").append(tag.getName() == null ? "" : tag.getName());
        }
        IndexTagsDto bt = new IndexTagsDto();
        bt.setKeys(keys.toString());
        bt.setTitles(titles.toString());
        return bt;
    }

    @Override
    public List<String> getImgView(String knowid) {
        List<SkcKnowFile> ksfile = FarmCaches.getInstance().getCacheData(knowid, FarmCacheKeys.KNOW_VIEW_IMGS);
        if (!FarmCaches.getInstance().isCacheData(knowid, FarmCacheKeys.KNOW_VIEW_IMGS)) {
            SkcKnow know = skcKnowDao.findById(knowid);
            if (know != null) {
                ksfile = skcKnowFileDao.find(DBRuleList.getInstance()//
                        .add(new DBRule("VERSIONID", know.getVersionid(), "="))
                        .add(new DBRule("KNOWID", knowid, "="))//
                        .add(new DBRule("MARK", FarmKnowFileMarkEnum.viewImg.getKey(), "like")).toList());
            } else {
                ksfile = new ArrayList<>();
            }
            FarmCaches.getInstance().putCacheData(knowid, ksfile, FarmCacheKeys.KNOW_VIEW_IMGS);
        }
        return ksfile.stream().map(node -> node.getFileid()).distinct().toList();
    }

    @Override
    public int getKnowNumByUser(String userKey) {
        return skcKnowDao.countData(DBRuleList.getInstance()//
                .add(new DBRule("CUSERKEY", userKey, "="))//
                .add(new DBRule("STATE", "1", "="))//
                .toList());
    }

    @Override
    public List<String> getKnowFiles(String knowid, String typekey) {
        SkcKnow know = getSkcKnowById(knowid);
        DBRuleList list = DBRuleList.getInstance().add(new DBRule("KNOWID", knowid, "="))
                .add(new DBRule("VERSIONID", know.getVersionid(), "="));
        if (typekey != null) {
            list.add(new DBRule("TYPE", typekey, "="));
        }
        List<SkcKnowFile> kfiles = skcKnowFileDao.find(list.toList());
        List<String> ids = new ArrayList<>();
        for (SkcKnowFile kfile : kfiles) {
            ids.add(kfile.getFileid());
        }
        return ids;
    }

    @Override
    public SkcKnow getSkcKnowBySyncId(String syncid) {
        DBRuleList list = DBRuleList.getInstance().add(new DBRule("SYNCID", syncid, "="));
        List<SkcKnow> knows = skcKnowDao.find(list.toList());
        if (knows.size() > 0) {
            return knows.get(0);
        } else {
            return null;
        }
    }

    @Override
    public long getknowAllNum() {
        return skcKnowDao.countData(DBRuleList.getInstance().add(new DBRule("state", "1", "=")).toList());
    }

    @Override
    public int getTypeNum(String knowid) {
        return skcTypeKnowDao.countData(DBRuleList.getInstance().add(new DBRule("KNOWID", knowid, "=")).toList());
    }

    @Override
    public int getTagNum(String knowid) {//skcKnowTagDao
        return skcKnowTagDao.countData(DBRuleList.getInstance().add(new DBRule("KNOWID", knowid, "=")).toList());
    }

    @Transactional
    @Override
    public void reAble(List<String> ids) {
        for (String knowId : ids) {
            SkcKnow know = skcKnowDao.findById(knowId);
            if (know.getState().equals("9")) {
                know.setState("1");
                skcKnowDao.update(know);
                Farm2Events.builder(F2EObjectT.KNOW, knowId, F2EActionT.ADD).emit();
            }
        }
    }

    /**
     * 批量设置知识归属人。
     * <p>
     * 实现要点（与 plan 决策一致）：
     * <ul>
     *   <li>按 loginname 反查 LocalUser.name 写入 CUSERNAME，<b>不信任前端传的姓名</b>。</li>
     *   <li>单条 UPDATE 走 {@link SkcKnowDao#updateOwnerBatch}（{@code WHERE ID IN (...)}），
     *       1000 条 = 1 次 SQL，<b>不走</b> for 循环逐条 update——后者会触发 1000 次缓存/事件处理。</li>
     *   <li>发 1 条汇总事件（OBJTYPE=SKC_OBJ、OBJID=null、ACTIONTYPE=UPDATE、NOTE 写详情），
     *       <b>避开</b> KNOW·UPDATE——后者会触发全文索引重建+AI 切片重建+多类缓存清理
     *       （EventLuceneIndexHandle/EventChunkHandle/EventViewHandle/EventCacheClearHandle/EventPointHandle），
     *       100 条 = 100 次重建，性能不可接受。</li>
     *   <li>F2EObject 第 3 参数（对象的归属人，映射到 eventlog.OUSERKEY）传<b>新归属人</b> loginname；
     *       老归属人写 NOTE 备份，便于审计追溯。</li>
     *   <li>NOTE 超过 200 字符会被 EventLogHandle 截断，本方法对老归属人集合超过 10 个时简化为"N个用户"，
     *       避免核心变更信息被截掉。</li>
     * </ul>
     * EUSERKEY/EUSETIME 不动——保留"最后修改人"审计链。
     */
    @Override
    @Transactional
    public int changeOwner(List<String> ids, String loginname, boolean changeAuthor) {
        // 1. 入参校验
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        FarmExceptionUtils.throwNullEx(loginname, I18n.msg("归属人登录名不能为空"));

        // 2. LOGINNAME 反查 NAME（带缓存版本，LocalUserServiceInter#getLocalUserByLoginName）
        LocalUser newUser = localUserServiceImpl.getLocalUserByLoginName(loginname);
        FarmExceptionUtils.throwNullEx(newUser, I18n.msg("用户不存在：?", loginname));
        String newName = newUser.getName();

        // 3. 收集老归属人（用于 NOTE 描述变更前/后归属）
        List<SkcKnow> oldKnows = skcKnowDao.find(
                DBRuleList.getInstance()
                        .add(new WhereInRule("id", ids.stream().collect(Collectors.toSet())))
                        .toList());
        Set<String> oldOwners = oldKnows.stream()
                .map(SkcKnow::getCuserkey)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toSet());
        // 防 NOTE 超 200 字符：原归属人超过 10 个时简化为"N个用户"
        String oldOwnersText = oldOwners.size() > 10
                ? oldOwners.size() + "个用户"
                : (oldOwners.isEmpty() ? "无" : String.join(",", oldOwners));

        // 4. 批量 UPDATE（仅 CUSERKEY/CUSERNAME [+ AUTHOR] + ETIME；EUSERKEY/EUSERNAME 不动）
        String newAuthor = changeAuthor ? newName : null;
        int rows = skcKnowDao.updateOwnerBatch(ids, loginname, newName, newAuthor, changeAuthor);

        // 5. 发 1 条 SKC_OBJ·UPDATE 事件（OBJID=null；OUSERKEY=新归属人 loginname）
        String note = I18n.msg("批量修改归属：?条知识，创建人从[?]改为[?]，AUTHOR是否连带改:?",
                ids.size(), oldOwnersText, loginname, changeAuthor);
        Farm2Events.builder(F2EObjectT.SKC_OBJ, null, F2EActionT.UPDATE)
                .objectOwner(loginname).content(note).emit();

        return rows;
    }

    @Override
    @Transactional
    public List<String> getTagKnows(String tagkey) {
        List<SkcKnowTag> knowTags = skcKnowTagDao.find(DBRuleList.getInstance().add(new DBRule("TAGKEY", tagkey, "=")).toList());


        return knowTags.stream().map(node -> node.getKnowid()).toList();
    }

    @Override
    @Transactional
    public List<SkcKnow> getSkcKnowByIds(List<String> subids) {
        List<SkcKnow> knows = skcKnowDao.find(DBRuleList.getInstance()
                .add(new WhereInRule("id", subids.stream().collect(Collectors.toSet())))
                .toList());
        return knows;
    }
}
