package org.farm2.files.service;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ex.FarmFilePath;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * 附件
 *
 * @author cbtg自动生成  2025-1-13 14:50:11
 */
public interface ResourceFileServiceInter {

    public ResourceFile insertResourceFileEntity(ResourceFile resourceFile);

    public ResourceFile editResourceFileEntity(ResourceFile resourceFile);

    public void delResourceFile(String id);


    public ResourceFile getResourceFileById(String id, boolean isByCache);

    public List<ResourceFile> getResourceFiles(DataQuery query);

    public DataResult searchResourceFile(DataQuery query);

    public int getResourceFileNum(DataQuery query);

    public File getFile(ResourceFile rfile);

    public int getNum(DataQuery query);

    /**
     * @param file               上传文件
     * @param throwExceptionAble 是否抛出异常
     * @return
     */
    public boolean validateFileByUpload(MultipartFile file, boolean throwExceptionAble);

    /**
     * 验证文件上传（针对Base64上传）
     *
     * @param fileName           文件名
     * @param fileSize           文件大小（字节）
     * @param throwExceptionAble 是否抛出异常
     * @return 验证是否通过
     */
    public boolean validateFileByUpload(String fileName, long fileSize, boolean throwExceptionAble);

    /**
     * 创建一个文件
     *
     * @param fileTitle
     * @param multipartFile
     * @return
     */
    public ResourceFile saveFile(String fileTitle, MultipartFile multipartFile);

    public ResourceFile saveFile(String fileTitle, byte[] file);

    /**
     * 创建一个文件
     *
     * @param title
     * @param file
     * @return
     */
    public ResourceFile saveFile(String title, File file);

    public FarmFilePath getNewFilePath() throws IOException;

    public FarmFilePath getFilePath(String key, String relativePath, String filename);

    public FarmFilePath getFilePath(ResourceFile rfile);

    /**
     * 获得基础路径（附件存储目录）
     *
     * @param key 为空时返回读写路径，可以填入路径前缀（参数中配置的）
     * @return
     */
    public FarmFilePath getBasePath(String key);

    public String getExname(String fileName);

    /**
     * 提交注册附件
     *
     * @param fileid
     */
    public void submit(String fileid, Farm2RegisteTypeEnum registeType, String appid);

    /**
     * 取消注销附件
     *
     * @param fileid
     */
    public void cancel(String fileid, Farm2RegisteTypeEnum registeType, String appid);

    /**
     * 注销某业务对象（registeType+appid）名下的全部附件归属：
     * 逐条走 {@link #cancel} 引用计数——仍有其他业务绑定的附件保留，
     * 绑定清零的翻回临时态并级联清理预览。业务代码只能注销归属，不得直接删除文件。
     *
     * @param registeType 归属类型
     * @param appid       业务对象 id
     */
    public void cancelByApp(Farm2RegisteTypeEnum registeType, String appid);

    public int getAllNum();

    public int getFreeNum();

    /**
     * 获得扩展文件夹（预览文件）
     *
     * @param resourceFile
     * @return
     */
    public File getExDirPath(ResourceFile resourceFile);

    /**
     * 获得扩展文件路径信息
     *
     * @return
     */
    public FarmFilePath getExDirBasePath();

    /**
     * 保存文本文件
     *
     * @param title
     * @param filetext
     * @return
     */
    public ResourceFile saveFile(String title, String filetext);


    /**
     * 创建一个空文件
     *
     * @param fileTitle
     * @return
     */
    public ResourceFile creatNullFile(String fileTitle);

    /**
     * 获得附件绑定的知识ID
     *
     * @param fileid
     * @return
     */
    public String getBindAppId(String fileid, Farm2RegisteTypeEnum type);

    /**
     * 下载图片到服务器
     *
     * @param url
     * @return
     */
    public ResourceFile downLoadImg(String url);

    public ResourceFile saveImgByBase64(String title, String base64);

    public String readText(String fileid);


    /**
     * 修改一个文件内容
     *
     * @param fileId
     * @param newContent
     */
    public void updateFileContent(String fileId, String newContent);

    /**
     * 为一个附件绑定一个预览文件，这个预览文件替代源文件执行预览
     *
     * @param fileid
     * @param viewFileid
     */
    public void bindViewFile(String fileid, String viewFileid);

    /**
     * 清理所有临时文件
     */
    public void clearAllFiles();
}
