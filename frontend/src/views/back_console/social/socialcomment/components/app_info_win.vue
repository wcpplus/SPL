<template>
  <el-dialog v-if="state.dialogVisible" :append-to-body="true" :close-on-press-escape="false"
    style="background-color: rgb(248, 248, 250);" v-model="state.dialogVisible" width="600" title="业务详情">
    <div>
      <!-- 加载中状态 -->
      <div v-if="state.loading" style="text-align: center; padding: 40px 0;">
        <el-icon class="is-loading" :size="40">
          <Loading />
        </el-icon>
        <p style="margin-top: 10px; color: #909399;">加载中...</p>
      </div>
      <!-- 业务详情内容 -->
      <div v-else class="app-info-container">
        <!-- 业务ID -->
        <el-descriptions :column="1" :border="true">
          <el-descriptions-item label="业务ID">
            <span style="font-weight: 500;">{{ state.appId || '-' }}</span>
          </el-descriptions-item>

          <!-- 业务类型 -->
          <el-descriptions-item label="业务类型">
            <span>{{ state.appModel || '-' }}</span>
          </el-descriptions-item>

          <!-- 业务标题（如果有） -->
          <el-descriptions-item v-if="state.appInfo.title" label="业务标题">
            <span style="font-weight: 500;">{{ state.appInfo.title }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <!-- 打开业务页面按钮（如果有URL） -->
        <div v-if="state.appInfo.url" style="margin-top: 20px; text-align: center;">
          <el-button type="primary" @click="openBusinessPage">
            <el-icon>
              <Link />
            </el-icon>
            打开业务页面
          </el-button>
        </div>

        <!-- 未查到业务提示 -->
        <el-alert v-if="!state.appInfo.title && !state.appInfo.url" title="未查询到详细业务信息" type="info" :closable="false"
          show-icon style="margin-top: 20px;">
        </el-alert>
      </div>
    </div>

    <template #footer>
      <div style="text-align: right;">
        <el-button @click="state.dialogVisible = false">关闭</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive } from 'vue';
import { Loading, Link } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import type { AppInfoDto } from '../utils/appinfo';
import type { DataResponse } from '@/types/commons/DataResponse';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';

const state = reactive({
  dialogVisible: false,
  loading: false,
  appId: '',
  appModel: '',
  appInfo: {} as AppInfoDto
});

/**
 * 打开窗口并加载业务详情
 * @param isOpen 是否打开
 * @param appId 业务对象ID
 * @param appModel 业务类型
 */
const openWin = (isOpen: boolean, appId: string, appModel: string) => {
  state.dialogVisible = isOpen;
  if (isOpen) {
    state.appId = appId;
    state.appModel = appModel;
    state.appInfo = {};
    loadAppInfo();
  }
};

/**
 * 加载业务详情
 */
const loadAppInfo = () => {
  if (!state.appId || !state.appModel) {
    notice.byError('业务ID和业务类型不能为空');
    return;
  }

  state.loading = true;

  farm2Request.submit(
    'api/social/appInfo',
    RequestTypeEnum.post,
    undefined,
    {
      id: state.appModel,
      id1: state.appId
    }
  ).then((response: DataResponse) => {
    state.loading = false;
    if (response && response.data) {
      state.appInfo = response.data as AppInfoDto;
    } else {
      state.appInfo = {};
    }
  }).catch((error: unknown) => {
    state.loading = false;
    console.error('查询业务详情失败:', error);
    // 即使失败也显示基本信息
    state.appInfo = {
      id: state.appId
    };
  });
};

/**
 * 在新窗口打开业务页面
 */
const openBusinessPage = () => {
  if (state.appInfo.url) {
    window.open(state.appInfo.url, '_blank');
  }
};

// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>

<style scoped>
.app-info-container {}

.el-descriptions {
  margin-bottom: 10px;
}
</style>
