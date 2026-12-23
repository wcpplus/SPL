package org.farm2.perf.service.impl;

import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.perf.constant.PerfKeyeventType;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfKeyeventDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfKeyevent;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.process.KeyeventSaveDto;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfKeyeventServiceInter;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 关键事件服务实现（F4，D-87/D-89，审查 L1 审计快照方向）。
 *
 * <p>登记/修改/删除三写路径：修改（KEYEVENT_EDIT）留 before+after 双快照，可追溯性强于删除重录；
 * EVENTTYPE 枚举+大写正则双校验保公式码一致；EVENTDATE 严格日历解析且必须落在周期区间；
 * EVENTKEY 服务端恒 NONE。登记审计 after=全字段快照，删除审计 before=全字段快照 after=null（物理删无 after）。
 *
 * @author farm2-perf
 */
@Service
public class PerfKeyeventServiceImpl implements PerfKeyeventServiceInter {

    private final PerfKeyeventDao keyeventDao;
    private final PerfProcessGuard guard;
    private final PerfAuditServiceInter auditService;

    public PerfKeyeventServiceImpl(PerfKeyeventDao keyeventDao, PerfProcessGuard guard,
                                   PerfAuditServiceInter auditService) {
        this.keyeventDao = keyeventDao;
        this.guard = guard;
        this.auditService = auditService;
    }

    /*--------------------------------- 读路径 ---------------------------------*/

    @Override
    public List<PerfKeyevent> listForView(String etaskId, String loginname) {
        PerfEtask etask = guard.requireViewEtask(etaskId, loginname);
        return keyeventDao.listBySheetId(etask.getSheetid());
    }

    @Override
    public List<PerfKeyevent> listForAdmin(String sheetId) {
        PerfSheet sheet = guard.requireActiveSheet(sheetId);
        return keyeventDao.listBySheetId(sheet.getId());
    }

    /*--------------------------------- 写路径 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String create(KeyeventSaveDto dto, String loginname) {
        if (dto == null) {
            throw new RuntimeException("请求体不能为空");
        }
        PerfSheet sheet = guard.requireActiveSheet(dto.getSheetId());
        //管理员通道：无属主条，点码 perfKeyevent.add 拦横向权限
        PerfCycle cycle = guard.requireWritableCycle(sheet);

        String eventtype = normalizeEventType(dto.getEventtype());
        String polarity = requirePolarity(dto.getPolarity());
        //事件发生日必填（空白不允许默认当天），先拦空白再走公共日期校验
        if (dto.getEventdate() == null || dto.getEventdate().isBlank()) {
            throw new RuntimeException("事件发生日不能为空（yyyyMMdd）");
        }
        String eventdate = guard.normalizeDateInCycle(dto.getEventdate(), cycle);
        int level = normalizeLevel(dto.getEventlevel());
        String content = normalizeContent(dto.getContent());

        PerfKeyevent entity = new PerfKeyevent();
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setId(FarmUUID.getUUID32());
        entity.setCycleid(sheet.getCycleid());
        entity.setSheetid(sheet.getId());
        entity.setEventdate(eventdate);
        entity.setPolarity(polarity);
        entity.setEventtype(eventtype);
        //v1 不接外部台账，恒 NONE
        entity.setEventkey(PerfProcessConstants.NONE);
        entity.setEventlevel(level);
        entity.setContent(content);
        FarmEmojiUtils.emojiHandle(entity);
        keyeventDao.insert(entity);

        auditService.append("SHEET", sheet.getId(), "KEYEVENT_ADD", null, snapshot(entity), null);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String id, String loginname) {
        PerfKeyevent existing = requireExisting(id);
        PerfSheet sheet = guard.requireActiveSheet(existing.getSheetid());
        //删除同样受写门禁保护：定格/强停后不允许删事件
        guard.requireWritableCycle(sheet);

        Map<String, Object> before = snapshot(existing);
        keyeventDao.deleteById(existing.getId());
        //审查 L1：物理删 after=null，删除前全字段快照留痕
        auditService.append("SHEET", sheet.getId(), "KEYEVENT_DELETE", before, null, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(String id, KeyeventSaveDto dto, String loginname) {
        if (dto == null) {
            throw new RuntimeException("请求体不能为空");
        }
        PerfKeyevent existing = requireExisting(id);
        PerfSheet sheet = guard.requireActiveSheet(existing.getSheetid());
        //修改受同一双白名单门禁保护：定格/强停后不允许改事件
        PerfCycle cycle = guard.requireWritableCycle(sheet);

        String eventtype = normalizeEventType(dto.getEventtype());
        String polarity = requirePolarity(dto.getPolarity());
        //事件发生日必填，先拦空白再走公共日期校验
        if (dto.getEventdate() == null || dto.getEventdate().isBlank()) {
            throw new RuntimeException("事件发生日不能为空（yyyyMMdd）");
        }
        String eventdate = guard.normalizeDateInCycle(dto.getEventdate(), cycle);
        int level = normalizeLevel(dto.getEventlevel());
        String content = normalizeContent(dto.getContent());

        Map<String, Object> before = snapshot(existing);

        //窄更新：只改业务字段，id/cycleid/sheetid/eventkey/创建人/创建时间不动
        PerfKeyevent patch = new PerfKeyevent();
        patch.setId(existing.getId());
        FarmDbFields.initUpdateBean(patch, FarmUserContextLoader.getCurrentUser());
        patch.setEventdate(eventdate);
        patch.setPolarity(polarity);
        patch.setEventtype(eventtype);
        patch.setEventlevel(level);
        patch.setContent(content);
        FarmEmojiUtils.emojiHandle(patch);
        keyeventDao.update(patch);

        //审计双快照：修改前/修改后全字段，可追溯性强于删除重录
        PerfKeyevent after = keyeventDao.findById(existing.getId());
        auditService.append("SHEET", sheet.getId(), "KEYEVENT_EDIT", before, snapshot(after), null);
    }

    private PerfKeyevent requireExisting(String id) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("关键事件 ID 不能为空");
        }
        PerfKeyevent existing = keyeventDao.findById(id.trim());
        if (existing == null || !PerfProcessConstants.STATE_ACTIVE.equals(existing.getState())) {
            throw new RuntimeException("关键事件不存在或已失效");
        }
        return existing;
    }

    /*--------------------------------- 字段校验 ---------------------------------*/

    /** 空白归一 NONE（普通功过）；非空必须命中枚举且符合大写正则 */
    private String normalizeEventType(String eventtype) {
        if (eventtype == null || eventtype.isBlank()) {
            return PerfKeyeventType.NONE.getCode();
        }
        String code = eventtype.trim();
        if (!PerfKeyeventType.isValidCode(code)) {
            throw new RuntimeException("事件类型非法：仅允许系统内置的五种事件类型");
        }
        return code;
    }

    /** 极性必填（NONE 也手选，A6 口径），仅 1/2 */
    private String requirePolarity(String polarity) {
        if (polarity == null || !PerfProcessConstants.POLARITIES.contains(polarity.trim())) {
            throw new RuntimeException("事件极性非法：1 正向（功）/2 负向（过）必选其一");
        }
        return polarity.trim();
    }

    private int normalizeLevel(Integer level) {
        if (level == null) {
            return PerfProcessConstants.EVENT_LEVEL_DEFAULT;
        }
        if (level < PerfProcessConstants.EVENT_LEVEL_MIN || level > PerfProcessConstants.EVENT_LEVEL_MAX) {
            throw new RuntimeException("事件等级须在 " + PerfProcessConstants.EVENT_LEVEL_MIN
                    + "~" + PerfProcessConstants.EVENT_LEVEL_MAX + " 之间");
        }
        return level;
    }

    private String normalizeContent(String content) {
        if (content == null || content.trim().isEmpty()) {
            throw new RuntimeException("事件内容不能为空");
        }
        String trimmed = content.trim();
        if (trimmed.length() > PerfProcessConstants.CONTENT_MAX_LEN) {
            throw new RuntimeException("事件内容不能超过 " + PerfProcessConstants.CONTENT_MAX_LEN + " 字");
        }
        return trimmed;
    }

    /** 审计快照：实体全字段小驼峰 Map（JSON 落 perf_audit.BEFOREVAL/AFTERVAL） */
    private Map<String, Object> snapshot(PerfKeyevent e) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", e.getId());
        map.put("cycleid", e.getCycleid());
        map.put("sheetid", e.getSheetid());
        map.put("eventdate", e.getEventdate());
        map.put("polarity", e.getPolarity());
        map.put("eventtype", e.getEventtype());
        map.put("eventkey", e.getEventkey());
        map.put("eventlevel", e.getEventlevel());
        map.put("content", e.getContent());
        map.put("cuserkey", e.getCuserkey());
        map.put("ctime", e.getCtime());
        return map;
    }
}
