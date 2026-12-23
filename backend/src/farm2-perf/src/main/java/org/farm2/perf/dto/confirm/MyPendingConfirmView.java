package org.farm2.perf.dto.confirm;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 门户 E1：当前登录人的待目标确认聚合（P6-4 绩效工作台第一刀）。
 *
 * <p>两态计数与明细行严格同谓词（SSTATE=1、周期非归档），保证卡片数字与可点条目可对账；
 * 行是 DataResult 风格的大写列 Map，同一张表在自管特例下可同时命中本人/上级两身份，
 * 由服务层按 SELFFLAG/MGRFLAG 拆行，前端不再推断身份。
 *
 * @author farm2-perf
 */
@Data
public class MyPendingConfirmView {

    /** 本人待签数（OBJKEY=我且 SELFCONFIRM=0） */
    private int selfPending;

    /** 上级待复核数（MGRKEY=我且 MGRCONFIRM=0） */
    private int mgrPending;

    /** 待办明细（含 SELFFLAG/MGRFLAG 身份标志，已按周期创建时间倒序） */
    private List<Map<String, Object>> rows;
}
