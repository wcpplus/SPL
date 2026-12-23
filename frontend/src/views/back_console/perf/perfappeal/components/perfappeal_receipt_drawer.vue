<template>
  <!--总台跟踪抽屉（点码 129；全过程只读，无任何改分控件；日志不过滤含内部动作）-->
  <el-drawer v-model="visible" :title="winTitle" size="720px" :append-to-body="true">
    <div v-loading="loading" class="rd-body">
      <template v-if="detail">
        <el-descriptions :column="2" border size="small" class="rd-desc">
          <el-descriptions-item label="状态">
            <el-tag size="small" effect="light" :type="receiptTagType(detail.astate, detail.cancelsource)">
              {{ detail.astateName }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="停留时长">{{ detail.stayText }}</el-descriptions-item>
          <el-descriptions-item label="被考核人">{{ detail.objname }}</el-descriptions-item>
          <el-descriptions-item label="考核周期">{{ detail.cycleName ?? detail.cycleId }}</el-descriptions-item>
          <el-descriptions-item label="来源">{{ detail.sourceName }}</el-descriptions-item>
          <el-descriptions-item label="建单人">{{ detail.createByName }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.source === '2'" label="联系渠道">
            {{ contactwayText(detail.contactway) }}
          </el-descriptions-item>
          <el-descriptions-item v-if="detail.source === '2'" label="代登记原因">
            {{ detail.proxyreason || '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="当前处理人">{{ detail.resolverName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="受理截止">{{ fmtAppealTime(detail.deadline) }}</el-descriptions-item>
          <el-descriptions-item label="提交时间">{{ fmtAppealTime(detail.ctime) }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.finishtime" label="办结时间">
            {{ fmtAppealTime(detail.finishtime) }}
          </el-descriptions-item>
          <el-descriptions-item v-if="detail.canceltime" label="终止时间">
            {{ fmtAppealTime(detail.canceltime) }}
          </el-descriptions-item>
          <el-descriptions-item label="申诉理由" :span="2">
            <div class="rd-reason">{{ detail.reason }}</div>
          </el-descriptions-item>
        </el-descriptions>

        <el-alert v-if="detail.astate === '5'" class="rd-terminate" :closable="false" show-icon type="info"
          :title="`${detail.cancelsourceName || '已终止'}：${detail.cancelreason || '无补充原因'}`" />

        <template v-if="detail.source === '2'">
          <div class="rd-subhead">线下告知情况（{{ detail.notifyRecords.length }}）</div>
          <div v-if="detail.notifyRecords.length" class="rd-notify-list">
            <div v-for="(n, idx) in detail.notifyRecords" :key="idx" class="rd-notify-row">
              <el-tag size="small" effect="plain">{{ contactwayText(n.way) }}</el-tag>
              <span>{{ fmtAppealTime(n.notifyTime) }}</span>
              <span>经办人：{{ n.operator }}</span>
            </div>
          </div>
          <el-alert v-else type="warning" :closable="false" show-icon title="未记录线下告知情况" />
        </template>

        <div class="rd-subhead">证据附件（{{ detail.evidence.length }}）</div>
        <div v-if="detail.evidence.length" class="rd-files">
          <div v-for="f in detail.evidence" :key="f.id" class="rd-file-row">
            <el-icon class="rd-file-icon"><Paperclip /></el-icon>
            <el-button link type="primary" class="rd-file-name" @click="preview(f.id)">
              {{ f.filename || f.title || f.id }}
            </el-button>
            <span class="rd-file-size">{{ fileSizeText(f.filesize) }}</span>
            <el-button link type="primary" @click="download(f.id)">下载</el-button>
          </div>
        </div>
        <div v-else class="rd-empty">未上传证据附件</div>

        <template v-if="detail.draftPresent">
          <div class="rd-subhead">当前草稿（只读）</div>
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="最后草稿时间">{{ fmtAppealTime(detail.draftTime) }}</el-descriptions-item>
            <el-descriptions-item label="草稿编辑版本">{{ detail.draftEditRev }}</el-descriptions-item>
            <el-descriptions-item label="基于结果版本">{{ detail.draftRev ?? '—' }}</el-descriptions-item>
            <el-descriptions-item label="快照逻辑键">{{ Object.keys(detail.draftSnapshots).join('、') || '—' }}</el-descriptions-item>
          </el-descriptions>
        </template>

        <template v-if="detail.result">
          <div class="rd-subhead">办结处理意见</div>
          <div class="rd-result">{{ detail.result }}</div>
        </template>

        <div class="rd-subhead">全过程日志（{{ detail.logs.length }}）</div>
        <el-timeline v-if="detail.logs.length">
          <el-timeline-item v-for="(node, idx) in detail.logs" :key="idx"
            :timestamp="fmtAppealTime(node.ctime)" placement="top" type="primary">
            <div class="rd-node-head">
              <span class="rd-node-action">{{ node.actionName }}</span>
              <span class="rd-node-operator">{{ node.operatorName }}</span>
              <span v-if="node.fromName || node.toName" class="rd-node-route">
                {{ node.fromName || '—' }} → {{ node.toName || '—' }}
              </span>
            </div>
            <div v-if="node.reason" class="rd-node-reason">原因：{{ node.reason }}</div>
            <div v-if="node.content" class="rd-node-content">{{ node.content }}</div>
          </el-timeline-item>
        </el-timeline>
        <div v-else class="rd-empty">暂无日志记录</div>
      </template>
    </div>
    <File_view_win ref="fileViewRef" />
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Paperclip } from '@element-plus/icons-vue';
import File_view_win from '@/views/web_page/know/components/file_view_win.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import {
  appealApi, contactwayText, fmtAppealTime, type ReceiptDetail,
} from '../utils/perfappeal';

const emit = defineEmits<{ (e: 'closed'): void }>();
const visible = ref(false);
const loading = ref(false);
const detail = ref<ReceiptDetail | null>(null);
const fileViewRef = ref<InstanceType<typeof File_view_win>>();
let requestSeq = 0;

const winTitle = computed(() =>
  `申诉跟踪${detail.value ? ` · ${detail.value.objname}` : ''}`);

function openWin(appealId: string): void {
  const seq = ++requestSeq;
  visible.value = true;
  detail.value = null;
  loading.value = true;
  appealApi
    .receiptView(appealId)
    .then((data) => {
      if (seq === requestSeq) {
        detail.value = data;
      }
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => {
      if (seq === requestSeq) {
        loading.value = false;
      }
    });
}

/** 总台态 tag：5 态随终止来源着色，其余复用本人侧同尺 */
function receiptTagType(astate: string, cancelsource?: string | null):
  'info' | 'warning' | 'primary' | 'success' | 'danger' {
  if (astate === '1') {
    return 'warning';
  }
  if (astate === '2' || astate === '3') {
    return 'primary';
  }
  if (astate === '4') {
    return 'success';
  }
  return cancelsource === 'STOP' ? 'danger' : 'info';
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
  return `${(size / (1024 * 1024)).toFixed(2)}MB`;
}

function preview(fileId: string): void {
  fileViewRef.value?.openWin(fileId, '', true);
}

function download(fileId: string): void {
  window.open(farm2Request.getFullPath(`api/files/download/${fileId}`), '_blank');
}

function closeWin(): void {
  visible.value = false;
}

/**门户 singleton 关闭回写；后台原页面不监听 closed，行为不变 */
watch(visible, (value) => {
  if (!value) emit('closed');
});

defineExpose({ openWin, closeWin });
</script>

<style scoped>
.rd-body {
  padding: 0 4px 24px;
}
.rd-desc {
  margin-bottom: 12px;
}
.rd-reason {
  white-space: pre-wrap;
  line-height: 1.7;
}
.rd-terminate {
  margin: 12px 0;
}
.rd-subhead {
  margin: 18px 0 8px;
  font-weight: 600;
  font-size: 13px;
  color: var(--el-text-color-primary);
}
.rd-notify-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 13px;
}
.rd-notify-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.rd-files {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.rd-file-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 0;
  font-size: 13px;
}
.rd-file-icon {
  color: var(--el-color-primary);
}
.rd-file-name {
  flex: 1;
  justify-content: flex-start;
}
.rd-file-size {
  color: var(--el-text-color-secondary);
}
.rd-empty {
  color: var(--el-text-color-placeholder);
  font-size: 13px;
  padding: 4px 0;
}
.rd-result {
  white-space: pre-wrap;
  line-height: 1.7;
  background: var(--el-fill-color-light);
  padding: 10px 12px;
  border-radius: 4px;
}
.rd-node-head {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
}
.rd-node-action {
  font-weight: 600;
}
.rd-node-operator,
.rd-node-route {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.rd-node-reason,
.rd-node-content {
  margin-top: 4px;
  color: var(--el-text-color-regular);
  font-size: 13px;
}
</style>
