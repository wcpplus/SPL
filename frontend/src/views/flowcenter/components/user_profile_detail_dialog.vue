<template>
  <el-dialog v-model="visible" width="860px" append-to-body top="6vh" :show-close="true"
    class="user-profile-detail-dialog">
    <template #header>
      <span style="font-size: 16px; font-weight: 600;">用户详情</span>
    </template>
    <div v-loading="loading">
      <template v-if="data">
        <!--身份条：头像 + 姓名/登录名 + 状态/类型/当前岗位-->
        <div class="id-card">
          <el-avatar :size="56" :src="avatarError ? '' : farmFileUtils.getUserIcon(data.photoid)"
            @error="() => { avatarError = true; return true; }" class="id-avatar">
            {{ avatarText }}
          </el-avatar>
          <div class="id-main">
            <div class="id-name">{{ data.name }}<span class="id-key">{{ data.loginname }}</span></div>
            <div class="id-tags">
              <el-tag :type="data.state === '1' ? 'success' : 'info'" size="small">{{ stateText }}</el-tag>
              <el-tag type="primary" size="small" effect="plain">{{ typeText }}</el-tag>
              <el-tag v-if="data.currentMain" type="warning" size="small" effect="plain">
                {{ data.currentMain.positionName }}</el-tag>
              <el-tag v-else type="danger" size="small" effect="plain">未任职</el-tag>
            </div>
          </div>
        </div>

        <!--基础信息-->
        <div class="panel">
          <div class="panel-title">基础信息</div>
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="登录名">{{ data.loginname }}</el-descriptions-item>
            <el-descriptions-item label="姓名">{{ data.name }}</el-descriptions-item>
            <el-descriptions-item label="组织机构">{{ data.orgname || '—' }}</el-descriptions-item>
            <el-descriptions-item label="类型">{{ typeText }}</el-descriptions-item>
            <el-descriptions-item label="状态">{{ stateText }}</el-descriptions-item>
            <el-descriptions-item label="最近登录">{{ timeText(data.logintime) }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ timeText(data.ctime) }}</el-descriptions-item>
            <el-descriptions-item label="备注">{{ data.note || '—' }}</el-descriptions-item>
          </el-descriptions>
        </div>

        <!--当前任职-->
        <div class="panel">
          <div class="panel-title">当前任职</div>
          <el-descriptions v-if="data.currentMain" :column="2" border size="small">
            <el-descriptions-item label="岗位">{{ data.currentMain.positionName }}</el-descriptions-item>
            <el-descriptions-item label="岗位序列">{{ data.currentMain.seriesName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="职级">{{ data.currentMain.levelName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="职务">{{ data.currentMain.dutyName || '—' }}</el-descriptions-item>
          </el-descriptions>
          <div v-else class="empty-tip">该用户当前未任职任何岗位</div>
        </div>

        <!--员工档案（复用只读档案面板，直接喂聚合数据，不再请求）-->
        <div class="panel">
          <Profile_view_panel ref="profilePanelRef" />
        </div>
      </template>
      <el-empty v-else-if="!loading" description="用户不存在" :image-size="80" />
    </div>
  </el-dialog>
</template>

<script lang="ts" setup>
//------------------------------------------------------------------------------------
//人工表单「用户详情」字段弹窗：免管理权限聚合接口（基础信息+当前任职+员工档案）
import { computed, nextTick, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmFileUtils from '@/hook/farmFileUtils';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import dic from '@/views/system/localuser/utils/dictinarys';
import Profile_view_panel from '@/views/system/empprofile/components/profile_view_panel.vue';

interface CurrentMain {
  positionId: string; positionName: string; seriesName: string; levelName: string; dutyName: string;
}
interface UserDetail {
  loginname: string; name: string; state: string; type: string; orgname: string;
  photoid: string; logintime: string; ctime: string; note: string;
  currentMain: CurrentMain | null;
  profile: { groups: unknown[] } | null;
}

const visible = ref(false);
const loading = ref(false);
const data = ref<UserDetail | null>(null);
const avatarError = ref(false);
const profilePanelRef = ref<InstanceType<typeof Profile_view_panel>>();

const avatarText = computed(() => (data.value?.name || data.value?.loginname || '?').substring(0, 1));
const stateText = computed(() =>
  dic.formatSTATE({} as never, {} as never, data.value?.state || ''));
const typeText = computed(() =>
  dic.formatTYPE({} as never, {} as never, data.value?.type || ''));
const timeText = (v: string) =>
  v ? dic.formatTime({} as never, {} as never, v) : '—';

const openWin = (loginname: string) => {
  visible.value = true;
  loading.value = true;
  data.value = null;
  avatarError.value = false;
  farm2Request.submit(
    'api/flowinstance/userdetail?loginname=' + encodeURIComponent(loginname),
    RequestTypeEnum.get, ref(false))
    .then((response) => {
      data.value = (response.data as UserDetail) || null;
      //档案数据随聚合返回：弹窗内容挂载后直接喂给档案面板渲染
      if (data.value) {
        nextTick(() => profilePanelRef.value?.renderData(data.value!.profile));
      }
    })
    .finally(() => { loading.value = false; });
};

defineExpose({ openWin });
</script>

<style scoped>
:deep(.el-descriptions__table) {
  table-layout: fixed;
}
:deep(.el-descriptions__label) {
  width: 120px;
}

.id-card {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 12px 16px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  margin-bottom: 14px;
}
.id-avatar {
  flex-shrink: 0;
  background: var(--el-color-primary);
  font-size: 20px;
  font-weight: 600;
}
.id-name {
  font-size: 16px;
  font-weight: 600;
}
.id-key {
  font-size: 12px;
  font-weight: 400;
  color: var(--el-text-color-secondary);
  margin-left: 8px;
}
.id-tags {
  margin-top: 8px;
  display: flex;
  align-items: center;
  gap: 6px;
}
.panel {
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 14px 16px;
  margin-bottom: 14px;
}
.panel-title {
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 10px;
}
.empty-tip {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  padding: 12px 0;
  text-align: center;
}
</style>
