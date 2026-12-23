package org.farm2.perf.utils;

/**
 * 方案包阻断错误机器码（对外稳定契约）。
 * <p>
 * 背景：方案包校验链（读包闸/结构自洽/指纹/撞库）原先只产出中文自由文本，AI 自动修包
 * 只能靠句子关键词匹配，文案微调即可能失灵。机器码让调用方按稳定标识查修法，中文文案
 * 继续保留给人看、并承担"具体是哪个业务键出问题"的定位职责。
 * <p>
 * 粒度纪律：按"同类修法"粗粒度归并（与 AI 说明书第 9 节对照表行对齐），具体出错对象
 * （哪个 grpkey/indkey/unitkey）由配套中文消息携带，不为每个报错点单独立码。
 * <p>
 * 稳定性纪律：枚举 {@link #name()} 即对外码字符串（响应 data.errorCodes[] 元素），
 * 一经发布只许新增、不许改名/删码/改语义；中文描述仅用于代码内说明，不进响应。
 *
 * @author farm2-perf
 */
public enum PerfPackageErrorCode {

    /*--------------------------------- 读包闸（parseRoot） ---------------------------------*/

    /** 上传字节为空（0 字节） */
    PKG_FILE_EMPTY,
    /** 字节流不是合法 JSON（语法错误/截断） */
    PKG_JSON_MALFORMED,
    /** JSON 根节点为 null 或结构校验入参为空 */
    PKG_ROOT_EMPTY,
    /** 缺 manifest 段或其中无数字 formatVersion */
    PKG_MANIFEST_MISSING,
    /** formatVersion 高于当前系统支持版本 */
    PKG_VERSION_UNSUPPORTED,
    /** 主体段出现未翻译的 32 位库内 ID（纯模板零泄漏闸） */
    PKG_RAW_ID_LEAK,

    /*--------------------------------- 完整性指纹 ---------------------------------*/

    /** SHA-256 指纹不一致（无段数量差异） */
    PKG_INTEGRITY_FINGERPRINT,
    /** 指纹不一致且伴随顶层段数量差异 */
    PKG_INTEGRITY_COUNT,

    /*--------------------------------- 项目标识冲突 ---------------------------------*/

    /** manifest.sourceProkey 在目标库已存在 */
    PKG_PROKEY_CONFLICT,

    /*--------------------------------- 结构自洽：项目级 ---------------------------------*/

    /** 缺少 project 段 */
    PKG_PROJECT_MISSING,
    /** cycletype 不在周期白名单（0周/1月/2季/3半年/4年/5不定期） */
    PKG_CYCLETYPE_INVALID,
    /** grouptype 不在组类型白名单（1聚合/2环评/3引用/4共评） */
    PKG_GROUPTYPE_INVALID,

    /*--------------------------------- 结构自洽：key 形态与唯一性 ---------------------------------*/

    /** 必填业务键为空（grpkey/unitkey/indkey/valuekey/360 组名等，具体键看消息） */
    PKG_KEY_BLANK,
    /** key 不符正则或撞保留词（具体是哪种 key 看消息） */
    PKG_KEY_FORMAT_INVALID,
    /** grpkey 包内重复 */
    PKG_GRPKEY_DUPLICATE,
    /** indkey 包内重复 */
    PKG_INDKEY_DUPLICATE,
    /** unitkey 项目内重复 */
    PKG_UNITKEY_DUPLICATE,
    /** valuekey 同一指标内重复 */
    PKG_VALUEKEY_DUPLICATE,
    /** 360 评价人组名项目内重复 */
    PKG_RATER_NAME_DUPLICATE,
    /** 挂接按 grpkey+indkey 复合定位重复 */
    PKG_GITEM_DUPLICATE,

    /*--------------------------------- 结构自洽：引用闭合 ---------------------------------*/

    /** 引用了包内不存在的 grpkey（父组/挂接所属组/单元所属组/加减分作用域/测试数据组行） */
    PKG_GRPKEY_DANGLING,
    /** 分组父链断裂或成环，无法递回到根 NONE */
    PKG_GROUP_UNREACHABLE,
    /** 引用了包内未定义的 indkey（挂接指标/单元可评或展示指标键） */
    PKG_INDKEY_DANGLING,
    /** 单元 evaltype 不在 v1 支持的 1/2/6 型 */
    PKG_EVALTYPE_UNSUPPORTED,
    /** 6 型单元引用的 360 评价人组名在包内不存在 */
    PKG_RATER_GROUP_DANGLING,

    /*--------------------------------- 结构自洽：指标与值槽 ---------------------------------*/

    /** 指标缺少 values 值槽或值槽为空 */
    PKG_INDICATOR_NO_VALUES,
    /** 值槽 valuetype 不在白名单 */
    PKG_VALUETYPE_INVALID,
    /** 非选项型值槽（valuetype≠11）携带了 options */
    PKG_OPTIONS_NOT_ALLOWED,
    /** 选项型值槽缺 options/options 非 JSON 数组/空数组 */
    PKG_OPTIONS_MISSING,
    /** 选项元素不是对象或缺 label/value/score 三键 */
    PKG_OPTION_SHAPE_INVALID,
    /** 选项存值不符 opt_+8 位形态或档内重复 */
    PKG_OPTION_VALUE_INVALID,

    /*--------------------------------- 结构自洽：公式语言 ---------------------------------*/

    /**
     * 公式静态校验失败（语法/未注册函数/变量坐标/作用域/循环依赖/公式与聚合方式不配对等，
     * 粗粒度归并，具体宿主与原因看中文消息；与设计器保存闸、项目体检共用 PerfFormulaUtils 同一规则源）
     */
    PKG_FORMULA_INVALID
}
