package org.farm2.deploy.service;

import org.farm2.deploy.DeployParams;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 交互向导：脚本化输入验证参数收集（显式输入、默认值采纳、确认取消）。
 */
class DeployWizardTest {

    @TempDir
    Path tempDir;

    private Path prevPackage;
    private Path backend;
    private Path frontend;

    private void buildFixtureDirs() throws IOException {
        prevPackage = Files.createDirectories(tempDir.resolve("SPL.v0.21.0.Install"));
        backend = Files.createDirectories(tempDir.resolve("backend"));
        Files.createDirectories(backend.resolve("farm2-main"));
        Files.writeString(backend.resolve("farm2-main").resolve("pom.xml"), "<project/>");
        // 发布版本号唯一事实源：info.properties 的 farm2.conf.server.version
        Path resDir = Files.createDirectories(
                backend.resolve("farm2-main").resolve("src").resolve("main").resolve("resources"));
        Files.writeString(resDir.resolve("info.properties"), "farm2.conf.server.version=v1.0.0\n");
        frontend = Files.createDirectories(tempDir.resolve("frontend"));
        Files.writeString(frontend.resolve("package.json"), "{}");
    }

    private DeployParams runWizard(String script, Map<String, String> memory) {
        PromptService prompt = new PromptService(
                new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8)));
        // 推导路径显式置空，避免测试吃到真实工作区的 backend/src
        return new DeployWizard(prompt, memory, null, null).collect();
    }

    @Test
    void collectsExplicitInputsAndReadsVersionFromSource() throws IOException {
        buildFixtureDirs();
        String newPackage = tempDir.resolve("SPL.v1.0.0.Install").toString();
        String script = String.join("\n",
                prevPackage.toString(),   // ① 原部署包
                backend.toString(),       // ② 后端源码（版本号自动从 info.properties 读出）
                frontend.toString(),      // ③ 前端源码
                newPackage,               // ④ 新部署包目录
                "",                       // ⑤ 跳过测试（默认 是）
                "y");                     // 确认

        DeployParams params = runWizard(script, Map.of());
        assertEquals(prevPackage.toString(), params.getPrevPackagePath());
        assertEquals("1.0.0", params.getNewVersion(), "版本号应取自 info.properties 并归一化 v 前缀");
        assertEquals(newPackage, params.getNewPackagePath());
        assertEquals(backend.toString(), params.getBackendPath());
        assertEquals(frontend.toString(), params.getFrontendPath());
        assertTrue(params.isSkipTests());
    }

    @Test
    void emptyInputAcceptsMemoryDefaults() throws IOException {
        buildFixtureDirs();
        Map<String, String> memory = Map.of(
                "prevPackage", prevPackage.toString(),
                "backendPath", backend.toString(),
                "frontendPath", frontend.toString(),
                "skipTests", "false");
        // ①~③回车吃记忆默认；④新部署包默认是推导值（同级 SPL.v1.0.0.Install，版本号自动读取）回车采纳；
        // ⑤记忆为 false 回车=不跳过；确认 y
        String script = "\n\n\n\n\ny";
        DeployParams params = runWizard(script, memory);
        assertEquals(prevPackage.toString(), params.getPrevPackagePath());
        assertEquals("1.0.0", params.getNewVersion());
        assertEquals(tempDir.resolve("SPL.v1.0.0.Install").toString(), params.getNewPackagePath());
        assertEquals(backend.toString(), params.getBackendPath());
        assertEquals(frontend.toString(), params.getFrontendPath());
        // 记忆 skipTests=false 回车采纳
        assertFalse(params.isSkipTests());
    }

    @Test
    void cancelAtConfirmReturnsNull() throws IOException {
        buildFixtureDirs();
        String script = String.join("\n",
                prevPackage.toString(), backend.toString(), frontend.toString(),
                tempDir.resolve("newPkg").toString(), "", "n");
        assertNull(runWizard(script, Map.of()));
    }

    @Test
    void invalidInputReprompts() throws IOException {
        buildFixtureDirs();
        // 有 farm2-main/pom.xml 但缺 info.properties 的工程：版本号读不出 -> 重问后端路径
        Path backendNoInfo = Files.createDirectories(tempDir.resolve("backend-no-info"));
        Files.createDirectories(backendNoInfo.resolve("farm2-main"));
        Files.writeString(backendNoInfo.resolve("farm2-main").resolve("pom.xml"), "<project/>");
        String script = String.join("\n",
                prevPackage.toString(),
                tempDir.resolve("nope").toString(),  // ② 无 farm2-main/pom.xml -> 重问
                backendNoInfo.toString(),            // ② 版本号读不出 -> 重问
                backend.toString(),
                frontend.toString(),
                tempDir.resolve("newPkg").toString(),
                "", "y");
        DeployParams params = runWizard(script, Map.of());
        assertEquals("1.0.0", params.getNewVersion());
        assertEquals(backend.toString(), params.getBackendPath());
    }

    @Test
    void existingTargetDeletedAfterConfirm() throws IOException {
        buildFixtureDirs();
        Path existing = Files.createDirectories(tempDir.resolve("SPL.v1.0.0.Install"));
        Files.writeString(existing.resolve("leftover.txt"), "x");
        String script = String.join("\n",
                prevPackage.toString(), backend.toString(), frontend.toString(),
                existing.toString(),      // ④ 已存在
                "y",                      //    确认删除重建
                "", "y");
        DeployParams params = runWizard(script, Map.of());
        assertEquals(existing.toString(), params.getNewPackagePath());
        // 向导只负责删除，目录重建发生在打包第1步
        assertFalse(Files.exists(existing), "已存在目录应被删除（重建在打包第1步）");
    }
}
