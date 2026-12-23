<template>
  <el-dialog v-model="visible" title="办理快照" width="560px" append-to-body>
    <!--任务上下文头-->
    <el-descriptions :column="2" border size="small" class="ts-head">
      <el-descriptions-item label="实例标题" :span="2">{{ head.title }}</el-descriptions-item>
      <el-descriptions-item label="办理节点">{{ head.nodeName }}</el-descriptions-item>
      <el-descriptions-item label="处理时间">{{ dic.formatTime14(head.donetime) }}</el-descriptions-item>
    </el-descriptions>

    <!--快照字段（办理时刻提交的可编辑字段；字段名按当时表单定义翻译）-->
    <div class="ts-title">提交内容</div>
    <el-descriptions v-if="items.length" :column="1" border size="small" class="ts-body">
      <el-descriptions-item v-for="(item, i) in items" :key="i" :label="item.name">
        <span class="ts-value">{{ item.value }}</span>
        <!--附件快照：文件名之外按文件 id 提供预览（与审批页同体验）-->
        <span v-if="fileIdsOf(item).length" class="ts-previews">
          <el-button v-for="fid in fileIdsOf(item)" :key="fid" link type="primary"
            icon="View" @click="previewFile(fid)">预览</el-button>
        </span>
      </el-descriptions-item>
    </el-descriptions>
    <el-empty v-else description="该任务无提交字段（仅按钮审批）" :image-size="80" />
    <!--附件预览抽屉（通用模式：knowId 传空放通）-->
    <File_view_win ref="fileViewRef" />
  </el-dialog>
</template>

<script setup lang="ts">
/**
 * 任务办理快照弹窗（公共组件）：展示任务提交时刻的表单快照 [{name,value}]。
 * 调用方各自映射行数据为 ctx（我已办=done/query 大写行、实例管理·任务=小写行）。
 */
import { ref } from 'vue';
import dic from '../utils/dictinarys';
import File_view_win from '@/views/web_page/know/components/file_view_win.vue';

interface SnapshotItem {
  name: string;
  value: string;
  /**附件项独有：文件 id 的 JSON 数组字符串（v0.12 起补存） */
  fileids?: string;
}
/**快照查看上下文（由调用方按行数据形态拼好传入） */
export interface SnapshotCtx {
  title: string;
  nodeName: string;
  donetime: string;
  snapshot?: string | null;
}

const visible = ref(false);
const head = ref({ title: '', nodeName: '', donetime: '' });
const items = ref<SnapshotItem[]>([]);

const openWin = (isOpen: boolean, ctx?: SnapshotCtx) => {
  if (!isOpen || !ctx) {
    visible.value = false;
    return;
  }
  head.value = {
    title: ctx.title || '—',
    nodeName: ctx.nodeName || '—',
    donetime: ctx.donetime || '',
  };
  items.value = [];
  if (ctx.snapshot) {
    try {
      const parsed = JSON.parse(ctx.snapshot) as SnapshotItem[];
      if (Array.isArray(parsed)) {
        items.value = parsed;
      }
    } catch {
      //快照 JSON 异常时按无字段展示，不阻断查看
    }
  }
  visible.value = true;
};

/**解析快照项的附件 id（无/异常时为空数组） */
const fileIdsOf = (item: SnapshotItem): string[] => {
  if (!item.fileids) return [];
  try {
    const parsed = JSON.parse(item.fileids);
    return Array.isArray(parsed) ? parsed.map(String) : [];
  } catch {
    return [];
  }
};

/**附件预览：file_view_win 通用模式（knowId 传空） */
const fileViewRef = ref<InstanceType<typeof File_view_win>>();
const previewFile = (id: string) => fileViewRef.value?.openWin(id, '', true);

defineExpose({ openWin });
</script>

<style scoped>
.ts-head {
  margin-bottom: 14px;
}
.ts-title {
  margin: 14px 0 10px;
  font-size: 14px;
  font-weight: 600;
}
.ts-value {
  word-break: break-word;
  white-space: pre-wrap;
}
.ts-previews {
  display: inline-flex;
  flex-wrap: wrap;
  margin-left: 8px;
}
</style>
