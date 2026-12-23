<template>
  <!--F7-S3 刀7 共评重开小窗（嵌套白底 el-dialog）：
      环评重开走 ElMessageBox 原因提示即可；共评重开承载日期选择器，后端 yyyyMMdd 归一当日 23:59:59。
      关窗态（WSTATE=3）：日期必填，窗口 3→2；开窗态（WSTATE=2）：日期可选，留空不改期限，
      给值则顺带调整本单元窗口截止日（复用改期 SQL，对全单元生效）。
      挂账1（2026-11-20）：显当前窗口截止日+单元级副作用警示——窗口按单元共用，
      新截止日影响该单元全部任务而非仅本任务。-->
  <el-dialog :model-value="modelValue" title="共评任务重开" width="min(560px, 100vw - 16px)"
    append-to-body :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)">
    <el-form label-width="124px" @submit.prevent>
      <el-form-item label="被评人">
        <span>{{ objName || row?.SHEETID || '—' }}</span>
      </el-form-item>
      <el-form-item label="评价人通道">
        <span>{{ unitName || row?.UNITID || '—' }}</span>
      </el-form-item>
      <el-form-item label="当前窗口截止日">
        <span>{{ displayCurrentWinEnd }}</span>
      </el-form-item>
      <!--关窗态必填（窗口 3→2）；开窗态可选——留空不改期限，选了就顺带调整本单元窗口截止日（挂账1）-->
      <el-form-item label="新窗口截止日" :required="windowClosed">
        <el-date-picker v-model="winEnd" type="date" value-format="YYYYMMDD"
          :disabled-date="disabledFutureDate" :clearable="!windowClosed"
          :placeholder="windowClosed ? '选择晚于今天的日期' : '留空则不改期限，选择则顺带调整截止日'"
          class="srw-date" />
      </el-form-item>
      <el-form-item label="重开说明">
        <el-input v-model="reason" type="textarea" :rows="3" maxlength="512" show-word-limit
          placeholder="可选，例如：请补充关键事例后重新共评；留空将清空原有备注" />
      </el-form-item>
    </el-form>

    <!--单元级副作用明示（挂账1：任务级操作携带单元级影响，必须让管理员在提交前看见）。
        外包普通 div 管缩进：el-alert 根元素自带 width:100%，直接加 margin-left 会撑破弹窗右边界-->
    <div v-if="windowClosed" class="srw-warn-wrap">
      <el-alert type="warning" :closable="false" show-icon
        title="新截止日对该评价人单元的全部评价任务生效（不是只影响本任务）；本单元之后再重开其他任务将共用这一期限、不再询问日期。" />
    </div>
    <div v-else-if="winEnd" class="srw-warn-wrap">
      <el-alert type="info" :closable="false" show-icon
        title="将同时把本单元窗口截止日调整为所选日期，对该单元全部评价任务生效；留空则保持当前期限不变。" />
    </div>
    <div class="srw-hint">
      <template v-if="windowClosed">
        重开后任务转回待评价，同事务按考核表+共评组解冻已定格内容并以新截止日重开窗口（当天即拒，截止时间归一当日 23:59:59）。
      </template>
      <template v-else>
        窗口仍在开放期：重开后任务转回待评价，共评当前值原样保留；上面留空则截止时间不变（当前截止日 {{ displayCurrentWinEnd }}），选择日期则顺带调整本单元窗口截止日，对全单元生效。
      </template>
      共评值不随重开删除，历史旧值可查审计。
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!row || (windowClosed && !winEnd)"
        @click="submit">确认重开</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
//F7-S3 刀7：统一重开端点 api/perfetask/reopen（090）+共评专用 newWinEnd 字段。
import { computed, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { ETASK_API, fmtDateTime14, type EtaskRow, type ReopenBody } from '../../perfetask/utils/perfetask';

const props = defineProps<{
  modelValue: boolean;
  /** 源任务行 */
  row: EtaskRow | null;
  /** 所属窗口是否已关（已关=新截止日必填；仍开=日期可选，留空不动窗口、给值顺带改期） */
  windowClosed: boolean;
  objName: string;
  unitName: string;
  /** 该单元窗口当前截止日（yyyyMMddHHmmss），无窗口行时为空显占位 */
  currentWinEnd?: string | null;
}>();
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'saved'): void;
}>();

/** yyyyMMdd 8 位日期串（el-date-picker value-format 保证） */
const winEnd = ref('');
const reason = ref('');
const saving = ref(false);

/** 单元窗口当前截止日（14 位时间串→可读格式），让管理员对照旧期限再选新日期 */
const displayCurrentWinEnd = computed(() => fmtDateTime14(props.currentWinEnd) || '—');

//每次开窗复位，防对陈旧行带过上一轮输入
watch(() => props.modelValue, (open) => {
  if (open) {
    winEnd.value = '';
    reason.value = '';
  }
});

/** 严格未来日：今天及过去全部禁选（与后端 normalizeFutureWinEnd 同尺） */
function disabledFutureDate(date: Date): boolean {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return date.getTime() <= today.getTime();
}

function submit() {
  if (!props.row) {
    return;
  }
  if (props.windowClosed && !winEnd.value) {
    notice.byError('请选择新的窗口截止日');
    return;
  }
  const body: ReopenBody = {
    id: props.row.ID,
    reason: reason.value.trim() || null,
    //关窗态必填（上方已闸）；开窗态留空=null 不改期限，有值=顺带调整本单元窗口截止日
    newWinEnd: winEnd.value || null,
  };
  saving.value = true;
  farm2Request.submit(ETASK_API.reopen, RequestTypeEnum.post, saving, body)
    .then(() => {
      notice.bySuccess('已重开，任务转回待评价（记入审计）');
      emit('update:modelValue', false);
      emit('saved');
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { saving.value = false; });
}
</script>

<style scoped>
.srw-date {
  width: 220px;
}

.srw-warn-wrap {
  padding-left: 124px;
  margin-bottom: 10px;
}

.srw-hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.7;
  padding-left: 124px;
}
</style>
