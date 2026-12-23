package org.farm2.files.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.files.dao.ResourceDocDao;
import org.farm2.files.dao.ResourceDocFileDao;
import org.farm2.files.domain.ResourceDoc;
import org.farm2.files.domain.ResourceDocFile;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ex.FarmFile;
import org.farm2.files.domain.ex.FarmFilePath;
import org.farm2.files.dto.ResourceDocDto;
import org.farm2.files.service.ResourceDocServiceInter;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.files.utils.FarmFileMarkEnum;
import org.farm2.files.utils.FarmFileTypeEnum;
import org.farm2.files.utils.FarmResourceHtmlUtils;
import org.farm2.files.utils.domain.ResourceHtmlFileInfo;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 富文档
 *
 * @author cbtg自动生成  2026-1-23 15:12:38
 */
@Service
@Slf4j
public class ResourceDocServiceImpl implements ResourceDocServiceInter {
    @Autowired
    private ResourceDocFileDao resourceDocFileDao;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private ResourceDocDao resourceDocDao;
    private static final String KNOW_MAIN_DOC_FILE_HTML_EXNAME = ".html";

    @Transactional
    @Override
    public ResourceDoc insertResourceDocEntity(ResourceDoc resourceDoc) {
        FarmDbFields.initInsertBean(resourceDoc, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(resourceDoc.getType(), "1", resourceDoc::setType);
        resourceDocDao.insert(resourceDoc);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return resourceDoc;
    }

    @Transactional
    @Override
    public ResourceDoc editResourceDocEntity(ResourceDoc resourceDoc) {
        ResourceDoc saveResourceDoc = getResourceDocById(resourceDoc.getId());
        FarmExceptionUtils.throwNullEx(saveResourceDoc, I18n.msg("富文档不存在:?", resourceDoc.getId()));
        saveResourceDoc.setId(resourceDoc.getId());
        saveResourceDoc.setCtime(resourceDoc.getCtime());
        saveResourceDoc.setEtime(resourceDoc.getEtime());
        saveResourceDoc.setEuserkey(resourceDoc.getEuserkey());
        saveResourceDoc.setCuserkey(resourceDoc.getCuserkey());
        saveResourceDoc.setState(resourceDoc.getState());
        saveResourceDoc.setNote(resourceDoc.getNote());
        saveResourceDoc.setName(resourceDoc.getName());
        saveResourceDoc.setAppid(resourceDoc.getAppid());
        saveResourceDoc.setAppmodel(resourceDoc.getAppmodel());
        saveResourceDoc.setFileid(resourceDoc.getFileid());

        FarmDbFields.initUpdateBean(saveResourceDoc, FarmUserContextLoader.getCurrentUser());
        resourceDocDao.update(saveResourceDoc);
        return saveResourceDoc;
    }

    @Transactional
    @Override
    public ResourceDoc getResourceDocById(String id) {
        return resourceDocDao.findById(id);
    }

    @Override
    public List<ResourceDoc> getResourceDocs(DataQuery query) {
        return resourceDocDao.queryData(query.setCount(false)).getData(ResourceDoc.class);
    }


    @Transactional
    @Override
    public DataResult searchResourceDoc(DataQuery query) {
        DataResult result = resourceDocDao.queryData(query);
        return result;
    }

    @Override
    public int getResourceDocNum(DataQuery query) {
        return resourceDocDao.countData(query);
    }


    @Transactional
    @Override
    public void delResourceDoc(String id) {
        ResourceDoc doc = resourceDocDao.findById(id);
        List<ResourceDocFile> oldFile = resourceDocFileDao.find(DBRuleList.getInstance()
                .add(new DBRule("DOCID", doc.getId(), "=")).toList());
        for (ResourceDocFile ofile : oldFile) {
            //删除旧文件
            resourceDocFileDao.deleteById(ofile.getId());
            resourceFileServiceImpl.cancel(ofile.getFileid(), Farm2RegisteTypeEnum.RESOURCE_DOC, doc.getId());
        }
        resourceDocDao.deleteById(id);
        resourceFileServiceImpl.cancel(doc.getFileid(), Farm2RegisteTypeEnum.RESOURCE_DOC, doc.getId());
    }

    @Override
    public int getNum(DataQuery query) {
        return resourceDocDao.countData(query);
    }

    @Transactional
    @Override
    public ResourceDocDto save(ResourceDocDto docDto) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (user == null) {
            throw new RuntimeException("请登录系统");
        }
        String html = docDto.getHtml();
        Document Htmldoc = Jsoup.parse(html);
        ResourceHtmlFileInfo htmlFileinfo = FarmResourceHtmlUtils.getFilesByHtml(Htmldoc);
        List<FarmFile> sfiles = new ArrayList<>(htmlFileinfo.getFiles());
        ResourceFile mianFile = resourceFileServiceImpl.saveFile(user.getLoginname() +
                FarmTimeTool.getTimeDate12() + KNOW_MAIN_DOC_FILE_HTML_EXNAME, htmlFileinfo.getHtml());
        ResourceDoc rdoc = null;
        {//处理对象
            if (StringUtils.isNotBlank(docDto.getAppid())) {
                rdoc = resourceDocDao.queryOne(DBRuleList.getInstance()
                        .add(new DBRule("APPID", docDto.getAppid(), "="))
                        .toList());
            }
            if (StringUtils.isNotBlank(docDto.getId())) {
                rdoc = resourceDocDao.findById(docDto.getId());
            }
            if (rdoc == null) {
                rdoc = new ResourceDoc();
            }
            String title = FarmStringUtils.subString(docDto.getName(), 64);
            if (StringUtils.isBlank(title)) {
                title = "未知";
            }
            rdoc.setName(title);
            if (StringUtils.isNotBlank(rdoc.getId())) {
                resourceFileServiceImpl.cancel(rdoc.getFileid(), Farm2RegisteTypeEnum.RESOURCE_DOC, rdoc.getId());
                resourceFileServiceImpl.submit(mianFile.getId(), Farm2RegisteTypeEnum.RESOURCE_DOC, rdoc.getId());
                rdoc.setFileid(mianFile.getId());
                editResourceDocEntity(rdoc);
            } else {
                rdoc.setFileid(mianFile.getId());
                rdoc.setAppid(docDto.getAppid());
                rdoc.setAppmodel(docDto.getAppmodel());
                insertResourceDocEntity(rdoc);
                resourceFileServiceImpl.submit(mianFile.getId(), Farm2RegisteTypeEnum.RESOURCE_DOC, rdoc.getId());
                if (StringUtils.isBlank(rdoc.getAppid())) {
                    rdoc.setAppid(rdoc.getId());
                    resourceDocDao.update(rdoc);
                }
            }
        }
        {//处理附件
            List<ResourceDocFile> oldFile = resourceDocFileDao.find(DBRuleList.getInstance()
                    .add(new DBRule("DOCID", rdoc.getId(), "=")).toList());
            for (ResourceDocFile ofile : oldFile) {
                //删除旧文件
                resourceDocFileDao.deleteById(ofile.getId());
                resourceFileServiceImpl.cancel(ofile.getFileid(), Farm2RegisteTypeEnum.RESOURCE_DOC, rdoc.getId());
            }
            for (FarmFile kfile : sfiles) {
                //注册新文件
                initFileMark(kfile);
                ResourceDocFile nfile = new ResourceDocFile();
                nfile.setFileid(kfile.getFileid());
                nfile.setExname(kfile.getExname());
                nfile.setDocid(rdoc.getId());
                nfile.setType(kfile.getType());
                nfile.setMark(kfile.getMark());
                nfile.setName("未知." + kfile.getExname());
                resourceDocFileDao.insert(nfile);
                resourceFileServiceImpl.submit(kfile.getFileid(), Farm2RegisteTypeEnum.RESOURCE_DOC, rdoc.getId());
            }
        }
        return FarmBeanUtils.copyProperties(rdoc, new ResourceDocDto());
    }

    @Override
    public String getHtmlByAppId(String appid) {
        ResourceDoc doc = resourceDocDao.queryOne(DBRuleList.getInstance()
                .add(new DBRule("APPID", appid, "="))
                .toList());
        if (doc != null) {
            FarmFilePath filePath = resourceFileServiceImpl.getFilePath(resourceFileServiceImpl.getResourceFileById(doc.getFileid(), true));
            String html = null;
            try {
                html = (Farm2FileUtils.readText(filePath.getFile()));
            } catch (IOException e) {
                html = (e.getMessage());
            }
            html = (Jsoup.parse(html).getElementsByTag("body").html());
            return html;
        }
        return "未找到内容";
    }

    @Transactional
    @Override
    public void delResourceDocByAppid(String appid) {
        ResourceDoc doc = resourceDocDao.queryOne(DBRuleList.getInstance()
                .add(new DBRule("APPID", appid, "="))
                .toList());
        if (doc == null) {
            return;
        }
        delResourceDoc(doc.getId());
    }

    @Override
    public String getHtmlById(String docid) {
        ResourceDoc doc = resourceDocDao.findById(docid);
        if (doc != null) {
            FarmFilePath filePath = resourceFileServiceImpl.getFilePath(resourceFileServiceImpl.getResourceFileById(doc.getFileid(), true));
            String html = null;
            try {
                html = (Farm2FileUtils.readText(filePath.getFile()));
            } catch (IOException e) {
                html = (e.getMessage());
            }
            html = (Jsoup.parse(html).getElementsByTag("body").html());
            return html;
        }
        return "未找到内容";
    }

    /**
     * 设置附件的应用标记(比如标记为图片)
     *
     * @param kfile
     */

    private void initFileMark(FarmFile kfile) {
        ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(kfile.getFileid(), true);
        if (rfile != null && Farm2FileUtils.isImg(rfile.getExname())) {
            File file = resourceFileServiceImpl.getFile(rfile);
            if (Farm2FileUtils.viewImg(file, rfile.getExname())) {
                String mark = kfile.getMark();
                if (mark == null) {
                    mark = FarmFileMarkEnum.viewImg.getKey();
                } else {
                    mark = mark.replace(FarmFileMarkEnum.viewImg.getKey(), "");
                    mark = mark + FarmFileMarkEnum.viewImg.getKey();
                }
                kfile.setMark(mark);
            }
        }
        //  kfile.setMark();
        kfile.setExname(rfile.getExname());
    }
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            ResourceDoc node = getResourceDocById(sourceId);
            if (!"NONE".equals(targetId)) {
                ResourceDoc target = getResourceDocById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            resourceDocDao.update(node);
            // 构造所有树TREECODE
            List<ResourceDoc> list = resourceDocDao.findSubNodes(sourceId);
            for (ResourceDoc treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    ResourceDoc node = resourceDocDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(resourceDocDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    resourceDocDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            ResourceDoc node =  resourceDocDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            resourceDocDao.update(node);
        }
    }*/
}
