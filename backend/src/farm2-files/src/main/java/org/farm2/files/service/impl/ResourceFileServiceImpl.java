package org.farm2.files.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.files.dao.ResourceFileDao;
import org.farm2.files.dao.ResourceFileRegisteDao;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ResourceFileRegiste;
import org.farm2.files.domain.ex.FarmFilePath;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.tools.web.Farm2HttpUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// SSL相关导入（用于可选的SSL证书验证跳过）
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLSession;
import java.security.cert.X509Certificate;
import java.security.SecureRandom;

/**
 * 附件
 *
 * @author cbtg自动生成  2025-1-13 14:50:11
 */
@Service
@Slf4j
public class ResourceFileServiceImpl implements ResourceFileServiceInter {
    @Autowired
    private ResourceFileRegisteDao resourceFileRegisteDao;

    @Autowired
    private ResourceFileDao resourceFileDao;


    @Autowired
    private FarmParameterInter farmParameter;

    @Transactional
    @Override
    public ResourceFile insertResourceFileEntity(ResourceFile resourceFile) {

        FarmDbFields.initInsertBean(resourceFile, FarmUserContextLoader.getCurrentUser());
        resourceFileDao.insert(resourceFile);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return resourceFile;
    }

    @Transactional
    @Override
    public ResourceFile editResourceFileEntity(ResourceFile resourceFile) {
        ResourceFile saveResourceFile = getResourceFileById(resourceFile.getId(), false);
        FarmExceptionUtils.throwNullEx(saveResourceFile, I18n.msg("附件不存在:?", resourceFile.getId()));
        saveResourceFile.setId(resourceFile.getId());
        saveResourceFile.setCtime(resourceFile.getCtime());
        saveResourceFile.setCuserkey(resourceFile.getCuserkey());
        saveResourceFile.setState(resourceFile.getState());
        saveResourceFile.setNote(resourceFile.getNote());
        saveResourceFile.setExname(resourceFile.getExname());
        saveResourceFile.setRelativepath(resourceFile.getRelativepath());
        saveResourceFile.setFilename(resourceFile.getFilename());
        saveResourceFile.setTitle(resourceFile.getTitle());
        saveResourceFile.setFilesize(resourceFile.getFilesize());
        saveResourceFile.setResourcekey(resourceFile.getResourcekey());
        saveResourceFile.setAppid(resourceFile.getAppid());

        FarmDbFields.initUpdateBean(saveResourceFile, FarmUserContextLoader.getCurrentUser());
        resourceFileDao.update(saveResourceFile);
        //库行已变，驱逐旧缓存，后续读取强制回库回填（N1：写操作统一缓存口径）
        FarmCaches.getInstance().removeCacheData(resourceFile.getId(), FarmCacheKeys.RESOURCE_FILE);
        return saveResourceFile;
    }

    @Transactional
    @Override
    public ResourceFile getResourceFileById(String id, boolean isByCache) {
        ResourceFile file = FarmCaches.getInstance().getCacheData(id, FarmCacheKeys.RESOURCE_FILE);
        if (file == null || !isByCache) {
            file = resourceFileDao.findById(id);
            FarmCaches.getInstance().putCacheData(id, file, FarmCacheKeys.RESOURCE_FILE);
        }
        return file;
    }

    @Override
    public List<ResourceFile> getResourceFiles(DataQuery query) {
        return resourceFileDao.queryData(query.setCount(false)).getData(ResourceFile.class);
    }


    @Transactional
    @Override
    public DataResult searchResourceFile(DataQuery query) {
        DataResult result = resourceFileDao.queryData(query);
        return result;
    }

    @Override
    public int getResourceFileNum(DataQuery query) {
        return resourceFileDao.countData(query);
    }


    @Transactional
    @Override
    public void delResourceFile(String id) {
        ResourceFile rfile = resourceFileDao.findById(id);
        if (rfile.getState().equals("0")) {
            resourceFileDao.deleteById(id);
            //物理删行后必须驱逐缓存：否则 getResourceFileById(id,true) 仍命中已删文件的"幽灵"对象。
            //定时清理 clearAllFiles 走本方法，此前不驱逐是 F3-3 附件幽灵事件的框架根因（N1）。
            FarmCaches.getInstance().removeCacheData(id, FarmCacheKeys.RESOURCE_FILE);
            File file = getFile(rfile);
            file.delete();
            log.info(file.getPath());
        } else {
            //持久附件不能删除
        }
    }

    @Override
    public File getFile(ResourceFile rfile) {
        FarmFilePath path = getFilePath(rfile.getResourcekey(), rfile.getRelativepath(), rfile.getFilename());
        return path.getFullPath().toFile();
    }


    @Override
    public int getNum(DataQuery query) {
        return resourceFileDao.countData(query);
    }


    @Override
    public boolean validateFileByUpload(MultipartFile file, boolean throwExceptionAble) {
        try {
            // 检查文件是否为空
            if (file.isEmpty()) {
                if (throwExceptionAble) {
                    throw new IllegalArgumentException("文件为空");
                }
                return false;
            }

            // 获取文件扩展名并转换为小写
            String fileName = file.getOriginalFilename();
            String fileExtension = "";
            if (fileName != null && !fileName.isEmpty()) {
                int dotIndex = fileName.lastIndexOf('.');
                if (dotIndex > 0 && dotIndex < fileName.length() - 1) {
                    fileExtension = fileName.substring(dotIndex + 1).toLowerCase();
                }
            }
            if (!farmParameter.getStringListParameter("farm2.config.file.exnames").stream().map(String::toUpperCase).collect(Collectors.toList()).contains(fileExtension.trim().toUpperCase())) {
                if (throwExceptionAble) {
                    throw new IllegalArgumentException("不允许的文件扩展名: " + fileExtension);
                }
                return false;
            }

            // 验证文件大小
            if (file.getSize() > farmParameter.getLongParameter("farm2.config.file.length.max")) {
                if (throwExceptionAble) {
                    throw new IllegalArgumentException("文件超出最大限制: " + farmParameter.getLongParameter("farm2.config.file.length.max") / (1024 * 1024) + " MB");
                }
                return false;
            }

            return true;

        } catch (Exception e) {
            if (throwExceptionAble) {
                throw e;
            }
            return false;
        }
    }

    @Override
    public boolean validateFileByUpload(String fileName, long fileSize, boolean throwExceptionAble) {
        try {
            // 检查文件名是否为空
            if (fileName == null || fileName.isEmpty()) {
                if (throwExceptionAble) {
                    throw new IllegalArgumentException("文件名为空");
                }
                return false;
            }

            // 获取文件扩展名并转换为小写
            String fileExtension = "";
            int dotIndex = fileName.lastIndexOf('.');
            if (dotIndex > 0 && dotIndex < fileName.length() - 1) {
                fileExtension = fileName.substring(dotIndex + 1).toLowerCase();
            }

            // 验证文件扩展名是否在白名单中
            if (!farmParameter.getStringListParameter("farm2.config.file.exnames").stream().map(String::toUpperCase).collect(Collectors.toList()).contains(fileExtension.trim().toUpperCase())) {
                if (throwExceptionAble) {
                    throw new IllegalArgumentException("不允许的文件扩展名: " + fileExtension);
                }
                return false;
            }

            // 验证文件大小
            if (fileSize > farmParameter.getLongParameter("farm2.config.file.length.max")) {
                if (throwExceptionAble) {
                    throw new IllegalArgumentException("文件超出最大限制: " + farmParameter.getLongParameter("farm2.config.file.length.max") / (1024 * 1024) + " MB");
                }
                return false;
            }

            return true;

        } catch (Exception e) {
            if (throwExceptionAble) {
                throw e;
            }
            return false;
        }
    }

    @Override
    @Transactional
    public ResourceFile saveFile(String fileTitle, MultipartFile multipartFile) {
        ResourceFile rfile = new ResourceFile();
        FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
        try {
            FarmFilePath farmFilePath = getNewFilePath();
            FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
            rfile.setState("0");
            rfile.setNote("SYSTEM");
            rfile.setExname(getExname(fileTitle));
            rfile.setRelativepath(farmFilePath.getRelativePath().toString());
            rfile.setFilename(farmFilePath.getFileName());
            rfile.setTitle(fileTitle);
            rfile.setFilesize(multipartFile.getSize());
            rfile.setResourcekey(farmFilePath.getResourceKey());
            resourceFileDao.insert(rfile);
            // 使用流方式写入文件
            Path targetLocation = farmFilePath.getFullPath();
            try (var inputStream = multipartFile.getInputStream()) {
                Files.copy(inputStream, targetLocation);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return rfile;
    }

    @Override
    @Transactional
    public ResourceFile saveFile(String fileTitle, byte[] fileData) {
        ResourceFile rfile = new ResourceFile();
        FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
        try {
            FarmFilePath farmFilePath = getNewFilePath();
            FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
            rfile.setState("0");
            rfile.setNote("SYSTEM");
            rfile.setExname(getExname(fileTitle));
            rfile.setRelativepath(farmFilePath.getRelativePath().toString());
            rfile.setFilename(farmFilePath.getFileName());
            rfile.setTitle(fileTitle);
            rfile.setFilesize((long) fileData.length);
            rfile.setResourcekey(farmFilePath.getResourceKey());
            resourceFileDao.insert(rfile);
            // 使用流方式写入文件
            Path targetLocation = farmFilePath.getFullPath();
            try (FileOutputStream fos = new FileOutputStream(targetLocation.toFile())) {
                fos.write(fileData); // 将字节数组写入文件
            } catch (IOException e) {
                throw new RuntimeException("文件写入失败: " + e.getMessage(), e);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return rfile;
    }


    @Override
    @Transactional
    public ResourceFile saveFile(String fileTitle, File file) {
        ResourceFile rfile = new ResourceFile();
        FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
        try {
            FarmFilePath farmFilePath = getNewFilePath();
            FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
            rfile.setState("0");
            rfile.setNote("SYSTEM");
            rfile.setExname(getExname(fileTitle));
            rfile.setRelativepath(farmFilePath.getRelativePath().toString());
            rfile.setFilename(farmFilePath.getFileName());
            rfile.setTitle(fileTitle);
            rfile.setFilesize(file.length());
            rfile.setResourcekey(farmFilePath.getResourceKey());
            resourceFileDao.insert(rfile);
            // 使用流方式写入文件
            Path targetLocation = farmFilePath.getFullPath();
            Files.copy(file.toPath(), targetLocation);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return rfile;
    }

    @Override
    public FarmFilePath getNewFilePath() throws IOException {
        String dirPath = FarmTimeTool.getTimeDate12().substring(0, 4) + File.separator
                + FarmTimeTool.getTimeDate12().substring(4, 6) + File.separator + FarmTimeTool.getTimeDate12().substring(6, 8)
                + File.separator + FarmTimeTool.getTimeDate12().substring(8, 10) + File.separator;
        FarmFilePath basePath = getBasePath(null);
        basePath.setRelativePath(Paths.get(dirPath));
        basePath.setFileName(FarmUUID.getUUID32() + "." + "farm.file");
        if (!Files.exists(basePath.getFullPath().getParent())) {
            Files.createDirectories(basePath.getFullPath().getParent());
        }
        return basePath;
    }

    @Override
    public FarmFilePath getFilePath(String key, String relativePath, String filename) {
        FarmFilePath basePath = getBasePath(key);
        basePath.setRelativePath(Paths.get(relativePath));
        basePath.setFileName(filename);
        return basePath;
    }

    @Override
    public FarmFilePath getFilePath(ResourceFile rfile) {
        return getFilePath(rfile.getResourcekey(), rfile.getRelativepath(), rfile.getFilename());
    }


    @Override
    public FarmFilePath getBasePath(String key) {
        return getBasePath(key, "farm2.config.file.dir");
    }

    /**
     * 从系统参数配置中加载附件文件夹
     *
     * @param dirkey              参数值中的文件夹key，为空时取第一个读写key
     * @param parameterFileDirKey 参数项目key
     * @return
     */
    private FarmFilePath getBasePath(String dirkey, String parameterFileDirKey) {
        for (String strPath : farmParameter.getStringListParameter(parameterFileDirKey)) {
            FarmFilePath ffpath = new FarmFilePath();
            String[] pathgroup = FarmStringUtils.splitStringByFirstChart(strPath, ":");
            ffpath.setResourceKey(pathgroup[0]);
            ffpath.setBasepath(Paths.get(pathgroup[1]));
            if (StringUtils.isBlank(dirkey)) {
                return ffpath;
            } else {
                if (dirkey.toUpperCase().equals(pathgroup[0].toUpperCase())) {
                    return ffpath;
                }
            }
        }
        throw new RuntimeException(I18n.msg("未找到文件资源?", dirkey));
    }

    @Override
    public String getExname(String fileName) {
        String fileExtension = "";
        if (fileName != null && !fileName.isEmpty()) {
            int dotIndex = fileName.lastIndexOf('.');
            if (dotIndex > 0 && dotIndex < fileName.length() - 1) {
                fileExtension = fileName.substring(dotIndex + 1).toLowerCase();
            }
        }
        return fileExtension;
    }

    @Override
    @Transactional
    public void submit(String fileid, Farm2RegisteTypeEnum registeType, String appid) {
        if (StringUtils.isBlank(fileid)) {
            return;
        }
        ResourceFile rfile = resourceFileDao.findById(fileid);
        if (rfile == null) {
            //不存在的文件 id：抛业务异常而非让后续 getFilePath NPE（调用方可能构造畸形 id）
            throw new RuntimeException("附件不存在，无法注册:" + fileid);
        }

        FarmFilePath fpath = getFilePath(rfile);
        boolean isUpdate = false;
        if (!rfile.getState().equals("1")) {
            isUpdate = true;
            rfile.setState("1");
            rfile.setFilesize(fpath.getFile().length());
            resourceFileDao.update(rfile);
            //状态翻转后驱逐缓存，避免 isByCache=true 的调用方长期读到 STATE=0 旧对象（N1）
            FarmCaches.getInstance().removeCacheData(fileid, FarmCacheKeys.RESOURCE_FILE);
        }
        if (!registeType.equals(Farm2RegisteTypeEnum.NONE)) {
            resourceFileRegisteDao.delete(DBRuleList.getInstance().add(new DBRule("APPID", appid, "=")).add(new DBRule("TYPE", registeType.name(), "=")).add(new DBRule("FILEID", fileid, "=")).toList());
            ResourceFileRegiste registe = new ResourceFileRegiste();
            registe.setType(registeType.name());
            registe.setFileid(fileid);
            registe.setCtime(FarmTimeTool.getTimeDate14());
            registe.setAppid(appid);
            resourceFileRegisteDao.insert(registe);
        }
        if (isUpdate) {
            Farm2Events.builder(F2EObjectT.FILE, fileid, F2EActionT.SUBMIT_FILE).emit();
        }
    }

    @Override
    @Transactional
    public void cancel(String fileid, Farm2RegisteTypeEnum registeType, String appid) {
        if (StringUtils.isBlank(fileid)) {
            return;
        }
        if (!registeType.equals(Farm2RegisteTypeEnum.NONE)) {
            resourceFileRegisteDao.delete(DBRuleList.getInstance().add(new DBRule("APPID", appid, "=")).add(new DBRule("TYPE", registeType.name(), "=")).add(new DBRule("FILEID", fileid, "=")).toList());
        }
        int registeNum = resourceFileRegisteDao.countData(DBRuleList.getInstance().add(new DBRule("FILEID", fileid, "=")).toList());
        ResourceFile rfile = resourceFileDao.findById(fileid);
        boolean isUpdate = false;
        if (rfile != null && registeNum <= 0 && rfile.getState().equals("1")) {
            isUpdate = true;
            rfile.setState("0");
            if (StringUtils.isNotBlank(rfile.getVfileid())) {
                //注销预览替身文件
                cancel(rfile.getVfileid(), Farm2RegisteTypeEnum.FILE_VIEW_FILE, rfile.getId());
            }
            resourceFileDao.update(rfile);
        }
        if (isUpdate || rfile == null) {
            //状态翻转或库行已失（缓存幽灵）：驱逐缓存逼后续读取回库；
            //递归注销的预览替身在递归调用内按各自 ID 自行驱逐（N1）
            FarmCaches.getInstance().removeCacheData(fileid, FarmCacheKeys.RESOURCE_FILE);
            Farm2Events.builder(F2EObjectT.FILE, fileid, F2EActionT.CANCEL_FILE).emit();
        }
    }

    @Override
    @Transactional
    public void cancelByApp(Farm2RegisteTypeEnum registeType, String appid) {
        if (registeType == null || StringUtils.isBlank(appid)) {
            return;
        }
        List<ResourceFileRegiste> registes = resourceFileRegisteDao.find(DBRuleList.getInstance()
                .add(new DBRule("APPID", appid, "="))
                .add(new DBRule("TYPE", registeType.name(), "=")).toList());
        for (ResourceFileRegiste registe : registes) {
            cancel(registe.getFileid(), registeType, appid);
        }
    }

    @Override
    public int getAllNum() {
        return resourceFileDao.countData(new ArrayList<>());
    }

    @Override
    public int getFreeNum() {
        List<QueryRule> rules = new ArrayList<>();
        rules.add(new DBRule("state", "0", "="));
        return resourceFileDao.countData(rules);
    }

    @Override
    public File getExDirPath(ResourceFile rfile) {
        FarmFilePath basePath = getBasePath(null, "farm2.config.file.ex.dir");
        basePath.setRelativePath(Paths.get("tempdir").resolve(rfile.getRelativepath()));
        basePath.setFileName(rfile.getId());
        File dir = basePath.getFullPath().toFile();
        dir.mkdirs();
        return dir;
    }

    @Override
    public FarmFilePath getExDirBasePath() {
        FarmFilePath basePath = getBasePath(null, "farm2.config.file.ex.dir");
        return basePath;
    }

    @Override
    @Transactional
    public ResourceFile saveFile(String fileTitle, String filetext) {
        ResourceFile rfile = new ResourceFile();
        FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
        try {
            FarmFilePath farmFilePath = getNewFilePath();
            FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
            rfile.setState("0");
            rfile.setNote("SYSTEM");
            rfile.setExname(getExname(fileTitle));
            rfile.setRelativepath(farmFilePath.getRelativePath().toString());
            rfile.setFilename(farmFilePath.getFileName());
            rfile.setTitle(fileTitle);
            byte[] utf8Bytes = filetext.getBytes("UTF-8");
            rfile.setFilesize((long) utf8Bytes.length);
            rfile.setResourcekey(farmFilePath.getResourceKey());
            resourceFileDao.insert(rfile);
            Path targetLocation = farmFilePath.getFullPath();
            // 使用流方式写入文件
            Farm2FileUtils.writeToFile(filetext, targetLocation.toFile());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return rfile;
    }

    @Transactional
    @Override
    public ResourceFile creatNullFile(String fileTitle) {
        ResourceFile rfile = new ResourceFile();
        FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
        try {
            FarmFilePath farmFilePath = getNewFilePath();
            FarmDbFields.initInsertBean(rfile, FarmUserContextLoader.getCurrentUser());
            rfile.setState("0");
            rfile.setNote("SYSTEM");
            rfile.setExname(getExname(fileTitle));
            rfile.setRelativepath(farmFilePath.getRelativePath().toString());
            rfile.setFilename(farmFilePath.getFileName());
            rfile.setTitle(fileTitle);
            rfile.setFilesize((long) 1);
            rfile.setResourcekey(farmFilePath.getResourceKey());
            resourceFileDao.insert(rfile);
            Path targetLocation = farmFilePath.getFullPath();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return rfile;
    }

    @Override
    public String getBindAppId(String fileid, Farm2RegisteTypeEnum type) {
        List<ResourceFileRegiste> app = resourceFileRegisteDao.find(DBRuleList.getInstance()
                .add(new DBRule("FILEID", fileid, "="))
                .add(new DBRule("TYPE", type.name(), "=")).toList());
        if (app.size() > 0) {
            return app.get(0).getAppid();
        } else {
            return null;
        }
    }

    /**
     * 【安全修复】验证URL是否安全，防止SSRF攻击
     * 
     * @param urlString 要验证的URL
     * @throws IllegalArgumentException 如果URL不安全
     */
    private void validateUrlForSSRF(String urlString) {
        try {
            URL url = new URL(urlString);
            
            // 1. 只允许http和https协议
            String protocol = url.getProtocol().toLowerCase();
            if (!protocol.equals("http") && !protocol.equals("https")) {
                throw new IllegalArgumentException("只允许HTTP/HTTPS协议: " + protocol);
            }
            
            // 2. 获取主机名并解析IP地址
            String host = url.getHost();
            if (host == null || host.isEmpty()) {
                throw new IllegalArgumentException("URL主机名为空");
            }
            
            // 3. 检查是否为IP地址格式
            java.net.InetAddress inetAddress = java.net.InetAddress.getByName(host);
            String ip = inetAddress.getHostAddress();
            
            // 4. 检查是否为内网IP或特殊IP
            if (isPrivateOrReservedIP(ip)) {
                throw new IllegalArgumentException("禁止访问内网或保留IP地址: " + ip);
            }
            
            // 5. 检查是否为危险的主机名（如云元数据服务）
            String lowerHost = host.toLowerCase();
            if (lowerHost.equals("localhost") || lowerHost.equals("127.0.0.1") 
                || lowerHost.endsWith(".localhost") || lowerHost.endsWith(".internal")
                || lowerHost.equals("metadata.google.internal") 
                || lowerHost.equals("169.254.169.254")) {
                throw new IllegalArgumentException("禁止访问危险主机: " + host);
            }
            
        } catch (java.net.UnknownHostException e) {
            throw new IllegalArgumentException("无法解析主机名: " + urlString);
        } catch (java.net.MalformedURLException e) {
            throw new IllegalArgumentException("URL格式错误: " + urlString);
        }
    }
    
    /**
     * 【安全修复】检查IP是否为私有IP或保留IP
     * 
     * @param ip IP地址字符串
     * @return 如果是私有/保留IP返回true
     */
    private boolean isPrivateOrReservedIP(String ip) {
        try {
            String[] parts = ip.split("\\.");
            if (parts.length != 4) {
                return true; // IPv6或其他格式，默认拒绝
            }
            
            int first = Integer.parseInt(parts[0]);
            int second = Integer.parseInt(parts[1]);
            
            // 10.0.0.0/8 - 私有网络
            if (first == 10) {
                return true;
            }
            
            // 172.16.0.0/12 - 私有网络
            if (first == 172 && second >= 16 && second <= 31) {
                return true;
            }
            
            // 192.168.0.0/16 - 私有网络
            if (first == 192 && second == 168) {
                return true;
            }
            
            // 127.0.0.0/8 - 本地回环
            if (first == 127) {
                return true;
            }
            
            // 169.254.0.0/16 - 链路本地地址（云元数据服务）
            if (first == 169 && second == 254) {
                return true;
            }
            
            // 0.0.0.0/8 - 当前网络
            if (first == 0) {
                return true;
            }
            
            // 224.0.0.0/4 - 多播地址
            if (first >= 224 && first <= 239) {
                return true;
            }
            
            // 240.0.0.0/4 - 保留地址
            if (first >= 240) {
                return true;
            }
            
            return false;
        } catch (Exception e) {
            return true; // 解析失败，默认拒绝
        }
    }

    // ================= SSL证书验证相关方法（可配置） =================

    /**
     * 定义一个信任所有证书的 TrustManager
     * 注意：仅在配置允许时使用，存在安全风险
     */
    private static final TrustManager[] TRUST_ALL_CERTS = new TrustManager[]{
            new X509TrustManager() {
                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return null;
                }

                @Override
                public void checkClientTrusted(X509Certificate[] certs, String authType) {
                    // 不执行检查
                }

                @Override
                public void checkServerTrusted(X509Certificate[] certs, String authType) {
                    // 不执行检查
                }
            }
    };

    /**
     * 定义一个主机名验证器，忽略主机名匹配
     * 注意：仅在配置允许时使用，存在安全风险
     */
    private static final HostnameVerifier ALL_HOSTS_VALID = new HostnameVerifier() {
        @Override
        public boolean verify(String hostname, SSLSession session) {
            return true;
        }
    };

    /**
     * 【安全配置】检查是否应该跳过SSL证书验证
     * 
     * @param urlString 要检查的URL
     * @return 如果配置允许且域名在白名单中，返回true
     */
    private boolean shouldSkipSSLVerification(String urlString) {
        try {
            // 1. 检查全局开关是否开启
            boolean insecureAllow = farmParameter.getBooleanParameter("farm2.config.ssl.insecure.allow");
            if (!insecureAllow) {
                return false; // 默认不跳过SSL验证
            }

            // 2. 获取域名白名单
            String domainsConfig = farmParameter.getStringParameter("farm2.config.ssl.skip.domains");
            if (domainsConfig == null || domainsConfig.trim().isEmpty() || domainsConfig.equalsIgnoreCase("NONE")) {
                log.warn("SSL验证跳过开关已开启，但未配置域名白名单，建议配置白名单以降低风险");
                return true; // 开关开启但无白名单，允许跳过（用户自行承担风险）
            }

            // 3. 解析URL获取域名
            URL url = new URL(urlString);
            String host = url.getHost().toLowerCase();

            // 4. 检查域名是否在白名单中
            String[] allowedDomains = domainsConfig.split(",");
            for (String allowedDomain : allowedDomains) {
                String domain = allowedDomain.trim().toLowerCase();
                if (domain.isEmpty()) continue;
                
                // 支持通配符匹配，如 *.internal.company.com
                if (domain.startsWith("*.")) {
                    String baseDomain = domain.substring(2);
                    if (host.endsWith(baseDomain) || host.equals(baseDomain.substring(1))) {
                        return true;
                    }
                } else if (host.equals(domain) || host.endsWith("." + domain)) {
                    return true;
                }
            }

            log.warn("域名 {} 不在SSL跳过白名单中，将进行正常SSL验证", host);
            return false;

        } catch (Exception e) {
            log.error("检查SSL跳过配置失败: {}", e.getMessage());
            return false; // 出错时不跳过SSL验证
        }
    }

    /**
     * 【安全配置】为HTTPS连接配置SSL验证策略
     * 
     * @param httpsConn HTTPS连接对象
     * @param urlString  请求的URL
     */
    private void configureSSLForConnection(HttpsURLConnection httpsConn, String urlString) {
        if (shouldSkipSSLVerification(urlString)) {
            try {
                // 跳过SSL证书验证（仅在配置允许且域名在白名单中时）
                SSLContext sc = SSLContext.getInstance("TLS");
                sc.init(null, TRUST_ALL_CERTS, new SecureRandom());
                httpsConn.setSSLSocketFactory(sc.getSocketFactory());
                httpsConn.setHostnameVerifier(ALL_HOSTS_VALID);
                log.info("已跳过SSL证书验证（配置允许）: {}", urlString);
            } catch (Exception e) {
                log.error("配置SSL跳过失败: {}", e.getMessage());
                throw new RuntimeException("SSL配置失败: " + e.getMessage(), e);
            }
        }
        // 否则使用默认的SSL验证（安全）
    }

    public ResourceFile downLoadImg(String eurl) {
        // eurl=http://img.baidu.com/img/baike/logo-baike.png
        log.info("html img from:" + eurl);

        Map<String, Object> backObj = new HashMap<>();
        backObj.put("webUrl", eurl);
        String exname = null;

        // --- 原有逻辑：解析扩展名 ---
        try {
            if (eurl.lastIndexOf("?") > 0) {
                exname = eurl.substring(0, eurl.lastIndexOf("?"));
            } else {
                exname = eurl;
            }
            if (exname.lastIndexOf(".") > 0) {
                exname = exname.substring(exname.lastIndexOf(".") + 1);
            } else {
                exname = eurl;
            }
            if (exname == null || exname.length() > 10) {
                exname = "gif";
            }
        } catch (Exception e) {
            exname = "gif";
        }

        HttpURLConnection connection = null;
        InputStream input = null;
        OutputStream fos = null;
        ResourceFile rfile = null;

        try {
            // 编码 url 中的中文字符
            try {
                eurl = Farm2HttpUtils.encodeChinese(eurl, "utf-8");
            } catch (Exception e) {
                throw e;
            }

            // 【安全修复】验证URL是否安全，防止SSRF攻击
            validateUrlForSSRF(eurl);

            URL innerurl = new URL(eurl);
            // 创建连接的地址
            connection = (HttpURLConnection) innerurl.openConnection();

            // 【安全配置】如果是HTTPS连接，根据配置决定是否跳过SSL证书验证
            if (innerurl.getProtocol().equalsIgnoreCase("https") && connection instanceof HttpsURLConnection) {
                configureSSLForConnection((HttpsURLConnection) connection, eurl);
            }

            connection.setRequestProperty("User-Agent", Farm2HttpUtils.getAgent());
            connection.setConnectTimeout(5 * 1000);
            connection.setReadTimeout(5 * 1000);

            // 返回 Http 的响应状态码 (如果需要可以获取 responseCode)
            // int responseCode = connection.getResponseCode();

            try {
                input = connection.getInputStream();

                if (!exname.toUpperCase().equals("PNG") && !exname.toUpperCase().equals("JPG")
                        && !exname.toUpperCase().equals("JPEG") && !exname.toUpperCase().equals("GIF")) {
                    exname = "jpg";
                }

                rfile = creatNullFile(FarmUUID.getUUID32() + "." + exname);
                fos = new FileOutputStream(getFilePath(rfile).getFile());

                // 获取输入流
                int bytesRead = 0;
                byte[] buffer = new byte[8192];
                while ((bytesRead = input.read(buffer, 0, 8192)) != -1) {
                    fos.write(buffer, 0, bytesRead);
                }
            } finally {
                if (input != null) {
                    try {
                        input.close();
                    } catch (Exception ignored) {
                    }
                }
                if (fos != null) {
                    try {
                        fos.close();
                    } catch (Exception ignored) {
                    }
                }
            }
            return rfile;
        } catch (Exception e) {
            log.error("下载图片失败: " + eurl, e);
            throw new RuntimeException(e);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    @Transactional
    @Override
    public ResourceFile saveImgByBase64(String title, String base64) {
        byte[] byteFile = Farm2FileUtils.getBytesByBase64(base64);
        ResourceFile rFile = saveFile(title, byteFile);
        return rFile;
    }

    @Override
    public String readText(String fileid) {
        FarmFilePath filePath = getFilePath(getResourceFileById(fileid, true));
        try {
            return Farm2FileUtils.readText(filePath.getFile());
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }


    /**
     * 更新附件的文件内容（仅适用于文本类文件，如 HTML、TXT 等）
     *
     * @param fileId     附件ID
     * @param newContent 新的文本内容（UTF-8 编码）
     */
    @Override
    @Transactional
    public void updateFileContent(String fileId, String newContent) {
        if (StringUtils.isBlank(fileId)) {
            throw new IllegalArgumentException("fileId 不能为空");
        }
        if (newContent == null) {
            newContent = "";
        }

        // 1. 获取附件记录
        ResourceFile rfile = resourceFileDao.findById(fileId);
        if (rfile == null) {
            throw new RuntimeException("附件不存在: " + fileId);
        }

        // 2. 获取物理文件路径
        FarmFilePath filePath = getFilePath(rfile);
        File file = filePath.getFile();

        // 3. 写入新内容（UTF-8）
        Farm2FileUtils.writeToFile(newContent, file);

        // 4. 更新 filesize 字段（单位：字节）
        long newSize = file.length();
        if (rfile.getFilesize() != newSize) {
            rfile.setFilesize(newSize);
            resourceFileDao.update(rfile);
        }
        // 5. 清除缓存（如果使用了缓存）
        FarmCaches.getInstance().removeCacheData(fileId, FarmCacheKeys.RESOURCE_FILE);
    }

    @Override
    public void bindViewFile(String fileid, String viewFileid) {
        if (StringUtils.isBlank(fileid)) {
            return;
        }
        ResourceFile rfile = resourceFileDao.findById(fileid);
        if (rfile == null) {
            throw new RuntimeException("源附件不存在:" + fileid);
        }
        //绑定替身（id2 非空）入参/环校验；id2 空=清除替身，合法
        if (StringUtils.isNotBlank(viewFileid)) {
            if (viewFileid.equals(fileid)) {
                throw new RuntimeException("预览替身不能指向文件自身:" + fileid);
            }
            ResourceFile vfile = resourceFileDao.findById(viewFileid);
            if (vfile == null) {
                throw new RuntimeException("预览替身附件不存在:" + viewFileid);
            }
            if (fileid.equals(vfile.getVfileid())) {
                throw new RuntimeException("预览替身构成循环绑定:" + fileid + "↔" + viewFileid);
            }
        }
        //删除旧预览文件
        if (StringUtils.isNotBlank(rfile.getVfileid())) {
            cancel(rfile.getVfileid(), Farm2RegisteTypeEnum.FILE_VIEW_FILE, rfile.getId());
        }
        rfile.setVfileid(viewFileid);
        resourceFileDao.update(rfile);
        //修改附件绑定预览文件
        //提交预览文件
        if (StringUtils.isNotBlank(viewFileid)) {
            submit(viewFileid, Farm2RegisteTypeEnum.FILE_VIEW_FILE, rfile.getId());
        }
        FarmCaches.getInstance().removeCacheData(rfile.getId(), FarmCacheKeys.RESOURCE_FILE);
    }

    @Override
    public void clearAllFiles() {
        try {
            //临时附件物理清理：删旧留新——只删超过保留期的 STATE=0 文件，
            //给近期上传（未提交）/流程办结释放回临时态的文件缓冲窗口，避免次日即被删。
            //保留期参数 farm2.config.file.clear.days（缺省/非正数=7 天）。
            Long retainParam = farmParameter.getLongParameter("farm2.config.file.clear.days");
            long retainDays = retainParam == null || retainParam <= 0 ? 7 : retainParam;
            LocalDateTime cutoff = LocalDateTime.now().minusDays(retainDays);
            String cutoffStr = cutoff.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
            List<ResourceFile> files = getResourceFiles(DataQuery.getInstance()
                    .addRule(new DBRule("STATE", "0", "="))  // 状态为 0（临时文件）
                    .addRule(new DBRule("CTIME", cutoffStr, "<"))  // 早于保留期起点（删旧留新）
                    .setPageSize(5000));
            if (files.isEmpty()) {
                log.info("没有找到需要清理的临时附件");
                return;
            }
            log.info("找到{}个需要清理的临时附件", files.size());
            int successCount = 0;
            int failCount = 0;
            for (ResourceFile file : files) {
                try {
                    delResourceFile(file.getId());
                    successCount++;
                } catch (Exception e) {
                    failCount++;
                    log.error("删除临时附件失败：{} (ID:{}), 错误：{}", file.getTitle(), file.getId(), e.getMessage());
                }
            }
            log.info("临时附件清理完成 - 总数:{}, 成功:{}, 失败:{}", files.size(), successCount, failCount);
            // 发送事件通知
            Farm2Events.builder(F2EObjectT.SCHEDULED_TASK, "CLEAR_TEMP_FILES", F2EActionT.RUN).emit();
        } catch (Exception e) {
            log.error("清理临时附件任务执行失败：{}", e.getMessage(), e);
        }
    }
}
