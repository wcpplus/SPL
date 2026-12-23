package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.model.SeedRef;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 消息规则导出：规则（user_emsg_event）+ 接收人（user_emsg_user）。
 * 接收人引用：SPECIFIED_ROLE（角色 KEYID）级联；SPECIFIED_POSITION/SPECIFIED_USER 警示。
 */
@Component
public class EmsgSeedExporter implements SeedExporter {

    private static final String EVENT = "user_emsg_event";
    private static final String USER = "user_emsg_user";

    private final SeedTableReader reader;

    public EmsgSeedExporter(SeedTableReader reader) {
        this.reader = reader;
    }

    @Override
    public String getKey() {
        return "emsg";
    }

    @Override
    public String getTitle() {
        return "消息规则";
    }

    @Override
    public int getOrder() {
        return 80;
    }

    @Override
    public List<SeedOption> options() {
        return reader.all(EVENT).stream()
                .map(row -> new SeedOption(String.valueOf(row.get("ID")),
                        String.valueOf(row.get("NAME")),
                        row.get("OBJECTTYPE") + "." + row.get("ACTIONTYPE")))
                .toList();
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        SeedCollectResult result = new SeedCollectResult();
        for (Map<String, Object> event : reader.byIds(EVENT, selectedIds)) {
            result.addRow(EVENT, event);
            String ruleName = String.valueOf(event.get("NAME"));
            for (Map<String, Object> receiver : reader.whereEq(USER, "EMSGEVENTID", event.get("ID"))) {
                result.addRow(USER, receiver);
                String type = String.valueOf(receiver.get("RECEIVERTYPE"));
                Object key = receiver.get("RECEIVERKEY");
                if (key == null) {
                    continue;
                }
                switch (type) {
                    case "SPECIFIED_ROLE" -> result.getRefs().add(new SeedRef("ROLE_KEY",
                            String.valueOf(key), "消息规则「" + ruleName + "」指定角色"));
                    case "SPECIFIED_POSITION" -> result.getRefs().add(new SeedRef("POSITION",
                            String.valueOf(key), "消息规则「" + ruleName + "」指定岗位"));
                    case "SPECIFIED_USER" -> result.getRefs().add(new SeedRef("USER_LOGIN",
                            String.valueOf(key), "消息规则「" + ruleName + "」指定用户"));
                    default -> {
                        // 事件触发者/对象作者/两类领导：运行时解析，无引用
                    }
                }
            }
        }
        return result;
    }
}
