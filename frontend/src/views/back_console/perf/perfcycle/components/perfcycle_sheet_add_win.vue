<template>
  <!--花名册补建小窗（P4-F1-5）：选人+特殊处理类型；小维护窗白底 el-dialog 规范-->
  <el-dialog v-model="visible" title="补建考核对象" width="min(560px, 100vw - 16px)" append-to-body
    :close-on-click-modal="false">
    <el-alert type="info" :closable="false" show-icon class="pa-alert">
      <template #title>
        补建者按当前时点重新快照机构/主岗/上级；360 名单只同步未关窗的评价组；
        默认按特殊处理加入（不参与本期定档），原因可在下拉中改选，也可改回正常全程参与。
      </template>
    </el-alert>
    <el-form label-width="110px" class="pa-form">
      <el-form-item label="考核对象" required>
        <div class="pa-picked">
          <el-tag v-for="p in picked" :key="p.login" closable size="small" class="pa-tag"
            @close="removePicked(p.login)">
            {{ p.name || p.login }}
          </el-tag>
          <el-button size="small" plain icon="Plus" @click="openUserChoose()">选择人员</el-button>
        </div>
      </el-form-item>
      <el-form-item label="特殊处理">
        <el-select v-model="exempttype" style="width: 220px">
          <el-option v-for="o in exemptOptions" :key="o.keyid" :label="o.name" :value="o.keyid" />
        </el-select>
        <div class="pa-tip">中途加入建议保持特殊处理；选「正常」将按周期当前阶段进入常规流程</div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="creating" :disabled="!picked.length" @click="doCreate()">
        补建（{{ picked.length }} 人）
      </el-button>
    </template>
  </el-dialog>
  <Localuser_choose ref="userChooseRef" :choose-handle="onUsersChosen" />
</template>

<script setup lang="ts">
//花名册补建（P4-F1-5）：POST api/perfsheet/create；结果提示含已关窗跳过组清单
import { ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import {
  EXEMPT_KEY_OTHER, FALLBACK_EXEMPT_OPTIONS, loadExemptOptions,
  type ExemptOption, type SheetCreateResult,
} from '../utils/perfcycle';

const emit = defineEmits<{ (e: 'created'): void }>();

const visible = ref(false);
const creating = ref(false);
const cycleId = ref('');
const exempttype = ref('1');
/** 特殊处理原因：初始内置两项（正常/其他），字典到达后合并；失败永不白屏 */
const exemptOptions = ref<ExemptOption[]>(FALLBACK_EXEMPT_OPTIONS.map((o) => ({ ...o })));
/** 已选人员（loginname → 展示名） */
const picked = ref<{ login: string; name: string }[]>([]);
const userChooseRef = ref<InstanceType<typeof Localuser_choose>>();

function openWin(id: string) {
  cycleId.value = id;
  exempttype.value = '1';
  picked.value = [];
  visible.value = true;
  loadExemptOptions().then((opts) => {
    exemptOptions.value = opts;
    //字典未配置默认键 1（未播种/被删）时回退系统兜底键 4，避免下拉落空值
    if (!opts.some((o) => o.keyid === exempttype.value)) {
      exempttype.value = EXEMPT_KEY_OTHER;
    }
  });
}
defineExpose({ openWin });

function openUserChoose() {
  userChooseRef.value?.openWin(true);
}

function onUsersChosen(logins: string[]) {
  const known = new Map(picked.value.map((p) => [p.login, p.name]));
  for (const login of logins) {
    if (!known.has(login)) {
      //姓名先以登录名占位展示，服务端补建时会做真实姓名快照
      known.set(login, login);
      picked.value.push({ login, name: login });
    }
  }
}

function removePicked(login: string) {
  picked.value = picked.value.filter((p) => p.login !== login);
}

function doCreate() {
  const logins = picked.value.map((p) => p.login);
  farm2Request.submit('api/perfsheet/create', RequestTypeEnum.post, creating,
    { cycleid: cycleId.value, logins, exempttype: exempttype.value }, 0)
    .then((resp) => {
      const result = resp.data as SheetCreateResult;
      const lines = [
        `已补建 ${result.sheetCount} 人`,
        `同步 360 名单 ${result.raterListRows} 行、不足下限台账 ${result.resolveFailRows} 行`,
      ];
      if (result.etaskAdded) {
        lines.push(`开窗中评价组补建评价任务 ${result.etaskAdded} 个`);
      }
      if (result.skippedGroups?.length) {
        lines.push(`已关窗未同步名单的组：${result.skippedGroups.join('、')}`);
      }
      notice.bySuccess(lines.join('；'));
      visible.value = false;
      emit('created');
    })
    .catch((msg: Error) => notice.byError(msg.message));
}
</script>

<style scoped>
.pa-alert {
  margin-bottom: 14px;
}

.pa-form {
  margin-top: 4px;
}

.pa-picked {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}

.pa-tag {
  max-width: 160px;
}

.pa-tip {
  width: 100%;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.5;
  margin-top: 2px;
}
</style>
