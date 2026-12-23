package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSourceEnum;
import org.farm2.perf.constant.PerfDataSubjectEnum;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.dto.data.PerfManualValueDto;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.service.PerfDataReceiveServiceInter;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 池数据手工录入入口（测试造数通道）：把页面单行表单装配成标准推送命令，
 * 交 {@link PerfDataReceiveServiceInter} 接收中枢统一处理。
 *
 * <p>与 Excel 入口同范式但更薄：按注册行 ID 定位（页面下拉值，避免手填 regKey 出错），
 * 主体类型/坐标/快照全部以注册行为准；小数位、区间、选项、发生日窗口、uk 幂等等校验
 * 全部由接收中枢与逐行处理器继承，手工数据不另开口子。来源固定 {@link PerfDataSourceEnum#MANUAL}，
 * 每次提交独立批次号（MANUAL- 前缀），重复造数不撞批次幂等闸。
 *
 * @author farm2-perf
 */
@Service
public class PerfDataManualService {

    private final PerfDataRegisterDao registerDao;
    private final PerfDataReceiveServiceInter receiveService;

    public PerfDataManualService(PerfDataRegisterDao registerDao,
                                 PerfDataReceiveServiceInter receiveService) {
        this.registerDao = registerDao;
        this.receiveService = receiveService;
    }

    /**
     * 录入一条池数据。任何不成立情形抛中文 {@link IllegalArgumentException}，
     * 由全局异常处理转 code=0 回前端；成功返回接收结果（单行）。
     */
    public PerfReceiveResult insert(PerfManualValueDto dto, String loginname) {
        if (dto == null || isBlank(dto.getRegisterId())) {
            throw new IllegalArgumentException("请选择数据注册行");
        }
        if (isBlank(dto.getOccurDate())) {
            throw new IllegalArgumentException("业务发生日不能为空");
        }
        if (isBlank(dto.getValue())) {
            throw new IllegalArgumentException("值不能为空");
        }
        PerfDataRegister register = registerDao.findById(dto.getRegisterId().trim());
        if (register == null || PerfDataConstants.REG_STATE_DELETED.equals(register.getState())) {
            throw new IllegalArgumentException("未找到匹配的数据注册行");
        }
        if (PerfDataConstants.REG_STATE_DISABLED.equals(register.getState())) {
            throw new IllegalArgumentException("注册行已停用，不能手工录入");
        }

        PerfPushLine line = new PerfPushLine();
        line.setRegKey(register.getRegkey());
        //公司型强制 NONE；人/机构型主体键缺失视为数据不成立（与逐行处理器同口径，前置给中文报错）
        if (PerfDataSubjectEnum.COMPANY.getCode().equals(register.getSubjecttype())) {
            line.setSubjectKey(PerfDataConstants.COMPANY_SUBJECTKEY);
        } else {
            String subjectKey = dto.getSubjectKey() == null ? null : dto.getSubjectKey().trim();
            if (isBlank(subjectKey)) {
                throw new IllegalArgumentException("主体不能为空：人填登录名、机构填机构 ID");
            }
            line.setSubjectKey(subjectKey);
        }
        line.setOccurDate(dto.getOccurDate().trim());
        line.setValue(dto.getValue().trim());

        PerfPushCommand command = new PerfPushCommand();
        command.setSource(PerfDataSourceEnum.MANUAL.getCode());
        command.setBatchId(PerfDataConstants.BATCH_PREFIX_MANUAL + System.currentTimeMillis()
                + "-" + FarmUUID.getUUID32().substring(0, 8));
        command.setApiUser(loginname);
        command.setCanonicalBody(List.of(line));
        command.setLines(List.of(line));

        PerfReceiveResult result = receiveService.receive(command);
        if (!result.allSuccess()) {
            //单行批次：失败明细恰有一条，把行级中文文案透传给页面（如超窗口/越界/选项不存在）
            String message = result.getErrors().stream()
                    .map(PerfLineResult::getErrorMessage)
                    .findFirst()
                    .orElse("入池校验失败");
            throw new IllegalArgumentException(message);
        }
        return result;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
