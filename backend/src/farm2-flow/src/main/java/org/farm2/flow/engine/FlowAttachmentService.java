package org.farm2.flow.engine;

import org.apache.commons.lang3.StringUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.dto.FileMetaView;
import org.farm2.form.dto.FormTreeDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 工作流附件服务（M4.2）：表单附件字段的注册与元数据解析。
 *
 * <p>发起/办理提交的附件按 FLOW_INSTANCE（appid=实例 id）注册，附件有归属、
 * 将来可随实例清理；办理窗按文件 id 取元数据供只读回显/可编辑列表展示。
 *
 * @author SPL
 */
@Component
public class FlowAttachmentService {

    private final ResourceFileServiceInter resourceFileService;

    @Autowired
    public FlowAttachmentService(ResourceFileServiceInter resourceFileService) {
        this.resourceFileService = resourceFileService;
    }

    /**
     * 注册表单中全部附件字段当前引用的文件（幂等：注册接口重复提交同一文件安全）。
     *
     * @param tree       节点表单树（用于识别附件字段 fieldtype=7）
     * @param formData   提交数据（附件字段值=文件 id 数组）
     * @param instanceId 归属流程实例
     */
    public void register(FormTreeDto tree, Map<String, Object> formData, String instanceId) {
        if (tree == null || tree.getGroups() == null || formData == null) {
            return;
        }
        for (var group : tree.getGroups()) {
            //明细组内不支持附件字段（设计期已拦），只处理普通分组
            if ("2".equals(group.getGtype()) || group.getFields() == null) {
                continue;
            }
            for (var field : group.getFields()) {
                if (!"7".equals(field.getFieldtype()) || "1".equals(field.getReadonly())) {
                    //只读字段非本人提交、不注册（与 FlowFormValidator/变量工厂对齐）
                    continue;
                }
                Object value = formData.get(field.getFieldkey());
                if (!(value instanceof Collection<?> ids)) {
                    continue;
                }
                for (Object id : ids) {
                    if (id != null && !id.toString().isBlank()) {
                        resourceFileService.submit(id.toString(),
                                Farm2RegisteTypeEnum.FLOW_INSTANCE, instanceId);
                    }
                }
            }
        }
    }

    /**
     * 注销流程实例名下全部附件归属（办结/停止/异常/删除实例时调用）。
     * 走引用计数：流程中被其他业务动作接手注册的附件保留，
     * 无人接手的翻回临时态并级联清理预览。只注销归属，不物理删除文件。
     *
     * @param instanceId 流程实例 id
     */
    public void releaseByInstance(String instanceId) {
        if (instanceId == null || instanceId.isBlank()) {
            return;
        }
        resourceFileService.cancelByApp(Farm2RegisteTypeEnum.FLOW_INSTANCE, instanceId);
    }

    /** 附件 id JSON 数组文本：["hex32","hex32"]（空数组/其他结构不匹配） */
    private static final Pattern FILE_ID_ARRAY =
            Pattern.compile("^\\[\"[a-f0-9]{32}\"(?:,\"[a-f0-9]{32}\")*\\]$");
    private static final Pattern FILE_ID = Pattern.compile("[a-f0-9]{32}");

    /**
     * 解析流程实例的全部附件：扫描变量行中的文件 id JSON 数组（附件值存储形态），
     * 去重后按文件存在性解析元数据。字典多选等也是 id 数组，但其 id 在附件表中
     * 不存在，{@link #resolveFiles} 自动跳过；人员/岗位为 VTYPE U/P 不参与；
     * 会签命名空间变量同样覆盖。不依赖表单定义，变量绑定改名也不影响。
     *
     * @param variables 实例的有效变量行
     */
    public List<FileMetaView> resolveInstanceAttachments(List<FlowRuntimeVariable> variables) {
        if (variables == null || variables.isEmpty()) {
            return List.of();
        }
        Map<String, Boolean> fileIds = new LinkedHashMap<>();
        for (FlowRuntimeVariable v : variables) {
            if (!"S".equals(v.getVtype()) || StringUtils.isBlank(v.getVvalue())
                    || !FILE_ID_ARRAY.matcher(v.getVvalue()).matches()) {
                continue;
            }
            Matcher m = FILE_ID.matcher(v.getVvalue());
            while (m.find()) {
                fileIds.putIfAbsent(m.group(), Boolean.TRUE);
            }
        }
        return resolveFiles(fileIds.keySet());
    }

    /** 按文件 id 批量解析元数据（缺失文件跳过；走缓存） */
    public List<FileMetaView> resolveFiles(Collection<String> fileIds) {
        List<FileMetaView> result = new ArrayList<>();
        if (fileIds == null) {
            return result;
        }
        for (String fileId : fileIds) {
            if (fileId == null || fileId.isBlank()) {
                continue;
            }
            ResourceFile file = resourceFileService.getResourceFileById(fileId, true);
            if (file == null) {
                continue;
            }
            FileMetaView view = new FileMetaView();
            view.setId(file.getId());
            view.setTitle(file.getTitle());
            view.setFilename(file.getFilename());
            view.setExname(file.getExname());
            view.setFilesize(file.getFilesize());
            result.add(view);
        }
        return result;
    }
}
