<template>
  <!--申诉详情（本人白名单视图；时间线只含可见动作，内部草稿/讨论不下发）。纯只读窗，允许点遮罩关闭-->
  <Farm_section_dialog v-model="visible" :title="winTitle" width="800px" :show-save="false"
    :close-on-click-modal="true">
    <template #footer>
      <el-button @click="visible = false">关 闭</el-button>
    </template>
    <div v-loading="loading">
      <template v-if="view">
        <Farm_dialog_section title="申诉内容">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="状态">
              <el-tag size="small" effect="light" :type="astateTagType(view)">{{ view.astateName }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="提交时间">{{ fmtAppealTime(view.ctime) }}</el-descriptions-item>
            <el-descriptions-item label="来源">{{ view.sourceName }}</el-descriptions-item>
            <el-descriptions-item label="建单人">{{ view.createByName }}</el-descriptions-item>
            <el-descriptions-item v-if="view.source === '2'" label="联系渠道">
              {{ contactwayText(view.contactway) }}
            </el-descriptions-item>
            <el-descriptions-item v-if="view.source === '2'" label="代登记原因">
              {{ view.proxyreason || '—' }}
            </el-descriptions-item>
            <el-descriptions-item label="受理截止" :span="2">
              {{ fmtAppealTime(view.deadline) }}
            </el-descriptions-item>
            <el-descriptions-item label="申诉理由" :span="2">
              <div class="ad-reason">{{ view.reason }}</div>
            </el-descriptions-item>
          </el-descriptions>

          <div class="ad-subhead">证据附件（{{ view.evidence.length }}）</div>
          <div v-if="view.evidence.length" class="ad-files">
            <div v-for="f in view.evidence" :key="f.id" class="ad-file-row">
              <el-icon class="ad-file-icon"><Paperclip /></el-icon>
              <el-button link type="primary" class="ad-file-name" @click="preview(f.id)">
                {{ f.filename || f.title || f.id }}
              </el-button>
              <span class="ad-file-size">{{ fileSizeText(f.filesize) }}</span>
              <el-button link type="primary" @click="download(f.id)">下载</el-button>
            </div>
          </div>
          <div v-else class="ad-empty">未上传证据附件</div>

          <template v-if="view.result">
            <div class="ad-subhead">处理意见</div>
            <div class="ad-result">{{ view.result }}</div>
            <div class="ad-finish-time">办结时间：{{ fmtAppealTime(view.finishtime) }}</div>
          </template>

          <template v-if="view.astate === '5'">
            <el-alert class="ad-terminate" :closable="false" show-icon type="info"
              :title="`${view.cancelsourceName || '已终止'}：${view.cancelreason || '无补充原因'}`" />
          </template>
        </Farm_dialog_section>

        <Farm_dialog_section title="处理进度">
          <el-timeline v-if="view.timeline.length">
            <el-timeline-item v-for="(node, idx) in view.timeline" :key="idx"
              :timestamp="fmtAppealTime(node.ctime)" placement="top" type="primary">
              <div class="ad-node-head">
                <span class="ad-node-action">{{ node.actionName }}</span>
                <span class="ad-node-operator">{{ node.operatorName }}</span>
              </div>
              <div v-if="node.reason" class="ad-node-reason">{{ node.reason }}</div>
            </el-timeline-item>
          </el-timeline>
          <div v-else class="ad-empty">暂无进度记录</div>
        </Farm_dialog_section>
      </template>
    </div>
    <!--附件预览抽屉（通用模式 knowId 传空，图片直显/PDF·Office 走转换服务）-->
    <File_view_win ref="fileViewRef" />
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { Paperclip } from '@element-plus/icons-vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import File_view_win from '@/views/web_page/know/components/file_view_win.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import {
  appealApi, astateTagType, contactwayText, fmtAppealTime, type MineAppealView,
} from '../utils/perfappeal';

const visible = ref(false);
const loading = ref(false);
const view = ref<MineAppealView | null>(null);
const fileViewRef = ref<InstanceType<typeof File_view_win>>();
let requestSeq = 0;

const winTitle = computed(() =>
  `申诉详情${view.value?.cycleName ? ` · ${view.value.cycleName}` : ''}`);

function openWin(appealId: string): void {
  const seq = ++requestSeq;
  visible.value = true;
  view.value = null;
  loading.value = true;
  appealApi
    .mineDetail(appealId)
    .then((data) => {
      if (seq === requestSeq && visible.value) {
        view.value = data;
      }
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => {
      if (seq === requestSeq) {
        loading.value = false;
      }
    });
}

function fileSizeText(size?: number | null): string {
  if (size == null) {
    return '';
  }
  if (size < 1024) {
    return `${size}B`;
  }
  if (size < 1024 * 1024) {
    return `${(size / 1024).toFixed(1)}KB`;
  }
  return `${(size / 1024 / 1024).toFixed(2)}MB`;
}

function preview(fileId: string): void {
  fileViewRef.value?.openWin(fileId, '', true);
}

function download(fileId: string): void {
  window.open(farm2Request.getFullPath(`api/files/download/${fileId}`), '_blank');
}

defineExpose({ openWin });
</script>

<style scoped>
.ad-reason {
  white-space: pre-wrap;
  line-height: 1.7;
}
.ad-subhead {
  margin: 14px 0 8px;
  font-weight: 600;
  font-size: 13px;
  color: var(--el-text-color-primary);
}
.ad-files {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.ad-file-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 0;
  font-size: 13px;
}
.ad-file-icon {
  color: var(--el-color-primary);
}
.ad-file-name {
  flex: 1;
  justify-content: flex-start;
}
.ad-file-size {
  color: var(--el-text-color-secondary);
}
.ad-empty {
  color: var(--el-text-color-placeholder);
  font-size: 13px;
  padding: 4px 0;
}
.ad-result {
  white-space: pre-wrap;
  line-height: 1.7;
  background: var(--el-fill-color-light);
  padding: 10px 12px;
  border-radius: 4px;
}
.ad-finish-time {
  margin-top: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.ad-terminate {
  margin-top: 12px;
}
.ad-node-head {
  display: flex;
  gap: 10px;
  align-items: center;
}
.ad-node-action {
  font-weight: 600;
}
.ad-node-operator {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.ad-node-reason {
  margin-top: 4px;
  color: var(--el-text-color-regular);
  font-size: 13px;
}
</style>
