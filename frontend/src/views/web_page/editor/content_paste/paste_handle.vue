<template>
  <el-dialog v-model="isOpenRef" width="600" destroy-on-close center>
    <div style="margin-left: 10px; color: coral;margin-bottom: 20px;">
      <el-icon style="top:3px;margin-right: 4px;font-weight: 700;">
        <Warning />
      </el-icon>请点击下方<b> 内容 </b>执行粘贴
    </div>
    <el-card v-loading="loadingFlag.uploadImgs" v-if="pasteContent.html && pasteContent.html != pasteContent.text"
      class="skc_pasteMenuBox" shadow="hover">
      <template #header>
        <div class="card-header">
          <span class="skc_content" @click="chooseContent(1)">富文本</span>
          <el-switch style="float: right;" v-model="isOriginalText" size="small" active-text="原始内容" />
          <el-switch style="float: right;margin-right: 20px;" v-model="form.isUploadImg" size="small"
            v-if="props.imgAble" active-text="上传图片" />
        </div>
      </template>
      <div class="skc_content farm-view-content farm-content" style="padding: 20px;" @click="chooseContent(1)"
        v-if="!isOriginalText" v-html="farmHtmlUtils.sanitizeHtml(pasteContent.html)"> </div>
      <div class="skc_content farm-view-content farm-content"
        style="background-color: #666666;color: #ffffff;font-size: 12px;padding: 20px;" @click="chooseContent(1)"
        v-if="isOriginalText">
        {{ pasteContent.html }} </div>
    </el-card>
    <el-card class="skc_pasteMenuBox" shadow="hover">
      <template #header>
        <div class="card-header">
          <span class="skc_content" @click="chooseContent(0)">文本</span>
          <el-switch v-model="form.isCodeBlock" v-if="!form.replaceBr && !form.markdown && !form.isBr"
            style="float: right;margin-left: 20px;" size="small" active-text="代码块" />
          <el-switch v-model="form.isBr" v-if="!form.replaceBr && !form.markdown && !form.isCodeBlock"
            style="float: right;margin-left: 20px;" size="small" active-text="br换行" />
          <el-switch v-model="form.replaceBr" v-if="!form.markdown && !form.isBr && !form.isCodeBlock"
            style="float: right;margin-left: 20px;" size="small" active-text="删除换行" />
          <el-switch v-model="form.markdown" v-if="!form.replaceBr && !form.isBr && !form.isCodeBlock" style="float: right;" size="small"
            active-text="Markdown" />
        </div>
      </template>
      <div class="skc_content farm-content" style="padding: 20px;" v-if="form.markdown" @click="chooseContent(0)"
        v-html="farmHtmlUtils.sanitizeHtml(farmHtmlUtils.getHtmlByMarkDown(pasteContent.text))">
      </div>
      <div class="skc_content farm-content" v-if="!form.markdown && form.isCodeBlock" @click="chooseContent(0)"
        style="padding: 20px;">
        <pre style="margin: 0; white-space: pre-wrap; word-wrap: break-word;">{{ pasteContent.text }}</pre>
      </div>
      <div class="skc_content" v-if="!form.markdown && !form.isCodeBlock" @click="chooseContent(0)"
        :style="form.replaceBr ? '' : 'white-space: pre-wrap; word-wrap: break-word;'">{{ pasteContent.text }}</div>
    </el-card>
    <el-card v-if="containsXmlTags(pasteContent.text)" class="skc_pasteMenuBox" shadow="hover">
      <template #header>
        <div class="card-header">
          <span class="skc_content" @click="chooseContent(2)">粘贴代码块</span>
        </div>
      </template>
      <div class="skc_content" @click="chooseContent(2)"
        style="background-color: #666666;color: #ffffff;white-space: pre-wrap; word-wrap: break-word;">
        <pre>{{ pasteContent.text }}</pre>
      </div>
    </el-card>
  </el-dialog>
</template>
<script setup lang="ts">
import { reactive, ref } from 'vue';
import notice from '@/components/msg/FarmNotice';
import farmFileUtils from '@/hook/farmFileUtils';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import { watch } from 'vue';
const props = defineProps({
  imgAble: {
    type: Boolean, // 返回当前操作的快捷菜单
    required: false,
    default: true
  }
});
const loadingFlag = reactive({
  uploadImgs: false
});//加载中遮罩

const isOpenRef = ref(false);
const isOriginalText = ref(false);//是否展示原始内容
const form = reactive({
  replaceBr: false,//是否替换换行符
  isUploadImg: false,
  markdown: false,//是否解析为markdown
  isBr: false,//是否使用br替换换行
  isCodeBlock: false,//是否以代码块方式粘贴
});
const pasteContent = reactive({//缓存粘贴的内容
  html: '',
  text: '',
  //content 粘贴内容，type 粘贴类型：0文本，1html，2代码
  handle: (content: string, type: number) => { void content; void type;/* 占位：粘贴内容已在编辑器内处理 */ },
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 监听弹窗开关，绑定/解绑事件(实现按回车直接粘贴文本)
watch(isOpenRef, (newVal) => {
  if (newVal) {
    document.addEventListener('keydown', handleKeydown);
  } else {
    document.removeEventListener('keydown', handleKeydown);
  }
});
// >>> 新增：Enter 键处理 <<<(实现按回车直接粘贴文本)
const handleKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Enter') {
    // 可选：排除输入场景
    const target = event.target as HTMLElement;
    if (['INPUT', 'TEXTAREA'].includes(target.tagName) || target.isContentEditable) {
      return;
    }
    event.preventDefault();
    chooseContent(0); // 粘贴文本
  }
};

/**
 * 字符串是否包含xml
 * @param str
 */
function containsXmlTags(str: string): boolean {
  const xmlPattern = /<\/?[a-zA-Z][\s\S]*>/;
  return xmlPattern.test(str);
}
// 定义一个方法
const openWin = (html: string, text: string, handle: (content: string) => void) => {
  if ((text && text.trim())) {
    if (!html) {
      html = text;
      //2025年11月27日：从notepad中取出html脚本时，只有text没有html，如果text = farmHtmlUtils.removeHtmltags(html);导致什么都粘贴不上
      //text = farmHtmlUtils.removeHtmltags(html);
    }
    form.isCodeBlock = false;
    const defaultMD = text.indexOf('[SKC:MD]') == 0 ? true : false;
    form.markdown = defaultMD;
    if (defaultMD) {
      pasteContent.html = '';
      pasteContent.text = text.replace('[SKC:MD]', '');
    } else {
      pasteContent.html = removeTagsAndProcessHTML(html);
      pasteContent.text = text;
    }
    pasteContent.handle = handle;
    isOpenRef.value = true;
  }
};

//用户选择粘贴方式
const chooseContent = (type: number) => {
  if (type == 1) {
    try {
      const pasteHtml = farmHtmlUtils.removeWhitespaceBetweenTags(pasteContent.html);
      if (form.isUploadImg) {
        loadingFlag.uploadImgs = true;
        //自动上传图片
        uploadImgs(pasteHtml, (html: string) => {
          loadingFlag.uploadImgs = false;
          pasteContent.handle(html, type);
          isOpenRef.value = false;
        });
      } else {
        pasteContent.handle(pasteHtml, type);
        isOpenRef.value = false;
      }
    } catch (e) {
      loadingFlag.uploadImgs = false;
      notice.byError("内容解析错误，请调整粘贴内容");
      console.error(e);
      isOpenRef.value = false;
    }
  } else if (type == 2) {//代码
    pasteContent.handle(pasteContent.text, type);
    isOpenRef.value = false;
  } else {//type == 0//文本
    if (form.markdown) {
      pasteContent.handle(farmHtmlUtils.getHtmlByMarkDown(pasteContent.text), 1);
      isOpenRef.value = false;
    } else if (form.isCodeBlock) {
      // 以代码块方式粘贴
      pasteContent.handle(pasteContent.text, 2);
      isOpenRef.value = false;
    } else {
      if (form.replaceBr) {
        //删除换行
        pasteContent.handle(pasteContent.text.replace(/[\r\n]+/g, " "), type);
        isOpenRef.value = false;
      } else if (form.isBr) {
        //替换换行
        pasteContent.handle(pasteContent.text.replace(/[\r\n]+/g, "<br/>"), type);
        isOpenRef.value = false;
      } else {
        //保留换行
        pasteContent.handle(pasteContent.text, type);
        isOpenRef.value = false;
      }
    }
  }
}

/**
 * 上传 HTML 中的所有图片到服务器，并替换为远程 URL
 * @param html - 原始 HTML 字符串
 * @param handle - 处理完成后的回调函数，接收新的 HTML 字符串
 */
const uploadImgs = (html: string, handle: (newHtml: string) => void) => {
  // 定义本地服务器的域名
  const LOCAL_SERVER_DOMAIN = Farm2Request.getBaseUrl()!; // 替换为你的实际本地服务器域名
  const parser = new DOMParser();
  const doc = parser.parseFromString(html, 'text/html');
  const imgElements = doc.querySelectorAll('img');
  const totalImages = imgElements.length;
  let processedCount = 0;
  if (totalImages === 0) {
    // 没有图片，直接返回原始 HTML
    handle(html);
    loadingFlag.uploadImgs = false;
    return;
  }
  const processImage = (img: HTMLImageElement) => {
    const src = img.getAttribute('src') || '';
    // 判断是否为 Base64 图片或非本地服务器图片
    const isBase64 = src.startsWith('data:image/');
    //不在当前路径下（当前路径可能是相对路径）
    const isExternalUrl = !isBase64 && !src.includes(LOCAL_SERVER_DOMAIN);
    /**
     * 判断一个 URL 是否为绝对路径，且不在当前域下
     * @param targetUrl
     */
    function isCrossOriginAbsoluteUrl(targetUrl: string): boolean {
      try {
        const target = new URL(targetUrl);
        const current = window.location;
        // 判断是否为绝对路径（new URL 成功）且 origin 不同
        return target.origin !== current.origin;
      } catch (_e) {
        return false;
      }
    }
    if (isBase64 || isExternalUrl || isCrossOriginAbsoluteUrl(src)) {
      // 获取图片数据
      const fetchImgData = () => {
        if (isBase64) {
          // Base64 图片直接使用 src
          return Promise.resolve(src.split(',')[1]); // 返回 base64 数据部分
        } else {
          // 非本地服务器图片，先下载再上传
          return Promise.resolve("BY_URL:" + src);
        }
      };
      fetchImgData().then(base64Str => {
        farmFileUtils.uploadBase64File(base64Str, (url: string) => {
          img.setAttribute('src', url); // 替换为远程 URL
          processedCount++;

          // 所有图片处理完成后执行回调
          if (processedCount === totalImages) {
            const newHtml = doc.body.innerHTML;
            handle(newHtml);
          }
        });
      }).catch(error => {
        console.error('Error processing image:', error);
        // 即使出错也要继续处理其他图片
        processedCount++;
        if (processedCount === totalImages) {
          const newHtml = doc.body.innerHTML;
          handle(newHtml);
        }
      });
    } else {
      // 不需要处理的图片（已经是在本地服务器上的）
      processedCount++;
      if (processedCount === totalImages) {
        const newHtml = doc.body.innerHTML;
        handle(newHtml);
      }
    }
  };
  imgElements.forEach(processImage);
};

function removeTagsAndProcessHTML(html: string): string {
  // 函数：删除注释 <!-- ... -->
  function removeComments(content: string) {
    return content.replace(/<!--[\s\S]*?-->/g, '');
  }
  // 函数：删除 <div> 标签但保留其内容（不再删除 span）
  function removeDivTagsOnly(content: string) {
    let result = content;
    let previousLength;
    do {
      previousLength = result.length;
      // 只删除<div>...</div>标签，保留<span>标签
      result = result.replace(/<div\b[^>]*>([\s\S]*?)<\/div>/gi, '$1');
    } while (result.length !== previousLength); // 循环直到长度不再变化
    return result;
  }
  // 第一步：删除注释
  html = removeComments(html);
  // 第二步：只删除<div>标签但保留内容（保留span标签）
  html = removeDivTagsOnly(html);
  // 使用 DOMParser 解析 HTML 字符串
  const parser = new DOMParser();
  const doc = parser.parseFromString(html, 'text/html');

  // 保护 <pre> 代码块：先提取内容，处理完再还原
  const preElements = doc.body.querySelectorAll('pre');
  const preBackups: string[] = [];
  preElements.forEach(pre => {
    preBackups.push(pre.innerHTML);
    // 用占位文本替换 pre 内容，防止后续处理破坏
    pre.textContent = `___PRE_BACKUP_${preBackups.length - 1}___`;
  });

  // 删除所有属性的函数（修改：保留表格相关属性和span样式属性）
  function removeAllAttributes(element: Element) {
    const tag = element.tagName.toLowerCase();

    // 对于 td/th 元素，在删除属性前先转换 inline style 中的 text-align 到 data-text-align
    if (tag === 'td' || tag === 'th') {
      const htmlElement = element as HTMLElement;
      const textAlign = htmlElement.style.textAlign;
      if (textAlign && !htmlElement.hasAttribute('data-text-align')) {
        htmlElement.setAttribute('data-text-align', textAlign);
      }

      const verticalAlign = htmlElement.style.verticalAlign;
      if (verticalAlign && !htmlElement.hasAttribute('data-vertical-align')) {
        htmlElement.setAttribute('data-vertical-align', verticalAlign);
      }

      // 清除 background 相关样式（富文本编辑器不支持）
      if (htmlElement.style.background) {
        htmlElement.style.removeProperty('background');
      }
      if (htmlElement.style.backgroundColor) {
        htmlElement.style.removeProperty('background-color');
      }
    }

    // 对于 span 元素，清除 background 相关样式但保留其他样式
    if (tag === 'span') {
      const htmlElement = element as HTMLElement;
      // 清除 background 相关样式
      if (htmlElement.style.background) {
        htmlElement.style.removeProperty('background');
      }
      if (htmlElement.style.backgroundColor) {
        htmlElement.style.removeProperty('background-color');
      }
    }

    // 基础全局白名单
    const globalAttrs = ['src', 'href'];
    // 不同标签额外保留的属性（重点：表格列宽和span样式）
    // - span: style（保留字体、颜色等样式）
    // - td/th: data-colwidth（Tiptap 将其解析为 colwidth 数组）
    //          style/width/data-width（外部来源的列宽值回落）
    //          data-background-color/data-text-align/data-vertical-align（单元格样式）
    // - table: style/width/data-table-width（表格总宽回显）
    // - col/colgroup: style/width/span（兼容 Word/浏览器复制出的 <col style="width:...">）
    const tagExtraAttrs: Record<string, string[]> = {
      span: ['style'],
      td: ['rowspan', 'colspan', 'data-rowspan', 'data-colspan',
        'data-colwidth', 'data-width', 'colwidth', 'width', 'style',
        'data-background-color', 'data-text-align', 'data-vertical-align'],
      th: ['rowspan', 'colspan', 'data-rowspan', 'data-colspan',
        'data-colwidth', 'data-width', 'colwidth', 'width', 'style',
        'data-background-color', 'data-text-align', 'data-vertical-align'],
      table: ['style', 'width', 'data-table-width', 'data-width'],
      col: ['style', 'width', 'span'],
      colgroup: ['span'],
    };
    const allow = new Set<string>([...globalAttrs, ...(tagExtraAttrs[tag] || [])]);

    // 遍历元素的所有属性
    for (let i = element.attributes.length - 1; i >= 0; i--) {
      const attrName = element.attributes[i].name.toLowerCase();
      if (!allow.has(attrName)) {
        element.removeAttribute(attrName);
      }
    }
  }
  // 遍历所有元素并删除属性
  const allElements = doc.body.querySelectorAll('*');
  allElements.forEach(el => removeAllAttributes(el));

  // 移除无style属性的<span>标签（保留内容）
  // Tiptap的TextStyle mark要求span必须有style属性才能识别，
  // 裸span会导致insertContent时内容被当作字面文本插入
  const spans = Array.from(doc.body.querySelectorAll('span'));
  spans.forEach(span => {
    const styleAttr = span.getAttribute('style');
    if (!styleAttr || !styleAttr.trim()) {
      const parent = span.parentNode;
      if (parent) {
        while (span.firstChild) {
          parent.insertBefore(span.firstChild, span);
        }
        parent.removeChild(span);
      }
    }
  });

  // 删除空段落
  const paragraphs = doc.body.querySelectorAll('p');
  paragraphs.forEach(p => {
    // 检查段落是否有子节点
    const hasContent = Array.from(p.childNodes).some(node => {
      if (node.nodeType === Node.ELEMENT_NODE) {
        // 如果是元素节点，检查是否为 img 或者有文本内容
        return node.nodeName.toLowerCase() === 'img' || (node as HTMLElement).textContent?.trim();
      } else if (node.nodeType === Node.TEXT_NODE) {
        // 如果是文本节点，检查是否包含非空白字符
        return node.nodeValue?.trim();
      }
      return false;
    });
    if (!hasContent) {
      p.remove(); // 如果段落既没有 img 也没有有效文本，则删除
    }
  });

  // 还原 <pre> 代码块内容
  preElements.forEach((pre, index) => {
    pre.innerHTML = preBackups[index];
  });

  // 获取处理后的 HTML
  let processedHTML = doc.body.innerHTML;
  // 删除常规内容中的多余换行和空白（<pre> 内容已在 DOM 中还原，innerHTML 会保留）
  processedHTML = processedHTML.replace(/[\r\n]+/g, ' ');
  processedHTML = processedHTML.replace(/\s+/g, ' ').trim();

  // 还原 <pre> 标签内被压缩的空白：重新解析 DOM 精确保留 pre 内容
  const doc2 = new DOMParser().parseFromString(processedHTML, 'text/html');
  const preElements2 = doc2.body.querySelectorAll('pre');
  preElements.forEach((originalPre, index) => {
    if (preElements2[index]) {
      preElements2[index].innerHTML = preBackups[index];
    }
  });
  processedHTML = doc2.body.innerHTML;

  // 确保所有 <td> 和 <th> 至少包含一个 &nbsp; 或文本，避免空单元格
  processedHTML = processedHTML.replace(/<(td|th)([^>]*)>(\s*?)<\/\1>/gi, '<$1$2>&nbsp;</$1>');
  // 返回最终结果
  return processedHTML;
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc_content {
  cursor: pointer;
  max-height: 100px;
  overflow: auto;
  padding: 20px;
}

:deep(.el-card__body) {
  padding: 0px;
}

:deep(.el-card__header) {
  padding: 0px;
}


.skc_pasteMenuBox {
  background-color: var(--el-skc-theme-gray-colo);
  margin-top: 20px;

  .card-header {
    padding: 12px;
    margin: 0px;
    font-weight: 500;
    background-color: var(--el-farms-win-bg-color);
  }

  .farm-content {
    padding: 0px;
  }
}
</style>
