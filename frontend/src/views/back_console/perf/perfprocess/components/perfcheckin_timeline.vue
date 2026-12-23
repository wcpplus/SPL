<template>
  <div v-loading="loading" class="pc-timeline">
    <div v-if="mode === 'self' && !readonly" class="pc-ops">
      <el-button type="primary" plain size="small" icon="Plus" @click="openCreate()">登记过程沟通</el-button>
    </div>
    <el-alert v-if="readonly" type="info" :closable="false" show-icon class="pc-readonly-tip"
      title="考核周期已结束，过程沟通仅可查看" />
    <!--N6：加载失败组件内自吞显告警，绝不拖垮宿主页面（评分窗主功能优先）-->
    <el-alert v-if="loadError" type="warning" :closable="false" show-icon :title="loadError" />
    <el-empty v-else-if="!rows.length" description="暂无过程沟通记录" :image-size="60" />
    <el-timeline v-else>
      <el-timeline-item v-for="row in rows" :key="row.id"
        :timestamp="row.checkdate ? formatD8(row.checkdate) : formatD14(row.ctime)" placement="top"
        :type="row.riskflag === '1' ? 'danger' : 'primary'">
        <div class="pc-item" :class="{ 'pc-item--editable': mode === 'self' && !readonly }">
          <!--本人可写：操作按钮绝对定位贴右，与时间戳同行，不挤压标签/内容布局-->
          <span v-if="mode === 'self' && !readonly" class="pc-item-ops">
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-popconfirm title="确认删除该条过程沟通？删除后不可恢复。" @confirm="onDelete(row)">
              <template #reference>
                <el-button link type="danger" size="small">删除</el-button>
              </template>
            </el-popconfirm>
          </span>
          <!--标签行：无风险/进度任一标签才渲染，避免空 div 占位；右侧预留操作区宽度防重叠-->
          <div v-if="hasTags(row)" class="pc-item-tags">
            <el-tag v-if="row.riskflag === '1'" type="danger" size="small" effect="dark">有风险</el-tag>
            <el-tag v-if="row.progress != null" size="small" type="info" effect="plain">
              进度 {{ Number(row.progress).toFixed(2).replace(/\.?0+$/, '') }}%
            </el-tag>
          </div>
          <div class="pc-content">{{ row.content }}</div>
          <div class="pc-meta">登记于 {{ formatD14(row.ctime) }}</div>
        </div>
      </el-timeline-item>
    </el-timeline>

    <!--登记/编辑弹窗：灰画布白卡规范件（farm_section_dialog + farm_dialog_section）-->
    <Farm_section_dialog v-model="formOpen" :title="editingId ? '编辑过程沟通' : '登记过程沟通'"
      width="560px" :saving="saving" :save-text="editingId ? '保 存' : '登 记'" @save="onSave">
      <el-form label-position="top" class="pc-form">
        <Farm_dialog_section title="沟通信息">
          <el-form-item label="沟通日期" required>
            <el-date-picker v-model="form.checkdate" type="date" value-format="YYYYMMDD"
              :disabled-date="disableDate" :clearable="false" class="pc-date"
              placeholder="选择沟通日期（限考核周期内）" />
          </el-form-item>
          <el-form-item label="进度（%，可选）">
            <div class="pc-progress-row">
              <el-switch v-model="noProgress" active-text="暂不设置" inline-prompt
                class="pc-progress-switch" @change="onNoProgressToggle" />
              <!--暂不设置时整块隐藏，避免禁用态噪音；关闭开关才出现滑块，空值从 0 起步-->
              <template v-if="!noProgress">
                <el-slider v-model="form.progress" :min="0" :max="100" :step="1"
                  :format-tooltip="(v: number) => `${v}%`" class="pc-slider" />
                <span class="pc-slider-val">{{ form.progress ?? 0 }}%</span>
              </template>
            </div>
          </el-form-item>
          <el-form-item label="风险标记">
            <el-radio-group v-model="form.riskflag">
              <el-radio value="0">无风险</el-radio>
              <el-radio value="1">有风险</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="沟通内容" required>
            <el-input v-model="form.content" type="textarea" :rows="4" maxlength="1024" show-word-limit
              placeholder="记录本周推进、卡点与需要的支持" />
          </el-form-item>
        </Farm_dialog_section>
      </el-form>
    </Farm_section_dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import { CHECKIN_API, formatD14, formatD8, type CheckinSaveBody, type CheckinView } from '../utils/perfprocess';

type TimelineMode = 'self' | 'view' | 'admin';

const props = defineProps<{
  mode: TimelineMode;
  /** self/admin 模式必传 */
  sheetId?: string;
  /** view 模式必传（评分窗评价任务 ID） */
  etaskId?: string;
  /** 只读：self 模式下隐藏登记/编辑/删除（仅确认中/执行中/评价中 CSTATE∈2/3/4 可写，其余态只读），读仍走 mine 端点 */
  readonly?: boolean;
  /** 周期起止日 yyyyMMdd，传入则日期选择器限幅（服务端同尺子硬校） */
  cycleBegin?: string | null;
  cycleEnd?: string | null;
}>();

/** Date → yyyyMMdd */
const toD8 = (date: Date): string => {
  const m = `${date.getMonth() + 1}`.padStart(2, '0');
  const day = `${date.getDate()}`.padStart(2, '0');
  return `${date.getFullYear()}${m}${day}`;
};

/** 周期外日期禁选；未传区间=不做前端限制，服务端仍硬校 */
const disableDate = (date: Date): boolean => {
  const d8 = toD8(date);
  if (props.cycleBegin && d8 < props.cycleBegin) return true;
  if (props.cycleEnd && d8 > props.cycleEnd) return true;
  return false;
};

/** 标签行是否有可显内容：风险/进度标签皆无时不渲染，避免空 div 占位（操作按钮在独立行） */
const hasTags = (row: CheckinView): boolean =>
  row.riskflag === '1' || row.progress != null;

const loading = ref(false);
const saving = ref(false);
const rows = ref<CheckinView[]>([]);
const loadError = ref('');

const formOpen = ref(false);
const editingId = ref('');
const form = ref<CheckinSaveBody>({ sheetId: '', progress: null, riskflag: '0', content: '' });
/** 滑块表达不了 null：开关=暂不设置进度，开启时滑块禁用、提交 null */
const noProgress = ref(true);

/** 关闭"暂不设置"时，空值回落到 0，保证滑块有合法起点 */
const onNoProgressToggle = (val: boolean | string | number): void => {
  if (!val && form.value.progress == null) {
    form.value.progress = 0;
  }
};

/** 按模式选读端点：self=mine 属主硬条、view=评价人硬条、admin=点码层无属主条 */
const loadUrl = computed(() => {
  if (props.mode === 'view') {
    return props.etaskId ? CHECKIN_API.view(props.etaskId) : '';
  }
  return props.sheetId ? CHECKIN_API.list(props.sheetId) : '';
});
/** self 走 mine 而非 list（点码不同） */
const selfUrl = computed(() => (props.sheetId ? CHECKIN_API.mine(props.sheetId) : ''));

const reload = async (): Promise<void> => {
  const url = props.mode === 'self' ? selfUrl.value : loadUrl.value;
  if (!url) {
    rows.value = [];
    return;
  }
  loading.value = true;
  loadError.value = '';
  try {
    const resp = await farm2Request.submit(url, RequestTypeEnum.get, undefined);
    rows.value = ((resp as DataResponse).data as CheckinView[]) ?? [];
  } catch (e) {
    //N6：自吞错误显空态告警，不向宿主抛
    loadError.value = `过程沟通加载失败：${(e as Error).message}`;
    rows.value = [];
  } finally {
    loading.value = false;
  }
};

const openCreate = (): void => {
  editingId.value = '';
  noProgress.value = true;
  //默认当天；当天若落在周期区间外（极少见的补录场景），交给选择器限幅+后端硬校
  form.value = {
    sheetId: props.sheetId ?? '', checkdate: toD8(new Date()),
    progress: null, riskflag: '0', content: '',
  };
  formOpen.value = true;
};

const openEdit = (row: CheckinView): void => {
  editingId.value = row.id;
  noProgress.value = row.progress == null;
  form.value = {
    sheetId: row.sheetid,
    checkdate: row.checkdate ?? toD8(new Date()),
    progress: row.progress ?? null,
    riskflag: row.riskflag ?? '0',
    content: row.content,
  };
  formOpen.value = true;
};

const onSave = async (): Promise<void> => {
  if (!form.value.content || !form.value.content.trim()) {
    notice.byError('沟通内容不能为空');
    return;
  }
  if (form.value.content.trim().length > 1024) {
    notice.byError('沟通内容不能超过 1024 字');
    return;
  }
  saving.value = true;
  try {
    const body: CheckinSaveBody = {
      sheetId: form.value.sheetId,
      checkdate: form.value.checkdate ?? null,
      //"暂不设置"开启时恒传 null（编辑场景即清空），关闭时取滑块整数
      progress: noProgress.value ? null : form.value.progress,
      riskflag: form.value.riskflag ?? '0',
      content: form.value.content.trim(),
    };
    if (editingId.value) {
      await farm2Request.submit(CHECKIN_API.edit(editingId.value), RequestTypeEnum.put, saving, body);
      notice.bySuccess('过程沟通已更新');
    } else {
      await farm2Request.submit(CHECKIN_API.add, RequestTypeEnum.post, saving, body);
      notice.bySuccess('过程沟通已登记');
    }
    formOpen.value = false;
    await reload();
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    saving.value = false;
  }
};

const onDelete = async (row: CheckinView): Promise<void> => {
  try {
    await farm2Request.submit(CHECKIN_API.del(row.id), RequestTypeEnum.delete, undefined);
    notice.bySuccess('过程沟通已删除');
    await reload();
  } catch (e) {
    notice.byError((e as Error).message);
  }
};

watch(() => [props.sheetId, props.etaskId, props.mode], reload, { immediate: true });

defineExpose({ reload });
</script>

<style scoped>
.pc-timeline {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pc-ops {
  display: flex;
  justify-content: flex-end;
}

.pc-item {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 6px;
  /*给绝对定位的操作按钮预留高度，避免与时间戳/首行内容重叠*/
  min-height: 24px;
  padding-bottom: 4px;
}

.pc-item-tags {
  display: flex;
  align-items: center;
  gap: 12px;
}

/*标签间距兜底：不依赖容器 gap，相邻标签强制 12px*/
.pc-item-tags .el-tag + .el-tag {
  margin-left: 12px;
}

/*可操作态：内容整体右缩，给绝对定位的编辑/删除按钮留位，长文本自动换行不压按钮*/
.pc-item--editable .pc-item-tags,
.pc-item--editable .pc-content,
.pc-item--editable .pc-meta {
  padding-right: 96px;
}

/*操作按钮绝对定位贴右上（与时间戳同行），不参与文档流，按钮永远靠右不被挤到左边*/
.pc-item-ops {
  position: absolute;
  top: -2px;
  right: 0;
  display: inline-flex;
  gap: 8px;
}

.pc-content {
  font-size: 13px;
  line-height: 1.6;
  color: var(--el-text-color-regular);
  white-space: pre-wrap;
  word-break: break-word;
}

.pc-progress-row {
  display: flex;
  align-items: center;
  gap: 16px;
  width: 100%;
}

.pc-progress-switch {
  flex: none;
}

.pc-slider {
  flex: 1;
  min-width: 0;
}

.pc-slider-val {
  flex: none;
  min-width: 48px;
  text-align: right;
  font-weight: 600;
  color: var(--el-color-primary);
}

.pc-readonly-tip {
  margin-bottom: 4px;
}

.pc-date {
  width: 220px;
}

.pc-meta {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
