<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <div class="tools-grid">
        <!--工具卡片：初始化 SQL 导出-->
        <div class="tool-card" @click="seedExportOpen = true">
          <div class="tool-ico"><el-icon><Download /></el-icon></div>
          <div class="tool-name">初始化 SQL 导出</div>
          <div class="tool-desc">把流程/表单/字典/机构/岗位/消息规则等配制成果导出为可重复执行的初始化 SQL（NOT EXISTS 守卫）</div>
        </div>
        <!--后续工具（如 Windows 安装包打包）按平台化骨架在此追加卡片，本期不展示-->
      </div>
    </el-main>
  </el-container>
  <!--初始化 SQL 导出面板-->
  <el-drawer v-model="seedExportOpen" :with-header="false" size="760px" destroy-on-close>
    <Seed_export_panel v-if="seedExportOpen" @close="seedExportOpen = false" />
  </el-drawer>
</template>
<script setup lang="ts">
/**
 * 配置导出列表页（运维管理-配置导出）：工具卡片 + 各工具面板。
 * 平台化骨架：新工具=加卡片+面板组件；菜单由管理员手工建（/system/devtools，ACTIONS=devTools*）。
 */
import { ref } from 'vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Seed_export_panel from './seed_export_panel.vue';

defineOptions({ name: 'ToolsPage' });
const seedExportOpen = ref(false);
</script>
<style scoped>
.tools-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 16px;
  padding: 16px;
}
.tool-card {
  border: 1px solid var(--el-border-color);
  border-radius: 8px;
  padding: 18px;
  cursor: pointer;
  background: #fff;
  transition: box-shadow .2s;
}
.tool-card:hover {
  box-shadow: 0 2px 12px rgba(0, 0, 0, .1);
}
.tool-ico {
  font-size: 26px;
  color: var(--el-color-primary);
  margin-bottom: 8px;
}
.tool-name {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 6px;
}
.tool-desc {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
</style>
