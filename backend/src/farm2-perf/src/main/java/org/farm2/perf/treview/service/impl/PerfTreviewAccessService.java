package org.farm2.perf.treview.service.impl;

import jakarta.annotation.Resource;
import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dao.PerfTreviewDao;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.stereotype.Service;

/**
 * 人才盘点行级访问边界：功能点码由 Controller 校验，这里统一限制“创建人或持 142 管理点码者”。
 * 非管理员的项目列表只显示本人创建且未作废的项目；按项目读取名单、矩阵、标签、留痕与写操作
 * 都必须先经过本服务，避免只靠前端隐藏入口。
 *
 * @author farm2-perf
 */
@Service
public class PerfTreviewAccessService {

    @Resource
    private PerfTreviewDao treviewDao;
    @Resource
    private ActionPermissionFace actionPermission;

    /** 项目分页的服务端强制数据范围，不能依赖前端查询条件自觉携带。 */
    public void restrictQuery(DataQuery query) {
        restrictQuery(query, currentLogin());
    }

    /** 显式登录名便于 Controller 已取身份的场景复用，也便于无 Web 上下文的单元测试。 */
    public void restrictQuery(DataQuery query, String login) {
        String normalizedLogin = requireLogin(login);
        if (actionPermission.has(PerfTreviewConstants.Perm.EDIT)) {
            return;
        }
        query.addRule(new DBRule("CUSERKEY", normalizedLogin, "="));
        query.addRule(new DBRule("TSTATE", PerfTreviewConstants.TSTATE_VOID, "!="));
    }

    public PerfTreview requireReadable(String treviewId) {
        return requireReadable(treviewId, currentLogin());
    }

    public PerfTreview requireReadable(String treviewId, String login) {
        String normalizedLogin = requireLogin(login);
        PerfTreview project = treviewDao.findById(treviewId);
        if (project == null || !"1".equals(project.getState())) {
            throw new RuntimeException("盘点项目不存在或已不可用");
        }
        boolean manager = actionPermission.has(PerfTreviewConstants.Perm.EDIT);
        if (!manager && !normalizedLogin.equals(project.getCuserkey())) {
            throw new RuntimeException("只能访问本人创建的盘点项目");
        }
        if (!manager && PerfTreviewConstants.TSTATE_VOID.equals(project.getTstate())) {
            throw new RuntimeException("作废项目仅盘点管理人员可见");
        }
        return project;
    }

    private String currentLogin() {
        return requireLogin(FarmUserContextLoader.getCurrentUserKey());
    }

    private String requireLogin(String login) {
        if (login == null || login.isBlank()) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        return login.trim();
    }
}
