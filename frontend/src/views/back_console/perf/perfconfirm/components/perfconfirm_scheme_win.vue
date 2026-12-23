<template>
  <Farm_section_dialog v-model="visible" title="目标确认知情卡"
    width="min(1040px, calc(100vw - 16px))" :show-save="false" body-max-height="72vh"
    :close-on-click-modal="false">
    <div v-loading="loading" class="csw-body">
      <template v-if="scheme">
        <!--================ 分区1：确认信息 =================-->
        <Farm_dialog_section title="确认信息">
          <!--移动门户降 1 列：3 列在 375px 屏会把标签压成一字一行竖排；PC 宽屏保持 3 列-->
          <el-descriptions :column="deviceStore.isMobile ? 1 : 3" border size="small" class="csw-desc">
            <el-descriptions-item label="被考核人">{{ header.objName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="考核项目">{{ header.projectName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="考核周期">{{ header.cycleName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="考核期间">
              {{ formatD8(header.beginDate) }} 至 {{ formatD8(header.endDate) }}
            </el-descriptions-item>
            <el-descriptions-item label="确认截止日">
              <span :class="{ 'csw-overdue': showOverdue }">
                {{ header.confirmDeadline ? formatD8(header.confirmDeadline) : '不限期' }}
                <i v-if="showOverdue" class="csw-overdue-tag">已超期</i>
              </span>
            </el-descriptions-item>
            <el-descriptions-item label="确认模式">
              {{ header.mgrMode ? '本人确认 + 上级复核' : '仅本人确认' }}
            </el-descriptions-item>
            <el-descriptions-item label="当前表态">
              {{ SSTATE_DICT[header.sstate]?.label ?? header.sstate }}
            </el-descriptions-item>
            <el-descriptions-item label="本人确认">
              <el-tag v-if="header.selfConfirm === '1'" size="small" type="success" effect="light">
                已确认 · {{ formatD14(header.selfConfirmTime) }}
              </el-tag>
              <el-tag v-else size="small" type="info" effect="plain">待确认</el-tag>
            </el-descriptions-item>
            <el-descriptions-item v-if="header.mgrMode" label="上级复核">
              <el-tag v-if="header.mgrConfirm === '1' && header.mgrConfirmTime" size="small" type="success" effect="light">
                已复核 · {{ formatD14(header.mgrConfirmTime) }}
              </el-tag>
              <el-tag v-else size="small" type="info" effect="plain">待复核</el-tag>
            </el-descriptions-item>
            <el-descriptions-item v-else label="上级复核">
              <el-tag size="small" type="info" effect="plain">无需复核</el-tag>
            </el-descriptions-item>
          </el-descriptions>
        </Farm_dialog_section>
        <!--================ 分区2：战略目标（无关联目标时整卡隐藏） =================-->
        <Farm_dialog_section v-if="scheme.targets?.length" title="战略目标">
          <div class="csw-target-tree-box">
            <el-tree :data="scheme.targets" :props="{ label: 'name', children: 'children' }"
              node-key="id" default-expand-all :expand-on-click-node="false" class="csw-target-tree">
              <template #default="{ data }">
                <!--只读目标卡复用“选择目标”的层级色点、层级色边框与折行规则；保留知情卡原有标签信息-->
                <span class="csw-target-node" :style="targetCardStyle(data)">
                  <span class="csw-target-dot"
                    :style="{ backgroundColor: targetDic.levelColor(data.tgtlevel || '') }" />
                  <span class="csw-target-name">{{ data.name }}</span>
                  <span v-if="data.tags?.length" class="csw-target-tags">
                    <el-tag v-for="t in data.tags" :key="t" size="small" effect="plain">{{ t }}</el-tag>
                  </span>
                </span>
              </template>
            </el-tree>
          </div>
        </Farm_dialog_section>

        <!--================ 分区3：考核内容（聚合组→评价组→评价单元/直属指标 树形） =================-->
        <Farm_dialog_section title="考核内容">
          <PerfconfirmSchemeTree v-for="node in scheme.sections" :key="node.groupId" :node="node" :level="0" />
        </Farm_dialog_section>
        <!--F4 过程沟通已拆为独立窗口（perfcheckin_win），本知情卡只承载目标确认，不再内嵌时间线-->

        <!--全局提示-->
        <el-alert v-for="(n, i) in scheme.notices || []" :key="i" type="info" :closable="false" show-icon
          class="csw-alert" :title="n" />
      </template>
    </div>

    <template #footer>
      <div class="csw-footer">
        <el-button @click="visible = false">关 闭</el-button>
        <!--管理员旁路（admin 端点）整卡只读，不渲染任何签字控件（D-67 硬隔离）-->
        <template v-if="!adminMode">
          <el-button v-if="canSelfSign" type="primary" :loading="signing" @click="onSelfSign">确认目标</el-button>
          <el-button v-else-if="canMgrSign" type="success" :loading="signing" @click="onMgrSign">复核确认</el-button>
          <el-tag v-else-if="readonlyReason" size="small" type="info" effect="plain">{{ readonlyReason }}</el-tag>
        </template>
      </div>
    </template>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import PerfconfirmSchemeTree from './perfconfirm_scheme_tree.vue';
import targetDic from '@/views/back_console/perf/perftarget/utils/dictinarys';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { useDeviceStore } from '@/store/useDeviceStore';
import {
  CONFIRM_API, SSTATE_DICT, formatD8, formatD14,
  type ConfirmRow, type ConfirmSchemeView, type ConfirmTargetNode,
} from '../utils/perfconfirm';

/**与“选择目标”共用层级色：边框+色点同源，知情卡只读所以不需要选中态底色 */
const targetCardStyle = (target: ConfirmTargetNode): Record<string, string> => ({
  borderColor: targetDic.levelColor(target.tgtlevel || ''),
});

//v-model 由父级 perfconfirm_page 驱动（范式同 perfetask_score_win：prop+emits+computed 代理）
const props = defineProps<{ modelValue: boolean }>();
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'changed'): void;
}>();

const userStore = useUserInfoStore();
/**移动门户窄屏判断（启动时 UA 检测；F12 设备模拟走查需刷新页面后生效）*/
const deviceStore = useDeviceStore();
const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
});
const loading = ref(false);
const signing = ref(false);
const scheme = ref<ConfirmSchemeView | null>(null);
const row = ref<ConfirmRow | null>(null);
/**
 * 管理员旁路模式（周期详情下钻调用 openWin(row, true)）：
 * 走 admin 端点（081 无属主条），footer 只留关闭；员工页调用恒为 false。
 */
const adminMode = ref(false);

const header = computed(() => scheme.value!.header);
const loginname = computed(() => userStore.user?.loginname ?? '');
/**
 * 超期警示只在确认中（CSTATE=2）展示：截止日是客观事实（日期与后端 overdue 仍保留），
 * 但周期进入执行/评价/校准等后续环节后确认动作已结束，再挂“请尽快完成确认”是噪声。
 */
const showOverdue = computed(() => header.value.overdue && String(row.value?.CSTATE ?? '') === '2');

/** 本人可签：我是被考核人、表待确认、本人位未签 */
const canSelfSign = computed(() => {
  if (!row.value || !scheme.value) return false;
  return row.value.OBJKEY === loginname.value
    && row.value.SSTATE === '1' && row.value.SELFCONFIRM === '0';
});
/** 上级可签：我是直属上级、表待确认、上级位未复核 */
const canMgrSign = computed(() => {
  if (!row.value || !scheme.value) return false;
  return row.value.MGRKEY === loginname.value
    && row.value.SSTATE === '1' && row.value.MGRCONFIRM === '0';
});
/** 只读时给个明确原因（已签/已推进/非本人非上级） */
const readonlyReason = computed(() => {
  if (!row.value) return '';
  if (row.value.SSTATE !== '1') return '已进入后续环节，内容只读';
  if (row.value.OBJKEY !== loginname.value && row.value.MGRKEY !== loginname.value) {
    return '仅被考核人本人或直属上级可操作';
  }
  return '';
});

const openWin = async (r: ConfirmRow, admin = false): Promise<void> => {
  row.value = r;
  adminMode.value = admin;
  scheme.value = null;
  visible.value = true;
  loading.value = true;
  try {
    const url = admin ? CONFIRM_API.adminScheme(r.ID) : CONFIRM_API.scheme(r.ID);
    const resp = await farm2Request.submit(url, RequestTypeEnum.get, undefined);
    scheme.value = (resp as DataResponse).data as ConfirmSchemeView;
  } catch (e) {
    notice.byError((e as Error).message);
    visible.value = false;
  } finally {
    loading.value = false;
  }
};

/** 签字前二次确认（D-66 只签不拒） */
const confirmDialog = (actionText: string): Promise<void> => {
  return ElMessageBox.confirm(`确认${actionText}？`, `${actionText}确认`, {
    type: 'warning',
    confirmButtonText: `确认${actionText}`,
    cancelButtonText: '取消',
  }).then(() => undefined);
};

const onSelfSign = async () => {
  if (!row.value) return;
  try {
    await confirmDialog('目标');
  } catch {
    return;
  }
  await doSign(CONFIRM_API.selfConfirm(row.value.ID), '目标确认成功');
};

const onMgrSign = async () => {
  if (!row.value) return;
  try {
    await confirmDialog('复核');
  } catch {
    return;
  }
  await doSign(CONFIRM_API.mgrConfirm(row.value.ID), '复核确认成功');
};

const doSign = async (api: string, okText: string) => {
  signing.value = true;
  try {
    await farm2Request.submit(api, RequestTypeEnum.post, undefined);
    notice.bySuccess(okText);
    visible.value = false;
    emit('changed');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    signing.value = false;
  }
};

defineExpose({ openWin });
</script>

<style scoped>
.csw-body {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.csw-desc {
  margin-bottom: 4px;
}
.csw-alert {
  margin-top: 10px;
}
.csw-overdue {
  color: var(--el-color-danger);
  font-weight: 600;
}
.csw-overdue-tag {
  font-style: normal;
  margin-left: 6px;
  font-size: 12px;
}
/*战略目标树：与“选择目标”同一视觉——浅灰画布、白色节点卡、层级色点/边框；长名称折行不撑宽*/
.csw-target-tree-box {
  background: var(--el-fill-color-light);
  padding: 10px 12px;
  border-radius: 4px;
}
.csw-target-tree {
  max-height: 420px;
  overflow-y: auto;
  overflow-x: hidden;
  background: transparent;
  padding-right: 8px;
}
.csw-target-tree :deep(.el-tree-node__content) {
  height: auto;
  align-items: flex-start;
  background: transparent;
  cursor: default;
}
.csw-target-tree :deep(.el-tree-node__content:hover) {
  background: transparent;
}
.csw-target-tree :deep(.el-tree-node__expand-icon) {
  margin-top: 10px;
  cursor: pointer;
}
.csw-target-tree :deep(.el-tree-node__label) {
  flex: 1 1 auto;
  min-width: 0;
}
.csw-target-node {
  display: flex;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 6px;
  width: 100%;
  margin: 4px 0;
  padding: 7px 10px;
  background: #fff;
  border: 1px dashed var(--el-border-color-lighter);
  border-radius: 6px;
}
.csw-target-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
  margin-top: 7px;
}
.csw-target-name {
  flex: 1 1 240px;
  min-width: 0;
  color: #2b3344;
  line-height: 22px;
  white-space: normal;
  word-break: break-word;
}
.csw-target-tags {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
  padding-top: 1px;
}
.csw-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  /*窄屏按钮防挤压换行（手机门户目标确认/复核按钮在关闭钮旁）*/
  flex-wrap: wrap;
}
/*移动门户：战略目标树去掉 420px 限高与内部滚动，全部撑开跟随窗口整体滚动
  （节点 flex 折行+min-width:0 保证不横向溢出，故两轴都可放开）；PC 宽屏保留局部滚动*/
@media (max-width: 639px) {
  .csw-target-tree {
    max-height: none;
    overflow: visible;
  }
}
</style>
