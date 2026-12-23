<template>
  <!--事件记录录入体（2026-11-27）：测试数据录入窗的人级特殊页（不挂分组，固定沉底）。
      写的是测试套人档案 events，试算 has_event/event_count 条件与「无事件档」列同源消费。
      事件类型字典点选（NONE 普通功过引擎永不命中条件，不列出）；字典外历史值红项保留不丢。-->
  <div class="gte">
    <div class="gte-intro">
      这里录的是<b>模拟用</b>关键事件，分档规则里的 has_event / event_count 条件会消费它；
    </div>
    <!--列标题：有事件行才显示（空态隐藏，避免标题孤悬）；宽度与下方录入行同 class 对齐；后三列问号悬停看白话说明-->
    <div v-if="rows.length > 0" class="gte-head">
      <span class="gte-type">事件类型</span>
      <span class="gte-key">标识 key
        <el-tooltip placement="top" effect="light">
          <template #content>
            <div style="max-width: 300px; line-height: 1.6;">
              同一事件类型下区分具体事项，比如处罚下分 safety（安全事故）、finance（财务差错）。
              规则写 has_event('PUNISH','safety') 时按它精确匹配；不需要细分就留空。
            </div>
          </template>
          <el-icon class="gte-q"><InfoFilled /></el-icon>
        </el-tooltip>
      </span>
      <span class="gte-level">等级
        <el-tooltip placement="top" effect="light">
          <template #content>
            <div style="max-width: 300px; line-height: 1.6;">
              数字越大越严重。规则第三参「最低等级」用它：事件等级 ≥ 规则要求值才算命中，
              比如规则写 has_event('PUNISH','safety',3)，就得录一条等级 3 及以上的事件。
            </div>
          </template>
          <el-icon class="gte-q"><InfoFilled /></el-icon>
        </el-tooltip>
      </span>
      <span class="gte-date">发生日期
        <el-tooltip placement="top" effect="light">
          <template #content>
            <div style="max-width: 300px; line-height: 1.6;">
              事件发生的日期，目前只作留档查看，不参与 has_event / event_count 的条件判断。
            </div>
          </template>
          <el-icon class="gte-q"><InfoFilled /></el-icon>
        </el-tooltip>
      </span>
      <span class="gte-op" />
    </div>
    <div class="gte-rows">
      <div v-for="(ev, i) in rows" :key="i" class="gte-row">
        <el-select v-model="ev.type" filterable placeholder="事件类型" class="gte-type">
          <el-option v-for="t in typeOptions" :key="t.code" :label="t.name" :value="t.code" />
          <el-option v-for="code in orphanTypes" :key="'orphan-' + code"
            :label="`${code}（字典外，条件不会命中）`" :value="code" class="gte-orphan-opt" />
        </el-select>
        <el-input v-model="ev.key" maxlength="64" placeholder="标识 key（可选）" class="gte-key" />
        <el-input-number v-model="ev.level" :controls="false" :min="0" :precision="0"
          placeholder="等级" class="gte-level" />
        <el-date-picker v-model="ev.date" type="date" value-format="YYYYMMDD"
          placeholder="发生日期" class="gte-date" />
        <el-button link type="danger" size="small" @click="rows.splice(i, 1)">删</el-button>
      </div>
      <el-button v-if="rows.length === 0" link type="success" size="small"
        class="gte-add" @click="addRow">＋ 加事件</el-button>
      <span v-else class="gte-add" @click="addRow">＋ 加事件</span>
    </div>
    <div v-if="orphanTypes.length > 0" class="gte-orphan-tip">
      有字典外的历史事件类型（红色项）：引擎按英文码精确匹配，这类值不会命中任何事件条件，建议重选字典类型。
    </div>
    <div class="gtr-save">
      <el-button type="success" :loading="saving" @click="saveGroup">存入测试数据</el-button>
    </div>
  </div>
</template>
<script setup lang="ts">
//--------------------------------------------------------------------------------------------------
//事件记录录入体：宿主 perf_test_entry_win 以 kind='event' 装入（groupId=固定伪 id __event__）。
//保存走 utils/perfTdata.patchPersonEvents（读全档→只换本人 events→存回），与人档案表单同一链路。
import { ref, computed, watch } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import notice from '@/components/msg/FarmNotice';
import { loadKeyeventTypes, type KeyeventTypeOption }
  from '../../perfprocess/utils/perfprocess';
import { patchPersonEvents, type TdataEvent } from '../utils/perfTdata';

interface EventRow {
  type: string;
  key: string;
  level: number | null;
  date: string;
}

/**宿主 init 入参（壳子 EntryTab.params 子集；groupId 对人级事件无意义，固定空串）*/
interface EventEntryInit {
  ctx: { tdataId: string; groupId: string };
  personCtx: { person: string; events?: TdataEvent[] };
}

const emit = defineEmits<{ saved: []; 'count-change': [number] }>();

const saving = ref(false);
const tdataId = ref('');
const person = ref('');
const rows = ref<EventRow[]>([]);
/**事件字典（模块级缓存，多体共用一次请求）；NONE 不参与条件，不列出*/
const typeOptions = ref<KeyeventTypeOption[]>([]);

/**窗内增删行实时通知壳子刷新页签计数（初始条数由 init 末尾主动发一次，避免 setup 期 0 覆盖）*/
watch(() => rows.value.length, (n) => emit('count-change', n));

/**字典外的历史类型码（旧手敲值等）：补临时红项保回显，不静默丢值*/
const orphanTypes = computed<string[]>(() => {
  const known = new Set(typeOptions.value.map((t) => t.code));
  return [...new Set(rows.value.map((r) => r.type).filter((t) => t && !known.has(t)))];
});

const addRow = (): void => {
  rows.value.push({ type: '', key: '', level: null, date: '' });
};

const init = async (p: EventEntryInit): Promise<void> => {
  tdataId.value = p.ctx.tdataId;
  person.value = p.personCtx.person;
  typeOptions.value = (await loadKeyeventTypes()).filter((t) => t.code !== 'NONE');
  rows.value = (p.personCtx.events || []).map((e) => ({
    type: String(e.type || ''),
    key: String(e.key || ''),
    level: e.level != null ? Number(e.level) : null,
    date: e.date ? String(e.date) : '',
  }));
  //初始条数主动发一次（壳子开窗时也有同值兜底，这里保证重开/换数据后计数一致）
  emit('count-change', rows.value.length);
};

/**存入：空 type 行整行空白剔除、带其他字段的报错位；返回真假配合宿主一键全存串行中断*/
const saveGroup = async (): Promise<boolean> => {
  const kept: EventRow[] = [];
  for (let i = 0; i < rows.value.length; i++) {
    const r = rows.value[i];
    if (!r.type.trim()) {
      if (r.key.trim() || r.level != null || r.date.trim()) {
        notice.byError(`第 ${i + 1} 行没有选择事件类型，请补选或整行删除`);
        return false;
      }
      continue;
    }
    kept.push(r);
  }
  const events: TdataEvent[] = kept.map((e) => ({
    type: e.type.trim(),
    ...(e.key.trim() ? { key: e.key.trim() } : {}),
    ...(e.level != null ? { level: e.level } : {}),
    ...(e.date.trim() ? { date: e.date.trim() } : {}),
  }));
  saving.value = true;
  try {
    await patchPersonEvents(tdataId.value, person.value, events);
    notice.bySuccess('事件记录已存入，重新运算后可看到档位变化');
    emit('saved');
    return true;
  } catch (msg) {
    notice.byError((msg as Error).message);
    return false;
  } finally {
    saving.value = false;
  }
};

defineExpose({ init, saveGroup });
</script>
<style scoped>
.gte-intro {
  margin-bottom: 12px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
  background: var(--el-fill-color-light);
  border-radius: 6px;
}
.gte-rows { display: flex; flex-direction: column; gap: 6px; }
/*列标题行：宽度与 .gte-row 各列同 class 对齐*/
.gte-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 4px;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
}
.gte-op { width: 32px; flex: none; }
.gte-q {
  margin-left: 3px;
  font-size: 14px;
  color: var(--el-text-color-placeholder);
  cursor: help;
  vertical-align: -2px;
}
.gte-q:hover { color: var(--el-color-primary); }
.gte-row { display: flex; align-items: center; gap: 6px; }
.gte-type { width: 190px; flex: none; }
.gte-key { width: 150px; flex: none; }
.gte-level { width: 80px; flex: none; }
.gte-date { width: 150px; flex: none; }
.gte-add {
  align-self: flex-start;
  font-size: 14px;
  color: var(--el-color-success);
  cursor: pointer;
}
/*el-button 加 gte-add 后压掉 EP 按钮的 stretch，与 span 形态同位置靠左*/
.el-button.gte-add { margin-left: 0; }
.gte-empty {
  margin-top: 6px;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
.gte-orphan-tip {
  margin-top: 10px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-color-danger);
}
/*存入按钮行与其余三体同构（类名沿用 gtr-save）*/
.gtr-save {
  display: flex;
  justify-content: flex-end;
  padding-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
  margin-top: 12px;
}
</style>
<style>
/*teleport 下拉项在 body 下，scoped 选不中；唯一类名限定防穿透*/
.gte-orphan-opt { color: var(--el-color-danger); }
</style>
