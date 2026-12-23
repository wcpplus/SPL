<template>
  <!--导出预检窗：先看方案摘要与可恢复警告，确认后才真正下载；硬错误在请求期由页面提示、不开窗-->
  <el-dialog v-model="visible" width="700px" :append-to-body="true" :close-on-click-modal="false"
    class="pkg-dialog pkg-export-dlg">
    <template #header>
      <div class="dlg-hero">
        <span class="hero-ico"><el-icon><Download /></el-icon></span>
        <div class="hero-text">
          <h2>导出方案预检</h2>
          <p>确认摘要与诊断后下载方案包，纯模板不含考核范围/候选人等环境数据</p>
        </div>
      </div>
    </template>

    <div v-loading="loadingFlag" class="dlg-body">
      <template v-if="preview">
        <!--来源信息条-->
        <div class="src-banner">
          <el-icon class="sb-ico"><Files /></el-icon>
          <div class="sb-text">
            <b>{{ preview.name }}（{{ preview.prokey }}）</b>
            <span>确认后下载：{{ preview.suggestedFilename }}</span>
          </div>
        </div>

        <!--摘要卡-->
        <div class="section-label">方案内容</div>
        <div class="stat-grid">
          <div class="stat-card">
            <span class="stat-ico"><el-icon><Grid /></el-icon></span>
            <div class="stat-meta"><b class="tnum">{{ preview.summary.groups }}</b><span>分组</span></div>
          </div>
          <div class="stat-card">
            <span class="stat-ico"><el-icon><User /></el-icon></span>
            <div class="stat-meta"><b class="tnum">{{ preview.summary.raterGroups }}</b><span>360评价人组</span></div>
          </div>
          <div class="stat-card">
            <span class="stat-ico"><el-icon><Tickets /></el-icon></span>
            <div class="stat-meta"><b class="tnum">{{ preview.summary.units }}</b><span>评价单元</span></div>
          </div>
          <div class="stat-card">
            <span class="stat-ico"><el-icon><Connection /></el-icon></span>
            <div class="stat-meta"><b class="tnum">{{ preview.summary.gitems }}</b><span>指标挂接</span></div>
          </div>
          <div class="stat-card">
            <span class="stat-ico"><el-icon><Aim /></el-icon></span>
            <div class="stat-meta">
              <b class="tnum">{{ preview.summary.indicators }}</b>
              <span>指标<em v-if="preview.summary.closureIndicators > 0">（闭包 {{ preview.summary.closureIndicators }}）</em></span>
            </div>
          </div>
          <div class="stat-card">
            <span class="stat-ico"><el-icon><Files /></el-icon></span>
            <div class="stat-meta"><b class="tnum">{{ preview.summary.refLines }}</b><span>引用项目行</span></div>
          </div>
          <div class="stat-card">
            <span class="stat-ico"><el-icon><Operation /></el-icon></span>
            <div class="stat-meta"><b class="tnum">{{ preview.summary.rules }}</b><span>结果规则</span></div>
          </div>
          <!--第 8 卡：测试数据随包开关，有套数才可点，默认勾选-->
          <div class="stat-card selectable"
            :class="{ selected: includeTestData, disabled: preview.summary.testDataSets === 0 }"
            role="checkbox" :aria-checked="includeTestData" tabindex="0"
            @click="toggleTestData" @keyup.enter="toggleTestData" @keyup.space.prevent="toggleTestData">
            <el-icon v-if="includeTestData && preview.summary.testDataSets > 0" class="check-badge"><Check /></el-icon>
            <span class="stat-ico"><el-icon><Document /></el-icon></span>
            <div class="stat-meta">
              <b class="tnum">{{ preview.summary.testDataSets }}</b>
              <span>测试数据</span>
            </div>
          </div>
        </div>

        <!--诊断-->
        <div class="section-label diag-label">诊断</div>
        <div v-if="preview.warnings.length === 0" class="panel panel-success">
          <el-icon><CircleCheckFilled /></el-icon><span>无警告，方案引用完整，可直接导出</span>
        </div>
        <div v-else class="panel panel-warning">
          <div class="panel-head">
            <div class="panel-title warning">
              <el-icon><WarningFilled /></el-icon>可恢复警告（{{ preview.warnings.length }}，不阻断导出）
            </div>
          </div>
          <ul class="issue-list">
            <li v-for="(w, i) in preview.warnings" :key="i">{{ w }}</li>
          </ul>
        </div>
      </template>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :disabled="!preview" @click="onConfirm">确认导出</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//导出预检窗：openWin 拉预检（与实际下载同一装配器，口径一致），确认后 emit 文件名交页面下载
import { ref } from 'vue';
import {
  Download, Check, Files, CircleCheckFilled, WarningFilled,
  Grid, User, Tickets, Connection, Aim, Operation, Document,
} from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { ProjectRow } from '../utils/perfproject';

interface PreviewSummary {
  groups: number; raterGroups: number; gitems: number; units: number;
  refLines: number; rules: number; indicators: number; closureIndicators: number;
  testDataSets: number;
}
interface PreviewData {
  prokey: string;
  name: string;
  suggestedFilename: string;
  summary: PreviewSummary;
  warnings: string[];
}

const emit = defineEmits<{
  (e: 'confirm', payload: { filename: string; includeTestData: boolean }): void
}>();

const visible = ref(false);
const loadingFlag = ref(false);
const preview = ref<PreviewData | null>(null);
const includeTestData = ref(false);

const openWin = (row: ProjectRow) => {
  preview.value = null;
  includeTestData.value = false;
  visible.value = true;
  farm2Request.submit(`api/perfproject/${row.ID}/export/preview`, RequestTypeEnum.post, loadingFlag)
    .then((resp: DataResponse) => {
      preview.value = resp.data as PreviewData;
      //有测试套默认勾选随包导出，无套则卡片禁用且恒为 false
      includeTestData.value = preview.value.summary.testDataSets > 0;
    })
    .catch((msg: Error) => {
      visible.value = false;
      notice.byError(msg.message);
    });
};

/**第 8 张卡片点击切换：无测试套时禁用不响应*/
const toggleTestData = () => {
  if (!preview.value || preview.value.summary.testDataSets === 0) { return; }
  includeTestData.value = !includeTestData.value;
};

const onConfirm = () => {
  if (!preview.value) { return; }
  const filename = preview.value.suggestedFilename;
  const payload = {
    filename,
    includeTestData: includeTestData.value && preview.value.summary.testDataSets > 0,
  };
  visible.value = false;
  emit('confirm', payload);
};

defineExpose({ openWin });
</script>
<style scoped>
/*==================================================================================================
 * 导出预检窗视觉：与导入窗共用品牌渐变头部 + KPI 卡片语言
 *==================================================================================================*/
.pkg-export-dlg :deep(.el-dialog__header) {
  margin: 0;
  padding: 0;
}
.pkg-export-dlg :deep(.el-dialog__body) {
  padding: 0;
}
.pkg-export-dlg :deep(.el-dialog__footer) {
  padding: 14px 22px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.pkg-export-dlg :deep(.el-dialog__headerbtn) {
  top: 18px;
  right: 18px;
  z-index: 2;
}
.pkg-export-dlg :deep(.el-dialog__headerbtn .el-dialog__close) {
  color: rgba(255, 255, 255, 0.82);
  font-size: 18px;
}
.pkg-export-dlg :deep(.el-dialog__headerbtn:hover .el-dialog__close) {
  color: #fff;
}

/*渐变头部*/
.dlg-hero {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 22px 24px;
  background: linear-gradient(135deg, #4d70ce 0%, #2b4a9c 100%);
  border-radius: var(--el-dialog-border-radius, 4px) var(--el-dialog-border-radius, 4px) 0 0;
}
.hero-ico {
  flex: none;
  width: 46px;
  height: 46px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.16);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  color: #fff;
}
.hero-text h2 {
  margin: 0;
  font-size: 19px;
  font-weight: 700;
  color: #fff;
}
.hero-text p {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: rgba(255, 255, 255, 0.78);
}

.dlg-body {
  padding: 20px 22px 8px;
}

/*来源信息条*/
.src-banner {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  border-radius: 10px;
  background: #f5f8ff;
  border: 1px solid rgba(214, 226, 242, 0.9);
  margin-bottom: 16px;
}
.sb-ico {
  flex: none;
  font-size: 22px;
  color: #4d70ce;
}
.sb-text b {
  font-size: 14px;
  color: var(--el-text-color-primary);
}
.sb-text span {
  display: block;
  margin-top: 2px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/*分区标题（蓝色小竖条）*/
.section-label {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 700;
  color: var(--el-text-color-secondary);
  margin: 2px 0 10px;
}
.section-label::before {
  content: '';
  width: 3px;
  height: 13px;
  border-radius: 2px;
  background: var(--el-color-primary);
}
.diag-label {
  margin-top: 16px;
}

/*统计白卡（参数对齐绩效结果窗 mr-kpi 视觉语言）*/
.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}
.stat-card {
  position: relative;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 11px 12px;
  border: 1px solid rgba(214, 226, 242, 0.75);
  border-radius: 12px;
  background: #fff;
  box-shadow: 0 4px 18px -12px rgba(31, 58, 104, 0.25);
}
.stat-ico {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  background: #eef2fc;
  color: #4d70ce;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
}
.stat-meta {
  min-width: 0;
}
.stat-meta b {
  display: block;
  font-size: 19px;
  font-weight: 700;
  line-height: 1.15;
  color: var(--el-text-color-primary);
}
.stat-meta span {
  display: block;
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.stat-meta em {
  font-style: normal;
  color: var(--el-color-warning);
}
.tnum {
  font-variant-numeric: tabular-nums;
}

/*第 8 卡：可点击的测试数据开关*/
.stat-card.selectable {
  cursor: pointer;
  transition: border-color 0.15s, background-color 0.15s, box-shadow 0.15s;
}
.stat-card.selectable:hover {
  border-color: var(--el-color-primary-light-5);
}
.stat-card.selectable:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 1px;
}
.stat-card.selectable.selected {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  box-shadow: 0 6px 20px -12px rgba(52, 89, 188, 0.5);
}
.stat-card.selectable.disabled {
  cursor: not-allowed;
  opacity: 0.55;
  box-shadow: none;
}
.stat-card .check-badge {
  position: absolute;
  top: -7px;
  right: -7px;
  font-size: 12px;
  color: #fff;
  background: var(--el-color-primary);
  border-radius: 50%;
  padding: 2px;
  border: 2px solid #fff;
}

/*诊断面板（黄/绿两态）*/
.panel {
  border-radius: 12px;
  padding: 13px 16px;
  border: 1px solid;
}
.panel-warning {
  background: var(--el-color-warning-light-9);
  border-color: var(--el-color-warning-light-7);
}
.panel-success {
  display: flex;
  align-items: center;
  gap: 8px;
  background: var(--el-color-success-light-9);
  border-color: var(--el-color-success-light-7);
  color: var(--el-color-success-dark-2);
  font-size: 13px;
}
.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}
.panel-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13.5px;
  font-weight: 700;
}
.panel-title.warning {
  color: var(--el-color-warning-dark-2);
}
.issue-list {
  margin: 0;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.9;
  color: var(--el-text-color-regular);
}
</style>
