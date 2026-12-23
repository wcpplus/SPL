package org.farm2.tools.db;

import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 排序号（SORTCODE）位次制重排工具——全系统统一入口。
 *
 * 统一语义（规范见 docs/2-开发指南/开发规范/SPL数据库设计规范.md、docs/2-开发指南/开发规范/SPL单表维护开发规范.md）：
 * SORTCODE = 作用域内从 1 开始的连续位次；把任意一条设置到目标位次 N，
 * 同作用域其余记录自动让位，整组从 1 连续重编号（历史断号/重号/null 一并自愈）。
 *
 * 作用域由调用方决定（树形按 PARENTID 同级、列表型按业务分组、无分组按全表），
 * 本工具只对传入的同组记录做重排，不感知取数口径。
 *
 * @author SPL
 */
public final class FarmSortUtils {

    private FarmSortUtils() {
    }

    /**
     * 把目标记录插入到目标位次（1 起），同组其余记录自动让位，全组从 1 连续重编号并逐条持久化。
     *
     * @param siblings       同作用域全部记录（须含目标；顺序不限，方法内按排序号升序，null 按最前兜底）
     * @param targetId       目标记录 ID（不在 siblings 中则抛错）
     * @param sort           目标位次（1=最前；越界自动夹紧到首/末）
     * @param idGetter       取记录 ID
     * @param sortcodeGetter 取排序号（允许返回 null）
     * @param sortcodeSetter 写排序号
     * @param updateAction   持久化单条记录（一般传 dao::update）
     * @param <T>            记录类型
     * @return 目标记录重排后的最终位次
     */
    public static <T> int doSort(List<T> siblings, String targetId, Integer sort,
                                 Function<T, String> idGetter,
                                 Function<T, Integer> sortcodeGetter,
                                 BiConsumer<T, Integer> sortcodeSetter,
                                 Consumer<T> updateAction) {
        if (targetId == null || targetId.isBlank() || sort == null) {
            throw new RuntimeException("排序参数不能为空");
        }
        if (siblings == null || siblings.isEmpty()) {
            //空组必然不含目标，与"目标不存在"同口径抛错（静默放行会让调用方拿到假成功）
            throw new RuntimeException("排序目标不存在: " + targetId);
        }
        //按排序号升序整理（null 视为最前，与存量 doSort 的 null→0 兜底一致）
        siblings.sort(Comparator.comparing(sortcodeGetter,
                Comparator.nullsFirst(Comparator.naturalOrder())));
        T target = null;
        for (T node : siblings) {
            if (targetId.equals(idGetter.apply(node))) {
                target = node;
                break;
            }
        }
        if (target == null) {
            throw new RuntimeException("排序目标不存在: " + targetId);
        }
        siblings.removeIf(node -> targetId.equals(idGetter.apply(node)));
        //目标位次（1 起）转 0 基索引并夹紧到有效范围
        int index = Math.min(Math.max(sort - 1, 0), siblings.size());
        siblings.add(index, target);
        int finalSort = 0;
        int sortCode = 1;
        for (T node : siblings) {
            if (targetId.equals(idGetter.apply(node))) {
                finalSort = sortCode;
            }
            //值未变的行跳过写库（全组重排时减半以上 UPDATE 量）
            if (!java.util.Objects.equals(sortcodeGetter.apply(node), sortCode)) {
                sortcodeSetter.accept(node, sortCode);
                updateAction.accept(node);
            }
            sortCode++;
        }
        return finalSort;
    }

    /**
     * 把目标记录排到组尾（新增/移入时追加末尾；同时自愈整组断号/重号）。
     * 参数与返回值同 {@link #doSort}。
     */
    public static <T> int doSortToEnd(List<T> siblings, String targetId,
                                      Function<T, String> idGetter,
                                      Function<T, Integer> sortcodeGetter,
                                      BiConsumer<T, Integer> sortcodeSetter,
                                      Consumer<T> updateAction) {
        return doSort(siblings, targetId, siblings == null ? 1 : siblings.size(),
                idGetter, sortcodeGetter, sortcodeSetter, updateAction);
    }

    /**
     * 整组按当前排序号顺序从 1 连续重编号（不移动任何记录；调出记录后收编断号用）。
     *
     * @param siblings       同作用域全部记录（顺序不限，方法内按排序号升序，null 按最前兜底）
     * @param sortcodeGetter 取排序号（允许返回 null）
     * @param sortcodeSetter 写排序号
     * @param updateAction   持久化单条记录（一般传 dao::update）
     * @param <T>            记录类型
     */
    public static <T> void renumber(List<T> siblings,
                                    Function<T, Integer> sortcodeGetter,
                                    BiConsumer<T, Integer> sortcodeSetter,
                                    Consumer<T> updateAction) {
        if (siblings == null || siblings.isEmpty()) {
            return;
        }
        siblings.sort(Comparator.comparing(sortcodeGetter,
                Comparator.nullsFirst(Comparator.naturalOrder())));
        int sortCode = 1;
        for (T node : siblings) {
            //值未变的行跳过写库
            if (!java.util.Objects.equals(sortcodeGetter.apply(node), sortCode)) {
                sortcodeSetter.accept(node, sortCode);
                updateAction.accept(node);
            }
            sortCode++;
        }
    }
}
