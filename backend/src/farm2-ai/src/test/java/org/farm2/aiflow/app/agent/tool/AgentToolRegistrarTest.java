package org.farm2.aiflow.app.agent.tool;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonArraySchema;
import dev.langchain4j.model.chat.request.json.JsonEnumSchema;
import dev.langchain4j.model.chat.request.json.JsonIntegerSchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchemaElement;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link AgentToolRegistrar} + {@link AgentToolSchemaConverter} 单测：
 * 跨模块收集、启动期校验 fail-fast、Schema 白名单四形态转换与拒绝项。
 */
class AgentToolRegistrarTest {

    /** 测试用工具：固定 name/description/schema，execute 不真跑 */
    private static AiAgentTool fakeTool(String name, String description, String schema) {
        return new AiAgentTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return description;
            }

            @Override
            public String parametersJsonSchema() {
                return schema;
            }

            @Override
            public String execute(String argsJson, AiAgentToolContext ctx) {
                return "ok";
            }
        };
    }

    private static AiAgentToolProvider providerOf(AiAgentTool... tools) {
        return () -> List.of(tools);
    }

    // ============================== 收集与校验 ==============================

    @Test
    void 跨Provider收集全部工具() {
        AgentToolRegistrar registrar = new AgentToolRegistrar(List.of(
                providerOf(fakeTool("tool_a", "工具A", null)),
                providerOf(fakeTool("tool_b", "工具B", "{}"), fakeTool("tool_c", "工具C", ""))
        ));
        assertEquals(3, registrar.getToolSpecifications().size());
        assertNotNull(registrar.getTool("tool_a"));
        assertNotNull(registrar.getTool("tool_c"));
    }

    @Test
    void 无Provider时空清单不报错() {
        AgentToolRegistrar registrar = new AgentToolRegistrar(List.of());
        assertTrue(registrar.getToolSpecifications().isEmpty());
    }

    @Test
    void 重名启动即失败() {
        assertThrows(IllegalStateException.class, () -> new AgentToolRegistrar(List.of(
                providerOf(fakeTool("dup_name", "A", null)),
                providerOf(fakeTool("dup_name", "B", null))
        )));
    }

    @Test
    void 非法工具名启动即失败() {
        assertThrows(IllegalStateException.class,
                () -> new AgentToolRegistrar(List.of(providerOf(fakeTool("含中文", "A", null)))));
        assertThrows(IllegalStateException.class,
                () -> new AgentToolRegistrar(List.of(providerOf(fakeTool("has space", "A", null)))));
        assertThrows(IllegalStateException.class,
                () -> new AgentToolRegistrar(List.of(providerOf(fakeTool("x".repeat(65), "A", null)))));
        assertThrows(IllegalStateException.class,
                () -> new AgentToolRegistrar(List.of(providerOf(fakeTool("  ", "A", null)))));
    }

    @Test
    void 空描述启动即失败() {
        assertThrows(IllegalStateException.class,
                () -> new AgentToolRegistrar(List.of(providerOf(fakeTool("ok_name", " ", null)))));
    }

    @Test
    void schema非法时启动即失败且带工具名() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new AgentToolRegistrar(List.of(providerOf(fakeTool("bad_schema", "A", "{not json")))));
        assertTrue(e.getMessage().contains("bad_schema"));
    }

    // ============================== Schema 转换四形态 ==============================

    @Test
    void 嵌套object与required转换() {
        String schema = """
                {"type":"object","description":"根","properties":{
                  "person":{"type":"object","description":"人","properties":{
                     "name":{"type":"string","description":"姓名"},
                     "age":{"type":"integer"}},"required":["name"]}
                },"required":["person"]}
                """;
        JsonObjectSchema root = AgentToolSchemaConverter.convert(schema);
        assertEquals(List.of("person"), root.required());
        JsonSchemaElement person = root.properties().get("person");
        JsonObjectSchema personObj = assertInstanceOf(JsonObjectSchema.class, person);
        assertInstanceOf(JsonStringSchema.class, personObj.properties().get("name"));
        assertInstanceOf(JsonIntegerSchema.class, personObj.properties().get("age"));
        assertEquals(List.of("name"), personObj.required());
    }

    @Test
    void 字符串枚举转换() {
        String schema = """
                {"type":"object","properties":{
                  "scope":{"type":"string","enum":["all","self"],"description":"范围"}
                }}
                """;
        JsonObjectSchema root = AgentToolSchemaConverter.convert(schema);
        JsonEnumSchema scope = assertInstanceOf(JsonEnumSchema.class, root.properties().get("scope"));
        assertEquals(List.of("all", "self"), scope.enumValues());
    }

    @Test
    void 数组转换() {
        String schema = """
                {"type":"object","properties":{
                  "tags":{"type":"array","description":"标签集","items":{"type":"string"}}
                }}
                """;
        JsonObjectSchema root = AgentToolSchemaConverter.convert(schema);
        JsonArraySchema tags = assertInstanceOf(JsonArraySchema.class, root.properties().get("tags"));
        assertInstanceOf(JsonStringSchema.class, tags.items());
    }

    @Test
    void 空schema视为无参工具() {
        assertTrue(AgentToolSchemaConverter.convert(null).properties().isEmpty());
        assertTrue(AgentToolSchemaConverter.convert("").properties().isEmpty());
        assertTrue(AgentToolSchemaConverter.convert("  ").properties().isEmpty());
    }

    // ============================== Schema 拒绝项 ==============================

    @Test
    void 白名单外键一律拒绝() {
        assertThrows(IllegalArgumentException.class,
                () -> AgentToolSchemaConverter.convert("{\"$ref\":\"#/definitions/x\"}"));
        assertThrows(IllegalArgumentException.class,
                () -> AgentToolSchemaConverter.convert(
                        "{\"type\":\"object\",\"properties\":{\"a\":{\"anyOf\":[{\"type\":\"string\"}]}}}"));
        assertThrows(IllegalArgumentException.class,
                () -> AgentToolSchemaConverter.convert(
                        "{\"type\":\"object\",\"additionalProperties\":true}"));
    }

    @Test
    void enum仅支持字符串值() {
        assertThrows(IllegalArgumentException.class,
                () -> AgentToolSchemaConverter.convert(
                        "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"string\",\"enum\":[1,2]}}}"));
    }

    @Test
    void enum仅支持string类型() {
        // integer 上写 enum 会被静默丢弃，注册期显式拒绝
        assertThrows(IllegalArgumentException.class,
                () -> AgentToolSchemaConverter.convert(
                        "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\",\"enum\":[\"1\",\"2\"]}}}"));
    }

    @Test
    void required必须落在properties内() {
        assertThrows(IllegalArgumentException.class,
                () -> AgentToolSchemaConverter.convert(
                        "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"string\"}},\"required\":[\"b\"]}"));
        assertThrows(IllegalArgumentException.class,
                () -> AgentToolSchemaConverter.convert(
                        "{\"type\":\"object\",\"required\":[\"a\"]}"));
    }

    @Test
    void array缺items拒绝() {
        assertThrows(IllegalArgumentException.class,
                () -> AgentToolSchemaConverter.convert(
                        "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"array\"}}}"));
    }

    @Test
    void 根必须object() {
        assertThrows(IllegalArgumentException.class,
                () -> AgentToolSchemaConverter.convert("{\"type\":\"string\"}"));
    }

    @Test
    void Registrar产出的ToolSpecification可用() {
        AgentToolRegistrar registrar = new AgentToolRegistrar(List.of(
                providerOf(fakeTool("know_rag_search", "检索知识库",
                        "{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\"}},\"required\":[\"query\"]}"))));
        ToolSpecification spec = registrar.getToolSpecifications().get(0);
        assertEquals("know_rag_search", spec.name());
        assertEquals("检索知识库", spec.description());
        assertTrue(spec.parameters().properties().containsKey("query"));
        assertEquals(List.of("query"), spec.parameters().required());
    }

    @Test
    void 属性表只读保护() {
        AgentToolRegistrar registrar = new AgentToolRegistrar(List.of(
                providerOf(fakeTool("tool_a", "A", null))));
        Map<String, AiAgentTool> map = registrar.getToolsByName();
        assertThrows(UnsupportedOperationException.class,
                () -> map.put("x", fakeTool("x", "y", null)));
    }
}
