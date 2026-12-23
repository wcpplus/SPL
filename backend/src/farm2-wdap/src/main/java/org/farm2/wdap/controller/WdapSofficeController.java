package org.farm2.wdap.controller;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.config.Farm2ConfigEnum;
import org.farm2.tools.config.Farm2ConfigUtils;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.wdap.convertor.utils.LibreOfficeUtils;
import org.farm2.wdap.convertor.utils.WdapFlowRunner;
import org.farm2.wdap.domain.WdapExtendFile;
import org.farm2.wdap.domain.WdapTask;
import org.farm2.wdap.dto.OfficeTaskSummaryDto;
import org.farm2.wdap.dto.SofficeDto;
import org.farm2.wdap.dto.WdapExtendFileSummaryDto;
import org.farm2.wdap.dto.WdapTaskLogEntryDto;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.farm2.wdap.service.WdapTaskServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

/**
 * 流程连线
 *
 * @author cbtg自动生成  2025-1-21 22:42:51
 */
@Slf4j
@RestController
@RequestMapping("/api/soffice")
public class WdapSofficeController {
    @Autowired
    private WdapFlowRunner wdapFlowRunner;
    @Autowired
    private WdapTaskServiceInter wdapTaskServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;


    @PreAuthorize("@farmAction.has('soffice.info')")
    @PostMapping("/info")
    public FarmResponseResult info() {
        FarmProcessUtils.sleep(2000);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, buildOfficeInfo());
    }

    /**
     * 管理页摘要：同时返回中间件状态 + 任务队列统计 + 当前任务 + 最近完成。
     * 旧 /info 故意保留 2 秒 sleep 模拟检测，本接口不 sleep，用于 5 秒轮询。
     */
    @PreAuthorize("@farmAction.has('soffice.info')")
    @PostMapping("/task-summary")
    public FarmResponseResult taskSummary() {
        OfficeTaskSummaryDto summary = new OfficeTaskSummaryDto();
        summary.setOffice(buildOfficeInfo());
        summary.setStateCount(wdapTaskServiceImpl.getStateCount(null));
        summary.setStateCount24h(wdapTaskServiceImpl.getStateCount(24));
        summary.setRunnerActive(wdapFlowRunner.isRunning());
        summary.setCurrentTaskId(wdapFlowRunner.getCurrentTaskId());
        summary.setCurrentFileId(wdapFlowRunner.getCurrentFileId());
        summary.setCurrentFileTitle(wdapFlowRunner.getCurrentFileTitle());
        summary.setCurrentTaskEtime(wdapFlowRunner.getCurrentTaskEtime());
        // 当前节点 + 节点级生效超时 + 节点开始时间 + 转换器名（runner 内存里的 volatile 字段）。
        // 任务空闲 / 流程"找阶段"时都是 null，前端展示为 —。
        summary.setCurrentNodeId(wdapFlowRunner.getCurrentNodeId());
        summary.setCurrentNodeTimeout(wdapFlowRunner.getCurrentNodeTimeout());
        summary.setCurrentNodeEtime(wdapFlowRunner.getCurrentNodeEtime());
        summary.setCurrentNodeName(wdapFlowRunner.getCurrentNodeName());
        summary.setRecentCompleted(wdapTaskServiceImpl.getRecentlyCompleted(5));
        fillCurrentTaskDetail(summary);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, summary);
    }

    /**
     * 补全"当前任务执行细节"扩展字段。
     * <p>
     * 任何子查询失败都用 try/catch 兜底并打 warn 日志，绝不让详情拉取影响主摘要返回——
     * 异常路径下管理页至少能看到 current* 基础信息和 runner 状态。
     * runner 空闲（currentTaskId 为 null）时直接返回，不做任何查询。
     */
    private void fillCurrentTaskDetail(OfficeTaskSummaryDto summary) {
        String currentTaskId = summary.getCurrentTaskId();
        if (StringUtils.isBlank(currentTaskId)) {
            return;
        }
        // 1. 任务实体字段（pstate / ctime / note / serverid / logjson）
        try {
            WdapTask task = wdapTaskServiceImpl.getWdapTaskById(currentTaskId);
            if (task != null) {
                summary.setCurrentTaskPstate(task.getPstate());
                summary.setCurrentTaskCtime(task.getCtime());
                summary.setCurrentTaskNote(task.getNote());
                summary.setCurrentTaskServerid(task.getServerid());
                summary.setCurrentTaskLogjson(parseLogJson(task.getLogjson()));
            }
        } catch (Exception e) {
            log.warn("fill current task entity failed, taskId={}", currentTaskId, e);
        }
        // 2. 源文件元信息 + 进度 + 输出文件——都依赖 currentFileId
        String currentFileId = summary.getCurrentFileId();
        if (StringUtils.isBlank(currentFileId)) {
            return;
        }
        try {
            ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(currentFileId, false);
            if (rfile != null) {
                summary.setCurrentFileSize(rfile.getFilesize());
                summary.setCurrentFileExname(rfile.getExname());
                summary.setCurrentFileFilename(rfile.getFilename());
            }
        } catch (Exception e) {
            log.warn("fill current file meta failed, fileId={}", currentFileId, e);
        }
        // 3. 进度——任务结束后 FarmProcessUtils 缓存会被清理，getProcess 返回 null 属正常态。
        try {
            summary.setCurrentProgress(FarmProcessUtils.getProcess(currentFileId, FarmProcessTypeEnum.CONVERT_EXFILE));
        } catch (Exception e) {
            log.warn("fill current progress failed, fileId={}", currentFileId, e);
        }
        // 4. 输出文件——可能尚未产出，nullable。
        // 注意：Service 该方法的重载在不带 keys 时返回 List<WdapExtendFile>，取首个非空即为当前输出。
        try {
            List<WdapExtendFile> extends4File = wdapExtendFileServiceImpl.getWdapExtendFileByResourceFileId(currentFileId);
            if (extends4File != null && !extends4File.isEmpty()) {
                WdapExtendFile extend = extends4File.get(0);
                WdapExtendFileSummaryDto extDto = new WdapExtendFileSummaryDto();
                extDto.setId(extend.getId());
                extDto.setFilemodel(extend.getFilemodel());
                extDto.setState(extend.getState());
                extDto.setCtime(extend.getCtime());
                extDto.setResourcekey(extend.getResourcekey());
                summary.setCurrentExtendFile(extDto);
            }
        } catch (Exception e) {
            log.warn("fill current extend file failed, fileId={}", currentFileId, e);
        }
    }

    /**
     * 解析 WdapTask.LOGJSON（JSON 数组，每条 {@code "LOG_TYPE:time/msg"}）为结构化条目。
     * 容错策略：解析失败或格式异常的单条直接丢弃，整体异常返回空列表——
     * 避免历史脏数据阻塞管理页，也不让单条坏数据导致整接口 500。
     */
    private List<WdapTaskLogEntryDto> parseLogJson(String logjson) {
        List<WdapTaskLogEntryDto> result = new ArrayList<>();
        if (StringUtils.isBlank(logjson)) {
            return result;
        }
        try {
            List<String> raw = FarmJsons.toBean(logjson, (new ArrayList<String>()).getClass());
            if (raw == null) {
                return result;
            }
            for (String entry : raw) {
                if (StringUtils.isBlank(entry)) {
                    continue;
                }
                int firstColon = entry.indexOf(':');
                if (firstColon < 0) {
                    continue;
                }
                int slash = entry.indexOf('/', firstColon);
                if (slash < 0) {
                    continue;
                }
                WdapTaskLogEntryDto dto = new WdapTaskLogEntryDto();
                dto.setLevel(entry.substring(0, firstColon));
                dto.setTime(entry.substring(firstColon + 1, slash));
                dto.setMessage(entry.substring(slash + 1));
                result.add(dto);
            }
        } catch (Exception e) {
            log.warn("parse wdap task logjson failed, skip", e);
        }
        return result;
    }

    /**
     * 抽取中间件状态构造逻辑，供 /info 与 /task-summary 共用，避免两边字段漂移。
     * 仅保留命令模式状态（服务模式状态展示已从管理页移除；服务模式的启动/停止由部署侧脚本管理）。
     */
    private SofficeDto buildOfficeInfo() {
        Farm2ConfigUtils config = new Farm2ConfigUtils(Farm2ConfigEnum.FARM2_PROPERTIES);
        SofficeDto info = new SofficeDto();
        //命令模式状态
        info.setLibreOfficePath(config.getData("farm2.config.openoffice.path"));
        info.setLibreOfficeAble(LibreOfficeUtils.isAble(config.getData("farm2.config.openoffice.path")));
        return info;
    }
}
