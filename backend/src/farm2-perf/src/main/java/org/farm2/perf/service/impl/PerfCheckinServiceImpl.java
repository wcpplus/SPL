package org.farm2.perf.service.impl;

import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfCheckinDao;
import org.farm2.perf.domain.PerfCheckin;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.process.CheckinSaveDto;
import org.farm2.perf.service.PerfCheckinServiceInter;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * 过程沟通服务实现（F4，D-86/D-90）。
 *
 * <p>硬校收口 {@link PerfProcessGuard}（属主/双白名单门禁/匿名 view），本类只保留
 * check-in 专属的创建人条与字段校验。v1 只做总体进展：TARGETID 服务端恒置 NONE，
 * CYCLEID 由考核表反查，不信客户端传值。
 *
 * @author farm2-perf
 */
@Service
public class PerfCheckinServiceImpl implements PerfCheckinServiceInter {

    private final PerfCheckinDao checkinDao;
    private final PerfProcessGuard guard;

    public PerfCheckinServiceImpl(PerfCheckinDao checkinDao, PerfProcessGuard guard) {
        this.checkinDao = checkinDao;
        this.guard = guard;
    }

    /*--------------------------------- 读路径 ---------------------------------*/

    @Override
    public List<PerfCheckin> listMine(String sheetId, String loginname) {
        PerfSheet sheet = guard.requireActiveSheet(sheetId);
        guard.requireOwned(sheet, loginname);
        return checkinDao.listBySheet(sheet.getId());
    }

    @Override
    public List<PerfCheckin> listForView(String etaskId, String loginname) {
        PerfEtask etask = guard.requireViewEtask(etaskId, loginname);
        return checkinDao.listBySheet(etask.getSheetid());
    }

    @Override
    public List<PerfCheckin> listForAdmin(String sheetId) {
        //管理员端点：只校验表有效，禁止加属主条（L5，加了 028 人员抽屉就废了）
        PerfSheet sheet = guard.requireActiveSheet(sheetId);
        return checkinDao.listBySheet(sheet.getId());
    }

    /*--------------------------------- 写路径 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String create(CheckinSaveDto dto, String loginname) {
        if (dto == null) {
            throw new RuntimeException("请求体不能为空");
        }
        PerfSheet sheet = guard.requireActiveSheet(dto.getSheetId());
        guard.requireOwned(sheet, loginname);
        PerfCycle cycle = guard.requireWritableCycle(sheet);

        String content = normalizeContent(dto.getContent());
        String riskflag = normalizeRiskflag(dto.getRiskflag());
        validateProgress(dto.getProgress());
        //空白取登记当天，传值走严格日历+周期区间校验
        String checkdate = guard.normalizeDateInCycle(dto.getCheckdate(), cycle);

        PerfCheckin entity = new PerfCheckin();
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        FarmDbFields.initInsertBean(entity, currentUser);
        entity.setId(FarmUUID.getUUID32());
        entity.setCycleid(sheet.getCycleid());
        entity.setSheetid(sheet.getId());
        //D-90：v1 只做总体进展，目标级关联预留
        entity.setTargetid(PerfProcessConstants.NONE);
        entity.setCheckdate(checkdate);
        entity.setProgress(dto.getProgress());
        entity.setRiskflag(riskflag);
        entity.setContent(content);
        FarmEmojiUtils.emojiHandle(entity);
        checkinDao.insert(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(String id, CheckinSaveDto dto, String loginname) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("过程沟通 ID 不能为空");
        }
        if (dto == null) {
            throw new RuntimeException("请求体不能为空");
        }
        PerfCheckin existing = requireExisting(id);
        //创建人硬条：哪怕是本人 sheet 上别人造的数据也不许动（v1 不会出现，防御性）
        if (!loginname.equals(existing.getCuserkey())) {
            throw new RuntimeException("只能修改本人登记的过程沟通");
        }
        PerfSheet sheet = guard.requireActiveSheet(existing.getSheetid());
        guard.requireOwned(sheet, loginname);
        PerfCycle cycle = guard.requireWritableCycle(sheet);

        String content = normalizeContent(dto.getContent());
        String riskflag = normalizeRiskflag(dto.getRiskflag());
        validateProgress(dto.getProgress());
        //编辑同样允许修正业务日期（空白回落当天），限周期区间
        String checkdate = guard.normalizeDateInCycle(dto.getCheckdate(), cycle);

        //窄更新：只带 id+编辑列，SuperDao 通用 update 跳过 null 字段
        PerfCheckin patch = new PerfCheckin();
        patch.setId(existing.getId());
        FarmDbFields.initUpdateBean(patch, FarmUserContextLoader.getCurrentUser());
        patch.setContent(content);
        patch.setRiskflag(riskflag);
        patch.setCheckdate(checkdate);
        if (dto.getProgress() != null) {
            patch.setProgress(dto.getProgress());
        }
        FarmEmojiUtils.emojiHandle(patch);
        checkinDao.update(patch);
        //显式清空进度：通用 update 跳 null 列，必须走专用 SET NULL 语句
        if (dto.getProgress() == null) {
            checkinDao.clearProgress(existing.getId());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String id, String loginname) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("过程沟通 ID 不能为空");
        }
        PerfCheckin existing = requireExisting(id);
        if (!loginname.equals(existing.getCuserkey())) {
            throw new RuntimeException("只能删除本人登记的过程沟通");
        }
        PerfSheet sheet = guard.requireActiveSheet(existing.getSheetid());
        guard.requireOwned(sheet, loginname);
        guard.requireWritable(sheet);
        //物理删（A5：check-in 不进审计）
        checkinDao.deleteById(existing.getId());
    }

    /*--------------------------------- 私有校验件 ---------------------------------*/

    private PerfCheckin requireExisting(String id) {
        PerfCheckin existing = checkinDao.findById(id.trim());
        if (existing == null || !PerfProcessConstants.STATE_ACTIVE.equals(existing.getState())) {
            throw new RuntimeException("过程沟通记录不存在或已失效");
        }
        return existing;
    }

    private String normalizeContent(String content) {
        if (content == null || content.trim().isEmpty()) {
            throw new RuntimeException("沟通内容不能为空");
        }
        String trimmed = content.trim();
        if (trimmed.length() > PerfProcessConstants.CONTENT_MAX_LEN) {
            throw new RuntimeException("沟通内容不能超过 " + PerfProcessConstants.CONTENT_MAX_LEN + " 字");
        }
        return trimmed;
    }

    private String normalizeRiskflag(String riskflag) {
        if (riskflag == null || riskflag.isBlank()) {
            return PerfProcessConstants.RISK_NO;
        }
        if (!PerfProcessConstants.RISK_FLAGS.contains(riskflag.trim())) {
            throw new RuntimeException("风险标记非法：仅 0（无风险）/1（有风险）");
        }
        return riskflag.trim();
    }

    private void validateProgress(BigDecimal progress) {
        if (progress == null) {
            return;
        }
        if (progress.compareTo(PerfProcessConstants.PROGRESS_MIN) < 0
                || progress.compareTo(PerfProcessConstants.PROGRESS_MAX) > 0) {
            throw new RuntimeException("进度百分比须在 0~100 之间");
        }
    }
}
