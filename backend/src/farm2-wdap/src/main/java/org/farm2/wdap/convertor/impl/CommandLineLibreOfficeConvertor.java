package org.farm2.wdap.convertor.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.config.Farm2ConfigEnum;
import org.farm2.tools.config.Farm2ConfigUtils;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.wdap.convertor.filemode.impl.NoneFileMode;
import org.farm2.wdap.convertor.filemode.impl.ResourceFileMode;
import org.farm2.wdap.convertor.filemode.inter.FileModel;
import org.farm2.wdap.convertor.inter.FileConvertorInter;
import org.farm2.wdap.convertor.utils.ConvertResult;
import org.farm2.wdap.convertor.utils.ConvertUtils;
import org.farm2.wdap.convertor.utils.ConvertorParam;
import org.farm2.wdap.domain.WdapConvertor;
import org.farm2.wdap.utils.FileModelUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * 基于命令行调用的 LibreOffice 文件转换器
 * 不依赖 jodconverter，直接使用 LibreOffice 命令行进行转换
 */
@Slf4j
public class CommandLineLibreOfficeConvertor implements FileConvertorInter {

    // 限制同时运行的 LibreOffice 进程数（从配置文件读取，默认 3 个）
    private static final Semaphore processSemaphore = new Semaphore(3);

    static {
        // 注册转换器实现类
        ConvertUtils.registImpl(CommandLineLibreOfficeConvertor.class);
    }

    /**
     * 获取 LibreOffice 可执行文件路径（从配置文件读取）
     */
    private String getLibreOfficePath() {
        Farm2ConfigUtils config = new Farm2ConfigUtils(Farm2ConfigEnum.FARM2_PROPERTIES);
        String path = config.getData("farm2.config.openoffice.path");

        log.info("配置文件读取的 LibreOffice 路径：{}", path);

        if (path == null || path.trim().isEmpty()) {
            throw new RuntimeException("配置文件中未设置 LibreOffice 路径，请配置 farm2.config.openoffice.path");
        }

        File officeFile = new File(path);
        if (!officeFile.exists()) {
            String errorMsg = "配置文件中的 LibreOffice 路径不存在：" + path +
                    "，请检查 farm2.properties 中的 farm2.config.openoffice.path 配置是否正确";
            log.error(errorMsg);
            throw new IllegalStateException(errorMsg);
        }

        log.info("最终使用的 LibreOffice 路径：{}", path);
        return path;
    }

    @Override
    public List<ConvertorParam> getParams() {
        List<ConvertorParam> paras = new ArrayList<>();
        List<ConvertorParam.Option> options = new ArrayList<>();
        StringBuilder modekeys = new StringBuilder();
        String noneKey = new NoneFileMode().getKey();
        String defaultKey = null;
        for (FileModel mode : FileModelUtils.getModels()) {
            // 见 CopyToFileModelConvertor 同名过滤：NoneFileMode 不作为合法目标模型候选
            if (noneKey.equals(mode.getKey())) {
                continue;
            }
            options.add(ConvertorParam.Option.of(mode.getTitle() + "(" + mode.getKey() + ")", mode.getKey()));
            if (modekeys.length() > 0) modekeys.append(",");
            modekeys.append(mode.getTitle()).append(":").append(mode.getKey());
            if (defaultKey == null) {
                defaultKey = mode.getKey();
            }
        }
        if (defaultKey == null) {
            defaultKey = noneKey;
        }
        paras.add(new ConvertorParam("key", "目标文件类型",
                "将文件拷贝到目标模型:" + modekeys,
                defaultKey,
                ConvertorParam.TYPE_ENUM, options));
        return paras;
    }

    @Override
    public void valideParams(List<ConvertorParam> params) {
        FileModel fileModel = FileModelUtils.getModel(params.get(0).getValue());
        if (fileModel == null) {
            throw new RuntimeException("文件模型 key 不存在：" + params.get(0).getValue());
        }
    }

    @Override
    public String getTitle() {
        return "LibreOffice 命令行转换服务";
    }

    @Override
    public String getNote() {
        return "通过命令行调用 LibreOffice 进行文件转换，支持 doc/xls/ppt 等转 PDF 或 HTML";
    }

    @Override
    public ConvertResult runConvert(ResourceFile resourcefile, FileModel filemodel, WdapConvertor convertor,
                                    Map<String, ConvertorParam> params, Map<String, Object> flowContext,
                                    ResourceFileServiceInter resourceFileServiceImpl) {
        log.info("LibreOffice 命令行转换 - 开始");

        File sourceFile = filemodel.getFile(resourcefile, resourceFileServiceImpl);
        log.info("LibreOffice 命令行转换 - 源文件：{}", sourceFile.getAbsolutePath());

        FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, getTitle() + "...");

        FileModel targetFileModel = FileModelUtils.getModel(params.get("key").getValue());
        File targetFile = targetFileModel.getFile(resourcefile, resourceFileServiceImpl);
        log.info("LibreOffice 命令行转换 - 目标文件：{}", targetFile.getAbsolutePath());

        File targetDir = targetFile.getParentFile();
        if (targetDir != null && !targetDir.exists()) {
            log.info("LibreOffice 命令行转换 - 创建目标目录：{}", targetDir.getAbsolutePath());
            if (!targetDir.mkdirs()) {
                log.warn("LibreOffice 命令行转换 - 无法创建目标目录：{}", targetDir.getAbsolutePath());
            }
        }

        if (targetFile.exists()) {
            log.info("LibreOffice 命令行转换 - 删除已存在的目标文件：{}", targetFile.getAbsolutePath());
            if (!targetFile.delete()) {
                log.warn("LibreOffice 命令行转换 - 无法删除旧文件，可能文件被占用：{}", targetFile.getAbsolutePath());
            }
        }

        String libreOfficePath = getLibreOfficePath();
        log.info("LibreOffice 命令行转换 - 使用可执行文件：{}", libreOfficePath);

        File officeExe = new File(libreOfficePath);
        if (!officeExe.exists()) {
            String errorMsg = "LibreOffice 可执行文件不存在：" + libreOfficePath +
                    "，请确保已安装 LibreOffice 或修改配置文件中的路径";
            log.error(errorMsg);
            throw new RuntimeException(errorMsg);
        }

        String targetExtension = Farm2FileUtils.getExName(targetFile).toLowerCase();
        String outputFormat = getOutputFormat(targetExtension);

        List<String> command = new ArrayList<>();
        command.add(libreOfficePath);
        command.add("--headless");
        command.add("--convert-to");
        command.add(outputFormat);
        command.add("--outdir");
        command.add(targetDir.getAbsolutePath());
        command.add(sourceFile.getAbsolutePath());

        log.info("LibreOffice 命令行转换 - 执行命令：{}", String.join(" ", command));

        try {
            processSemaphore.acquire();
            log.debug("LibreOffice 命令行转换 - 获得并发许可，当前可用：{}", processSemaphore.availablePermits());
        } catch (InterruptedException e) {
            log.error("LibreOffice 命令行转换 - 获取并发许可时被中断", e);
            Thread.currentThread().interrupt();
            throw new RuntimeException("转换被中断，无法获取并发许可");
        }

        try {
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(true);
            Process process = processBuilder.start();

            StringBuilder output = new StringBuilder();
            int lineCount = 0;
            int maxOutputLines = 50;

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                    lineCount++;
                    if (log.isDebugEnabled() && lineCount <= maxOutputLines) {
                        log.debug("LibreOffice 输出 [{}]: {}", lineCount, line);
                    }
                }
                if (lineCount > maxOutputLines) {
                    log.debug("LibreOffice 输出过多，仅显示前{}行，共{}行", maxOutputLines, lineCount);
                }
            }

            boolean completed = process.waitFor(5, TimeUnit.MINUTES);
            if (!completed) {
                log.warn("LibreOffice 转换超时，正在强制终止进程...");
                process.destroyForcibly();
                boolean killed = process.waitFor(10, TimeUnit.SECONDS);
                if (!killed) {
                    log.error("LibreOffice 进程无法完全终止，PID: {}", process.pid());
                }
                throw new RuntimeException("LibreOffice 转换超时（超过 5 分钟），已强制终止");
            }

            int exitCode = process.exitValue();
            log.info("LibreOffice 命令行转换 - 进程退出码：{}", exitCode);

            if (exitCode == 0) {
                String expectedFileName = sourceFile.getName().substring(0, sourceFile.getName().lastIndexOf('.')) + "." + targetExtension;
                File generatedFile = new File(targetDir, expectedFileName);

                waitForFileCompletion(generatedFile);

                if (generatedFile.exists() && !generatedFile.equals(targetFile)) {
                    log.info("LibreOffice 命令行转换 - 重命名文件：{} -> {}", generatedFile.getAbsolutePath(), targetFile.getAbsolutePath());
                    if (targetFile.exists()) {
                        targetFile.delete();
                    }

                    try {
                        java.nio.file.Files.move(generatedFile.toPath(), targetFile.toPath(),
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        log.debug("LibreOffice 命令行转换 - 使用 Files.move 重命名成功");
                    } catch (IOException moveEx) {
                        log.warn("LibreOffice 命令行转换 - Files.move 失败，尝试 copy+delete: {}", moveEx.getMessage());
                        try {
                            java.nio.file.Files.copy(generatedFile.toPath(), targetFile.toPath(),
                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            generatedFile.delete();
                            log.debug("LibreOffice 命令行转换 - 使用 copy+delete 重命名成功");
                        } catch (IOException copyEx) {
                            log.error("LibreOffice 命令行转换 - 重命名文件失败：{}", copyEx.getMessage(), copyEx);
                            throw new RuntimeException("无法重命名转换后的文件：" + copyEx.getMessage());
                        }
                    }
                }

                if (targetFile.exists() && targetFile.length() > 0) {
                    log.info("LibreOffice 命令行转换 - 转换成功！文件大小：{} bytes", targetFile.length());
                    ConvertResult result = new ConvertResult(true);
                    result.addFileModel(targetFileModel.getKey());
                    return result;
                } else if (targetFile.exists()) {
                    throw new RuntimeException("LibreOffice 转换生成的文件为空：" + targetFile.getPath());
                } else {
                    throw new RuntimeException("LibreOffice 转换后文件不存在：" + targetFile.getAbsolutePath());
                }

            } else {
                String exitMsg = getExitCodeMessage(exitCode);
                throw new RuntimeException("LibreOffice 转换失败，退出码：" + exitCode +
                        (exitMsg != null ? " (" + exitMsg + ")" : "") +
                        ", 输出：" + output.toString());
            }

        } catch (IOException e) {
            log.error("LibreOffice 命令行转换 - IO 异常：{}", e.getMessage(), e);
            throw new RuntimeException("LibreOffice 转换 IO 异常：" + e.getMessage());
        } catch (InterruptedException e) {
            log.error("LibreOffice 命令行转换 - 线程中断：{}", e.getMessage(), e);
            Thread.currentThread().interrupt();
            throw new RuntimeException("LibreOffice 转换被中断");
        } catch (Exception e) {
            log.error("LibreOffice 命令行转换 - 未知异常：{}", e.getMessage(), e);
            throw new RuntimeException("LibreOffice 转换异常：" + e.getMessage());
        } finally {
            processSemaphore.release();
            log.debug("LibreOffice 命令行转换 - 释放并发许可，当前可用：{}", processSemaphore.availablePermits());
        }
    }

    /**
     * 根据扩展名获取 LibreOffice 支持的格式名称
     *
     * <p>支持的输出格式：</p>
     * <ul>
     *   <li>PDF: pdf</li>
     *   <li>HTML: html, htm</li>
     *   <li>纯文本：txt</li>
     *   <li>RTF: rtf</li>
     *   <li>OpenDocument: odt, ods, odp</li>
     * </ul>
     *
     * @param extension 文件扩展名（不带点）
     * @return LibreOffice 格式名称
     * @throws IllegalArgumentException 如果格式不支持
     */
    private String getOutputFormat(String extension) {
        switch (extension.toLowerCase()) {
            case "pdf":
                return "pdf";
            case "html":
            case "htm":
                return "html";
            case "txt":
                return "Text (encoded):UTF8";
            case "rtf":
                return "Rich Text Format";
            case "odt":
                return "writer8";
            case "ods":
                return "calc8";
            case "odp":
                return "impress8";
            default:
                throw new IllegalArgumentException("不支持的目标文件格式: ." + extension +
                        "，支持的格式：pdf, html, htm, txt, rtf, odt, ods, odp");
        }
    }

    /**
     * 根据 LibreOffice 退出码提供错误说明
     */
    private String getExitCodeMessage(int exitCode) {
        switch (exitCode) {
            case 1:
                return "通用错误，可能是权限问题或文件被占用";
            case 2:
                return "命令行参数错误";
            case 3:
                return "缺少必要的配置文件或组件";
            case 4:
                return "无法打开需要的文件";
            case 5:
                return "转换过程中发生错误";
            case 77:
                return "文件格式不支持或文件已损坏";
            case 81:
                return "输出路径不可写或磁盘空间不足";
            default:
                return null;
        }
    }

    /**
     * 智能等待文件写入完成（轮询检测文件大小）
     */
    private void waitForFileCompletion(File file) throws InterruptedException {
        long lastSize = -1;
        long currentSize = 0;
        int waitCount = 0;
        int maxWaitCount = 300; // 最多 5 分钟

        while (waitCount < maxWaitCount) {
            Thread.sleep(1000);
            waitCount++;

            if (file.exists()) {
                currentSize = file.length();
                log.debug("LibreOffice 文件检测 - 第{}秒大小：{} bytes", waitCount, currentSize);

                if (currentSize > 0 && currentSize == lastSize) {
                    log.info("LibreOffice 文件检测 - 写入完成，最终大小：{} bytes (耗时{}秒)", currentSize, waitCount);
                    break;
                }
                lastSize = currentSize;
            } else {
                if (waitCount % 10 == 0) {
                    log.debug("LibreOffice 文件检测 - 等待第{}秒，文件尚未生成...", waitCount);
                }
            }
        }

        if (!file.exists()) {
            log.warn("LibreOffice 文件检测 - 等待{}秒后文件仍未生成", waitCount);
        } else if (currentSize == 0) {
            log.warn("LibreOffice 文件检测 - 文件已生成但大小为 0");
        }
    }

    @Override
    public List<FileModel> getSourceFileModel() {
        List<FileModel> list = new ArrayList<>();
        list.add(new ResourceFileMode());
        return list;
    }

    @Override
    public FileModel getTargetFileModel() {
        return new NoneFileMode();
    }
}