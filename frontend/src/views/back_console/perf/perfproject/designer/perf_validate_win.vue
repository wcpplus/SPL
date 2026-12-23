<template>
  <!--发布前校验报告（F6-1）：灰画布壳+错误/提醒两白卡分区；点定位回设计器选组+滚卡。
      P2 期纯报告不阻断保存/复制（P4 启动期才强制）-->
  <el-dialog v-model="isOpen" title="校验方案" width="760px" append-to-body draggable
    :close-on-click-modal="true" class="farm-section-dialog perf-validate-win">
    <!--摘要条-->
    <div class="pv-summary" :class="report.errorCount > 0 ? 'is-err' : 'is-ok'">
      <el-icon class="pv-summary__icon">
        <CircleCheckFilled v-if="report.errorCount === 0" />
        <WarningFilled v-else />
      </el-icon>
      <span v-if="report.errorCount > 0">
        发现 {{ report.errorCount }} 个错误、{{ report.warningCount }} 个提醒；错误将在考核周期启动时阻断发布
      </span>
      <span v-else>
        未发现错误<template v-if="report.warningCount > 0">，有 {{ report.warningCount }} 个提醒可酌情优化</template>
      </span>
      <el-button v-if="report.errorCount + report.warningCount > 0" link type="primary"
        class="pv-rerun" @click="emit('rerun')">重新校验</el-button>
    </div>

    <!--错误分区-->
    <Farm_dialog_section v-if="report.errors.length > 0">
      <template #title>
        <span class="fds-title-text">错误（{{ report.errors.length }}）</span>
        <el-tag size="small" type="danger" effect="plain" round>阻断启动</el-tag>
      </template>
      <ul class="pv-list">
        <li v-for="(f, i) in report.errors" :key="'e' + i" class="pv-item">
          <el-tag size="small" type="danger" effect="dark" class="pv-code">{{ f.code }}</el-tag>
          <span class="pv-msg">{{ f.message }}</span>
          <span v-if="f.loc" class="pv-loc-text">{{ locText(f.loc) }}</span>
          <el-button v-if="f.loc" link type="primary" class="pv-locate"
            @click="emit('locate', f.loc)">
            <el-icon><Aim /></el-icon>定位
          </el-button>
        </li>
      </ul>
    </Farm_dialog_section>

    <!--提醒分区-->
    <Farm_dialog_section v-if="report.warnings.length > 0">
      <template #title>
        <span class="fds-title-text">提醒（{{ report.warnings.length }}）</span>
        <el-tag size="small" type="warning" effect="plain" round>不阻断</el-tag>
      </template>
      <ul class="pv-list">
        <li v-for="(f, i) in report.warnings" :key="'w' + i" class="pv-item is-warn">
          <el-tag size="small" type="warning" effect="dark" class="pv-code">{{ f.code }}</el-tag>
          <span class="pv-msg">{{ f.message }}</span>
          <span v-if="f.loc" class="pv-loc-text">{{ locText(f.loc) }}</span>
          <el-button v-if="f.loc" link type="primary" class="pv-locate"
            @click="emit('locate', f.loc)">
            <el-icon><Aim /></el-icon>定位
          </el-button>
        </li>
      </ul>
    </Farm_dialog_section>

    <el-empty v-if="report.errorCount + report.warningCount === 0" description="方案配置完整，无错误无提醒"
      :image-size="80" />

    <template #footer>
      <el-button type="primary" @click="isOpen = false">知道了</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//发布前校验报告窗（P2-F6-1）：设计器头部「校验方案」入口。数据=POST validate 实时返回。
import { ref } from 'vue';
import { Aim, CircleCheckFilled, WarningFilled } from '@element-plus/icons-vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import type { ValidateLoc, ValidateReport } from '../utils/perfproject';

const emit = defineEmits<{
  (e: 'locate', loc: ValidateLoc): void;
  (e: 'rerun'): void;
}>();

const isOpen = ref(false);
const report = ref<ValidateReport>({ errorCount: 0, warningCount: 0, errors: [], warnings: [] });

const open = (data: ValidateReport) => {
  report.value = data;
  isOpen.value = true;
};

/**定位锚点的人话位置文本*/
const locText = (loc: ValidateLoc): string => {
  if (loc.type === 'project') { return '（项目基本信息）'; }
  const owner = loc.groupName ? loc.groupName + ' / ' : '';
  return `（${owner}${loc.name || loc.key || ''}）`;
};

defineExpose({ open, close: () => { isOpen.value = false; } });
</script>
<style scoped>
.pv-summary {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  border-radius: 6px;
  margin-bottom: 12px;
  font-size: 13px;
}
.pv-summary.is-err {
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
}
.pv-summary.is-ok {
  background: var(--el-color-success-light-9);
  color: var(--el-color-success);
}
.pv-summary__icon {
  font-size: 17px;
}
.pv-rerun {
  margin-left: auto;
}
.pv-list {
  list-style: none;
  margin: 0;
  padding: 0;
}
.pv-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 0;
  border-bottom: 1px dashed var(--el-border-color-lighter);
  font-size: 13px;
}
.pv-item:last-child {
  border-bottom: none;
}
.pv-code {
  flex: none;
  min-width: 42px;
  justify-content: center;
}
.pv-msg {
  flex: 1;
  color: var(--el-text-color-primary);
  line-height: 1.5;
}
.pv-loc-text {
  flex: none;
  max-width: 220px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pv-locate {
  flex: none;
}
</style>
