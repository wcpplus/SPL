<template>
  <!--只读信息窗：点遮罩可关闭（走 EP 默认，不写 close-on-click-modal；规范 §2.5 窗类型纪律）-->
  <el-dialog v-model="isOpenWin" title="目标信息" width="560px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <div v-loading="loadingFlag" class="info-body">
      <!--标题：层级色竖条 + 名称-->
      <div class="info-head">
        <span class="level-bar" :style="{ backgroundColor: dic.levelColor(detail.tgtlevel) }"></span>
        <div class="info-title">{{ detail.name }}</div>
      </div>
      <div class="info-meta">
        <el-tag size="small" effect="plain" class="info-level"
          :style="{ color: dic.levelColor(detail.tgtlevel),
            backgroundColor: dic.levelColor(detail.tgtlevel) + '14' }">
          {{ TGTLEVEL_MAP[detail.tgtlevel] || '—' }}
        </el-tag>
        <span class="state-dot" :class="detail.state === '1' ? 'state-on' : 'state-off'">
          <i></i>{{ detail.state === '1' ? '启用中' : detail.state === '0' ? '已禁用' : '—' }}
        </span>
        <span v-if="detail.bindName" class="info-bind">
          <el-icon><User /></el-icon>{{ detail.bindName }}
        </span>
        <!--直属指标数胶囊：同行贴右-->
        <span v-if="detail.id" class="info-indicator-count">
          <el-icon><DataAnalysis /></el-icon>绑定指标 {{ detail.indicatorCount ?? 0 }}
        </span>
      </div>
      <div v-if="tagList.length > 0" class="info-tags">
        <el-tag v-for="t in tagList" :key="t.TAGKEY" size="small" effect="plain"
          :style="{ color: dic.tagColor(t.COLOR), backgroundColor: dic.tagColor(t.COLOR) + '14' }">
          {{ t.NAME }}
        </el-tag>
      </div>
      <!--信息行（有效期；后续加考核节奏等直接追加 info-line）-->
      <div v-if="detail.begindate || detail.enddate" class="info-line">
        <span class="line-label"><el-icon><Calendar /></el-icon>有效期</span>
        <span class="line-value">
          {{ detail.begindate ? dic.formatDate8(detail.begindate) : '—' }}
          <span class="line-sep">至</span>
          {{ detail.enddate ? dic.formatDate8(detail.enddate) : '—' }}
        </span>
      </div>
      <div class="desc-label">目标描述</div>
      <div class="info-content" :class="{ 'is-empty': !detail.content }" v-html="detail.content || '（暂无描述）'"></div>
    </div>
    <template #footer>
      <el-button type="primary" @click="isOpenWin = false">关 闭</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//公共目标信息窗（只读）：内容口径同目标地图底部信息面板（层级/启停/绑定对象/标签/描述），
//另带直属指标数与有效期。GET /api/perftarget/{id} 实时取详情（含 bindName/indicatorCount 回填）。
//调用：ref 直调 openWin(id)——指标列表绑定目标名、后续任何需要目标摘要的位置复用本组件。
import { ref } from 'vue';
import { Calendar, DataAnalysis, User } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import dic, { TGTLEVEL_MAP } from '../utils/dictinarys';
import type { PerfTtagRow } from '../utils/perfttag';

interface TargetDetail {
  id: string;
  name: string;
  tgtlevel: string;
  state: string;
  orgid: string;
  postid: string;
  ownerkey: string;
  begindate: string;
  enddate: string;
  tags: string | null;
  content: string | null;
  bindName?: string;
  indicatorCount?: number;
}

const isOpenWin = ref(false);
const loadingFlag = ref(false);
/**空详情（state 置空：加载失败/未取到时不得显示假的"启用中"） */
const EMPTY: TargetDetail = {
  id: '', name: '', tgtlevel: '', state: '', orgid: 'NONE', postid: 'NONE',
  ownerkey: 'NONE', begindate: '', enddate: '', tags: null, content: null,
};
const detail = ref<TargetDetail>({ ...EMPTY });
const tagOptions = ref<PerfTtagRow[]>([]);

const tagList = ref<PerfTtagRow[]>([]);

let tagsPromise: Promise<PerfTtagRow[]> | null = null;
/**启用标签清单（颜色/名称解析；弹窗会话期只拉一次，失败不挡信息展示） */
const loadTagOptions = () => {
  if (!tagsPromise) {
    tagsPromise = farm2Request.search('api/perfttag/query', {
      page: 1, pageSize: 200,
      rules: [{ key: 'STATE', value: '1', compara: '=' }],
      sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }],
    })
      .then((result: DataResult) => (result.data || []) as unknown as PerfTtagRow[])
      //装饰信息：403/404 静默降级（不弹错、不挡主内容），仅无标签色名
      .catch(() => []);
    tagsPromise.then((list) => { tagOptions.value = list; });
  }
  return tagsPromise;
};

const resolveTags = () => {
  const keys = (detail.value.tags || '').split(',').filter(Boolean);
  tagList.value = tagOptions.value.filter((t) => keys.includes(t.TAGKEY));
};

const openWin = (id: string) => {
  isOpenWin.value = true;
  loadingFlag.value = true;
  detail.value = { ...EMPTY };
  tagList.value = [];
  Promise.all([
    farm2Request.submit('api/perftarget/' + encodeURIComponent(id), RequestTypeEnum.get, loadingFlag),
    loadTagOptions(),
  ]).then(([resp]) => {
    detail.value = (resp as DataResponse).data as TargetDetail;
    resolveTags();
  })
    .catch((msg: Error) => {
      //详情取不到（删除/无权限/网络）：提示并关窗，不留空壳
      notice.byError(msg.message);
      isOpenWin.value = false;
    })
    .finally(() => { loadingFlag.value = false; });
};

defineExpose({ openWin });
</script>
<style scoped>
.info-body {
  min-height: 120px;
}

/*标题：层级色竖条 + 大字名称（同对齐窗上下文卡片语言）*/
.info-head {
  display: flex;
  align-items: stretch;
  gap: 10px;
}

.level-bar {
  flex: none;
  width: 4px;
  border-radius: 2px;
}

.info-title {
  flex: 1;
  font-size: 17px;
  font-weight: 600;
  color: #2b3344;
  line-height: 1.5;
  word-break: break-word;
}

.info-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin: 12px 0 0 14px;
  font-size: 12px;
}

/*标签去边框，仅浅色底（避免像按钮）*/
.info-meta .el-tag,
.info-tags .el-tag {
  border-color: transparent;
}

/*状态：圆点+文字（替代 tag，更轻）*/
.state-dot {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.state-dot i {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.state-dot.state-on {
  color: var(--el-color-success);
}

.state-dot.state-on i {
  background: var(--el-color-success);
}

.state-dot.state-off {
  color: var(--el-text-color-secondary);
}

.state-dot.state-off i {
  background: var(--el-text-color-placeholder);
}

.info-bind {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--el-text-color-secondary);
}

.info-bind .el-icon {
  font-size: 13px;
}

/*meta 行内的直属指标数胶囊：同行贴右*/
.info-indicator-count {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-left: auto;
  padding: 3px 11px;
  border-radius: 12px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 12px;
  font-weight: 600;
}

.info-indicator-count .el-icon {
  font-size: 13px;
}

.info-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 12px 0 0 14px;
}

/*信息行：浅灰卡片内的图标+标签/值*/
.info-line {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
  padding: 9px 14px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  font-size: 13px;
}

.line-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex: none;
  color: var(--el-text-color-secondary);
}

.line-label .el-icon {
  font-size: 14px;
}

.line-value {
  color: var(--el-text-color-primary);
}

.line-sep {
  margin: 0 8px;
  color: var(--el-text-color-placeholder);
}

.desc-label {
  margin: 18px 0 8px;
  padding-bottom: 8px;
  border-bottom: 1px dashed var(--el-border-color-lighter);
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.info-content {
  min-height: 72px;
  padding: 12px 14px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  box-shadow: 0 1px 3px rgba(60, 80, 130, 0.05);
  font-size: 13px;
  line-height: 1.8;
  color: #444c5c;
  word-break: break-word;
}

.info-content.is-empty {
  color: var(--el-text-color-placeholder);
}

.info-content :deep(p) {
  margin: 4px 0;
}
</style>
