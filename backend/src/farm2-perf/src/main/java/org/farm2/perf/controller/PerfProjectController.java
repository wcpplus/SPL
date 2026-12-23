package org.farm2.perf.controller;

import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.dto.PerfExprCheckDto;
import org.farm2.perf.dto.PerfProjectDto;
import org.farm2.perf.utils.PerfGradeUtils;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfGroupServiceInter;
import org.farm2.perf.service.PerfProjectServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 考核项目（方案）。F1：列表/详情/增改删（建项目同事务根组、删项目级联）；
 * design F2、validate F6-1 已随切片开放；copy（P2-详设 §九）已于 P4~P8 收官后落地。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfproject")
public class PerfProjectController {

    @Autowired
    private PerfProjectServiceInter perfProjectServiceImpl;
    @Autowired
    private PerfGroupServiceInter perfGroupServiceImpl;
    @Autowired
    private org.farm2.perf.service.PerfGitemServiceInter perfGitemServiceImpl;
    @Autowired
    private org.farm2.perf.service.PerfTryCalcServiceInter perfTryCalcServiceImpl;
    @Autowired
    private org.farm2.perf.service.PerfTryGradeServiceInter perfTryGradeServiceImpl;
    @Autowired
    private PerfPtypeDao perfPtypeDao;
    @Autowired
    private org.farm2.perf.service.PerfProjectPubstateServiceInter perfProjectPubstateServiceImpl;
    @Autowired
    private org.farm2.perf.service.impl.PerfProjectPackageService perfProjectPackageService;
    @Autowired
    private org.farm2.perf.service.impl.PerfPackageImportService perfProjectImportService;
    @Autowired
    private org.farm2.files.utils.FileDownloadUtils fileDownloadUtils;

    /**
     * 条件查询（分页；默认 CTIME DESC；关键字映射 NAME/PROKEY；左树 CATEGORYID 为主表列直查）。
     * 行加工：CATEGORYNAME 分类名回填（小表全量内存映射，NONE 跳过）。
     */
    @PreAuthorize("@farmAction.has('perfProject.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or PROKEY like ?)", FarmDbLikeModel.ALL);
        DataResult result = perfProjectServiceImpl.searchProject(dataQuery);
        enrichCategoryName(result);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 项目详情（实体 JSON 小驼峰；抽屉数据=项目行，GRADEJSON 前端解析；项目级 rrule 行 F7 起并入）
     */
    @PreAuthorize("@farmAction.has('perfProject.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        PerfProject entity = perfProjectServiceImpl.getProjectById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("考核项目不存在:?", id));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity);
    }

    /**
     * 新建项目（同事务生成根组"总分"）
     */
    @PreAuthorize("@farmAction.has('perfProject.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody PerfProjectDto dto) {
        PerfProject saved = perfProjectServiceImpl.insertProject(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(saved.getId()));
    }

    /**
     * 修改项目（PROKEY 创建锁定）
     */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody PerfProjectDto dto) {
        dto.setId(id);
        perfProjectServiceImpl.updateProject(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除项目（单事务物理级联：分组等项目内数据连同根组一并清除）
     */
    @PreAuthorize("@farmAction.has('perfProject.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        perfProjectServiceImpl.deleteProject(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /**
     * 设计器骨架（F2）：{project, groups:[实体小写], units:[], gitems:[]}，
     * 全量扁平数组前端自行组 nested 树；units/gitems 随 F3/F4 填充。
     */
    @PreAuthorize("@farmAction.has('perfProject.query')")
    @GetMapping("/{id}/design")
    public FarmResponseResult design(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfGroupServiceImpl.getDesign(id));
    }

    /**
     * 发布前校验（F6-1）：E1~E12 错误 + W1~W10 提醒结构化报告（级别/消息/定位组·卡）。
     * P2 期纯报告不阻断；P4 周期启动时强制调用拦截。
     */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PostMapping("/{id}/validate")
    public FarmResponseResult validate(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfProjectServiceImpl.validateProject(id));
    }

    /**
     * 表达式试编译（设计期公式编辑器"校验"按钮/保存前远程校验）：
     * 纯静态编译（Aviator compile 不执行、不碰业务数据），HTTP 恒 200——
     * 编译失败在 data.valid=false + data.error 回中文原因，不走全局异常弹窗。
     * <ul>
     *   <li>ENTER=分档树条件/名额资格：无上下文，直接编译；</li>
     *   <li>CHILD/ITEM=组公式：必传 groupId，按组查库装配结构上下文后校验（与保存闸同尺子）；</li>
     *   <li>SCORE=挂接覆盖公式：必传 groupId+indkey，按同组挂接装配值定义上下文后校验。</li>
     *   <li>ROW=动态行行模板：必传 groupId+indkey，按指标鲜活值定义走保存闸同源行公式结构闸+真编译。</li>
     * </ul>
     */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PostMapping("/expr/compile-check")
    public FarmResponseResult compileCheckExpr(@RequestBody PerfExprCheckDto dto) {
        String scope = dto.getScope();
        String error;
        if ("ENTER".equals(scope)) {
            error = PerfGradeUtils.checkEnterExpr(dto.getExpr());
        } else if ("CHILD".equals(scope) || "ITEM".equals(scope)) {
            if (dto.getGroupId() == null || dto.getGroupId().isBlank()) {
                throw new RuntimeException("组公式试编译缺少 groupId（作用域 " + scope + " 须指定上下文分组）");
            }
            error = perfGroupServiceImpl.checkGroupExpr(dto.getGroupId(), dto.getExpr(), scope);
        } else if ("SCORE".equals(scope)) {
            if (dto.getGroupId() == null || dto.getGroupId().isBlank()) {
                throw new RuntimeException("覆盖公式试编译缺少 groupId");
            }
            if (dto.getIndkey() == null || dto.getIndkey().isBlank()) {
                throw new RuntimeException("覆盖公式试编译缺少 indkey");
            }
            error = perfGitemServiceImpl.checkScoreFormula(
                    dto.getGroupId(), dto.getIndkey(), dto.getExpr());
        } else if ("ROW".equals(scope)) {
            if (dto.getGroupId() == null || dto.getGroupId().isBlank()) {
                throw new RuntimeException("行公式试编译缺少 groupId");
            }
            if (dto.getIndkey() == null || dto.getIndkey().isBlank()) {
                throw new RuntimeException("行公式试编译缺少 indkey");
            }
            error = perfGitemServiceImpl.checkRowFormula(
                    dto.getGroupId(), dto.getIndkey(), dto.getExpr());
        } else {
            throw new RuntimeException("不支持的表达式作用域：" + scope
                    + "（支持 ENTER=分档树条件/名额资格、CHILD=组下级汇总、ITEM=票内指标汇总、SCORE=挂接覆盖公式、ROW=动态行行模板）");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        if (error == null) {
            data.put("valid", true);
        } else {
            data.put("valid", false);
            data.put("error", error);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 发布考核项目（PUB-5）：服务端强制方案校验 error=0，否则业务失败（前端转开校验报告窗）。
     * 仅已发布项目可在周期启动向导出现并通过 prepare/start 硬闸；已发布态重复调用幂等。
     */
    @PreAuthorize("@farmAction.has('perfProject.publish')")
    @PostMapping("/{id}/publish")
    public FarmResponseResult publish(@PathVariable String id) {
        perfProjectPubstateServiceImpl.publish(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 撤回发布（PUB-7）：不设硬条件，只拦新周期启动；在跑周期吃冻结快照不受影响。
     */
    @PreAuthorize("@farmAction.has('perfProject.publish')")
    @PostMapping("/{id}/unpublish")
    public FarmResponseResult unpublish(@PathVariable String id) {
        perfProjectPubstateServiceImpl.unpublish(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 编辑现场测试·运算（P3-F6a，详设 §2.3）：{tdataId, groupId, force?}。
     * 读测试表→P4 同源装配（SchemeSnapshotLoader+TicketNormalizer+TdataRuntimeDataProvider）
     * →引擎，纯内存零落库零事件；返回子树逐人节点分树+pendingReason+warnings+droppedTickets
     * +偏差告警+叶子覆盖 n/m。聚合/根组运算前做叶子完整性预检（force=强制运算逃生门）。
     */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PostMapping("/{id}/trycalc")
    public FarmResponseResult trycalc(@PathVariable String id,
                                      @RequestBody org.farm2.perf.dto.PerfTryCalcDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfTryCalcServiceImpl.trycalc(id, dto.getTdataId(), dto.getGroupId(),
                        Boolean.TRUE.equals(dto.getForce())));
    }

    /**
     * 编辑现场测试·等次试算（P3-F4，详设 §2.3/§11）：{tdataId, gradeOverride?, force?}。
     * 全员算分→分段冻结 R0→分档树递归定档，逐人返回 finalGrade/gradeByScoreOnly/
     * notEntered/rankNo/timeline/quotaRows；gradeOverride=临编整封覆盖（不触库）。
     */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PostMapping("/{id}/trygrade")
    public FarmResponseResult trygrade(@PathVariable String id,
                                       @RequestBody org.farm2.perf.dto.PerfTryGradeDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfTryGradeServiceImpl.trygrade(id, dto.getTdataId(), dto.getGradeOverride(),
                        Boolean.TRUE.equals(dto.getForce())));
    }

    /**
     * 项目复制（P2-详设 §九 落地）：同库单事务整体克隆定义层（组树/评价人组/挂接/单元/
     * 引用行/结果规则，可选环评试算样本），新 PROKEY/新名称，副本恒草稿、不带任何运行时数据。
     * 门控 perfProject.copy（权限点 059，P2 期已预置）。
     */
    @PreAuthorize("@farmAction.has('perfProject.copy')")
    @PostMapping("/{id}/copy")
    public FarmResponseResult copy(@PathVariable String id,
                                   @Valid @RequestBody org.farm2.perf.dto.PerfProjectCopyDto dto) {
        PerfProject saved = perfProjectServiceImpl.copyProject(id, dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(saved.getId()));
    }

    /**
     * 方案导出预检：与 /export 共用同一装配器，返回内容摘要计数与可恢复警告；
     * 硬阻断（歧义路径/闭包缺失/注册行缺失）直接抛业务异常，不返回本结构。
     * 前端据此弹预检窗，用户确认后再调 /export 下载。门控同 perfProject.copy。
     */
    @PreAuthorize("@farmAction.has('perfProject.copy')")
    @PostMapping("/{id}/export/preview")
    public FarmResponseResult exportPreview(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfProjectPackageService.preview(id));
    }

    /**
     * 方案导出（方案包 v1）：纯只读，把定义层装配为跨库业务键方案包并以文件流下发。
     * 成功流必须用 octet-stream——前端下载封装按 content-type 是否含 application/json
     * 区分文件与错误体；装配/序列化全部完成后才开流，中途异常仍由全局处理器返回 JSON 错误。
     * 门控复用 perfProject.copy（导出与复制同为"整套方案带出当前项目"的同族操作）。
     */
    @PreAuthorize("@farmAction.has('perfProject.copy')")
    @PostMapping("/{id}/export")
    public void export(@PathVariable String id,
                       @org.springframework.web.bind.annotation.RequestBody(required = false)
                       org.farm2.perf.dto.package_dto.PerfPackageExportDto exportDto,
                       jakarta.servlet.http.HttpServletResponse response)
            throws java.io.IOException {
        //downloadReport 以 JSON 请求体传参（同族下载端点惯例）；空体/缺字段按不带测试数据处理
        boolean includeTestData = exportDto != null && Boolean.TRUE.equals(exportDto.getIncludeTestData());
        //先完整装配+序列化，任何阻断异常在响应提交前抛出
        java.util.Map<String, Object> pkg =
                perfProjectPackageService.assemble(id, includeTestData);
        byte[] body = com.alibaba.fastjson2.JSON.toJSONBytes(pkg);
        String filename = perfProjectServiceImpl.getProjectById(id).getProkey()
                + "-" + org.farm2.tools.time.FarmTimeTool.getTimeDate14() + ".json";
        response.setContentType("application/octet-stream");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=utf-8''" + fileDownloadUtils.getFileNameByUTF8(filename));
        response.setContentLength(body.length);
        response.getOutputStream().write(body);
    }

    /**
     * 方案导入预检：上传方案包只解析不写库，返回结构自洽/冲突/悬空报告；
     * 硬错误时 canImport=false，前端不进入确认。门控 perfProject.add（导入本质是新建项目）。
     */
    @PreAuthorize("@farmAction.has('perfProject.add')")
    @PostMapping("/import/preview")
    public FarmResponseResult importPreview(@org.springframework.web.bind.annotation.RequestParam("file")
                                            org.springframework.web.multipart.MultipartFile file)
            throws java.io.IOException {
        if (file == null || file.isEmpty()) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "上传文件为空");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfProjectImportService.preview(file.getBytes()));
    }

    /**
     * 方案导入执行：单事务按业务键反向建项目，恒草稿；PROKEY 冲突/坏包在服务端再校验一次防绕过。
     * 表单字段与文件同 multipart 提交，返回新项目 ID。
     */
    @PreAuthorize("@farmAction.has('perfProject.add')")
    @PostMapping("/import")
    public FarmResponseResult importProject(@org.springframework.web.bind.annotation.RequestParam("file")
                                            org.springframework.web.multipart.MultipartFile file,
                                            org.farm2.perf.dto.package_dto.PerfPackageImportDto dto)
            throws java.io.IOException {
        if (file == null || file.isEmpty()) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "上传文件为空");
        }
        PerfProject saved = perfProjectImportService.doImport(file.getBytes(), dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(saved.getId()));
    }

    /**
     * 方案包格式说明书下载（Markdown，面向 AI 生成方案包场景）：
     * 资源随模块打包，导入窗提供入口，用户把说明书交给 AI 后可直接生成 v1 方案包。
     * text/markdown 附件流；门控同导入 perfProject.add（有新建项目权限才需要生成/导入方案）。
     */
    @PreAuthorize("@farmAction.has('perfProject.add')")
    @GetMapping("/import/guide")
    public void importGuide(jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        byte[] body = org.farm2.perf.utils.PerfPackageGuideDocument.loadBytes();
        response.setContentType("text/markdown;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=utf-8''" + fileDownloadUtils.getFileNameByUTF8(
                        org.farm2.perf.utils.PerfPackageGuideDocument.DOWNLOAD_FILENAME));
        response.setContentLength(body.length);
        response.getOutputStream().write(body);
    }

    /**
     * 批量删除项目（逐条级联删除，任一失败即中止，已删不回滚）
     */
    @PreAuthorize("@farmAction.has('perfProject.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            perfProjectServiceImpl.deleteProject(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 行加工：CATEGORYID→CATEGORYNAME（分类名缺失回退 id，NONE 留空） */
    private void enrichCategoryName(DataResult result) {
        Map<String, String> nameMap = new HashMap<>();
        for (PerfPtype t : perfPtypeDao.findAllEnabled()) {
            nameMap.put(t.getId(), t.getName());
        }
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                Object categoryId = row.get("CATEGORYID");
                String categoryName = "";
                if (categoryId != null && !"NONE".equals(categoryId.toString())) {
                    categoryName = nameMap.getOrDefault(categoryId.toString(), categoryId.toString());
                }
                row.put("CATEGORYNAME", categoryName);
            }
        });
    }
}
