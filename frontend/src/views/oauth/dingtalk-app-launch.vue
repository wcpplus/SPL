<template>
  <div class="common-layout">
    <el-card class="app-launch-card" shadow="always">
      <template #header>
        <div class="header">
          <h3>正在打开钉钉授权</h3>
        </div>
      </template>
      <div v-loading="!error" class="content">
        <p v-if="!error" class="hint">即将跳转到钉钉授权页...</p>
        <p v-else class="hint error">{{ error }}</p>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
/**
 * 钉钉端内点应用启动页
 * <p>
 * 钉钉开放平台「登录回调地址 / 应用主页 URL」配本页面 URL
 * （如 {@code https://{域名}/oauth/dingtalk-app-launch}）。
 * 用户在钉钉工作台点 SKC 应用 → 钉钉打开本页面 → 本页调
 * {@code /api/dingtalk/oauth/authorize?redirectUri=...&appLogin=true} 拿钉钉 OAuth URL →
 * 立刻 {@code window.location.href} 跳钉钉 → 钉钉 OAuth 授权 → 跳回
 * {@code /oauth/dingtalk-callback?code=xxx&state=app_login} → callback 走 App 模式分支。
 * <p>
 * <b>为什么需要这一层跳转</b>：钉钉应用主页 URL 不适合配带 query 参数的复杂 OAuth URL
 * （运营配错风险高、redirect_uri/state 等参数都暴露在外），所以用本页面作为
 * 「简洁主页 URL → 钉钉 OAuth URL」的转换器，state=app_login 在后端集中管理。
 */
import { onMounted, ref } from 'vue';
import apiClient from '@/service/remoteRequests/axiosClient';

const error = ref('');

onMounted(async () => {
  try {
    const redirectUri = window.location.origin + '/oauth/dingtalk-callback';
    const resp = await apiClient.get('api/dingtalk/oauth/authorize', {
      params: { redirectUri, appLogin: true },
    });
    const data = resp.data?.data as { authorizeUrl?: string; mode?: string };
    if (data?.authorizeUrl) {
      // 跳钉钉 OAuth（authorizeUrl 由后端 buildAuthorizeUrl 拼好）
      window.location.href = data.authorizeUrl;
    } else {
      error.value = '启动授权失败：未拿到 authorizeUrl';
    }
  } catch (e: unknown) {
    error.value = `启动授权失败：${(e as Error)?.message || '未知错误'}`;
  }
});
</script>

<style scoped>
.common-layout {
  background: linear-gradient(135deg, #409eff 0%, #1e3c72 100%);
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
}
.app-launch-card { width: 480px; max-width: 90%; }
.header { text-align: center; }
.content { text-align: center; padding: 30px 0; }
.hint { color: #666; line-height: 1.6; }
.hint.error { color: #f56c6c; }
</style>
