package org.farm2.hr.constant;

import java.util.List;

/**
 * HR 内置字典启动自供给常量（{@link org.farm2.hr.runner.HrDictSeedRunner}）。
 *
 * <p>独立常量类而非放进 domain：SuperDao 反射会把实体静态字段当表列处理
 * （INSERT 报 Unknown column 的既有纪律）。
 *
 * <p>字典项 key 为跨层稳定标识：后端保存校验、前端业务判断（如 FIXED_TERM 两次固定期限警示）
 * 均直接引用，只允许新增、不得随意改 key。
 *
 * @author farm2-hr
 */
public final class HrDictSeedConstants {

    private HrDictSeedConstants() {
    }

    /** 字典实体类型（框架默认值逻辑已注释，TYPE 为 Mandatory，必须显式赋值） */
    public static final String DICT_ENTITY_TYPE = "1";

    /*--------------------------------- Runner 合成身份 ---------------------------------*/

    /** 启动期无线程登录人，Runner 自行合成的系统账号登录名（与 perf 扫描器同口径） */
    public static final String SYSTEM_LOGIN = "SYSTEM";
    /** 合成身份显示名 */
    public static final String SYSTEM_NAME = "系统";
    /** 合成身份类型 9=接口/系统触发（FarmUserContext.type） */
    public static final String SYSTEM_TYPE = "9";

    /*--------------------------------- 字典实体标识 ---------------------------------*/

    /** 合同类型字典 KEYID（合同台账 CTTYPE 取值域；前端 hrcontract.ts 同字符串） */
    public static final String DICT_CONTRACT_TYPE = "HR_CONTRACT_TYPE";
    /** 证件类型字典 KEYID（员工档案证件字段取值域） */
    public static final String DICT_ID_TYPE = "HR_ID_TYPE";

    /** 一个字典项种子：key=稳定标识，name=显示名，sort=字典内排序位 */
    public record DictItemSeed(String key, String name, int sort) {
    }

    /** 一本字典的种子：实体标识+实体名+全部内置项 */
    public record DictSeed(String entityKey, String entityName, List<DictItemSeed> items) {
    }

    /** 合同类型 4 项（key 与 v0.4.1 历史 SQL 种子保持一致） */
    private static final List<DictItemSeed> CONTRACT_ITEMS = List.of(
            new DictItemSeed("FIXED_TERM", "固定期限", 1),
            new DictItemSeed("OPEN_ENDED", "无固定期限", 2),
            new DictItemSeed("TASK_BASED", "完成一定任务", 3),
            new DictItemSeed("INTERN", "实习协议", 4));

    /** 证件类型 5 项（key 与 v0.4.1 历史 SQL 种子保持一致） */
    private static final List<DictItemSeed> ID_ITEMS = List.of(
            new DictItemSeed("ID_CARD", "居民身份证", 1),
            new DictItemSeed("PASSPORT", "护照", 2),
            new DictItemSeed("HK_MACAO_PASS", "港澳通行证", 3),
            new DictItemSeed("TAIWAN_PASS", "台湾通行证", 4),
            new DictItemSeed("OTHER", "其他", 5));

    /** Runner 遍历清单：两本内置字典 */
    public static final List<DictSeed> ALL_DICTS = List.of(
            new DictSeed(DICT_CONTRACT_TYPE, "合同类型", CONTRACT_ITEMS),
            new DictSeed(DICT_ID_TYPE, "证件类型", ID_ITEMS));
}
