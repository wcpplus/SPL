<template>

  <div style="text-align: center;">
    <web_qr_code :img-width="120" :text="knowLinkRef"></web_qr_code>
  </div>
  <div class="skc_button_box"><el-button @click="copyKnowLink" style="width: 100%;" type="primary"
      plain>复制知识地址</el-button></div>
  <div class="skc_button_box" v-if="useUserInfo.isLogin&&!isMobile" > <el-button @click="openShareForm" style="width: 100%;"
      type="primary" plain>创建分享链接</el-button></div>

  <div class="skc_button_box" v-if="!isMobile"><el-button v-if="useUserInfo.isLogin" @click="sendKnow" style="width: 100%;"
      type="primary" plain>推送知识</el-button>
  </div>

  <div class="skc_button_box" v-if="!isMobile"> <el-button @click="farmPrintUtils.print()" style="width: 100%;" type="primary" plain>
      打印/导出PDF</el-button></div>

  <div class="skc_button_box" v-if="!isMobile"> <el-button @click="exportMdFile" :loading="exportingRef" :disabled="exportingRef"
      style="width: 100%;" type="primary" plain>
      导出Markdown</el-button></div>

  <el-dialog v-model="dialogVisibleRef" title="链接分享" width="500">
    <el-form :disabled="disableRef" v-loading="loadingFlag" :model="form" label-width="auto"
      style="max-width: 600px"><el-form-item label="私密性：">
        <el-radio-group v-model="form.codetype">
          <el-radio value="0">公开</el-radio>
          <el-radio value="1">提取码</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="有效期：">
        <el-radio-group v-model="form.timetype">
          <el-radio value="24">1天</el-radio>
          <el-radio value="168">7天</el-radio>
          <el-radio value="720">30天</el-radio>
          <el-radio value="0">永久</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item v-if="!form.sharekey">
        <el-button style="width: 100%;" type="primary" @click="onSubmit">创建链接</el-button>
      </el-form-item>
    </el-form>
    <div v-if="form.sharekey" class="SKC_shareInfo">
      <div class="skc_line">
        <span class="skc_title"> 分享内容：</span> {{ form.name }}
      </div>
      <div class="skc_line">
        <span class="skc_title"> 分享链接：</span> {{ form.link }}
      </div>
      <div class="skc_line" v-if="form.codetype == '1'">
        <span class="skc_title">&nbsp;&nbsp; 提取码：</span> {{ form.sharesecret }}
      </div>
      <div style="text-align: center;padding: 20px;">
        <web_qr_code :img-width="150" :text="form.link"></web_qr_code>
      </div>
      <div class="skc_line">
        <el-button style="width: 100%;" @click="copyKnowLink('share')" type="primary">复制</el-button>
      </div>
    </div>
  </el-dialog>
  <role_choose_win :choosehandle="chooseRoleSend" ref="postChooseWinRef"></role_choose_win>
</template>
<script setup lang="ts">
import web_qr_code from '../../components/web_qr_code.vue';
import useClipboard from 'vue-clipboard3'
import notice from '@/components/msg/FarmNotice';
import { computed, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import farmPrintUtils from '@/hook/farmPrintUtils';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import Role_choose_win from '@/views/system/role/role_choose_win.vue';
import farmClientUtils from '@/hook/farmClientUtils';
import FarmNotice from '@/components/msg/FarmNotice';
import { useDeviceStore } from '@/store/useDeviceStore.ts';
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const { toClipboard } = useClipboard()
const useUserInfo = useUserInfoStore();
const props = defineProps({
  appId: {
    type: String,
    required: true,
  },
  appModel: {
    type: String,
    required: true,
  },
  getHtmlFunc: {
    type: Function,
    required: false,
    default: () => { return '' }
  },
  getMetaFunc: {
    type: Function,
    required: false,
    default: () => { return null }
  },
});
const loadingFlag = ref(false);//加载中遮罩
const exportingRef = ref(false);//导出Markdown中（图片转base64耗时，防止重复点击）
const postChooseWinRef = ref();
const disableRef = ref(false);
const basePathRef = ref(extractHostFromURL(window.location.href));
const knowLinkRef = ref(extractHostFromURL(window.location.href) + "/knowview/" + props.appId)
const form = reactive({
  codetype: '0',
  timetype: '24',
  //--------------
  link: '',
  code: '',
  name: '',
  sharekey: '',
  sharesecret: '',
  sharelive: 0,
});

const dialogVisibleRef = ref(false);
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

const openShareForm = () => {
  dialogVisibleRef.value = true;
  disableRef.value = false;
  form.sharekey = '';
}

const onSubmit = () => {
  farm2Request
    .submit('api/social/share', RequestTypeEnum.post, loadingFlag,
      { appId: props.appId, appModel: props.appModel, time: form.timetype, type: form.codetype })
    .then((response: DataResponse) => {
      form.sharekey = '1';
      Object.assign(form, response.data);
      //console.log(response.data);
      disableRef.value = true;
      form.link = basePathRef.value + "/share/" + form.sharekey;
    })
    .catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}

// 复制字符串到剪贴板的方法
function copyKnowLink(link?: string) {
  try {
    if ('share' == link) {
      link = '链接：' + form.link + (form.codetype == '0' ? ('') : ('    提取码：' + form.sharesecret));
    } else {
      link = extractHostFromURL(window.location.href) + "/knowview/" + props.appId;
    }
    toClipboard(link);
    notice.bySuccess('已复制' + link);
  } catch (error) {
    notice.byError(String(error));
  }
}

const sendKnow = () => {
  //打开选择用户角色窗口
  postChooseWinRef.value.openWin(true);
}

/**
 * 导出 Markdown 时附带的知识元信息（由父组件通过 getMetaFunc 提供）
 */
interface ExportMdMeta {
  title?: string;
  author?: string;
  etime?: string;
  sno?: string;
  docdescribe?: string;
  tags?: string[];
  types?: string[];
}

/**
 * 将知识元信息拼接为 Markdown 头部
 */
const buildMetaHeader = (meta: ExportMdMeta | null): string => {
  if (!meta) {
    return '';
  }
  const lines: string[] = [];
  if (meta.title) {
    lines.push(`# ${meta.title}`, '');
  }
  const infos: string[] = [];
  if (meta.author) infos.push(`**作者**：${meta.author}`);
  if (meta.etime) infos.push(`**更新时间**：${meta.etime}`);
  if (meta.sno) infos.push(`**查询码**：${meta.sno}`);
  if (infos.length) {
    lines.push(infos.join('　'), '');
  }
  if (meta.types && meta.types.length) {
    lines.push(`**分类**：${meta.types.join('；')}`, '');
  }
  if (meta.tags && meta.tags.length) {
    lines.push(`**标签**：${meta.tags.join(' ')}`, '');
  }
  if (meta.docdescribe) {
    lines.push(`> ${meta.docdescribe}`, '');
  }
  lines.push('---', '');
  return lines.join('\n');
}

/**
 * 清洗文件名中的非法字符
 */
const safeFileName = (name: string): string => {
  return name.replace(/[\\/:*?"<>|]/g, '_').replace(/\s+/g, ' ').trim();
}

/**
 * 按文件魔数（magic bytes）检测真实图片类型；
 * 后端部分下载接口返回的 Content-Type 为 multipart/form-data，不能据此生成 data URI
 */
const detectImageMime = (buffer: ArrayBuffer): string => {
  const b = new Uint8Array(buffer);
  // JPEG: FF D8 FF
  if (b[0] === 0xFF && b[1] === 0xD8 && b[2] === 0xFF) return 'image/jpeg';
  // PNG: 89 50 4E 47 0D 0A 1A 0A
  if (b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4E && b[3] === 0x47) return 'image/png';
  // GIF: 47 49 46 38 (GIF8)
  if (b[0] === 0x47 && b[1] === 0x49 && b[2] === 0x46 && b[3] === 0x38) return 'image/gif';
  // WebP: RIFF....WEBP
  if (b[0] === 0x52 && b[1] === 0x49 && b[2] === 0x46 && b[3] === 0x46
    && b[8] === 0x57 && b[9] === 0x45 && b[10] === 0x42 && b[11] === 0x50) return 'image/webp';
  // BMP: 42 4D (BM)
  if (b[0] === 0x42 && b[1] === 0x4D) return 'image/bmp';
  // SVG：文本文件，前 2048 字节内含 <svg（容忍前置的 XML 声明/DOCTYPE/注释）
  const head = new TextDecoder('utf-8').decode(b.subarray(0, 2048)).toLowerCase();
  if (head.includes('<svg')) return 'image/svg+xml';
  return '';
};

/**
 * 按 URL 扩展名推断图片 MIME 类型（魔数检测失败时的兜底）
 */
const mimeFromUrl = (url: string): string => {
  const ext = url.split('?')[0].split('#')[0].split('.').pop()?.toLowerCase() || '';
  const map: Record<string, string> = {
    jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', gif: 'image/gif',
    webp: 'image/webp', bmp: 'image/bmp', svg: 'image/svg+xml', ico: 'image/x-icon',
  };
  return map[ext] || '';
};

/**
 * 图片地址转 base64 data URI；跨域或加载失败时抛错，由调用方降级保留原地址
 * 带超时控制，避免单张图请求挂起导致整个导出一直等待
 */
const urlToDataUrl = async (url: string, timeoutMs = 15000): Promise<string> => {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  let response: Response;
  try {
    response = await fetch(url, { signal: controller.signal });
  } finally {
    clearTimeout(timer);
  }
  if (!response.ok) {
    throw new Error('图片加载失败：HTTP ' + response.status);
  }
  const buffer = await response.arrayBuffer();
  // 优先按魔数识别真实类型，其次 URL 扩展名，最后才采信响应头（且仅当响应头本身是 image/*）
  const headerMime = response.headers.get('Content-Type') || '';
  const mime = detectImageMime(buffer) || mimeFromUrl(url)
    || (headerMime.startsWith('image/') ? headerMime.split(';')[0] : '');
  if (!mime) {
    throw new Error('无法识别图片类型');
  }
  // 用检测到的正确 MIME 重建 Blob，避免错误的 Content-Type 进入 data URI 前缀
  const blob = new Blob([buffer], { type: mime });
  return await new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result as string);
    reader.onerror = () => reject(reader.error || new Error('图片读取失败'));
    reader.readAsDataURL(blob);
  });
}

/**
 * 将 HTML 中所有图片内联为 base64 data URI，使导出的 md 文件自包含图片、离线可读；
 * 懒加载图片取 data-src/data-lazy 上的真实地址；个别图片转换失败时保留原地址，不影响整体导出
 */
const inlineImagesAsBase64 = async (html: string): Promise<string> => {
  const doc = new DOMParser().parseFromString(html, 'text/html');
  const imgs = Array.from(doc.querySelectorAll('img'));
  await Promise.all(imgs.map(async (img) => {
    const rawSrc = img.getAttribute('data-src') || img.getAttribute('data-lazy') || img.getAttribute('src');
    if (!rawSrc || rawSrc.startsWith('data:')) {
      return;
    }
    // 相对地址按当前页面 baseURI 绝对化，避免 DOMParser 文档内 fetch 相对路径解析不一致
    let realSrc = rawSrc;
    try {
      realSrc = new URL(rawSrc, document.baseURI).href;
    } catch {
      // 非法 URL 保留原值，交给 fetch 失败后降级
    }
    try {
      const dataUrl = await urlToDataUrl(realSrc);
      img.setAttribute('src', dataUrl);
      img.removeAttribute('data-src');
      img.removeAttribute('data-lazy');
    } catch {
      // 跨域或加载失败：保留原始图片地址，md 中图片链接仍可在线访问
      if (img.getAttribute('src') !== realSrc) {
        img.setAttribute('src', realSrc);
      }
    }
  }));
  return doc.body.innerHTML;
}

/**
 * 导出当前内容为 Markdown 文件（含标题、作者等元信息头部，图片内联为 base64）
 */
const exportMdFile = async () => {
  const html = props.getHtmlFunc();
  if (!html || html.trim() === '') {
    notice.byError('内容为空，无法导出');
    return;
  }
  exportingRef.value = true;
  try {
    // 图片内联为 base64，使 md 文件自包含
    const inlinedHtml = await inlineImagesAsBase64(html);
    const meta = (props.getMetaFunc ? props.getMetaFunc() : null) as ExportMdMeta | null;
    const mdContent = buildMetaHeader(meta) + farmHtmlUtils.getMarkDown(inlinedHtml);
    // 创建 Blob
    const blob = new Blob([mdContent], { type: 'text/markdown;charset=utf-8' });
    // 创建下载链接
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    // 文件名优先使用知识标题，如 知识标题-2025-04-05.md
    const date = new Date().toISOString().slice(0, 10);
    const baseName = meta?.title && safeFileName(meta.title) ? safeFileName(meta.title) : `skc-${props.appId}`;
    a.download = `${baseName}-${date}.md`;
    // 触发下载
    document.body.appendChild(a);
    a.click();
    // 清理
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
  } catch (e) {
    notice.byError('导出失败：' + String(e));
  } finally {
    exportingRef.value = false;
  }
}

const chooseRoleSend = (keys: string[]) => {
  farmClientUtils.postObject('api/social/shareToMsg', { appId: props.appId, appModel: props.appModel, roleKeys: keys }, (num: object) => {
    FarmNotice.bySuccess('推送成功' + num + "条消息");
  });
};


function extractHostFromURL(url: string): string {
  // 使用正则表达式匹配协议后的第一个 / 前的内容
  const match = url.match(/^(https?:\/\/[^\/]+)/);
  return match ? match[1] : ''; // 返回匹配到的部分，如果未匹配到则返回空字符串
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc_button_box {
  margin-top: 10px;
}

.SKC_shareInfo {
  border-style: dashed;
  border: 1px dashed var(--el-menu-active-color);
  padding: 10px;
  background-color: var(--el-color-primary-light-9);

  .skc_title {
    font-weight: 700;
  }

  .skc_line {
    margin-top: 20px;
  }
}
</style>
