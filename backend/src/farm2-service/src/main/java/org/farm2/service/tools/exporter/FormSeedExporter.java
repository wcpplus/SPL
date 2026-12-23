package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.model.SeedRef;
import org.farm2.service.tools.model.SeedVersionPurge;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 动态表单导出：定义 + 当前发布版本（配套旧版置历史）+ 分组 + 字段 + 分类祖先链。
 * 字段字典绑定（form_field.DICID=dicentity.KEYID）声明级联。
 * 同时供流程导出器复用（内联表单/共享表单按 formDefineId 收集）。
 */
@Component
public class FormSeedExporter implements SeedExporter {

    private static final String DEFINE = "form_define";
    private static final String VERSION = "form_version";
    private static final String GROUP = "form_group";
    private static final String FIELD = "form_field";
    private static final String CATEGORY = "form_category";

    private final SeedTableReader reader;

    public FormSeedExporter(SeedTableReader reader) {
        this.reader = reader;
    }

    @Override
    public String getKey() {
        return "form";
    }

    @Override
    public String getTitle() {
        return "动态表单";
    }

    @Override
    public int getOrder() {
        return 60;
    }

    @Override
    public List<SeedOption> options() {
        // 独立表单（FLOW_ 前缀为流程内联表单，随流程导出，不重复列出）
        return reader.all(DEFINE).stream()
                .filter(row -> !"9".equals(String.valueOf(row.get("STATE"))))
                .filter(row -> !String.valueOf(row.get("FORMKEY")).startsWith("FLOW_"))
                .map(row -> new SeedOption(String.valueOf(row.get("ID")),
                        String.valueOf(row.get("NAME")), String.valueOf(row.get("FORMKEY"))))
                .toList();
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        return collectByDefineIds(selectedIds);
    }

    /** 按表单定义 ID 集收集（流程导出器复用入口） */
    public SeedCollectResult collectByDefineIds(Set<String> defineIds) {
        SeedCollectResult result = new SeedCollectResult();
        for (String defineId : defineIds) {
            Map<String, Object> define = reader.byId(DEFINE, defineId);
            if (define == null || "9".equals(String.valueOf(define.get("STATE")))) {
                continue;
            }
            result.addRow(DEFINE, define);
            // 分类祖先链
            Object categoryId = define.get("CATEGORYID");
            if (categoryId != null && !"NONE".equals(String.valueOf(categoryId))) {
                result.addRows(CATEGORY, reader.ancestors(CATEGORY, String.valueOf(categoryId)));
            }
            // 只导当前发布版本（STATE='1'），配套旧版置历史（拍板②）
            for (Map<String, Object> version : reader.whereEq(VERSION, "DEFINEID", defineId)) {
                if (!"1".equals(String.valueOf(version.get("STATE")))) {
                    continue;
                }
                result.addRow(VERSION, version);
                result.getPurges().add(new SeedVersionPurge(VERSION, "DEFINEID", defineId,
                        String.valueOf(version.get("ID"))));
                Object versionId = version.get("ID");
                result.addRows(GROUP, reader.whereEq(GROUP, "VERSIONID", versionId));
                for (Map<String, Object> field : reader.whereEq(FIELD, "VERSIONID", versionId)) {
                    result.addRow(FIELD, field);
                    Object dicId = field.get("DICID");
                    // 空串行大量存在（483 行实测），null/空串/NONE 都不算绑定
                    if (dicId != null && !String.valueOf(dicId).isBlank()
                            && !"NONE".equals(String.valueOf(dicId))) {
                        result.getRefs().add(new SeedRef("DICT_ENTITY", String.valueOf(dicId),
                                "表单「" + define.get("NAME") + "」字段「" + field.get("NAME") + "」绑定字典"));
                    }
                }
            }
        }
        return result;
    }
}
