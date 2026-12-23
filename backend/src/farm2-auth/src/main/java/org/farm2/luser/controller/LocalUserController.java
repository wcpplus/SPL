package org.farm2.luser.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.LocalUserDto;
import org.farm2.luser.dto.ResetPasswordDto;
import org.farm2.luser.service.LocalUserListQuerySupport;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.report.excel.ExcelColumn;
import org.farm2.report.excel.FarmExcel;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/localuser")
public class LocalUserController {
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private LocalUserListQuerySupport localUserListQuerySupport;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private FarmParameter farmParameter;
    @Autowired
    private FileDownloadUtils fileDownloadUtils;
    /**用户列表 HR 信息富化（farm2-hr 实现；HR 模块缺席时为 null，跳过岗位/员工状态列） */
    @Autowired(required = false)
    private org.farm2.luser.face.LocalUserHrInfoFace localUserHrInfoFace;


    /**
     * 用户列表导出（纯 IAM 列，不含 HR 档案列）。列由代码模型定义、流式直写响应流，
     * 不再使用 JXLS 模板与服务端临时文件；员工导入导出统一在"员工管理"提供。
     */
    @PreAuthorize("@farmAction.has('localUser.report')")
    @PostMapping("/report")
    public void downloadFile(@RequestBody DataQueryDto query, HttpServletResponse response) throws Exception {
        //修复旧实现"按当前页偏移导出"问题：始终从第 1 页起；单次导出上限 10 万条兜底
        query.setPage(1);
        query.setPageSize(100000);
        DataResult result = (DataResult) queryAll(query).getData();
        //超量在写响应头之前抛业务错误（走 JSON 错误体，前端 downloadReport 会解析提示），不静默截断
        if (result.getTotalSize() > 100000) {
            throw new RuntimeException("导出数量" + result.getTotalSize() + "条，超过单次上限100000条，请缩小查询范围后重试");
        }
        result.runFormatTime("LOGINTIME");
        result.runDictionary("1:系统用户,3:管理员,4:受限用户", "TYPE");
        result.runDictionary("1:可用,0:禁用,8:停用", "STATE");
        List<ExcelColumn> columns = new ArrayList<>();
        columns.add(ExcelColumn.of("NAME", "姓名").width(14));
        columns.add(ExcelColumn.of("LOGINNAME", "登录名").width(20));
        columns.add(ExcelColumn.of("TYPE", "用户类型").width(12));
        columns.add(ExcelColumn.of("STATE", "状态").width(10));
        columns.add(ExcelColumn.of("ORGNAME", "组织机构").width(30));
        columns.add(ExcelColumn.of("LOGINTIME", "最近登录时间").width(20));
        List<Map<String, Object>> rows = result.getData();
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename*=utf-8''" + fileDownloadUtils.getFileNameByUTF8("用户列表.xlsx"));
        FarmExcel.write(response.getOutputStream(), "用户列表", columns, rows);
    }

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        //角色筛选：先查角色成员登录名，转 LOGINNAME IN（仅用户管理/选择器有此维度，不在共享装配器内）
        String roleid = (String) dataQuery.getRuleValue("ROLEID");
        if (StringUtils.isNotBlank(roleid)) {
            dataQuery.removeRule("ROLEID");
            dataQuery.addRule(new WhereInRule("LOGINNAME", roleServiceImpl.getUserkeysByRoleId(roleid)));
        }
        //STATE 默认排除/ORGID 子树/关键字/默认排序：与 HR 员工管理共用同一装配
        localUserListQuerySupport.configure(dataQuery, false);
        DataResult result = localUserServiceImpl.searchLocalUser(dataQuery);
        //HR 信息富化：当前主岗、员工状态（实现缺席时跳过）
        if (localUserHrInfoFace != null && result.getData() != null) {
            localUserHrInfoFace.enrichUserRows(result.getData());
        }
        //result.runFormatTime("CTIME", "yyyy-MM-dd HH:mm");
        //刷新权限相关缓存
        {
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_USER_KNOW_POPS);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.USER_ROLES);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据
     *
     * @param localUserDto
     * @return
     */
    @PreAuthorize("@farmAction.has('localUser.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody LocalUserDto localUserDto) {
        LocalUser user = localUserServiceImpl.insertLocalUserEntity(FarmBeanUtils.copyProperties(localUserDto, new LocalUser()));
        roleServiceImpl.saveRoleUser(user.getLoginname(), localUserDto.getRole());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, user.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param localUserDto
     * @return
     */
    @PreAuthorize("@farmAction.has('localUser.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody LocalUserDto localUserDto) {
        localUserDto.setId(id);
        localUserServiceImpl.editLocalUserEntity(FarmBeanUtils.copyProperties(localUserDto, new LocalUser()));
        LocalUser user = localUserServiceImpl.getLocalUserById(id);
        roleServiceImpl.saveRoleUser(user.getLoginname(), localUserDto.getRole());
        Farm2Events.builder(F2EObjectT.USER, user.getLoginname(), F2EActionT.UPDATE)
                .objectOwner(user.getLoginname()).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('localUser.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        localUserServiceImpl.delLocalUserBylogic(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }


    /**
     * 重置用户密码（默认密码）
     *
     * @param ids
     * @return
     */
    @PreAuthorize("@farmAction.has('localUser.resetpassword')")
    @PostMapping("/defaultpassword")
    public FarmResponseResult defaultpassword(@RequestBody List<String> ids) {
        for (String id : ids) {
            localUserServiceImpl.reSetPassword(id, farmParameter.getStringParameter("farm2.config.password.default"), true);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }


    /**
     * 重置用户密码（指定密码）
     *
     * @param data
     * @return
     */
    @PreAuthorize("@farmAction.has('localUser.resetpassword')")
    @PostMapping("/resetpassword")
    public FarmResponseResult resetPassword(@RequestBody ResetPasswordDto data) {
        FarmPasswordEncoder passwordEncoder = new FarmPasswordEncoder();
        LocalUser localUser = localUserServiceImpl.getLocalUserByLoginName(data.getLoginname());
        if (passwordEncoder.matches(data.getWebPassword(), passwordEncoder.getSaltByCode(data.getCode()), localUser.getPassword())) {
            for (String loginname : data.getUserkeys()) {
                localUserServiceImpl.resetPasswordByDbPassword(loginname, data.getNewSysPassword());
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
        } else {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, FarmPasswordEncoder.MATCHES_FALSEMSG, null);
        }
    }


    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('localUser.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            localUserServiceImpl.delLocalUserBylogic(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('localUser.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        LocalUser localUser = localUserServiceImpl.getLocalUserById(id);
        LocalUserDto user = FarmBeanUtils.copyProperties(localUser, new LocalUserDto());
        List<String> roles = roleServiceImpl.getUserRoleIds(user.getLoginname());
        user.setRole(roles);
        return new FarmResponseResult(FarmResponseCode.SUCESS, user);
    }
}
