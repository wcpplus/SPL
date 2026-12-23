<template>
  <!--方案导入窗：选 JSON→预检报告→填新项目名/标识→确认导入；硬错误时不允许继续-->
  <el-dialog v-model="visible" width="700px" :append-to-body="true" :close-on-click-modal="false"
    class="pkg-dialog pkg-import-dlg">
    <template #header>
      <div class="dlg-hero">
        <span class="hero-ico"><el-icon><UploadFilled /></el-icon></span>
        <div class="hero-text">
          <h2>导入考核方案</h2>
          <p>预检通过后创建为草稿项目，不影响现有项目</p>
        </div>
      </div>
    </template>

    <div v-loading="loadingFlag" class="dlg-body">
      <!--第一步：选文件-->
      <div v-if="!preview" class="stage">
        <div class="dropzone" role="button" tabindex="0" @click="pickFile" @keyup.enter="pickFile">
          <el-icon class="dz-ico"><UploadFilled /></el-icon>
          <div class="dz-title">选择方案包（.json）</div>
          <div class="dz-hint">支持系统导出或 AI 按格式说明书生成的 v1 方案包</div>
          <div v-if="fileName" class="dz-file">已选择：{{ fileName }}（点击可重新选择）</div>
        </div>

        <div class="guide-strip" role="button" tabindex="0" @click="downloadGuide" @keyup.enter="downloadGuide">
          <el-icon class="gs-ico"><Document /></el-icon>
          <div class="gs-text">
            <b>AI 格式说明书</b>
            <span>让 AI 照此生成可直接导入的方案包（Markdown）</span>
          </div>
          <span class="gs-download">下载<el-icon><Download /></el-icon></span>
        </div>

        <input ref="fileInputRef" type="file" accept=".json,application/json" class="hidden-file"
          @change="onFileChange" />
      </div>

      <template v-if="preview">
        <!--来源信息条-->
        <div class="src-banner">
          <el-icon class="sb-ico"><Files /></el-icon>
          <div class="sb-text">
            <b>{{ preview.sourceName }}</b>
            <span>{{ preview.sourceProkey }} · 格式 v{{ preview.formatVersion }} · 文件 {{ fileName }}</span>
          </div>
        </div>

        <!--硬错误：一键复制整份反馈，便于直接粘贴给生成 JSON 的 AI 修正-->
        <div v-if="preview.errors.length" class="panel panel-danger">
          <div class="panel-head">
            <div class="panel-title danger">
              <el-icon><CircleCloseFilled /></el-icon>阻断问题（{{ preview.errors.length }}）
            </div>
            <el-button link type="danger" size="small" :icon="CopyDocument" @click="copyFeedback">
              复制全部报错
            </el-button>
          </div>
          <ul class="issue-list">
            <li v-for="(e, i) in preview.errors" :key="i">{{ e }}</li>
          </ul>
        </div>

        <template v-else>
          <!--摘要卡-->
          <div class="section-label">将创建的内容</div>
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
              <div class="stat-meta"><b class="tnum">{{ preview.summary.indicatorsNew }}</b><span>新建指标</span></div>
            </div>
            <div class="stat-card">
              <span class="stat-ico"><el-icon><Coin /></el-icon></span>
              <div class="stat-meta"><b class="tnum">{{ preview.summary.indicatorsReused }}</b><span>复用已有指标</span></div>
            </div>
            <div class="stat-card">
              <span class="stat-ico"><el-icon><Files /></el-icon></span>
              <div class="stat-meta">
                <b class="tnum">{{ preview.summary.refLines - preview.summary.skippedRefs }}</b><span>引用项目行</span>
              </div>
            </div>
            <div class="stat-card">
              <span class="stat-ico"><el-icon><Operation /></el-icon></span>
              <div class="stat-meta">
                <b class="tnum">{{ preview.summary.rules - preview.summary.skippedRules }}</b><span>结果规则</span>
              </div>
            </div>
            <div class="stat-card">
              <span class="stat-ico"><el-icon><Document /></el-icon></span>
              <div class="stat-meta"><b class="tnum">{{ preview.summary.testDataSets }}</b><span>测试数据套</span></div>
            </div>
          </div>

          <!--警告/成功-->
          <div v-if="preview.warnings.length" class="panel panel-warning">
            <div class="panel-head">
              <div class="panel-title warning">
                <el-icon><WarningFilled /></el-icon>警告（{{ preview.warnings.length }}，可继续）
              </div>
            </div>
            <ul class="issue-list">
              <li v-for="(w, i) in preview.warnings" :key="i">{{ w }}</li>
            </ul>
          </div>
          <div v-else class="panel panel-success">
            <el-icon><CircleCheckFilled /></el-icon><span>无警告，方案引用完整</span>
          </div>

          <!--确认表单-->
          <div class="panel form-panel">
            <el-form label-width="92px" class="import-form">
              <el-form-item label="新项目名称" required>
                <el-input v-model="form.name" maxlength="256" placeholder="新项目显示名" />
              </el-form-item>
              <el-form-item label="新项目标识" required>
                <el-input v-model="form.prokey" maxlength="64" placeholder="小写字母开头的小写字母/数字/下划线">
                  <template #append>
                    <el-button v-if="preview.prokeyConflict" link type="warning" @click="genKey">
                      标识冲突，点我生成
                    </el-button>
                  </template>
                </el-input>
              </el-form-item>
              <el-form-item label="项目分类">
                <el-tree-select v-model="form.categoryid" :props="{ label: 'NAME', isLeaf: 'isLeaf' }"
                  node-key="ID" lazy :load="loadCtgNodes" check-strictly :render-after-expand="false"
                  filterable clearable style="width: 100%" placeholder="未分类" />
              </el-form-item>
            </el-form>
          </div>
        </template>
      </template>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button v-if="preview && !preview.canImport" type="primary" @click="resetPick">重新选择</el-button>
      <el-button v-if="preview?.canImport" type="primary" :loading="importingFlag" @click="onConfirm">
        确认导入
      </el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//导入窗：multipart 上传走 apiClient；预检不写库，确认后单事务导入并回传新项目 ID
import { reactive, ref } from 'vue';
import {
  UploadFilled, Download, Document, Files, CopyDocument, CircleCloseFilled, CircleCheckFilled,
  WarningFilled, Grid, User, Tickets, Connection, Aim, Coin, Operation,
} from '@element-plus/icons-vue';
import apiClient from '@/service/remoteRequests/axiosClient';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import farm2Request from '@/service/remoteRequests/Farm2Request';

interface PreviewSummary {
  groups: number; raterGroups: number; gitems: number; units: number;
  refLines: number; rules: number; indicatorsNew: number; indicatorsReused: number;
  skippedRefs: number; skippedRules: number; testDataSets: number;
}
interface PreviewData {
  canImport: boolean;
  errors: string[];
  warnings: string[];
  formatVersion: number;
  sourceProkey: string;
  sourceName: string;
  defaultName: string;
  defaultProkey: string;
  prokeyConflict: boolean;
  summary: PreviewSummary;
}
interface CtgNode { ID: string; NAME: string; isLeaf: boolean }

const emit = defineEmits<{ (e: 'imported', payload: { id: string; name: string }): void }>();

const visible = ref(false);
const loadingFlag = ref(false);
const importingFlag = ref(false);
const fileName = ref('');
const pickedFile = ref<File | null>(null);
const preview = ref<PreviewData | null>(null);
const fileInputRef = ref<HTMLInputElement | null>(null);
const form = reactive({ name: '', prokey: '', categoryid: '' });

const openWin = () => {
  resetPick();
  visible.value = true;
};

const resetPick = () => {
  preview.value = null;
  pickedFile.value = null;
  fileName.value = '';
  form.name = '';
  form.prokey = '';
  form.categoryid = '';
  if (fileInputRef.value) {
    fileInputRef.value.value = '';
  }
};

const pickFile = () => fileInputRef.value?.click();

const onFileChange = () => {
  const file = fileInputRef.value?.files?.[0];
  if (!file) {
    return;
  }
  pickedFile.value = file;
  fileName.value = file.name;
  void runPreview(file);
};

const runPreview = async (file: File) => {
  loadingFlag.value = true;
  try {
    const fd = new FormData();
    fd.append('file', file);
    const resp = await apiClient.post('api/perfproject/import/preview', fd, {
      headers: { 'Content-Type': 'multipart/form-data' },
    });
    const body = resp.data as DataResponse;
    if (body?.code !== 1) {
      throw new Error(body?.msg ?? '预检失败');
    }
    preview.value = body.data as PreviewData;
    form.name = preview.value.defaultName;
    form.prokey = preview.value.defaultProkey;
  } catch (e) {
    preview.value = null;
    notice.byError(e instanceof Error ? e.message : '预检失败');
  } finally {
    loadingFlag.value = false;
  }
};

/*---------------- AI 格式说明书下载（GET 附件流，错误体仍是 JSON 需解包） ----------------*/
const GUIDE_FILENAME = 'perf-package-v1-guide.md';

const downloadGuide = async () => {
  try {
    const resp = await apiClient.request({
      method: 'get',
      url: 'api/perfproject/import/guide',
      responseType: 'blob',
      timeout: 0,
    });
    const contentType: string = resp.headers['content-type'] ?? '';
    if (contentType.includes('application/json')) {
      const text = await (resp.data as Blob).text();
      let msg = '下载失败';
      try {
        const result = JSON.parse(text) as DataResponse;
        if (result?.msg) {
          msg = result.msg;
        }
      } catch {
        //非 JSON 文本时保留默认提示
      }
      throw new Error(msg);
    }
    const blob = new Blob([resp.data], { type: contentType });
    const link = document.createElement('a');
    const href = window.URL.createObjectURL(blob);
    link.href = href;
    link.setAttribute('download', GUIDE_FILENAME);
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    window.URL.revokeObjectURL(href);
  } catch (e) {
    notice.byError(e instanceof Error ? e.message : '下载失败');
  }
};

/*---------------- 复制整份预检反馈（阻断+警告），直接喂给 AI 修 JSON ----------------*/
const copyFeedback = async () => {
  if (!preview.value) {
    return;
  }
  const lines: string[] = [];
  lines.push('【方案导入预检反馈】');
  lines.push(
    `源项目：${preview.value.sourceName}（${preview.value.sourceProkey}）· 格式 v${preview.value.formatVersion}`,
  );
  if (preview.value.errors.length) {
    lines.push('', `阻断问题（${preview.value.errors.length}）：`);
    preview.value.errors.forEach((e, i) => lines.push(`${i + 1}. ${e}`));
  }
  if (preview.value.warnings.length) {
    lines.push('', `警告（${preview.value.warnings.length}）：`);
    preview.value.warnings.forEach((w, i) => lines.push(`${i + 1}. ${w}`));
  }
  const text = lines.join('\n');
  try {
    await navigator.clipboard.writeText(text);
  } catch {
    //非安全上下文/旧浏览器兜底：隐藏 textarea + execCommand
    const ta = document.createElement('textarea');
    ta.value = text;
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.select();
    document.execCommand('copy');
    document.body.removeChild(ta);
  }
  notice.bySuccess('报错信息已复制，可直接粘贴给 AI');
};

const genKey = () => {
  farm2Request.submit('api/perfindicator/nextindkey', RequestTypeEnum.get)
    .then((r) => {
      //指标端点返回 i###，项目标识换 pro_ 前缀避免与指标键空间混淆
      form.prokey = 'pro_' + String(r.data).replace(/^i/, '');
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

const onConfirm = () => {
  if (!pickedFile.value) {
    return;
  }
  if (!form.name.trim() || !form.prokey.trim()) {
    notice.byError('项目名称与标识必填');
    return;
  }
  importingFlag.value = true;
  const fd = new FormData();
  fd.append('file', pickedFile.value);
  fd.append('name', form.name.trim());
  fd.append('prokey', form.prokey.trim());
  if (form.categoryid) {
    fd.append('categoryid', form.categoryid);
  }
  apiClient.post('api/perfproject/import', fd, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 0,
  }).then((resp) => {
    const body = resp.data as DataResponse;
    if (body?.code !== 1) {
      throw new Error(body?.msg ?? '导入失败');
    }
    notice.bySuccess('导入成功');
    const id = (body.data as { id: string }).id;
    visible.value = false;
    emit('imported', { id, name: form.name.trim() });
  }).catch((e: Error) => {
    notice.byError(e.message);
  }).finally(() => {
    importingFlag.value = false;
  });
};

//---------------- 项目分类（纯懒加载树选择；根节点 NONE=未分类；与复制窗/项目新建抽屉同口径） ----------------
const loadCtgNodes = (node: { level: number; data: CtgNode }, resolve: (data: CtgNode[]) => void) => {
  const rules = node.level === 0 ? [] : [{ key: 'parentid', value: node.data.ID, compara: '=' }];
  farm2Request.search('api/perfptype/tree', { rules }, undefined)
    .then((result) => resolve((result?.data || []) as CtgNode[]))
    .catch(() => resolve([]));
};

defineExpose({ openWin });
</script>
<style scoped>
/*==================================================================================================
 * 方案导入窗视觉：品牌渐变头部 + 卡片化（与绩效结果窗 KPI 卡同一视觉语言）
 *==================================================================================================*/
.pkg-import-dlg :deep(.el-dialog__header) {
  margin: 0;
  padding: 0;
}
.pkg-import-dlg :deep(.el-dialog__body) {
  padding: 0;
}
.pkg-import-dlg :deep(.el-dialog__footer) {
  padding: 14px 22px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.pkg-import-dlg :deep(.el-dialog__headerbtn) {
  top: 18px;
  right: 18px;
  z-index: 2;
}
.pkg-import-dlg :deep(.el-dialog__headerbtn .el-dialog__close) {
  color: rgba(255, 255, 255, 0.82);
  font-size: 18px;
}
.pkg-import-dlg :deep(.el-dialog__headerbtn:hover .el-dialog__close) {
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
.hidden-file {
  display: none;
}

/*虚线选片区*/
.dropzone {
  border: 1.5px dashed var(--el-color-primary-light-5);
  border-radius: 12px;
  background: var(--el-color-primary-light-9);
  padding: 32px 20px;
  text-align: center;
  cursor: pointer;
  transition: border-color 0.15s, background-color 0.15s;
}
.dropzone:hover,
.dropzone:focus-visible {
  border-color: var(--el-color-primary);
  background: #eef2fc;
  outline: none;
}
.dz-ico {
  font-size: 34px;
  color: var(--el-color-primary);
}
.dz-title {
  margin-top: 10px;
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.dz-hint {
  margin-top: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.dz-file {
  margin-top: 10px;
  font-size: 12.5px;
  color: var(--el-color-primary);
}

/*说明书浅蓝信息条（整条可点下载）*/
.guide-strip {
  margin-top: 12px;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
  border-radius: 10px;
  background: #f5f8ff;
  border: 1px solid rgba(214, 226, 242, 0.9);
  cursor: pointer;
  transition: border-color 0.15s, background-color 0.15s;
}
.guide-strip:hover,
.guide-strip:focus-visible {
  border-color: var(--el-color-primary-light-5);
  background: #eef2fc;
  outline: none;
}
.gs-ico {
  flex: none;
  font-size: 21px;
  color: #4d70ce;
}
.gs-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.gs-text b {
  font-size: 13.5px;
  color: var(--el-text-color-primary);
}
.gs-text span {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.gs-download {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-color-primary);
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

/*统计白卡（参数对齐 mr-kpi 视觉语言）*/
.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}
.stat-card {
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
.tnum {
  font-variant-numeric: tabular-nums;
}

/*问题面板（红/黄/绿三态）*/
.panel {
  margin-top: 14px;
  border-radius: 12px;
  padding: 13px 16px;
  border: 1px solid;
}
.panel-danger {
  background: var(--el-color-danger-light-9);
  border-color: var(--el-color-danger-light-7);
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
.panel-title.danger {
  color: var(--el-color-danger-dark-2);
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

/*表单面板*/
.form-panel {
  background: var(--el-fill-color-light);
  border-color: var(--el-border-color-lighter);
}
.import-form {
  margin-top: 2px;
}
</style>
