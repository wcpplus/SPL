<template>
  <!--D-50 指定/改派评价人（嵌套白底 el-dialog；集合编辑式：回显单元全部在评真人票，差量提交）-->
  <el-dialog :model-value="modelValue" title="指定评价人"
    width="min(560px, 100vw - 16px)" append-to-body :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)">
    <el-form label-width="92px" @submit.prevent v-loading="loading">
      <el-form-item label="被评人">
        <span>{{ objName }}</span>
      </el-form-item>
      <el-form-item label="评价人单元">
        <span>{{ unitName }}</span>
      </el-form-item>
      <el-form-item label="评价人" required>
        <div class="eaw-tags">
          <template v-for="p in raters" :key="p.raterKey">
            <!--已交 tag 不可移除（服务端同硬拦），灰色与可移除待评 tag 区分-->
            <el-tag v-if="p.tstate === '2'" type="info" effect="plain" disable-transitions>
              {{ p.raterName }}（{{ p.raterKey }}）·已交
            </el-tag>
            <el-tag v-else closable disable-transitions @close="removeRater(p.raterKey)">
              {{ p.raterName }}（{{ p.raterKey }}）
            </el-tag>
          </template>
          <el-button type="primary" plain icon="Plus" @click="userRef?.openWin(true)">选择人员</el-button>
        </div>
      </el-form-item>
    </el-form>
    <div class="eaw-hint">
      编辑的是该单元的完整评价人集合：移除待评人即撤除其未交任务，新增人员立即物化待评任务；
      已交评价人不可移除（如需更换请先在评价任务列表退回）；至少保留一人，无人可评请走失败台账「人工跳过」。
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!raters.length" @click="submit">确认提交</el-button>
    </template>
    <Localuser_choose ref="userRef" :choose-handle="onUsersChosen" />
  </el-dialog>
</template>

<script setup lang="ts">
//D-50：GET unit-raters 回显 + POST assign 差量提交；086 点码在按钮显隐与后端注解双闸。
import { ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import {
  ETASK_API,
  type EtaskAssignResult,
  type UnitRaterView,
  type AssignRatersBody,
} from '../../perfetask/utils/perfetask';

const props = defineProps<{
  modelValue: boolean;
  /** 锚点票 ID（同单元任意票行均可） */
  anchorId: string;
  /** 被评人姓名（父组件考核表简表映射，缺失时父层传 ID） */
  objName: string;
  /** 评价人单元名 */
  unitName: string;
}>();
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'saved'): void;
}>();

const userRef = ref<InstanceType<typeof Localuser_choose>>();
const raters = ref<UnitRaterView[]>([]);
const loading = ref(false);
const saving = ref(false);

//每次开窗重新拉取该单元在评真人票（待评可移除/已交灰色锁定），避免陈旧回显
watch(() => props.modelValue, (open) => {
  if (!open) {
    return;
  }
  raters.value = [];
  loading.value = true;
  farm2Request.submit(ETASK_API.unitRaters(props.anchorId), RequestTypeEnum.get, loading)
    .then((resp: unknown) => {
      const data = (resp as DataResponse).data as UnitRaterView[];
      raters.value = data ?? [];
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loading.value = false; });
});

function onUsersChosen(logins: string[]) {
  for (const login of logins) {
    if (raters.value.some((p) => p.raterKey === login)) {
      continue;
    }
    //新选人员按待评形态入列；若其在该单元有关闭票，服务端差量自动走 4→1 重开
    raters.value.push({ etaskId: '', raterKey: login, raterName: login, tstate: '1' });
    loadUserName(login);
  }
}

function removeRater(login: string) {
  //双保险：已交票不允许移除（UI 已不提供关闭钮）
  raters.value = raters.value.filter((p) => !(p.raterKey === login && p.tstate !== '2'));
}

function loadUserName(login: string) {
  farm2Request.search('api/localuser/query',
    { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: login, compara: '=' }] } as unknown as DataQuery)
    .then((result: DataResult) => {
      const row = (result.data as { NAME?: string }[])[0];
      if (row?.NAME) {
        const target = raters.value.find((p) => p.raterKey === login);
        if (target) {
          target.raterName = row.NAME;
        }
      }
    }).catch(() => { /*回退登录名*/ });
}

function submit() {
  if (!raters.value.length) {
    return;
  }
  const body: AssignRatersBody = {
    id: props.anchorId,
    raterkeys: raters.value.map((p) => p.raterKey),
  };
  saving.value = true;
  farm2Request.submit(ETASK_API.assign, RequestTypeEnum.post, saving, body)
    .then((resp: unknown) => {
      const r = (resp as DataResponse).data as EtaskAssignResult;
      if (r && (r.etaskAdded || r.etaskRemoved || r.etaskReopened || r.placeholderRemoved)) {
        notice.bySuccess(`已保存：新建任务 ${r.etaskAdded}、撤除 ${r.etaskRemoved}、重开 ${r.etaskReopened}、跳过占位收口 ${r.placeholderRemoved}`);
      } else {
        notice.byInfo('评价人集合无变化，未产生任务调整');
      }
      emit('update:modelValue', false);
      emit('saved');
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { saving.value = false; });
}
</script>

<style scoped>
.eaw-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}
.eaw-hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  padding-left: 92px;
  line-height: 1.6;
}
</style>
