<template>
  <div class="common-layout scan-page">
    <el-card class="scan-card" shadow="always">
      <div class="scan-icon">
        <el-icon :size="40" color="#67c23a"><Loading /></el-icon>
      </div>
      <h3>正在唤起钉钉授权...</h3>
      <p class="scan-tip">即将跳转到钉钉，请在钉钉中点"授权登录"</p>
      <p v-if="errorMsg" class="scan-error">{{ errorMsg }}</p>
    </el-card>
  </div>
</template>

<script setup lang="ts">
/**
 * 钉钉扫码登录中间页（钉钉 App 扫 PC 浏览器二维码后打开）
 * <p>
 * 流程：
 * <ol>
 *     <li>用户用钉钉 App 扫 PC 浏览器上的二维码 → 钉钉 App 打开 {@code /dingtalk-scan/{qrKey}}</li>
 *     <li>本页面调 {@code /api/dingtalk/oauth/prepare-scan} 拿 authorizeUrl + state（含 qrKey）</li>
 *     <li>跳转到钉钉 OAuth 页面（用户授权）</li>
 *     <li>钉钉回调到 {@code /oauth/dingtalk-callback?code=xxx&state=random.dq_xxx}</li>
 *     <li>callback 解析 state 拿 qrKey → 走 B 模式 → 写 cache[qrKey] = ticket</li>
 *     <li>PC 浏览器**轮询** {@code /qrcode/{qrKey}/status} 拿 ticket → 跳 /sso/login 写 cookie</li>
 * </ol>
 * <p>
 * <b>关键</b>：本页面是钉钉 App 内浏览器打开，**不**写 PC 浏览器 cookie。
 * cookie 写入通过 PC 浏览器轮询 + 跳 /sso/login 完成。
 */
import { onMounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import apiClient from '@/service/remoteRequests/axiosClient';
import notice from '@/components/msg/FarmNotice';
import { Loading } from '@element-plus/icons-vue';

const route = useRoute();
const errorMsg = ref('');
onMounted(async () => {
  const qrKey = String(route.params.qrKey || '');
  if (!qrKey) {
    errorMsg.value = 'qrKey 缺失';
    notice.byError(errorMsg.value);
    return;
  }
  try {
    // redirectUri = PC 浏览器的 callback URL（**不**是钉钉 App 内当前 URL）
    // PC 浏览器 callback 时会处理 state 含 qrKey → 走 B 模式
    const redirectUri = window.location.origin + '/oauth/dingtalk-callback';
    const resp = await apiClient.get('api/dingtalk/oauth/prepare-scan', { params: { qrKey, redirectUri } });
    const data = resp.data?.data as { authorizeUrl: string };
    if (data?.authorizeUrl) {
      // 跳转到钉钉 OAuth
      window.location.href = data.authorizeUrl;
    } else {
      errorMsg.value = '未拿到 authorizeUrl';
      notice.byError(errorMsg.value);
    }
  } catch (e: unknown) {
    errorMsg.value = (e as Error)?.message || '准备扫码登录失败';
    notice.byError(errorMsg.value);
  }
});
</script>

<style scoped>
.scan-page {
  background: linear-gradient(135deg, #409eff 0%, #1e3c72 100%);
  display: flex; align-items: center; justify-content: center;
}
.scan-card { width: 480px; max-width: 90%; text-align: center; }
.scan-icon { margin-bottom: 8px; }
.scan-card h3 { margin: 0 0 12px; color: #25396f; }
.scan-tip { color: #666; font-size: 14px; margin: 8px 0; }
.scan-error { color: #f56c6c; font-size: 13px; margin-top: 12px; }
</style>
