package org.farm2.aiflow.app.model;

import lombok.Data;
import org.farm2.aiflow.app.face.FaceType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class SkcAppType {
    private String id;
    private String title;

    public SkcAppType() {
        super();
    }

    public SkcAppType(String id, String title) {
        super();
        this.id = id;
        this.title = title;
    }

    /**
     * 转换为应用分类，并把每个分类的全部上级分类一并展开（按id去重）。
     * 用途：分块策略选举时支持"策略绑定父分类、知识挂在其子分类"也能命中。
     * 前提：入参 FaceType 必须已加载 allPath（getKnowTypes 时 loadPath=true），否则退化为仅自身。
     */
    public static List<SkcAppType> getSkcAppTypeWithPath(List<FaceType> types) {
        Map<String, SkcAppType> appTypes = new LinkedHashMap<>();
        if (types == null) {
            return new ArrayList<>();
        }
        for (FaceType type : types) {
            appTypes.putIfAbsent(type.getId(), new SkcAppType(type.getId(), type.getName()));
            if (type.getAllPath() != null) {
                for (FaceType parent : type.getAllPath()) {
                    appTypes.putIfAbsent(parent.getId(), new SkcAppType(parent.getId(), parent.getName()));
                }
            }
        }
        return new ArrayList<>(appTypes.values());
    }

    public static List<SkcAppType> getTestAppType(String typeid) {
        SkcAppType appType = new SkcAppType();
        appType.setId(typeid);
        appType.setTitle(typeid);
        return List.of(appType);
    }
}
