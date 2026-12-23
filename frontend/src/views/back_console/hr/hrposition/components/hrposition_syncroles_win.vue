<template>
  <el-dialog v-model="isOpenWin" :title="'同步角色到在岗用户（' + positionNames.length + ' 个岗位）'" width="520px"
    :append-to-body="true">
    <el-form label-width="auto" @submit.prevent>
      <el-form-item label="">
        <el-radio-group v-model="mode" @change="modeChange">
          <el-radio value="fill">只添加增量</el-radio>
          <el-radio value="replace">清理后同步</el-radio>
        </el-radio-group>
      </el-form-item>
    </el-form>
    <el-alert v-if="mode === 'replace'" type="warning" :closable="false" style="margin-bottom: 12px;">
      将清空在岗用户的<strong>全部</strong>角色（含副岗授予、管理员手工配置的角色）后，再写入所选岗位默认角色并集。请务必核对预览明细后再执行！
    </el-alert>
    <el-alert v-else type="info" :closable="false" style="margin-bottom: 12px;">
      只为在岗用户补齐缺失的默认角色，已有角色一律不动（含手工配置）。
    </el-alert>
    <div v-if="plan">
      <div style="margin-bottom: 8px;">
        同步范围：{{ positionNames.join('、') }}，去重在岗 {{ plan.userNum }} 人，将添加 {{ plan.addCount }} 条角色绑定<template
          v-if="plan.removeCount > 0">，将清理
        <strong style="color: var(--el-color-danger);">{{ plan.removeCount }}</strong> 条角色绑定
      </template>
      </div>
      <el-table :data="plan.details" :stripe="true" max-height="320">
        <el-table-column prop="username" label="用户" min-width="110" />
        <el-table-column label="涉及岗位" min-width="150">
          <template #default="scope">
            <span>{{ (scope.row.positionNames || []).join('、') }}</span>
          </template>
        </el-table-column>
        <el-table-column label="将添加角色" min-width="170">
          <template #default="scope">
            <el-tag v-for="r in scope.row.addRoles" :key="r.id" type="success" size="small" style="margin: 2px;">{{ r.name
            }}</el-tag>
            <span v-if="!scope.row.addRoles || scope.row.addRoles.length === 0">—</span>
          </template>
        </el-table-column>
        <el-table-column label="将清理角色" min-width="170">
          <template #default="scope">
            <el-tag v-for="r in scope.row.removeRoles" :key="r.id" type="danger" size="small" style="margin: 2px;">{{ r.name
            }}</el-tag>
            <span v-if="!scope.row.removeRoles || scope.row.removeRoles.length === 0">—</span>
          </template>
        </el-table-column>
      </el-table>
    </div>
    <div v-else style="color: var(--el-text-color-secondary); font-size: 13px; padding: 24px 0; text-align: center;">
      选择同步方式后点击「预览」查看将变更的明细
    </div>
    <template #footer>
      <el-button icon="View" :loading="isLoading" @click="previewClick">预览</el-button>
      <el-button type="primary" icon="Check" :disabled="!plan" :loading="isLoading" @click="executeClick">执行同步</el-button>
      <el-button type="info" plain @click="isOpenWin = false">取消</el-button>
    </template>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
import { ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';

interface RoleBrief { id: string, name: string }
interface SyncDetail { userkey: string, username: string, positionNames: string[], addRoles: RoleBrief[], removeRoles: RoleBrief[] }
interface SyncPlan { userNum: number, addCount: number, removeCount: number, dryRun: boolean, details: SyncDetail[] }

const isOpenWin = ref(false);//窗口是否打开
const isLoading = ref(false);//加载状态
const positionIds = ref<string[]>([]);//待同步岗位 ID 列表
const positionNames = ref<string[]>([]);//待同步岗位名称（标题与汇总展示）
const mode = ref('fill');//同步方式：fill=只添加增量 / replace=清理后同步
const plan = ref<SyncPlan | null>(null);//预览计划（执行按钮的门槛）

/**
 * 打开窗口（传入待同步岗位列表）
 */
const openWin = (positions: { ID: string, NAME: string }[]) => {
  positionIds.value = positions.map(p => p.ID);
  positionNames.value = positions.map(p => p.NAME);
  mode.value = 'fill';
  plan.value = null;
  isOpenWin.value = true;
}

/**
 * 切换同步方式后旧预览失效（明细依赖方式），需重新预览才能执行
 */
const modeChange = () => {
  plan.value = null;
}

/**
 * 调用同步接口（后端按用户聚合：同一用户应得角色=所属选中岗位默认角色并集；dryRun=true 仅计算计划）
 */
const doSync = (dryRun: boolean): Promise<SyncPlan> => {
  return farm2Request.submit('api/hrposition/roles/sync', RequestTypeEnum.post, isLoading,
    { positionIds: positionIds.value, mode: mode.value, dryRun: dryRun })
    .then((response: DataResponse) => response.data as SyncPlan);
}

/**
 * 预览（dry-run，不落库）
 */
const previewClick = () => {
  doSync(true)
    .then((p) => {
      plan.value = p;
      if (p.userNum === 0) {
        notice.byError('所选岗位当前没有在岗人员，无需同步');
      }
    })
    .catch((msg: string) => notice.byError(msg));
}

/**
 * 执行同步（按预览口径二次确认后真执行）
 */
const executeClick = () => {
  if (!plan.value) return;
  const p = plan.value;
  const modeText = mode.value === 'replace'
    ? `将清空 ${p.userNum} 名在岗用户的全部角色后写入默认角色（清理 ${p.removeCount} 条、添加 ${p.addCount} 条）`
    : `将为 ${p.userNum} 名在岗用户补齐缺失的默认角色（添加 ${p.addCount} 条，不清理任何角色）`;
  ElMessageBox.confirm(modeText + '，确认执行？', '执行同步',
    { type: 'warning', confirmButtonText: '确认执行', cancelButtonText: '取消' })
    .then(() => {
      doSync(false)
        .then((r) => {
          ElMessage({
            type: 'success', duration: 5000, showClose: true,
            message: `同步完成：在岗 ${r.userNum} 人，添加 ${r.addCount} 条`
              + (mode.value === 'replace' ? `、清理 ${r.removeCount} 条` : '') + '角色绑定',
          });
          isOpenWin.value = false;
        })
        .catch((msg: string) => notice.byError(msg));
    }).catch(() => { });
}
//------------------------------------------------------------------------------------
defineExpose({
  openWin,
});
</script>
