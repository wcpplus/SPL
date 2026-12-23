package org.farm2.skc.enums;

/**
 * 标签分级类型（定义在标签类别 SkcTagCategory.taglevel 上，标签经多对多继承）
 * <p>
 * 一个标签可能归属多个已分级类别，取优先级最高者作为其显示分型：
 * 领域 &gt; 实体 &gt; 场景 &gt; 管理。数值越小优先级越高。
 */
public enum FarmTagLevelEnum {
    DOMAIN("领域", 1),
    ENTITY("实体", 2),
    SCENE("场景", 3),
    MANAGE("管理", 4);

    private final String title;
    /**
     * 优先级，数值越小优先级越高
     */
    private final int priority;

    FarmTagLevelEnum(String title, int priority) {
        this.title = title;
        this.priority = priority;
    }

    public String getTitle() {
        return title;
    }

    public int getPriority() {
        return priority;
    }

    /**
     * 安全解析：非法/空值返回 null
     */
    public static FarmTagLevelEnum parse(String name) {
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        try {
            return FarmTagLevelEnum.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
