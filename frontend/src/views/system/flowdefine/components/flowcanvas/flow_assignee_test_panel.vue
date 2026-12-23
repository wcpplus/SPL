<template>
  <!--浮动把手：与「试运行」把手同处右边缘，叠在其上方-->
  <div class="fatp">
    <button v-if="!visible" type="button" class="fatp-handle" title="执行人测试" @click="openDialog">
      <el-icon class="fatp-handle__icon"><UserFilled /></el-icon>
      <span class="fatp-handle__text">执行人测试</span>
    </button>

    <el-dialog v-model="visible" title="执行人规则测试" width="660px" append-to-body
      :close-on-click-modal="false" style="background-color: var(--el-skc-theme-body-back-c);">
      <el-form label-width="100px">
        <el-form-item label="执行人规则" required>
          <el-radio-group v-model="form.rule">
            <el-radio value="MANAGER">汇报对象
              <el-tooltip placement="top" :show-after="150">
                <template #content>取基准人的直属上级（HR 汇报关系台账，仅一跳）。</template>
                <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
              </el-tooltip>
            </el-radio>
            <el-radio value="USER">指定人员
              <el-tooltip placement="top" :show-after="150">
                <template #content>直接选择一个或多个用户作为执行人。</template>
                <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
              </el-tooltip>
            </el-radio>
            <el-radio value="ROLE">指定角色
              <el-tooltip placement="top" :show-after="150">
                <template #content>选择角色，取该角色全部成员（可多选角色）。</template>
                <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
              </el-tooltip>
            </el-radio>
            <el-radio value="POSITION">指定岗位
              <el-tooltip placement="top" :show-after="150">
                <template #content>
                  选择岗位，取该岗位全部当前在任者（主岗/兼岗均算，可多选岗位）。
                </template>
                <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
              </el-tooltip>
            </el-radio>
            <el-radio value="STARTER">发起人员
              <el-tooltip placement="top" :show-after="150">
                <template #content>解析结果即为流程发起人本人。</template>
                <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
              </el-tooltip>
            </el-radio>
            <el-radio value="DUTY_UPORG">上级职务
              <el-tooltip placement="top" :show-after="150">
                <template #content>
                  从基准人主岗机构（或岗位所属机构）沿机构树向上，<br />
                  找第一个担任目标职务的在任者。
                </template>
                <el-icon class="cs-mode-info"><InfoFilled /></el-icon>
              </el-tooltip>
            </el-radio>
          </el-radio-group>
        </el-form-item>

        <!--相对规则基准来源（与节点配置口径一致，三选一互斥）-->
        <template v-if="form.rule === 'MANAGER' || form.rule === 'DUTY_UPORG'">
          <el-form-item label="基准来源">
            <el-radio-group v-model="anchorKind">
              <el-radio value="starter">发起人</el-radio>
              <el-radio value="user">基准人员</el-radio>
              <el-radio value="position">基准岗位</el-radio>
            </el-radio-group>
          </el-form-item>
          <!--模拟发起人：放在基准来源下面（基准=发起人时才出现）-->
          <el-form-item v-if="showStarter" label="模拟发起人">
            <el-input v-model="form.starterKey" maxlength="64" placeholder="登录名" class="fatp-combo">
              <template #append>
                <el-button @click="starterChooseRef?.openWin(true)">选择</el-button>
                <el-button :disabled="!form.starterKey" @click="form.starterKey = ''">清除</el-button>
              </template>
            </el-input>
            <div class="fatp-tip">作为相对规则的默认基准</div>
          </el-form-item>
          <el-form-item v-if="anchorKind === 'user'" label="基准人员">
            <el-input v-model="form.anchorUserKey" readonly placeholder="未选择" class="fatp-combo">
              <template #append>
                <el-button @click="anchorUserChooseRef?.openWin(true)">选择</el-button>
                <el-button :disabled="!form.anchorUserKey" @click="form.anchorUserKey = ''">清除</el-button>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item v-if="anchorKind === 'position'" label="基准岗位">
            <el-input v-model="form.anchorPositionCode" readonly placeholder="未选择" class="fatp-combo">
              <template #append>
                <el-button @click="positionChooseRef?.openWin(true)">选择</el-button>
                <el-button :disabled="!form.anchorPositionCode" @click="form.anchorPositionCode = ''">清除</el-button>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item label=" ">
            <div class="fatp-tip">
              <template v-if="form.rule === 'MANAGER'">基准人员=此人的汇报对象；基准岗位=该岗位在任者的汇报对象；取自 HR 汇报关系台账</template>
              <template v-else>基准人员=从其主岗机构起向上找目标职务；基准岗位=从该岗位所属机构起向上找</template>
            </div>
          </el-form-item>
        </template>

        <!--发起人本人规则：无基准来源，单独给模拟发起人-->
        <el-form-item v-if="form.rule === 'STARTER'" label="模拟发起人">
          <el-input v-model="form.starterKey" maxlength="64" placeholder="登录名" class="fatp-combo">
            <template #append>
              <el-button @click="starterChooseRef?.openWin(true)">选择</el-button>
              <el-button :disabled="!form.starterKey" @click="form.starterKey = ''">清除</el-button>
            </template>
          </el-input>
          <div class="fatp-tip">解析结果即为该发起人本人</div>
        </el-form-item>

        <el-form-item v-if="form.rule === 'USER'" label="指定人员" required>
          <div class="fatp-tags">
            <el-tag v-for="k in currentAssigneeKeys" :key="k" closable size="small"
              @close="removeKey(k)">{{ k }}</el-tag>
            <el-button size="small" type="primary" plain @click="usersChooseRef?.openWin(true)">选择人员</el-button>
          </div>
        </el-form-item>

        <el-form-item v-if="form.rule === 'ROLE'" label="指定角色" required>
          <div class="fatp-tags">
            <el-tag v-for="k in currentAssigneeKeys" :key="k" closable size="small"
              @close="removeKey(k)">{{ roleName(k) }}</el-tag>
            <el-button size="small" type="primary" plain @click="roleChooseRef?.openWin()">选择角色</el-button>
          </div>
        </el-form-item>

        <el-form-item v-if="form.rule === 'POSITION'" label="指定岗位" required>
          <div class="fatp-tags">
            <el-tag v-for="k in currentAssigneeKeys" :key="k" closable size="small"
              @close="removeKey(k)">{{ positionName(k) }}</el-tag>
            <el-button size="small" type="primary" plain @click="positionsChooseRef?.openWin(true)">选择岗位</el-button>
          </div>
        </el-form-item>

        <el-form-item v-if="form.rule === 'DUTY_UPORG'" label="目标职务" required>
          <el-select v-model="form.dutyid" placeholder="选择职务" style="width: 100%" filterable>
            <el-option v-for="d in dutyOptions" :key="d.ID" :label="d.NAME" :value="d.ID" />
          </el-select>
        </el-form-item>

        <el-form-item label=" ">
          <el-button type="primary" :loading="loading" icon="Search" @click="query">查询执行人</el-button>
        </el-form-item>

        <el-form-item v-if="result" label="解析结果">
          <div v-if="result.assignees.length" class="fatp-tags">
            <el-tag v-for="a in result.assignees" :key="a.loginname" type="success" size="small">
              {{ a.name ? a.name + '（' + a.loginname + '）' : a.loginname }}
            </el-tag>
          </div>
          <div v-else class="fatp-empty">
            <el-icon><WarningFilled /></el-icon>
            无执行人（运行时将走「无人分支」；未配置无人分支则流程异常）
          </div>
        </el-form-item>

        <!--推导路径：锚点选择→规则解析→候选汇总→可用性过滤（行序即解析顺序）-->
        <el-form-item v-if="result?.trace?.length" label="推导路径">
          <div class="fatp-trace">
            <div v-for="(line, idx) in result.trace" :key="idx" class="fatp-trace__row">
              <span class="fatp-trace__num">{{ idx + 1 }}</span>
              <span class="fatp-trace__text">{{ line }}</span>
            </div>
          </div>
        </el-form-item>
      </el-form>
    </el-dialog>

    <!--模拟发起人 / 基准人员：单选；指定人员：多选-->
    <Localuser_choose ref="starterChooseRef" :single="true" :chooseHandle="onStarterChosen" />
    <Localuser_choose ref="anchorUserChooseRef" :single="true" :chooseHandle="onAnchorUserChosen" />
    <Localuser_choose ref="usersChooseRef" :chooseHandle="onUsersChosen" />
    <!--指定角色-->
    <Role_choose ref="roleChooseRef" :choosehandle="onRolesChosen" />
    <!--基准岗位（单选，取编码）-->
    <Hrposition_choose_win ref="positionChooseRef" :choosehandle="onPositionChosen" />
    <!--指定岗位（多选，取岗位 ID）-->
    <Hrposition_choose_win ref="positionsChooseRef" :choosehandle="onPositionsChosen" />
  </div>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//执行人规则测试（设计器右缘浮动）：脱离流程实例，按显式入参复用运行时同一解析器，
//直接验证 6 种规则 + 基准（发起人/人员/岗位）最终推举到谁。
import { computed, reactive, ref, watch } from 'vue';
import { InfoFilled, UserFilled, WarningFilled } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResult } from '@/types/commons/DataResult';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import Role_choose from '@/views/system/role/role_choose.vue';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import { useUserInfoStore } from '@/store/useUserInfoStore';

const visible = ref(false);
const loading = ref(false);

const form = reactive({
  rule: 'MANAGER',
  starterKey: '',
  anchorUserKey: '',
  anchorPositionCode: '',
  dutyid: '',
});

/**
 * 三类指定型名单分类型暂存（同节点配置窗口口径）：切换规则互不串台，
 * 查询时只提交当前规则那一份。
 */
const assigneeStash = reactive<{ USER: string[]; ROLE: string[]; POSITION: string[] }>({
  USER: [], ROLE: [], POSITION: [],
});
const currentAssigneeKeys = computed(
  () => assigneeStash[form.rule as 'USER' | 'ROLE' | 'POSITION'] || assigneeStash.USER);

/**相对规则基准来源（独立 ref + watch 清理另一个字段，保证互斥）*/
const anchorKind = ref<'starter' | 'user' | 'position'>('starter');
watch(anchorKind, (kind) => {
  form.anchorUserKey = kind === 'user' ? form.anchorUserKey : '';
  form.anchorPositionCode = kind === 'position' ? form.anchorPositionCode : '';
});

/**模拟发起人仅在 STARTER 规则，或相对规则基准来源=发起人时才用到，其余隐藏*/
const showStarter = computed(() =>
  form.rule === 'STARTER' ||
  ((form.rule === 'MANAGER' || form.rule === 'DUTY_UPORG') && anchorKind.value === 'starter'));

interface AssigneeItem { loginname: string; name: string | null }
interface ResolveResult { assignees: AssigneeItem[]; trace?: string[] }
const result = ref<ResolveResult | null>(null);

const openDialog = () => {
  const userStore = useUserInfoStore();
  //每次打开重置（测试工具看干净结果）；模拟发起人默认当前登录人
  form.rule = 'MANAGER';
  form.starterKey = userStore.user?.loginname || '';
  assigneeStash.USER = [];
  assigneeStash.ROLE = [];
  assigneeStash.POSITION = [];
  form.anchorUserKey = '';
  form.anchorPositionCode = '';
  form.dutyid = '';
  anchorKind.value = 'starter';
  result.value = null;
  visible.value = true;
  loadDuties();
  loadRoleNames();
};

//---------------- 选择器回调 ----------------
const starterChooseRef = ref<InstanceType<typeof Localuser_choose>>();
const anchorUserChooseRef = ref<InstanceType<typeof Localuser_choose>>();
const usersChooseRef = ref<InstanceType<typeof Localuser_choose>>();
const roleChooseRef = ref<InstanceType<typeof Role_choose>>();
const positionChooseRef = ref<InstanceType<typeof Hrposition_choose_win>>();
const positionsChooseRef = ref<InstanceType<typeof Hrposition_choose_win>>();

const onStarterChosen = (ids: string[]) => { form.starterKey = ids[0] || ''; };
const onAnchorUserChosen = (ids: string[]) => { form.anchorUserKey = ids[0] || ''; };
const onUsersChosen = (ids: string[]) => {
  assigneeStash.USER = Array.from(new Set([...assigneeStash.USER, ...ids]));
};
const onRolesChosen = (ids: string[]) => {
  assigneeStash.ROLE = Array.from(new Set([...assigneeStash.ROLE, ...ids]));
};
const onPositionChosen = (rows: { CODE: string }[]) => {
  form.anchorPositionCode = rows[0]?.CODE || '';
};
/**指定岗位多选回调：ID 入暂存，名称留本地回显 */
const onPositionsChosen = (rows: { ID: string; NAME: string }[]) => {
  assigneeStash.POSITION = Array.from(
    new Set([...assigneeStash.POSITION, ...rows.map(r => r.ID)]));
  for (const r of rows) {
    positionNameMap.value[r.ID] = r.NAME;
  }
};
const removeKey = (key: string) => {
  const list = currentAssigneeKeys.value;
  const idx = list.indexOf(key);
  if (idx >= 0) {
    list.splice(idx, 1);
  }
};

//---------------- 职务 / 角色名 ----------------
const dutyOptions = ref<{ ID: string; NAME: string }[]>([]);
const loadDuties = () => {
  if (dutyOptions.value.length) return;
  farm2Request.search('api/hrduty/query', { page: 1, pageSize: 500 }, ref(false))
    .then((r: DataResult) => {
      dutyOptions.value = (r.data as { ID: string; NAME: string; STATE: string }[])
        .filter(d => d.STATE === '1');
    }).catch(() => { });
};

const roleNameMap = ref<{ [keyid: string]: string }>({});
const loadRoleNames = () => {
  if (Object.keys(roleNameMap.value).length) return;
  farm2Request.search('api/role/queryByPop', { page: 1, pageSize: 500 }, ref(false))
    .then((r: DataResult) => {
      const map: { [keyid: string]: string } = {};
      for (const row of r.data as { KEYID: string; NAME: string }[]) {
        map[row.KEYID] = row.NAME;
      }
      roleNameMap.value = map;
    }).catch(() => { });
};
const roleName = (keyid: string) => roleNameMap.value[keyid] || keyid;

/**指定岗位 ID→名称（名称随选择回调就地登记） */
const positionNameMap = ref<{ [id: string]: string }>({});
const positionName = (id: string) => positionNameMap.value[id] || id;

//---------------- 查询 ----------------
const query = () => {
  //入参校验（按规则口径）
  if ((form.rule === 'STARTER' ||
      ((form.rule === 'MANAGER' || form.rule === 'DUTY_UPORG') && anchorKind.value === 'starter'))
      && !form.starterKey) {
    notice.byError('请填写模拟发起人登录名'); return;
  }
  if (form.rule === 'USER' && !assigneeStash.USER.length) {
    notice.byError('请选择指定人员'); return;
  }
  if (form.rule === 'ROLE' && !assigneeStash.ROLE.length) {
    notice.byError('请选择指定角色'); return;
  }
  if (form.rule === 'POSITION' && !assigneeStash.POSITION.length) {
    notice.byError('请选择指定岗位'); return;
  }
  if (form.rule === 'DUTY_UPORG' && !form.dutyid) {
    notice.byError('请选择目标职务'); return;
  }
  if (anchorKind.value === 'user' && !form.anchorUserKey) {
    notice.byError('请选择基准人员'); return;
  }
  if (anchorKind.value === 'position' && !form.anchorPositionCode) {
    notice.byError('请选择基准岗位'); return;
  }

  loading.value = true;
  farm2Request.submit('api/flownode/resolve-assignees', RequestTypeEnum.post, null, {
    rule: form.rule,
    assigneeKeys: (form.rule === 'USER' || form.rule === 'ROLE' || form.rule === 'POSITION')
      ? [...currentAssigneeKeys.value] : null,
    dutyid: form.rule === 'DUTY_UPORG' ? form.dutyid : null,
    starterKey: form.starterKey || null,
    anchorUserKey: anchorKind.value === 'user' ? form.anchorUserKey : null,
    anchorPositionCode: anchorKind.value === 'position' ? form.anchorPositionCode : null,
  }).then((response) => {
    result.value = response.data as ResolveResult;
  }).catch((msg: string) => notice.byError(msg))
    .finally(() => { loading.value = false; });
};
</script>

<style scoped>
/*根容器：定位由画布右缘轨道（.canvas-right-rail）负责；这里只承载把手与弹窗*/
.fatp {
  position: static;
}

.fatp-handle {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 10px 6px;
  border: 1px solid var(--el-border-color-light);
  border-right: none;
  border-radius: 8px 0 0 8px;
  background-color: var(--el-bg-color);
  box-shadow: -2px 2px 8px color-mix(in srgb, var(--el-text-color-primary) 8%, transparent);
  cursor: pointer;
  transition: background-color 0.15s ease;
}
.fatp-handle:hover {
  background-color: var(--el-color-primary-light-9);
}
.fatp-handle__icon {
  font-size: 16px;
  color: var(--el-color-primary);
}
.fatp-handle__text {
  writing-mode: vertical-rl;
  font-size: 12px;
  letter-spacing: 2px;
  color: var(--el-text-color-primary);
}

/*模拟发起人：输入与「选择/清除」一体的 append 组（去 append 内边距，按钮相邻无缝、分隔线分隔）*/
.fatp-combo :deep(.el-input-group__append) {
  padding: 0;
  overflow: hidden;
}
.fatp-combo :deep(.el-input-group__append .el-button) {
  margin: 0;
  border: none;
  border-right: 1px solid var(--el-border-color);
  border-radius: 0;
}
.fatp-combo :deep(.el-input-group__append .el-button:last-child) {
  border-right: none;
}

.fatp-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.fatp-tip {
  font-size: 12px;
  line-height: 1.4;
  color: var(--el-text-color-secondary);
}

/*选项内问号：弱色、悬停转主色（与节点参数窗口一致）*/
.cs-mode-info {
  margin-left: 2px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.cs-mode-info:hover {
  color: var(--el-color-primary);
}

.fatp-empty {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--el-color-warning);
}

/*推导路径：编号步骤列表（浅底卡片，序号圆点）*/
.fatp-trace {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.fatp-trace__row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 5px 10px;
  border-radius: 6px;
  background-color: var(--el-fill-color-light);
  font-size: 12.5px;
  line-height: 1.5;
}
.fatp-trace__num {
  flex-shrink: 0;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background-color: var(--el-color-primary-light-7);
  color: var(--el-color-primary);
  font-size: 11px;
  line-height: 16px;
  text-align: center;
}
.fatp-trace__text {
  word-break: break-all;
}
</style>
