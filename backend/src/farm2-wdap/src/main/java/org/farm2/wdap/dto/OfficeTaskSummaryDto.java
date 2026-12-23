package org.farm2.wdap.dto;

import lombok.Data;
import org.farm2.tools.files.Farm2ProcessState;

import java.util.List;
import java.util.Map;

/**
 * Office 转换服务管理页摘要 DTO。
 * <p>
 * 聚合两类信息：
 * <ul>
 *   <li>命令模式中间件运行状态（{@link SofficeDto} 原样透传）；</li>
 *   <li>转换任务队列统计、当前任务、最近完成任务。</li>
 * </ul>
 * 状态码与 {@link org.farm2.wdap.utils.WdapTaskStateEnum} 一致：
 * 0等待 / 1转换中 / 2完成 / 3无需转换 / 9失败。
 */
@Data
public class OfficeTaskSummaryDto {

    /** 中间件信息（命令模式 + 服务模式），结构与旧 /api/soffice/info 完全一致。 */
    private SofficeDto office;

    /** 各状态任务数量，key=状态码，value=数量；顺序按枚举声明序。 */
    private Map<String, Integer> stateCount;

    /** 最近 24 小时的各状态任务数量，key 同上。 */
    private Map<String, Integer> stateCount24h;

    /** WdapFlowRunner 是否正在运行（含等待任务的空窗期）。 */
    private boolean runnerActive;

    /** 当前正在处理的任务 ID，runner 空闲时为 null。 */
    private String currentTaskId;

    /** 当前任务对应的附件 ID。 */
    private String currentFileId;

    /** 当前任务附件标题（读不到标题时回退为 filename / fileid）。 */
    private String currentFileTitle;

    /** 当前任务开始处理时间，格式 yyyyMMddHHmmss。 */
    private String currentTaskEtime;

    /**
     * 最近完成任务列表（PSTATE=2，按 ETIME 倒序）。
     * 元素保持为 SQL 原始 Map（key 为大写下划线风格，如 TITLE/ETIME/ID/FILEID/PSTATE），
     * 与 /api/wdaptask/query 返回结构一致——勿转成 WdapTask bean，否则 Jackson 会将 key
     * 序列化为小写，前端 el-table prop="TITLE" 将取不到值。
     */
    private List<Map<String, Object>> recentCompleted;

    // -----------------------------------------------------------------------
    // 以下为"当前任务执行细节"扩展字段（与 current* 解耦，单独建块便于阅读）。
    // 数据源：
    //   - WdapTask          （pstate / ctime / note / serverid / logjson）
    //   - ResourceFile      （filesize / exname / filename）
    //   - FarmProcessUtils  （进度，内存缓存，任务结束会被清理，nullable 属正常）
    //   - WdapExtendFile    （输出文件，nullable 表示尚未产出）
    // runner 空闲（currentTaskId 为 null）时，全部 nullable 字段保持 null。
    // -----------------------------------------------------------------------

    /** 当前任务状态码：0等待 / 1转换中 / 2完成 / 3无需转换 / 9失败。 */
    private String currentTaskPstate;

    /** 当前任务创建时间，格式 yyyyMMddHHmmss。 */
    private String currentTaskCtime;

    /** 当前任务备注。 */
    private String currentTaskNote;

    /** 当前任务所在服务节点 ID。 */
    private String currentTaskServerid;

    /**
     * 当前正在执行的节点 ID。
     * 数据源：WdapFlowRunner 内的 volatile currentNodeId，runFlow 每进入一个节点就更新一次。
     * runner 空闲 / 任务在"找流程"阶段时为 null。
     */
    private String currentNodeId;

    /**
     * 当前节点实际生效的超时（秒）。
     * 数据源：WdapFlowServiceImpl.runFlow 里算出来的 timeout：
     *   - node.getTimeout() > 0  → 用节点值
     *   - 否则                  → 用系统参数 farm2.config.wdap.task.timeout.default
     * 比单纯展示系统默认更准确——能看到"这一节点最多等多久"。
     */
    private Long currentNodeTimeout;

    /**
     * 当前节点开始时间（yyyyMMddHHmmss），由 WdapFlowServiceImpl.runFlow 进入节点时写入。
     * V2.14 起"已用时长"按此字段算——节点切换时重置为 0s 重新累加。
     * runner 空闲 / 流程"找阶段"时为 null。
     */
    private String currentNodeEtime;

    /**
     * 当前节点对应的转换器名（WdapConvertor.title，如"LibreOffice 命令行转PDF"）。
     * 比 nodeId 更直观，运维一眼能看出"现在在跑哪一步"。
     */
    private String currentNodeName;

    /** 当前任务执行日志（已解析为结构化条目；前端可按需 reverse）。 */
    private List<WdapTaskLogEntryDto> currentTaskLogjson;

    /** 当前任务对应的源文件大小，字节。 */
    private Long currentFileSize;

    /** 当前任务对应的源文件扩展名（如 docx、pdf、xls）。 */
    private String currentFileExname;

    /** 当前任务对应的源文件原始文件名（区别于展示用 title）。 */
    private String currentFileFilename;

    /**
     * 当前任务转换进度（来自 FarmProcessUtils 内存缓存）。
     * 任务结束（isEnd=true 或缓存清理）后为 null——属正常态，前端按"无进度条"展示。
     */
    private Farm2ProcessState currentProgress;

    /** 当前任务的输出文件摘要；尚未产出时为 null。 */
    private WdapExtendFileSummaryDto currentExtendFile;
}
