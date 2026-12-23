package org.farm2.deploy.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 升级 SQL 文件名匹配规则（v旧-v新.sql，后一个版本号=目标版本）。
 */
class UpgradeSqlMatchTest {

    @Test
    void matchesSecondVersion() {
        assertTrue(PackageFilesService.isMatchingUpgradeSqlFile("v0.21.0-v1.0.0.sql", "1.0.0"));
        // 目标版本自身带 v 前缀也能匹配（normalize 双侧）
        assertTrue(PackageFilesService.isMatchingUpgradeSqlFile("v0.21.0-v1.0.0.sql", "v1.0.0"));
        // 无前缀命名同样认可
        assertTrue(PackageFilesService.isMatchingUpgradeSqlFile("0.21.0-1.0.0.sql", "1.0.0"));
    }

    @Test
    void rejectsNonMatching() {
        // 后一个版本号不等于目标
        assertFalse(PackageFilesService.isMatchingUpgradeSqlFile("v1.0.0-v1.0.1.sql", "1.0.0"));
        // 只认后一个版本号：目标是前段版本也不算命中（方向反了）
        assertFalse(PackageFilesService.isMatchingUpgradeSqlFile("v1.0.0-v1.0.1.sql", "0.9.9"));
        // 单版本号文件名（如遗留 v0.0.1.sql）不参与匹配
        assertFalse(PackageFilesService.isMatchingUpgradeSqlFile("v0.0.1.sql", "0.0.1"));
        // 非 sql 文件
        assertFalse(PackageFilesService.isMatchingUpgradeSqlFile("v0.21.0-v1.0.0.txt", "1.0.0"));
        assertFalse(PackageFilesService.isMatchingUpgradeSqlFile(null, "1.0.0"));
        // 开发期 migration 命名（vX_to_vY_描述.sql）不符合发布口径
        assertFalse(PackageFilesService.isMatchingUpgradeSqlFile("v0.9.2_to_v0.10.0_flow_parallel.sql", "0.10.0"));
    }
}
