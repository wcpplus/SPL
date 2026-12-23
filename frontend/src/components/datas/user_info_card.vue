<template>
  <!-- 人员信息卡片（可复用）：头像 + 姓名@登录名 + 状态/类型标签 + 当前主岗·机构·序列·职级。
       数据走免管理权限聚合接口 api/flowinstance/userdetail（基础信息+当前任职）。 -->
  <div class="uic" v-loading="loading">
    <template v-if="data">
      <el-avatar :size="size" :src="avatarError ? '' : farmFileUtils.getUserIcon(data.photoid)"
        @error="() => { avatarError = true; return true; }" class="uic-avatar">{{ avatarText }}</el-avatar>
      <div class="uic-main">
        <div class="uic-line1">
          <span class="uic-name">{{ data.name }}</span>
          <span class="uic-key">@{{ data.loginname }}</span>
          <el-tag :type="data.state === '1' ? 'success' : 'info'" size="small">{{ stateText }}</el-tag>
          <el-tag type="primary" size="small" effect="plain">{{ typeText }}</el-tag>
        </div>
        <div v-if="data.currentMain" class="uic-line2">
          <span class="uic-post">{{ data.currentMain.positionName }}</span>
          <template v-if="data.orgname"><span class="uic-sep">·</span>{{ data.orgname }}</template>
          <template v-if="data.currentMain.seriesName"><span class="uic-sep">·</span>{{ data.currentMain.seriesName }}</template>
          <template v-if="data.currentMain.levelName"><span class="uic-sep">·</span>{{ data.currentMain.levelName }}</template>
        </div>
        <div v-else class="uic-line2 uic-nopost">当前未任职</div>
      </div>
    </template>
    <span v-else-if="!loading" class="uic-empty">未获取到人员信息</span>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmFileUtils from '@/hook/farmFileUtils';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import dic from '@/views/system/localuser/utils/dictinarys';

interface CurrentMain {
  positionName: string; seriesName: string; levelName: string; dutyName: string;
}
interface UserDetail {
  loginname: string; name: string; state: string; type: string; orgname: string; photoid: string;
  currentMain: CurrentMain | null;
}

const props = withDefaults(defineProps<{ loginname: string; size?: number }>(), { size: 56 });

const loading = ref(false);
const data = ref<UserDetail | null>(null);
const avatarError = ref(false);

const avatarText = computed(() => (data.value?.name || data.value?.loginname || '?').substring(0, 1));
const stateText = computed(() => dic.formatSTATE({} as never, {} as never, data.value?.state || ''));
const typeText = computed(() => dic.formatTYPE({} as never, {} as never, data.value?.type || ''));

function load() {
  if (!props.loginname) { return; }
  loading.value = true;
  data.value = null;
  avatarError.value = false;
  farm2Request.submit('api/flowinstance/userdetail?loginname=' + encodeURIComponent(props.loginname),
    RequestTypeEnum.get, ref(false))
    .then((res) => { data.value = (res.data as UserDetail) || null; })
    .catch(() => { data.value = null; })
    .finally(() => { loading.value = false; });
}

watch(() => props.loginname, load, { immediate: true });
</script>

<style scoped>
.uic {
  display: flex;
  align-items: center;
  gap: 14px;
  min-height: 56px;
}
.uic-avatar {
  flex-shrink: 0;
  background: var(--el-color-primary);
  font-size: 20px;
  font-weight: 600;
}
.uic-main {
  min-width: 0;
}
.uic-line1 {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.uic-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.uic-key {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.uic-line2 {
  margin-top: 6px;
  font-size: 13px;
  color: var(--el-text-color-regular);
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
}
.uic-post {
  font-weight: 600;
}
.uic-sep {
  color: var(--el-text-color-secondary);
  margin: 0 4px;
}
.uic-nopost,
.uic-empty {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
</style>
