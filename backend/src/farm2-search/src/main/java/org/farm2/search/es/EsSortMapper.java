package org.farm2.search.es;

import co.elastic.clients.elasticsearch._types.SortOptions;
import co.elastic.clients.elasticsearch._types.SortOrder;
import org.farm2.search.api.request.SortField;

import java.util.ArrayList;
import java.util.List;

/**
 * 抽象层排序 → ES sort 选项。
 *
 * <p>对齐 {@code LuceneSearchEngine.buildSort}：
 * <ul>
 *   <li>{@link SortField.Type#SCORE} → {@code _score}（field 忽略）；</li>
 *   <li>{@link SortField.Type#STRING} → 对 keyword 子字段排序。业务里 etime 等字符串排序字段是 KEYWORD，
 *       直接按原字段名排序；若字段是 text 且 mapping 带 {@code .keyword} 子字段，调用方应传子字段名。</li>
 *   <li>INT/LONG/DOUBLE → 数值字段排序。</li>
 * </ul>
 *
 * <p>当前业务调用方（WebSearchService / FarmChunkIndexImpl）均按相关度排序，未使用显式 sort；
 * 本映射仅为接口完整性保留。
 */
final class EsSortMapper {

    private EsSortMapper() {
    }

    static List<SortOptions> map(List<SortField> sorts) {
        if (sorts == null || sorts.isEmpty()) {
            return List.of();
        }
        List<SortOptions> out = new ArrayList<>(sorts.size());
        for (SortField sf : sorts) {
            SortOrder order = sf.desc() ? SortOrder.Desc : SortOrder.Asc;
            if (sf.type() == SortField.Type.SCORE) {
                out.add(SortOptions.of(s -> s.score(sc -> sc.order(order))));
            } else {
                String field = sf.field();
                out.add(SortOptions.of(s -> s.field(f -> f.field(field).order(order))));
            }
        }
        return out;
    }
}
