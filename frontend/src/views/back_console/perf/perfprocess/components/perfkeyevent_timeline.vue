<template>
  <div v-loading="loading" class="pe-timeline">
    <div v-if="mode === 'admin' && canAdd" class="pe-ops">
      <el-button type="primary" plain size="small" icon="Plus" @click="openCreate()">登记关键事件</el-button>
    </div>
    <!--N6：加载失败组件内自吞，不拖垮评分窗/抽屉宿主-->
    <el-alert v-if="loadError" type="warning" :closable="false" show-icon :title="loadError" />
    <el-empty v-else-if="!rows.length" description="暂无关键事件" :image-size="60" />
    <el-timeline v-else>
      <el-timeline-item v-for="row in rows" :key="row.id" :timestamp="formatD8(row.eventdate)" placement="top"
        :type="row.polarity === '1' ? 'success' : 'danger'">
        <div class="pe-item">
          <div class="pe-item-head">
            <el-tag :type="polarityTag(row.polarity)" size="small" effect="dark">
              {{ POLARITY_LABEL[row.polarity] ?? '极性未设' }}
            </el-tag>
            <el-tag size="small" type="info" effect="plain">{{ eventtypeName(row.eventtype) }}</el-tag>
            <!--事件等级 UI 隐藏（B8：后端恒默认 1，列/引擎 minLevel 能力保留，将来恢复控件即可）-->
            <!--admin 持 edit/del 点码才显按钮（L2：按钮细控，后端同名点码硬拦）；操作区贴右-->
            <span v-if="mode === 'admin' && (canEdit || canDelete)" class="pe-ops">
              <el-button v-if="canEdit" link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
              <el-popconfirm v-if="canDelete" title="确认删除该关键事件？删除会留审计记录。"
                @confirm="onDelete(row)">
                <template #reference>
                  <el-button link type="danger" size="small">删除</el-button>
                </template>
              </el-popconfirm>
            </span>
          </div>
          <div class="pe-content">{{ row.content }}</div>
          <div class="pe-meta">登记人 {{ row.cuserkey || '—' }} · {{ formatD14(row.ctime) }}</div>
        </div>
      </el-timeline-item>
    </el-timeline>

    <!--登记/编辑弹窗：灰画布白卡规范件；编辑复用同表单预填，保存按 editingId 分流 PUT/POST-->
    <Farm_section_dialog v-model="formOpen" :title="editingId ? '编辑关键事件' : '登记关键事件'"
      width="600px" :saving="saving" :save-text="editingId ? '保 存' : '登 记'" @save="onSave">
      <el-form label-position="top" class="pe-form">
        <Farm_dialog_section title="事件信息">
          <el-form-item label="事件发生日" required>
            <el-date-picker v-model="form.eventdate" type="date" value-format="YYYYMMDD"
              :disabled-date="disableDate" :clearable="false" class="pe-date"
              placeholder="选择日期（限考核周期内）" />
          </el-form-item>
          <el-form-item label="极性" required>
            <el-radio-group v-model="form.polarity">
              <el-radio value="1">正向（功）</el-radio>
              <el-radio value="2">负向（过）</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="事件类型">
            <el-select v-model="form.eventtype" class="pe-type" @change="onTypeChange">
              <el-option v-for="t in typeOptions" :key="t.code" :label="t.name" :value="t.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="事件内容" required>
            <el-input v-model="form.content" type="textarea" :rows="4" maxlength="1024" show-word-limit
              placeholder="描述事件经过与影响" />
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
import { usePermission } from '@/hook/usePermission';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import {
  KEYEVENT_API, POLARITY_LABEL, eventtypeName, formatD14, formatD8, loadKeyeventTypes,
  polarityTag, type KeyeventSaveBody, type KeyeventTypeOption, type KeyeventView,
} from '../utils/perfprocess';

type TimelineMode = 'view' | 'admin';

const props = defineProps<{
  mode: TimelineMode;
  /** admin 模式必传 */
  sheetId?: string;
  /** view 模式必传（评分窗评价任务 ID） */
  etaskId?: string;
  /** 周期区间 yyyyMMdd，传入则日期选择器限选（服务端同尺子硬校） */
  cycleBegin?: string | null;
  cycleEnd?: string | null;
}>();

const { hasPerm } = usePermission();
const canAdd = computed(() => hasPerm('perfKeyevent.add'));
const canEdit = computed(() => hasPerm('perfKeyevent.edit'));
const canDelete = computed(() => hasPerm('perfKeyevent.del'));

const loading = ref(false);
const saving = ref(false);
const rows = ref<KeyeventView[]>([]);
const loadError = ref('');
const typeOptions = ref<KeyeventTypeOption[]>([]);

const formOpen = ref(false);
const editingId = ref('');
//B8：eventlevel  UI 隐藏，表单不再采集，后端空值归一默认 1（列与引擎 minLevel 能力保留）
const form = ref<KeyeventSaveBody>({
  sheetId: '', eventdate: '', polarity: '1', eventtype: 'NONE', content: '',
});

const loadUrl = computed(() => {
  if (props.mode === 'view') {
    return props.etaskId ? KEYEVENT_API.view(props.etaskId) : '';
  }
  return props.sheetId ? KEYEVENT_API.list(props.sheetId) : '';
});

const reload = async (): Promise<void> => {
  if (!loadUrl.value) {
    rows.value = [];
    return;
  }
  loading.value = true;
  loadError.value = '';
  try {
    const resp = await farm2Request.submit(loadUrl.value, RequestTypeEnum.get, undefined);
    rows.value = ((resp as DataResponse).data as KeyeventView[]) ?? [];
  } catch (e) {
    loadError.value = `关键事件加载失败：${(e as Error).message}`;
    rows.value = [];
  } finally {
    loading.value = false;
  }
};

/** 周期外日期禁选（未传区间=不做前端限制，服务端仍硬校） */
const disableDate = (date: Date): boolean => {
  const toD8 = (d: Date): string => {
    const y = d.getFullYear();
    const m = `${d.getMonth() + 1}`.padStart(2, '0');
    const day = `${d.getDate()}`.padStart(2, '0');
    return `${y}${m}${day}`;
  };
  const d8 = toD8(date);
  if (props.cycleBegin && d8 < props.cycleBegin) {
    return true;
  }
  if (props.cycleEnd && d8 > props.cycleEnd) {
    return true;
  }
  return false;
};

const openCreate = async (): Promise<void> => {
  editingId.value = '';
  form.value = {
    sheetId: props.sheetId ?? '', eventdate: '', polarity: '1',
    eventtype: 'NONE', content: '',
  };
  if (!typeOptions.value.length) {
    typeOptions.value = await loadKeyeventTypes();
  }
  formOpen.value = true;
};

const openEdit = async (row: KeyeventView): Promise<void> => {
  editingId.value = row.id;
  form.value = {
    sheetId: row.sheetid,
    eventdate: row.eventdate,
    polarity: row.polarity,
    eventtype: row.eventtype || 'NONE',
    content: row.content,
  };
  if (!typeOptions.value.length) {
    typeOptions.value = await loadKeyeventTypes();
  }
  formOpen.value = true;
};

/** A6：选带默认极性的类型时联动（NONE 无默认，不覆盖手选） */
const onTypeChange = (code: string): void => {
  const opt = typeOptions.value.find((t) => t.code === code);
  if (opt?.polarity) {
    form.value.polarity = opt.polarity;
  }
};

const onSave = async (): Promise<void> => {
  if (!form.value.eventdate || form.value.eventdate.length !== 8) {
    notice.byError('请选择合法的事件发生日');
    return;
  }
  if (!form.value.polarity) {
    notice.byError('请选择事件极性');
    return;
  }
  if (!form.value.content || !form.value.content.trim()) {
    notice.byError('事件内容不能为空');
    return;
  }
  if (form.value.content.trim().length > 1024) {
    notice.byError('事件内容不能超过 1024 字');
    return;
  }
  saving.value = true;
  try {
    const body: KeyeventSaveBody = {
      sheetId: form.value.sheetId || props.sheetId || '',
      eventdate: form.value.eventdate,
      polarity: form.value.polarity,
      eventtype: form.value.eventtype || 'NONE',
      //eventlevel 不传：服务端空值归一默认 1（B8 UI 隐藏，列保留）
      content: form.value.content.trim(),
    };
    if (editingId.value) {
      await farm2Request.submit(KEYEVENT_API.edit(editingId.value), RequestTypeEnum.put, saving, body);
      notice.bySuccess('关键事件已更新');
    } else {
      await farm2Request.submit(KEYEVENT_API.add, RequestTypeEnum.post, saving, body);
      notice.bySuccess('关键事件已登记');
    }
    formOpen.value = false;
    await reload();
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    saving.value = false;
  }
};

const onDelete = async (row: KeyeventView): Promise<void> => {
  try {
    await farm2Request.submit(KEYEVENT_API.del(row.id), RequestTypeEnum.delete, undefined);
    notice.bySuccess('关键事件已删除');
    await reload();
  } catch (e) {
    notice.byError((e as Error).message);
  }
};

watch(() => [props.sheetId, props.etaskId, props.mode], reload, { immediate: true });

defineExpose({ reload });
</script>

<style scoped>
.pe-timeline {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pe-ops {
  display: flex;
  justify-content: flex-end;
}

.pe-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-bottom: 4px;
}

.pe-item-head {
  display: flex;
  align-items: center;
  gap: 0px;
}

/*标签间距与 check-in 时间线统一，相邻标签强制 12px 兜底*/
.pe-item-head .el-tag + .el-tag {
  margin-left: 12px;
}

/*编辑/删除操作区贴右，与标签间留 12px*/
.pe-ops {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex: none;
}

.pe-content {
  font-size: 13px;
  line-height: 1.6;
  color: var(--el-text-color-regular);
  white-space: pre-wrap;
  word-break: break-word;
}

.pe-meta {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.pe-date {
  width: 220px;
}

.pe-type {
  width: 260px;
}
</style>
