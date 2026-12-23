package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.model.SeedRef;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 智能应用导出：应用定义（aiflow_app）+ 组件配置（aiflow_app_component）。
 * 环境引用（模型客户端/知识绑定等）只警示不导出——密钥与环境数据绝不进种子。
 */
@Component
public class AiAppSeedExporter implements SeedExporter {

    private static final String APP = "aiflow_app";
    private static final String COMPONENT = "aiflow_app_component";

    /** 组件 PARAS 中的模型客户端引用（"llmClientId":"xxx"） */
    private static final Pattern LLM_CLIENT = Pattern.compile("\"llmClientId\"\\s*:\\s*\"([^\"]+)\"");

    private final SeedTableReader reader;

    public AiAppSeedExporter(SeedTableReader reader) {
        this.reader = reader;
    }

    @Override
    public String getKey() {
        return "aiapp";
    }

    @Override
    public String getTitle() {
        return "智能应用";
    }

    @Override
    public int getOrder() {
        return 90;
    }

    @Override
    public List<SeedOption> options() {
        return reader.all(APP).stream()
                .filter(row -> !"9".equals(String.valueOf(row.get("STATE"))))
                .map(row -> new SeedOption(String.valueOf(row.get("ID")),
                        String.valueOf(row.get("NAME")), String.valueOf(row.get("KEYID"))))
                .toList();
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        SeedCollectResult result = new SeedCollectResult();
        for (Map<String, Object> app : reader.byIds(APP, selectedIds)) {
            result.addRow(APP, app);
            String appName = String.valueOf(app.get("NAME"));
            for (Map<String, Object> component : reader.whereEq(COMPONENT, "APPID", app.get("ID"))) {
                result.addRow(COMPONENT, component);
                Object paras = component.get("PARAS");
                if (paras != null) {
                    Matcher matcher = LLM_CLIENT.matcher(String.valueOf(paras));
                    while (matcher.find()) {
                        result.getRefs().add(new SeedRef("AI_CLIENT", matcher.group(1),
                                "智能应用「" + appName + "」组件「" + component.get("NAME") + "」模型客户端"));
                    }
                }
            }
        }
        return result;
    }
}
