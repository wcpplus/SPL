<template>
  <el-dialog v-model="isOpenWin" :title="'批量设置默认角色（' + positionNames.length + ' 个岗位）'" width="640px"
    :append-to-body="true">
    <!--模式选择：默认增量追加（安全）；覆盖为危险操作，保存时二次警告-->
    <el-radio-group v-model="mode" class="mode-group">
      <el-radio-button value="fill">增量添加（保留现有角色）</el-radio-button>
      <el-radio-button value="replace">覆盖现有角色（清理后添加）</el-radio-button>
    </el-radio-group>

    <el-alert :type="mode === 'replace' ? 'warning' : 'info'" :closable="false" style="margin: 12px 0;">
      <template v-if="mode === 'replace'">
        将<strong>覆盖</strong>以下岗位的全部现有默认角色，统一替换为下方角色列表（空列表=清空）。只改岗位默认配置，不影响在岗用户已有角色，需推送到人请在列表页「同步角色」。
      </template>
      <template v-else>
        将下方角色<strong>追加</strong>到所选岗位，岗位现有默认角色全部保留，已存在的角色自动跳过。只改岗位默认配置，不影响在岗用户已有角色。
      </template>
    </el-alert>
    <div style="margin-bottom: 8px; color: var(--el-text-color-secondary); font-size: 13px;">
      涉及岗位：{{ positionNames.join('、') }}
    </div>
    <!--角色挑选（公共组件：表格+添加/移除）-->
    <Role_pick_list ref="pickRef"
      :empty-text="mode === 'replace' ? '未选择角色（保存将清空所选岗位的默认角色）' : '未选择要追加的角色'" />
    <template #footer>
      <el-button type="primary" @click="saveClick" :loading="isLoading">保存</el-button>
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
import Role_pick_list from './hrposition_role_pick_list.vue';

const emit = defineEmits<{ (e: 'saved'): void }>();

const isOpenWin = ref(false);//窗口是否打开
const isLoading = ref(false);//加载状态
const positionIds = ref<string[]>([]);//待设置岗位 ID 列表
const positionNames = ref<string[]>([]);//待设置岗位名称（标题与范围展示）
const mode = ref<'fill' | 'replace'>('fill');//设置模式：默认增量追加
const pickRef = ref();//角色挑选组件

/**
 * 打开窗口（传入待设置岗位列表，角色从空列表开始选）
 */
const openWin = (positions: { ID: string, NAME: string }[]) => {
  positionIds.value = positions.map(p => p.ID);
  positionNames.value = positions.map(p => p.NAME);
  mode.value = 'fill';//每次打开重置为安全的增量模式
  isOpenWin.value = true;
  pickRef.value?.setRows([]);
  pickRef.value?.loadRoleNameMap();
}

/** 调后端保存（replace/fill 由后端分流，整批事务） */
const submit = () => {
  farm2Request.submit('api/hrposition/roles/batch', RequestTypeEnum.post, isLoading,
    { positionIds: positionIds.value, roleKeyids: pickRef.value?.getKeys() || [], mode: mode.value })
    .then(() => {
      ElMessage({
        type: 'success',
        message: mode.value === 'replace'
          ? '已为 ' + positionIds.value.length + ' 个岗位覆盖默认角色!'
          : '已为 ' + positionIds.value.length + ' 个岗位追加默认角色（已存在的自动跳过）!',
      });
      isOpenWin.value = false;
      emit('saved');//父列表刷新（ROLENUM 计数随保存变化）
    }).catch((msg: string) => {
      notice.byError(msg);
    });
}

/**
 * 保存：增量模式直接提交（空选择拦截）；覆盖模式弹窗二次警告后提交
 */
const saveClick = () => {
  const keyids = pickRef.value?.getKeys() || [];
  if (mode.value === 'fill') {
    if (!keyids.length) {
      notice.byInfo('请至少选择一个要追加的角色');
      return;
    }
    submit();
    return;
  }
  const roleText = keyids.length === 0 ? '（空列表=清空默认角色）' : '共 ' + keyids.length + ' 个角色';
  ElMessageBox.confirm('将清理并覆盖 ' + positionIds.value.length + ' 个岗位的现有默认角色，' + roleText
    + '，此操作不会影响在岗用户已有角色。确认保存？',
    '覆盖默认角色警告', { type: 'warning', confirmButtonText: '确认覆盖', cancelButtonText: '取消' })
    .then(submit).catch(() => { });
}
//------------------------------------------------------------------------------------
defineExpose({
  openWin,
});
</script>
<style scoped>
.mode-group{width:100%}
.mode-group :deep(.el-radio-button){width:50%}
.mode-group :deep(.el-radio-button__inner){width:100%}
</style>
