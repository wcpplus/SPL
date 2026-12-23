package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 考核项目 DTO（入参）。
 * 白名单字段（flowdefine 更新白名单教训：新增可编辑字段在此+service 拷贝两处同步）：
 * name/categoryid/postscope/cycletype/cycleanchor/nograde/needconfirm/needmgrconfirm/confirmdays/
 * windowRemindDays/gradejson/publishdays/appealdays/interviewmode/interviewkey/note。
 * PROKEY 创建必填、编辑后端锁定忽略。
 * F5：WARNJSON 不裸暴露，经 windowRemindDays 整数入参（0~365；null=编辑保留现值，0=清空，1~365 装配 JSON）。
 *
 * @author farm2-perf
 */
@Data
public class PerfProjectDto {
    private String id;
    /** 创建必填且全局唯一（小写规则+保留词），编辑时后端锁定忽略 */
    @NotBlank
    @Size(max = 64)
    private String prokey;
    @NotBlank
    @Size(max = 256)
    private String name;
    /** 项目分类，空归一 NONE；非 NONE 必须存在 */
    @Size(max = 32)
    private String categoryid;
    /** 适用岗位 JSON 串 [{id,name}]，空串/空数组=全员（归一 NULL）；id 批量反查 HR_POSITION */
    private String postscope;
    /** 周期：0周 1月 2季 3半年 4年 5不定期 */
    @Size(max = 2)
    private String cycletype;
    /** 周期锚点：0周=1~7、1月=1~31、2季/3半年/4年=MM-dd；空=默认锚；5不定期忽略恒 NULL */
    @Size(max = 8)
    private String cycleanchor;
    /** 不定档：1/0 */
    @Size(max = 1)
    private String nograde;
    /** 目标确认：1/0 */
    @Size(max = 1)
    private String needconfirm;
    /** 需要上级复核（F1b）：1/0，空=默认 1；NEEDCONFIRM=0 时服务端强制回 1（二级开关仅总开关开启时有意义） */
    @Size(max = 1)
    private String needmgrconfirm;
    /** 目标确认期限（工作日，-365~365；负=周期开始前、0=起始日当天截止；空=不限期；NEEDCONFIRM=0 时强制 null） */
    private Integer confirmdays;
    /** 等次配置信封 JSON；NOGRADE=1 时服务端强制为空信封 */
    private String gradejson;
    /** F5 催办提前自然日数（0~365）：null=编辑时保留现值，0=清空不催，1~365=关窗前 N 天催办 */
    private Integer windowRemindDays;
    /** 公示工作日（0~365，空按 5） */
    private Integer publishdays;
    /** 申诉工作日（0~365，空按 5） */
    private Integer appealdays;
    /** 自动安排点评人：0不安排/1按直接上级/2统一指定人员 */
    @Size(max = 1)
    private String interviewmode;
    /** 仅模式2必传登录名，姓名由服务端反查 */
    @Size(max = 32)
    private String interviewkey;
    @Size(max = 512)
    private String note;
}
