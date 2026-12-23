<template>
  <el-dialog v-model="dialogVisible" :title="dialogTitle" width="440" :close-on-click-modal="false" @close="onClose">
    <div v-loading="qrcodeLoading" class="qrcode-wrapper">
      <!-- 二维码 + 状态文字 + 刷新按钮：自绑表单出现时隐藏（用户已扫完，进入自绑阶段） -->
      <template v-if="!pcSelfBindVisible">
        <div v-if="qrcodeDataUrl" class="qrcode-img-wrap">
          <img :src="qrcodeDataUrl" alt="二维码" class="qrcode-img" />
        </div>
        <div v-else class="qrcode-placeholder">{{ qrcodePlaceholder }}</div>
        <p class="qrcode-tip">请使用 <strong>{{ cfg.label }}</strong> 扫一扫</p>
        <p class="qrcode-status">{{ statusText }}</p>
        <el-button v-if="statusExpired" type="primary" link @click="startScan">刷新二维码</el-button>
      </template>
      <!-- PC 端自绑表单（UNBOUND 状态走这里；企微渠道的 NOT_SYNCED 也走这里） -->
      <div v-if="pcSelfBindVisible" class="pc-selfbind-block">
        <p class="selfbind-tip">该{{ cfg.shortLabel }}账号尚未绑定本地账号，请输入本地账密完成自助绑定</p>
        <el-form :model="pcSelfBindForm" :rules="pcSelfBindRules" ref="pcSelfBindFormRef" @submit.prevent>
          <el-form-item prop="loginname">
            <el-input v-model="pcSelfBindForm.loginname" placeholder="本地账号登录名" size="large" clearable />
          </el-form-item>
          <el-form-item prop="password">
            <el-input v-model="pcSelfBindForm.password" type="password" placeholder="登录密码" show-password size="large" />
          </el-form-item>
          <p v-if="pcSelfBindError" class="form-error">{{ pcSelfBindError }}</p>
          <el-button type="primary" :loading="pcSelfBindSubmitting" @click="onPcSelfBindSubmit" style="width: 100%;" size="large">
            绑定并登录
          </el-button>
        </el-form>
      </div>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
/**
 * 扫码登录二维码弹窗（企微 / 钉钉共用）
 * <p>
 * v0.4.3 起把企微扫码弹窗抽成通用组件，两个渠道的**交互形态完全一致**：
 * <ol>
 *     <li>调 {@code {api}/oauth/authorize?qrKey=xxx&redirectUri=...} 拿 qrcodeUrl（二维码内容）+ qrKey</li>
 *     <li>前端用 qrcode 库生成 QR 图片显示在弹窗里</li>
 *     <li>用户用对应 App 扫 → 打开 {@code /scan/{qrKey}}（钉钉为 {@code /dingtalk-scan/{qrKey}}）</li>
 *     <li>scan 页面自动调 {@code {api}/oauth/prepare-scan} 拿授权 URL → 跳渠道 OAuth</li>
 *     <li>渠道回调 callback 解析 state 拿 qrKey → 写 cache[qrKey]=ticket</li>
 *     <li>本弹窗**每 2 秒轮询** {@code {api}/oauth/qrcode/{qrKey}/status} 拿 ticket</li>
 *     <li>拿到 BOUND ticket → 跳 {@code /sso/login?ticket=...} 写 cookie + 跳主页</li>
 * </ol>
 * <p>
 * <b>关键</b>：扫码完成后是 PC 浏览器（弹窗所在）拿到 cookie，**不**是手机 App。
 * 所以不能用 callback 页面写 cookie。
 * <p>
 * <b>渠道差异</b>（见 {@code CHANNELS}）：
 * <ul>
 *     <li>API 前缀：{@code api/wecom/oauth} vs {@code api/dingtalk/oauth}</li>
 *     <li>qrKey 前缀：{@code qr_} vs {@code dq_}（后端 callback 靠前缀反解 qrKey）</li>
 *     <li>回调路由：{@code /oauth/callback} vs {@code /oauth/dingtalk-callback}</li>
 *     <li>NOT_SYNCED 时是否给自助绑定表单：企微<b>是</b>（后端可 auto-sync 兜底）；
 *         钉钉<b>否</b>（数据源在 openplatform，需管理员先同步钉钉通讯录）</li>
 * </ul>
 */
import { computed, reactive, ref, watch } from 'vue';
import apiClient from '@/service/remoteRequests/axiosClient';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import farmPasswordUtils from '@/hook/farmPasswordUtils';
import QRCode from 'qrcode';

interface ChannelConfig {
  /** 后端 OAuth 端点前缀 */
  api: string;
  /** qrKey 前缀（后端 callback 按前缀反解 qrKey） */
  qrKeyPrefix: string;
  /** 完整渠道名（用于"请使用 XX 扫一扫"） */
  label: string;
  /** 简称（用于"该 XX 账号尚未绑定"） */
  shortLabel: string;
  /** 前端 OAuth 回调页路由 */
  redirectPath: string;
  /** NOT_SYNCED 时是否展示自助绑定表单（钉钉 false：需管理员先同步通讯录） */
  notSyncedAllowSelfBind: boolean;
}

/** 渠道配置表（新增渠道时在此登记即可，无需改动组件内部逻辑） */
const CHANNELS: Record<string, ChannelConfig> = {
  wecom: {
    api: 'api/wecom/oauth',
    qrKeyPrefix: 'qr_',
    label: '企业微信',
    shortLabel: '企微',
    redirectPath: '/oauth/callback',
    notSyncedAllowSelfBind: true,
  },
  dingtalk: {
    api: 'api/dingtalk/oauth',
    qrKeyPrefix: 'dq_',
    label: '钉钉',
    shortLabel: '钉钉',
    redirectPath: '/oauth/dingtalk-callback',
    notSyncedAllowSelfBind: false,
  },
};

const props = defineProps<{
  /** 渠道 key：wecom / dingtalk */
  channel: string;
  /** 弹窗显隐（v-model） */
  modelValue: boolean;
}>();

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void;
}>();

const cfg = computed<ChannelConfig>(() => CHANNELS[props.channel] || CHANNELS.wecom);
const dialogVisible = computed({
  get: () => props.modelValue,
  set: (v: boolean) => emit('update:modelValue', v),
});
const dialogTitle = computed(() => `${cfg.value.label}扫码登录`);

const qrcodeLoading = ref(false);
const qrcodeDataUrl = ref('');
const qrcodePlaceholder = ref('二维码生成中...');
const statusText = ref('');
const statusExpired = ref(false);
// PC 端自绑表单状态
const pcSelfBindVisible = ref(false);
const pcSelfBindSubmitting = ref(false);
const pcSelfBindError = ref('');
const pcSelfBindFormRef = ref();
const pcSelfBindForm = reactive({ loginname: '', password: '' });
const pcSelfBindRules = {
  loginname: [{ required: true, message: '请输入登录名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
};
let qrKey = '';
let pollTimer: number | null = null;
let expiredTimer: number | null = null;

const stopTimers = () => {
  if (pollTimer) { clearInterval(pollTimer); pollTimer = null; }
  if (expiredTimer) { clearTimeout(expiredTimer); expiredTimer = null; }
};

const resetState = () => {
  qrcodeDataUrl.value = '';
  statusText.value = `请用${cfg.value.label}扫一扫`;
  statusExpired.value = false;
  pcSelfBindVisible.value = false;
  pcSelfBindForm.loginname = '';
  pcSelfBindForm.password = '';
  pcSelfBindError.value = '';
};

const onClose = () => {
  stopTimers();
  resetState();
};

/**
 * 拉取二维码并启动轮询（弹窗打开时自动触发；"刷新二维码"按钮也会调它）
 */
const startScan = async () => {
  stopTimers();
  resetState();
  qrcodeLoading.value = true;
  qrcodePlaceholder.value = '二维码生成中...';
  statusText.value = '';
  try {
    // 1) 拿 qrKey + 二维码内容 URL
    qrKey = cfg.value.qrKeyPrefix + Math.random().toString(36).slice(2) + Date.now().toString(36);
    const redirectUri = window.location.origin + cfg.value.redirectPath;
    const resp = await apiClient.get(`${cfg.value.api}/authorize`, { params: { qrKey, redirectUri } });
    const data = resp.data?.data as { qrcodeUrl: string; mode: string };
    if (!data?.qrcodeUrl) {
      qrcodePlaceholder.value = '未拿到 qrcodeUrl';
      qrcodeLoading.value = false;
      return;
    }
    // 2) 用 qrcode 库生成 QR dataURL
    qrcodeDataUrl.value = await QRCode.toDataURL(data.qrcodeUrl, { width: 240, margin: 1, color: { dark: '#000', light: '#fff' } });
    qrcodeLoading.value = false;
    // 3) 启动轮询
    startPoll();
    // 4) 60s 过期
    expiredTimer = window.setTimeout(() => {
      stopTimers();
      statusText.value = '二维码已过期，请刷新';
      statusExpired.value = true;
    }, 60_000);
  } catch (e: unknown) {
    const err = e as { message?: string };
    qrcodePlaceholder.value = err.message || '加载失败';
    qrcodeLoading.value = false;
  }
};

const startPoll = () => {
  pollTimer = window.setInterval(async () => {
    if (!qrKey) return;
    try {
      const resp = await apiClient.get(`${cfg.value.api}/qrcode/${qrKey}/status`);
      const data = resp.data?.data as { status: string; ticket?: string; message?: string };
      if (!data) return;
      if (data.status === 'BOUND' && data.ticket) {
        stopTimers();
        statusText.value = '登录成功！正在跳转...';
        // 跳 /sso/login 走 cookie 设置 + 跳主页（PC 浏览器拿 cookie）
        window.location.href = `/sso/login?path=/&ticket=${encodeURIComponent(data.ticket)}`;
      } else if (data.status === 'UNBINDING' || data.status === 'UNBOUND') {
        // UNBINDING/UNBOUND 都走 PC 端自绑表单（后端 cache 实际值是 "UNBOUND:outerId"）
        stopTimers();
        statusText.value = `${cfg.value.shortLabel}账号已扫描，请在下方输入本地账密完成自助绑定`;
        pcSelfBindVisible.value = true;
      } else if (data.status === 'NOT_SYNCED') {
        stopTimers();
        if (cfg.value.notSyncedAllowSelfBind) {
          // 企微：后端 selfBind 会再调 syncOneUser 兜底（幂等），可自助绑定
          statusText.value = `${cfg.value.shortLabel}账号已扫描，但 SKC 暂未同步该用户`;
          pcSelfBindVisible.value = true;
        } else {
          // 钉钉：数据源在 openplatform，需管理员先同步通讯录，不提供自助绑定
          statusText.value = data.message || `${cfg.value.shortLabel}账号已扫描，但 SKC 暂未同步该用户，请联系管理员`;
        }
      } else if (data.status === 'EXPIRED') {
        stopTimers();
        statusText.value = '二维码已过期，请刷新';
        statusExpired.value = true;
      }
      // WAITING 继续轮询
    } catch (e: unknown) {
      const err = e as { message?: string };
      console.warn('扫码轮询失败', err.message);
    }
  }, 2000);
};

/**
 * PC 端自绑表单提交
 * <p>
 * 1) POST /api/login/info 拿 webcode + syscode
 * 2) farmPasswordUtils.encodeWebPassword 算 webPassword
 * 3) POST {api}/oauth/self-bind 提交 { qrKey, loginname, code, password }
 * <p>
 * 成功后 PC 端直接跳 /sso/login 拿 cookie 进首页（不走轮询）。
 */
const onPcSelfBindSubmit = async () => {
  if (!pcSelfBindFormRef.value) return;
  await pcSelfBindFormRef.value.validate(async (valid: boolean) => {
    if (!valid) return;
    pcSelfBindError.value = '';
    pcSelfBindSubmitting.value = true;
    try {
      // 1) 拿 webcode + syscode
      const infoResp = await Farm2Request.submit('api/login/info', RequestTypeEnum.post, ref(false), {
        loginname: pcSelfBindForm.loginname, password: 'none', code: 'none'
      }) as DataResponse;
      const codes = infoResp.data as { webcode: { code: string, val: string }, syscode: string };
      // 2) 算 webPassword
      const webPassword: string = await new Promise((resolve) => {
        farmPasswordUtils.encodeWebPassword(codes.syscode, codes.webcode.val, pcSelfBindForm.password, (wp: string) => resolve(wp));
      });
      // 3) 提交 self-bind
      const resp = await apiClient.post(`${cfg.value.api}/self-bind`, {
        qrKey: qrKey,
        loginname: pcSelfBindForm.loginname,
        code: codes.webcode.code,
        password: webPassword,
      });
      const data = resp.data?.data;
      if (data?.bindStatus === 'BOUND' && data.ticket) {
        statusText.value = '绑定成功！正在跳转...';
        pcSelfBindVisible.value = false;
        window.location.href = `/sso/login?path=/&ticket=${encodeURIComponent(data.ticket)}`;
      } else {
        // 业务异常时 GlobalExceptionHandler 返 {code, msg, data:null}，msg 在顶层不在 data 里
        pcSelfBindError.value = resp.data?.msg || data?.message || '绑定失败';
      }
    } catch (e: unknown) {
      const err = e as { message?: string; response?: { data?: { msg?: string } } };
      const msg = err.response?.data?.msg || err.message || '绑定失败';
      pcSelfBindError.value = msg;
    } finally {
      pcSelfBindSubmitting.value = false;
    }
  });
};

// 弹窗打开 → 拉二维码 + 启动轮询；关闭 → 停轮询 + 重置
watch(() => props.modelValue, (visible) => {
  if (visible) {
    startScan();
  } else {
    stopTimers();
  }
});
</script>
<style>
/* 扫码登录弹窗样式（el-dialog 渲染到 body，scoped 失效，故用全局样式） */
.qrcode-wrapper { text-align: center; padding: 10px 0; }
.qrcode-img-wrap {
  display: inline-block;
  padding: 8px;
  border: 1px solid #eee;
  border-radius: 8px;
  /* 关键：解除 .farm2LoginForm img { max-height: 32px } 全局规则的限制（el-dialog 渲染到 body，scoped 失效） */
  max-height: none !important;
}
.qrcode-img {
  display: block !important;
  width: 200px !important;
  height: 200px !important;
  max-width: none !important;
  max-height: 200px !important;
  aspect-ratio: 1 / 1;
  object-fit: contain;
  margin: 0 auto;
  border-radius: 0 !important;  /* 覆盖 .farm2LoginForm img 的 border-radius: 10px */
}
.qrcode-placeholder { height: 260px; line-height: 260px; color: #999; font-size: 14px; }
.qrcode-tip { margin-top: 16px; font-size: 14px; color: #666; }
.qrcode-status { margin-top: 8px; font-size: 13px; color: #999; min-height: 18px; }

/* PC 端自绑表单样式 */
.pc-selfbind-block { margin-top: 16px; text-align: left; }
.pc-selfbind-block .selfbind-tip { font-size: 13px; color: #666; margin-bottom: 12px; line-height: 1.5; }
.pc-selfbind-block .form-error { color: #f56c6c; font-size: 13px; margin: 4px 0 12px; }
</style>
