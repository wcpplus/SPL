<template>
  <div class="common-layout">
    <el-card class="callback-card" shadow="always">
      <template #header>
        <div class="header">
          <h3>{{ title }}</h3>
        </div>
      </template>

      <!-- v0.4.2 J 修正：B-mode BOUND → 手机端只显示通用"扫码成功"，PC 端会自动登录（cookie 写到 PC） -->
      <!-- v0.4.3 K：加 !isAppLogin 守卫——App 模式 BOUND 走 onMounted 立即跳 /sso/login，不渲染 -->
      <div v-if="bindStatus === 'BOUND' && qrKey && !isAppLogin" class="content bind-success-block">
        <el-icon :size="48" color="#67c23a"><Check /></el-icon>
        <p class="msg-success" style="margin-top: 12px;">扫码成功！请回到电脑端继续操作</p>
      </div>

      <!-- A-mode BOUND：直接在 PC 上完成 OAuth，callback 页就是 PC 端（保留原"立即进入系统"按钮） -->
      <div v-else-if="bindStatus === 'BOUND'" class="content">
        <p class="msg-success">{{ message }}</p>
        <p v-if="countdown > 0" class="countdown">{{ countdown }} 秒后自动进入系统</p>
        <el-button type="primary" @click="goToHome" style="margin-top: 16px;">立即进入系统</el-button>
      </div>

      <!-- v0.4.2 J 修正：B-mode NOT_SYNCED → 手机端只显示通用"扫码成功"，详情在 PC 端 -->
      <!-- v0.4.3 K：加 !isAppLogin 守卫——App 模式 NOT_SYNCED 走自己的提示分支 -->
      <div v-else-if="bindStatus === 'NOT_SYNCED' && qrKey && !isAppLogin" class="content bind-success-block">
        <el-icon :size="48" color="#67c23a"><Check /></el-icon>
        <p class="msg-success" style="margin-top: 12px;">扫码成功！请回到电脑端继续操作</p>
        <p class="hint-secondary">PC 端会显示详细说明（请联系管理员同步）</p>
      </div>

      <!-- v0.4.2 I 修正：UNBOUND + qrKey（手机端）只显示通用"扫码成功"，自助绑定表单在 PC 端 -->
      <!-- v0.4.3 K：加 !isAppLogin 守卫——App 模式 UNBOUND 走自绑表单（下一个分支） -->
      <div v-else-if="bindStatus === 'UNBOUND' && qrKey && !isAppLogin" class="content bind-success-block">
        <el-icon :size="48" color="#67c23a"><Check /></el-icon>
        <p class="msg-success" style="margin-top: 12px;">扫码成功！请回到电脑端继续操作</p>
        <p class="hint-secondary">PC 端会显示自助绑定表单（请输入本地账密）</p>
      </div>

      <!-- v0.4.3 K：App 模式 UNBOUND → 手机端自绑表单（区别于 B-mode 的"扫码成功"提示） -->
      <div v-else-if="bindStatus === 'UNBOUND' && isAppLogin" class="content app-selfbind-block">
        <p class="msg-secondary" style="margin-bottom: 16px;">{{ message }}</p>
        <el-form ref="formRef" :model="bindForm" :rules="bindRules" label-position="top" size="default">
          <el-form-item label="登录名" prop="loginname">
            <el-input v-model="bindForm.loginname" placeholder="请输入 SKC 登录名" :disabled="bindSubmitting" />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input v-model="bindForm.password" type="password" placeholder="请输入密码" show-password :disabled="bindSubmitting" @keyup.enter="onAppSelfBindSubmit" />
          </el-form-item>
          <p v-if="bindError" class="form-error">{{ bindError }}</p>
          <el-button type="primary" :loading="bindSubmitting" @click="onAppSelfBindSubmit" style="width: 100%;">
            {{ bindSubmitting ? '绑定中...' : '绑定并进入' }}
          </el-button>
        </el-form>
      </div>

      <!-- v0.4.3 K：App 模式 NOT_SYNCED → 提示联系管理员先同步（不返登录，让用户去 PC 端操作） -->
      <div v-else-if="bindStatus === 'NOT_SYNCED' && isAppLogin" class="content">
        <p>{{ message }}</p>
        <el-button @click="goToLogin" style="margin-top: 16px;">返回登录</el-button>
      </div>

      <!-- UNBOUND（A-mode 直接 OAuth，无 qrKey）或 NOT_SYNCED：仅提示 + 倒计时返登录 -->
      <div v-else-if="bindStatus === 'UNBOUND' || bindStatus === 'NOT_SYNCED'" class="content">
        <p>{{ message }}</p>
        <p v-if="countdown > 0" class="countdown">{{ countdown }} 秒后返回登录页</p>
        <el-button @click="goToLogin" style="margin-top: 16px;">返回登录</el-button>
      </div>

      <!-- v0.4.3 K 修正：bindStatus=ERROR（企微 API 业务失败，如 errcode=60020 IP 白名单未配）— 展示原始 errmsg 方便排查 -->
      <div v-else-if="bindStatus === 'ERROR'" class="content error-block">
        <el-icon :size="48" color="#f56c6c"><CircleClose /></el-icon>
        <p class="msg-error" style="margin-top: 12px;">{{ message || '登录失败' }}</p>
        <p v-if="errcode !== undefined" class="hint-secondary">errcode: {{ errcode }}</p>
        <el-button @click="goToLogin" style="margin-top: 16px;">返回登录</el-button>
      </div>

      <!-- 错误态 -->
      <div v-else class="content">
        <p>{{ message || '处理中...' }}</p>
        <el-button v-if="message" @click="goToLogin" style="margin-top: 16px;">返回登录</el-button>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
/**
 * 企微 OAuth 回调页（v0.4.2 B 真实实现 + v0.4.2 I/J 修正）
 * <p>
 * 流程（从 URL 拿 code+state → 调后端 /api/wecom/oauth/callback → 3 路径）：
 * <ul>
 *     <li><b>BOUND</b>：已绑账密 → 跳 /sso/login 写 cookie → 进首页</li>
 *     <li><b>UNBOUND + qrKey</b>（B-mode 扫码登录）/ <b>NOT_SYNCED + qrKey</b>：
 *         本页（手机端）<b>只</b>显示"扫码成功！请回电脑继续"提示；
 *         自助绑定表单在 PC 端 login_box.vue 走 pcSelfBindVisible 流程（之前 v0.4.2 I 错误地把表单放在本手机端，已修正）。</li>
 *     <li><b>UNBOUND 无 qrKey</b>（A-mode 直接 OAuth）/ <b>NOT_SYNCED 无 qrKey</b>：仅提示联系管理员</li>
 * </ul>
 */
import { ref, onMounted, computed, reactive } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import apiClient from '@/service/remoteRequests/axiosClient';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { Check, CircleClose } from '@element-plus/icons-vue';
import farmPasswordUtils from '@/hook/farmPasswordUtils';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { FormInstance, FormRules } from 'element-plus';

interface CallbackResult {
  bindStatus: 'BOUND' | 'UNBOUND' | 'NOT_SYNCED' | 'ERROR' | string;
  exuserid?: string;
  loginname?: string;
  exname?: string;
  ticket?: string;
  qrKey?: string;  // v0.4.3 K：App 模式时后端生成临时 app_<uuid32>，前端 selfBind 提交要用
  message?: string;
  // v0.4.3 K 修正：bindStatus=ERROR 时（企微 API 业务失败，如 errcode=60020 IP 白名单未配）携带结构化错误字段
  errcode?: number;
  errmsg?: string;
}

const route = useRoute();
const router = useRouter();
const bindStatus = ref('');
const message = ref('');
const ticket = ref('');
const loginname = ref('');
const exname = ref('');
const exuserid = ref('');
// v0.4.3 K 修正：bindStatus=ERROR 时携带的结构化错误信息
const errcode = ref<number | undefined>(undefined);
/** v0.4.2 I：从 state 中提取的 qrKey（B-mode 扫码登录才有；A-mode 直接 OAuth 为空） */
const qrKey = ref('');
const countdown = ref(0);
let timer: number | null = null;

/** v0.4.3 K：是否企微 App 内点应用登录（state == "app_login"） */
const isAppLogin = ref(false);

/** v0.4.3 K：手机端自绑表单 state（恢复 v0.4.2 I 之前删的，复用 PC 端 onPcSelfBindSubmit 的 3 步模板） */
const formRef = ref<FormInstance>();
const bindSubmitting = ref(false);
const bindError = ref('');
const bindForm = reactive({
  loginname: '',
  password: '',
});
const bindRules: FormRules = {
  loginname: [{ required: true, message: '请输入登录名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
};

const title = computed(() => {
  if (bindStatus.value === 'BOUND') return '登录成功';
  if (bindStatus.value === 'UNBOUND') {
    // v0.4.3 K：App 模式走自绑表单（区别于 B-mode 的"扫码成功"提示）
    if (isAppLogin.value) return '自助绑定账号';
    return qrKey.value ? '请回电脑端继续' : '尚未绑定账号';
  }
  if (bindStatus.value === 'NOT_SYNCED') return '该企微用户未同步';
  // v0.4.3 K 修正：bindStatus=ERROR（企微 API 业务失败）
  if (bindStatus.value === 'ERROR') return '登录失败';
  return '处理中...';
});

const startCountdown = () => {
  countdown.value = bindStatus.value === 'BOUND' ? 3 : 5;
  timer = window.setInterval(() => {
    countdown.value--;
    if (countdown.value <= 0) {
      if (timer) clearInterval(timer);
      if (bindStatus.value === 'BOUND') goToHome();
      else goToLogin();
    }
  }, 1000);
};

const goToHome = () => {
  if (timer) clearInterval(timer);
  // 跳 /sso/login 让它走 cookie 设置 + 跳主页
  router.replace(`/sso/login?path=/&ticket=${ticket.value}`);
};
const goToLogin = () => {
  if (timer) clearInterval(timer);
  router.replace('/login');
};

/**
 * 从 state 提取 qrKey（state 格式 = "random.qrKey"，用 . 分隔避免 URL hash 截断）
 * <p>
 * 只有 B-mode 扫码登录会带 qrKey（qr_ 前缀），A-mode 直接 OAuth 没有。
 * 提取失败时返空串，前端会走 A-mode 的"仅提示"分支。
 */
const extractQrKey = (state: string): string => {
  if (!state || !state.includes('.')) return '';
  const parts = state.split('.');
  const tail = parts[parts.length - 1];
  return tail && tail.startsWith('qr_') ? tail : '';
};

/**
 * v0.4.3 K：从 state 提取是否 App 模式
 * <p>
 * App 模式用固定串 "app_login"（区别于 A/B 模式的 "random" / "random.qrKey"）
 */
const extractIsAppLogin = (state: string): boolean => {
  return state === 'app_login';
};

/**
 * v0.4.3 K：手机端自绑表单提交（企微 App 内点应用 → 未绑账密 → 弹表单）
 * <p>
 * 复用 PC 端 login_box.vue onPcSelfBindSubmit 的 3 步模板：
 *   1) POST /api/login/info 拿 webcode + syscode
 *   2) farmPasswordUtils.encodeWebPassword 算 webPassword
 *   3) POST /api/wecom/oauth/self-bind 提交 { qrKey, loginname, code, password }
 * <p>
 * 成功后直接 window.location.href = /sso/login?ticket=...（不走 router，因为要走
 * /sso/login 写 cookie 的服务端重定向链；router.replace 不会触发完整 location 切换）
 */
const onAppSelfBindSubmit = async () => {
  if (!formRef.value) return;
  await formRef.value.validate(async (valid: boolean) => {
    if (!valid) return;
    bindError.value = '';
    bindSubmitting.value = true;
    try {
      const infoResp = await Farm2Request.submit('api/login/info', RequestTypeEnum.post, ref(false), {
        loginname: bindForm.loginname, password: 'none', code: 'none'
      }) as DataResponse;
      const codes = infoResp.data as { webcode: { code: string, val: string }, syscode: string };
      const webPassword: string = await new Promise((resolve) => {
        farmPasswordUtils.encodeWebPassword(codes.syscode, codes.webcode.val, bindForm.password, (wp: string) => resolve(wp));
      });
      const resp = await apiClient.post('api/wecom/oauth/self-bind', {
        qrKey: qrKey.value,
        loginname: bindForm.loginname,
        code: codes.webcode.code,
        password: webPassword,
      });
      const data = resp.data?.data;
      if (data?.bindStatus === 'BOUND' && data.ticket) {
        // 成功 → 跳 /sso/login 写 cookie（与 PC 端 onPcSelfBindSubmit 一致）
        window.location.href = `/sso/login?path=/&ticket=${encodeURIComponent(data.ticket)}`;
      } else {
        // v0.4.3 K 修正：业务异常时 GlobalExceptionHandler 返 {code, msg, data:null}，msg 在顶层不在 data 里
        bindError.value = resp.data?.msg || data?.message || '绑定失败';
      }
    } catch (e: unknown) {
      // v0.4.3 K：手机端友好翻译（PC 端"二维码已过期"对没用二维码的用户不友好）
      const err = e as { message?: string; response?: { data?: { msg?: string } } };
      const raw = err.response?.data?.msg || err.message || '绑定失败';
      if (raw.includes('二维码已过期') || raw.includes('不在绑定态')) {
        bindError.value = '绑定会话已过期（5 分钟），请回到企微工作台重新点击 SKC 应用';
      } else if (raw.includes('本地用户不存在') || raw.includes('登录名或密码错') || raw.includes('MATCHES_FALSEMSG')) {
        bindError.value = '登录名或密码错误，请重试';
      } else {
        bindError.value = raw;
      }
    } finally {
      bindSubmitting.value = false;
    }
  });
};

/**
 * v0.4.2 I 修正：自绑表单**已不在 callback 页**（这是手机端），改在 PC 端 login_box.vue 走 pcSelfBindVisible 流程。
 * callback 页（手机端）UNBOUND+qrKey 时只显示"扫码成功"提示，不再渲染表单也不再提交 selfBind。
 * <p>
 * v0.4.3 K 补充：App 模式（企微内点应用）下手机端要能自绑，所以 onAppSelfBindSubmit 在 App 模式 UNBOUND 时启用。
 */

onMounted(async () => {
  const code = String(route.query.code || '');
  const state = String(route.query.state || '');
  if (!code) {
    message.value = '缺少 code 参数（请检查企微应用「主页 URL」是否配为企微 OAuth authorize URL，含 redirect_uri=https://local.wcpknow.com/oauth/callback）';
    bindStatus.value = 'ERROR';
    return;
  }
  if (!state) {
    // v0.4.3 K 修正：state 缺失 → 异常路径（正确流程是：企微 OAuth authorize URL 必传 state=app_login，企微原样回传）
    message.value = '缺少 state 参数（请检查企微应用「主页 URL」是否配为企微 OAuth authorize URL，state=app_login 必传）';
    bindStatus.value = 'ERROR';
    return;
  }
  // v0.4.2 I：提前抽 qrKey（B-mode 才有；App 模式 callback 后端会生成临时 app_xxx 覆盖）
  qrKey.value = extractQrKey(state);
  // v0.4.3 K：App 模式标记
  isAppLogin.value = extractIsAppLogin(state);
  try {
    const resp = await apiClient.get('api/wecom/oauth/callback', { params: { code, state } });
    const data = resp.data?.data as CallbackResult | undefined;
    // v0.4.3 K 修正：data 可能为 null（GlobalExceptionHandler 兜底返回 {code:0, msg, data:null}），
    // 此时落到 ERROR 分支用 resp.data?.msg 兜底展示，避免再触发 TypeError
    if (!data) {
      bindStatus.value = 'ERROR';
      message.value = resp.data?.msg || '登录失败（响应数据为空）';
      notice.byError(message.value);
      return;
    }
    bindStatus.value = data.bindStatus;
    ticket.value = data.ticket || '';
    loginname.value = data.loginname || '';
    exname.value = data.exname || '';
    exuserid.value = data.exuserid || '';
    errcode.value = data.errcode;
    // v0.4.3 K：覆盖前端 qrKey（B-mode 时等于 extractQrKey 提取值；App 模式时是后端生成的 app_<uuid32>）
    if (data.qrKey) {
      qrKey.value = data.qrKey;
    }
    if (data.bindStatus === 'BOUND') {
      message.value = `欢迎 ${data.exname || data.loginname}（${data.loginname}）`;
      notice.bySuccess(message.value);
      // v0.4.3 K：App 模式 BOUND → 立即跳 /sso/login 写 cookie（写企微 App 内浏览器，不倒计时）
      if (isAppLogin.value && data.ticket) {
        window.location.href = `/sso/login?path=/&ticket=${encodeURIComponent(data.ticket)}`;
      } else if (!qrKey.value) {
        // v0.4.2 I 修正：B-mode（qrKey 不空）只显示"扫码成功"提示，不调 startCountdown
        // ——否则 3s 后手机端会被跳到 /sso/login（写 cookie 到企微 App 内浏览器），体验割裂
        // PC 端会自己轮询命中 BOUND 跳 /sso/login 写 PC 浏览器的 cookie
        // A-mode（qrKey 空）才走 startCountdown → goToHome（写当前 PC 浏览器 cookie）
        startCountdown();
      }
    } else if (data.bindStatus === 'UNBOUND') {
      if (isAppLogin.value) {
        // v0.4.3 K：App 模式 UNBOUND → 手机端自绑表单（不是"扫码成功"提示）
        // 表单通过模板 v-if 渲染，qrKey 已设（callback 后端生成 app_xxx）
        message.value = data.message || `该企微账号（${data.exuserid}）尚未绑定本地账号，请输入账密完成绑定`;
      } else if (qrKey.value) {
        // v0.4.2 I 修正：B-mode 扫码 → 手机端只显示"扫码成功"提示（不倒计时，停留本页）
        // 自助绑定表单在 PC 端（login_box.vue）展示
        message.value = '请回到电脑端继续操作，PC 端会显示自助绑定表单';
      } else {
        // A-mode 直接：仅提示 + 倒计时返登录
        message.value = data.message || `该企微账号（${data.exuserid}）尚未绑定本地账号，请联系管理员在「系统管理 → 外部用户」中绑定。`;
        startCountdown();
      }
    } else if (data.bindStatus === 'NOT_SYNCED') {
      if (isAppLogin.value) {
        // v0.4.3 K：App 模式 NOT_SYNCED → 提示联系管理员（不能在手机端自绑，无倒计时）
        message.value = data.message || '该企微用户未在 SKC 同步，请联系管理员先执行「手动同步」';
      } else {
        message.value = data.message || `该企微用户（${data.exuserid}）未在 SKC 同步，请联系管理员先执行「手动同步」。`;
        startCountdown();
      }
    } else if (data.bindStatus === 'ERROR') {
      // v0.4.3 K 修正：企微 API 业务失败（errcode != 0，controller 已结构化返回 bindStatus=ERROR + errmsg）
      // 直接展示后端透传的 errmsg（用户与 PC 端约定用英文 errmsg 方便定位 IP 白名单等问题）
      message.value = data.message || data.errmsg || '企微接口调用失败';
      notice.byError(message.value);
    } else {
      message.value = '未知状态';
    }
  } catch (e: unknown) {
    bindStatus.value = 'ERROR';
    const err = e as { message?: string };
    message.value = err.message || '登录失败';
    notice.byError(message.value);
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
.callback-card { width: 480px; max-width: 90%; }
.header { text-align: center;padding-top: 20px; }
.header h3 { margin-top: 8px; }
.content { text-align: center; padding: 20px 0; }
.hint { color: #666; line-height: 1.6; margin-bottom: 20px; }
.msg-success { color: #67c23a; font-weight: 600; }
.countdown { color: #999; margin-top: 12px; font-size: 13px; }
.form-error { color: #f56c6c; font-size: 13px; margin: 8px 0 0; text-align: left; }
.bind-success-block { padding: 20px 0; }
.hint-secondary { color: #999; font-size: 12px; margin-top: 12px; }

/* v0.4.3 K：App 模式手机端自绑表单样式 */
.app-selfbind-block { padding: 8px 0; text-align: left; }
.app-selfbind-block .msg-secondary { color: #666; line-height: 1.5; }

/* v0.4.3 K 修正：bindStatus=ERROR 错误块样式（企微 API 业务失败） */
.error-block { padding: 20px 0; }
.error-block .msg-error { color: #f56c6c; font-weight: 600; line-height: 1.5; word-break: break-all; }
</style>
