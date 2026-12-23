<template>
  <div class="common-layout" style="height: 100%;">
    <el-container>
      <el-header style="text-align: center;">
        <div class="editor-button-bar">
          <!--格式刷-->
          <Button_format_paint v-if="props.buttonKeys.includes('FORMAT_PAINT') && editor !== undefined"
            :editor="editor!">
          </Button_format_paint>
          <el-button v-if="props.buttonKeys.includes('BOLD')" title="加粗"
            @click="editor!.chain().focus().toggleBold().run()" type="info" plain>B</el-button>
          <el-button v-if="props.buttonKeys.includes('ITALIC')" title="斜体"
            @click="editor!.chain().focus().toggleItalic().run()" type="info" plain>I</el-button>
          <el-button v-if="props.buttonKeys.includes('STRIKE')" title="删除线"
            @click="editor!.chain().focus().toggleStrike().run()" type="info" plain>
            <span style="text-decoration: line-through;">D</span>
          </el-button>
          <el-button v-if="props.buttonKeys.includes('BLOCKQUOTE')" title="引用块" type="info"
            @click="editor!.chain().focus().toggleBlockquote().run()" plain>"</el-button>
          <!--颜色-->
          <Button_color v-if="editor !== undefined" :set-short-buttons="refashShortMunu" :editor="editor!">
          </button_color>

          <button_h1 v-if="props.buttonKeys.includes('H1') && editor !== undefined" :set-short-buttons="refashShortMunu"
            :editor="editor!" ref="h1Ref">
            <!--标题按钮-->
          </button_h1>
          <el-button v-if="props.buttonKeys.includes('HR')" title="分隔线" type="info"
            @click="editor!.chain().focus().setHorizontalRule().run()" plain icon="Minus"></el-button>
          <!--代码-->
          <Button_codes v-if="props.buttonKeys.includes('CODE') && editor !== undefined" :editor="editor!"
            :set-short-buttons="refashShortMunu"></Button_codes>
          <!--公式-->
          <Button_math v-if="props.buttonKeys.includes('MATH') && editor !== undefined" :editor="editor!" ref="mathRef"
            :set-short-buttons="refashShortMunu"></Button_math>
          <!--列表-->
          <Button_ul v-if="props.buttonKeys.includes('LIST') && editor !== undefined" :editor="editor!"
            :set-short-buttons="refashShortMunu"></Button_ul>
          <button_link ref="linkRef" v-if="props.buttonKeys.includes('LINK') && editor !== undefined" :editor="editor!"
            :img-able="props.buttonKeys.includes('IMG') || props.buttonKeys.includes('IMGS')"
            :set-short-buttons="refashShortMunu">
            <!--插入超链接-->
          </button_link>
          <button_table v-if="props.buttonKeys.includes('TABLE') && editor !== undefined" :editor="editor!"
            :set-short-buttons="refashShortMunu" ref="tableRef">
            <!--插入表格-->
          </button_table>
          <button_imgs :ex-menu="props.buttonKeys.includes('IMGS')"
            v-if="(props.buttonKeys.includes('IMGS') || props.buttonKeys.includes('IMG')) && editor !== undefined"
            :editor="editor" :app-key="props.appKey" :app-id="props.appId"
            :set-short-buttons="refashShortMunu" ref="imgRef">
            <!--图片插入 / 图片编辑器（IMGS 下拉里）-->
          </button_imgs>
          <el-dropdown v-if="props.buttonKeys.some(key => ['VEDIO', 'AUDIO', 'FILE'].includes(key))">
            <el-button title="附件插入" type="info" plain icon="Paperclip"></el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <button_video ref="videoRef" v-if="props.buttonKeys.includes('VEDIO') && editor !== undefined"
                  :editor="editor">
                  <!--视频插入-->
                </button_video>
                <button_audio v-if="props.buttonKeys.includes('AUDIO') && editor !== undefined" :editor="editor">
                  <!--音频插入-->
                </button_audio>
                <button_file ref="fileRef" v-if="props.buttonKeys.includes('FILE') && editor !== undefined"
                  :editor="editor">
                  <!--附件插入-->
                </button_file>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          <el-button v-if="false" disabled title="word导入" type="warning" plain icon="Notebook"></el-button>
          <button_import_html ref="webRef" v-if="props.buttonKeys.includes('WEB') && editor !== undefined"
            :editor="editor">
            <!--下载插入网页-->
          </button_import_html>
          <el-button v-if="hasDraft && props.saveAble" title="恢复草稿" @click="reDraft" type="info" plain><el-icon>
              <Checked />
            </el-icon></el-button>
          <el-button v-if="props.buttonKeys.includes('LINK') && isAbleAIRef&&false" title="知识检索"
            @click="linkRef.openSearchKnowWin()" icon="Search" type="info" plain>
          </el-button>
          <el-button v-if="props.maxHandle" title="最大化" @click="props.maxHandle()" icon="FullScreen" type="info" plain>
          </el-button>
        </div>
      </el-header>
      <el-main @keydown="handleKeydown" style="margin: 0px 4px;">
        <div class="farm-editor-box farm-content farm-view-content" @click="handleEditorClick"
          @contextmenu.prevent="handleRightClick">
          <editor-content :editor="editor" />
          <el-divider border-style='dashed'>
            <div style="opacity: 0.9;color: var(--el-color-primary-dark-2);background-color: #ffffff;">
              <span style="color: inherit;margin-right: 2px;cursor: pointer;" @click="insertLine" title="插入空白行">{{
                props.overFlagTitle ? props.overFlagTitle : '上方录入正文' }}</span>
              <el-icon style="top: 2px;">
                <ArrowUpBold />
              </el-icon>
            </div>
          </el-divider>
          <div class="editor-bottom-actions">
            <el-button v-if="props.buttonKeys.includes('WEB')" class="bottom-action-btn" @click="webRef?.openWordForm()"
              size="small" round>
              <el-icon>
                <Notebook />
              </el-icon><span>导入Word</span>
            </el-button>
            <el-button v-if="props.buttonKeys.includes('WEB')" class="bottom-action-btn" @click="webRef?.call()"
              size="small" round>
              <el-icon>
                <Download />
              </el-icon><span>导入网页</span>
            </el-button>
            <el-button v-if="props.buttonKeys.includes('IMG') || props.buttonKeys.includes('IMGS')"
              class="bottom-action-btn" @click="imgRef?.openUploadForm()" size="small" round>
              <el-icon>
                <Picture />
              </el-icon><span>插入图片</span>
            </el-button>
            <el-button v-if="props.buttonKeys.includes('LINK')" icon="Link" class="bottom-action-btn"
              @click="linkRef?.addLink()" size="small" round>
              <span>插入超链接</span>
            </el-button>
            <el-button v-if="props.buttonKeys.includes('VEDIO')" class="bottom-action-btn" @click="videoRef?.call()"
              size="small" round>
              <el-icon>
                <VideoPlay />
              </el-icon><span>插入视频</span>
            </el-button>
            <el-button v-if="props.buttonKeys.includes('FILE')" class="bottom-action-btn" @click="fileRef?.call()"
              size="small" round>
              <el-icon>
                <Paperclip />
              </el-icon><span>插入附件</span>
            </el-button>
          </div>
          <Left_short_buttons v-if="editor !== undefined" ref="leftShortButtonsRef" :editor="editor">
          </Left_short_buttons>
        </div>
        <!--粘贴选项窗口-->
        <paste_handle ref="pasteHandleRef"
          :img-able="props.buttonKeys.includes('IMG') || props.buttonKeys.includes('IMGS')">
        </paste_handle>
      </el-main>
    </el-container>
  </div>
</template>
<script setup lang="ts">
import button_table from "./editor_funcs/button_table.vue";
import paste_handle from "./content_paste/paste_handle.vue";
import button_h1 from "./editor_funcs/button_h1.vue";
import button_import_html from "./editor_funcs/button_import_html.vue";
import button_audio from "./editor_funcs/button_audio.vue";
import button_video from "./editor_funcs/button_video.vue";
import button_imgs from "./editor_funcs/button_imgs.vue";
import { onMounted, onBeforeUnmount, ref, type PropType } from "vue";
import button_link from "./editor_funcs/button_link.vue";
import { Editor, EditorContent } from "@tiptap/vue-3";
import CodeBlockLowlight from '@tiptap/extension-code-block-lowlight';
import { common, createLowlight } from 'lowlight';
import StarterKit from "@tiptap/starter-kit";
import hljs from 'highlight.js';
const lowlight = createLowlight(common);
import button_file from "./editor_funcs/button_file.vue";
import Color from "@tiptap/extension-color";
import TextStyle from "@tiptap/extension-text-style";
import ListItem from "@tiptap/extension-list-item";
import Link from '@tiptap/extension-link';
import Video from './tiptap_extension/extension-video';
import Audio from './tiptap_extension/extension-audio';
import GraphPart from './tiptap_extension/extension-graph';
import LinkCard from './tiptap_extension/extension-linkcard';
import CustomImage from "./tiptap_extension/extension-img";
import File from './tiptap_extension/extension-file'
import notice from '@/components/msg/FarmNotice';
import { ElMessageBox } from "element-plus";
import farmDraftUtils from "@/hook/farmDraftUtils";
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import Button_codes from "./editor_funcs/button_codes.vue";
import Button_ul from "./editor_funcs/button_ul.vue";
import Button_color from "./editor_funcs/button_color.vue";
import Button_format_paint from "./editor_funcs/button_format_paint.vue";
import tiptap_editor_utils from "./utils/tiptap_editor_utils";
import Left_short_buttons from "./editor_funcs/left_short_buttons.vue";
import type { ShortButton } from "../know/types/shortButton";
import farmHtmlUtils from "@/hook/farmHtmlUtils";
import farmHtmlPasteUtils from "@/hook/farmHtmlPasteUtils";
import Button_math from "./editor_funcs/button_math.vue";
import { MathExtension } from "./tiptap_extension/extexsion-math";
import { EnhancedTable } from './tiptap_extension/extension-tablepuls';
import { FontSize } from './tiptap_extension/extension-fontsize';
const sysConfig = useSystemConfigStore();
const props = defineProps({
  setShortButtons: {
    type: Function, // 返回当前操作的快捷菜单
    required: false
  }, appKey: {
    type: String, // 当前编辑的业务key，如KNOW或NOTE
    required: true,
  }, buttonKeys: {
    type: Array<string>, // 当前编辑的业务key，['BOLD','ITALIC','STRIKE','BLOCKQUOTE',
    // 'H1','HR','CODE','LIST','LINK','IMGS','IMG','GRAPH','VEDIO','AUDIO','FILE','WEB','MATH']
    required: true,
  }, saveAble: {//是否使用草稿
    type: Boolean,
    required: false,
    default: false,
  }, appId: {//当前内容对应的id，如知识id，记事本id等，没有时填写NONE
    type: String,
    required: true
  }, maxHandle: {
    type: Function as PropType<() => void>,
    required: false
  }
  , overFlagTitle: {
    type: String,
    required: false
  }
});
const pasteHandleRef = ref();//粘贴选项窗口
const editor = ref<Editor>();
const videoRef = ref();
const fileRef = ref();
const webRef = ref();
const leftShortButtonsRef = ref();
const linkRef = ref();
const isAbleAIRef = ref(false);
const hasDraft = ref(farmDraftUtils.getDraft(props.appKey, props.appId ? props.appId : 'NONE') ? true : false);
let autoSaveInterval: number | null = null;//自动保存草稿定时器
const imgRef = ref();
const mathRef = ref();
const tableRef = ref();
const h1Ref = ref();
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 右键快捷菜单事件
 * @param event
 */
const handleRightClick = (event: MouseEvent) => {
  event.preventDefault(); // 已有 .prevent
  handleEditorClick();
  leftShortButtonsRef.value.showAt(event.clientX, event.clientY);
};
const refashShortMunu = (menus: Array<ShortButton>) => {
  if (props.setShortButtons) {
    props.setShortButtons(menus);
  }
  leftShortButtonsRef.value.setShortMune(menus);
}


const handleEditorClick = () => {
  leftShortButtonsRef.value.closeContextMenu();
  // 延迟 100ms：确保点击后光标/选中状态已更新（避免 DOM 事件与编辑器状态不同步）
  setTimeout(() => {
    if (!editor.value) return;
    // 链接（行内 mark 或 linkcard 块节点）检测优先：右键命中链接时，注入"修改超链接"
    tiptap_editor_utils.isSelectionOnLink(editor.value, (onLink, linkAttrs) => {
      if (!editor.value) return;
      if (onLink) {
        linkRef.value?.chooseHandle('link', linkAttrs);
        return;
      }
      // 非链接：走原有的节点类型检测
      tiptap_editor_utils.checkSelectedNodeType(editor.value, (name: string, attr: object) => {
        if (editor.value) {
          if (editor.value.isActive('table')) {
            tableRef.value.chooseHandle(name, attr);
          }
          if (name == 'math') {
            mathRef.value.chooseHandle(name, attr);
          }
          if (name == 'image') {
            imgRef.value.chooseHandle(name, attr);
          }
          if (name == 'text') {
            if (h1Ref.value) {
              h1Ref.value.chooseHandle(name, attr);
            } else {
              refashShortMunu([]);
            }
          }
          if (name == 'doc') {
            refashShortMunu([]);
          }
        }
      });
    });
  }, 100);
};


sysConfig.isAiAble((able: boolean) => {
  //读取AI状态
  isAbleAIRef.value = able;
})
/**
 * 获得编辑器的html
 */
const getHtml = () => {
  return editor.value!.getHTML();
}

const insertLine = () => {
  if (!editor.value) return;
  // 1. 获取当前编辑器的 HTML 内容
  let htmlContent = editor.value.getHTML();
  // 2. 在 HTML 内容末尾添加空白行（使用 <p><br></p> 确保视觉上的空行）
  htmlContent += '<p><br></p>';
  // 3. 重新设置编辑器内容
  editor.value.chain().focus().setContent(htmlContent, false).run();
  // 4. 将光标定位到新插入的空白行
  const newPosition = editor.value.state.doc.content.size;
  editor.value.chain().focus().setTextSelection(newPosition).run();
}
/**
 * 获得编辑器的text
 */
const getText = () => {
  return editor.value!.getText();
}
/**
 * 实现检查Ctrl和S键
 */
const handleKeydown = (event: KeyboardEvent) => {
  if (event.ctrlKey && event.key === 's') {
    event.preventDefault(); // 阻止默认行为
    saveDraft();
  }
}
/**保存草稿 */
const saveDraft = (tip?: string) => {
  if (props.saveAble) {
    hasDraft.value = farmDraftUtils.saveDraft(props.appKey, props.appId, getHtml()) ? true : false;
    if (tip) {
      notice.byInfo(tip);
    } else {
      notice.bySuccess("内容保存至草稿");
    }
  }
}
// 自动保存草稿
const autoSaveDraft = () => {
  if (getText().trim()) {
    if (farmDraftUtils.getDraft(props.appKey, props.appId ? props.appId : 'NONE') != getHtml()) {
      saveDraft("自动保存");
    }
  }
};

/**恢复草稿 */
const reDraft = () => {
  const draftHtml = farmDraftUtils.getDraft(props.appKey, props.appId ? props.appId : 'NONE');
  if (draftHtml && farmHtmlUtils.getMarkDown(draftHtml)) {
    ElMessageBox.confirm('是否立即恢复当前草稿?')
      .then(() => {
        setHtml(draftHtml);
        notice.bySuccess("已恢复草稿");
      })
      .catch(() => {
        // catch error
      })
  }
}


/**
 *滚动到指定h1或h2或h3
 */
const scrollIntoVDom = (index: number) => {
  // 获取 class 为 'farm-content' 的元素
  const farmContent = document.querySelector('.farm-content');
  if (!farmContent) {
    console.error('未找到 class 为 "farm-content" 的元素');
    return;
  }
  // 使用 querySelectorAll 获取所有的 h1, h2, h3 标签，并按文档顺序排列
  const tags = farmContent.querySelectorAll('h1, h2, h3');
  if (index > 0 && index <= tags.length) {
    const targetHeading = tags[index - 1];
    if (targetHeading) {
      targetHeading.scrollIntoView({ behavior: 'smooth' });
    }
  } else {
    alert('无效的标题序号');
  }
};
const callButton = (button: string) => {
  if (button == 'video') {
    // 防护：宿主未开启对应开关时组件不渲染、ref 为空，给用户明确提示而非控制台报错
    if (!videoRef.value) {
      notice.byInfo('当前编辑器未开启视频插入功能');
      return;
    }
    videoRef.value.call();
    return;
  }
  if (button == 'file') {
    if (!fileRef.value) {
      notice.byInfo('当前编辑器未开启附件插入功能');
      return;
    }
    fileRef.value.call();
    return;
  }
  if (button == 'web') {
    if (!webRef.value) {
      notice.byInfo('当前编辑器未开启网页导入功能');
      return;
    }
    webRef.value.call();
    return;
  }
  console.error('没有button：' + button);
}
const setHtml = (html: string) => {
  editor.value?.chain().focus().setContent(html, false).run();
}
/**请求期间冻结/恢复键盘编辑；工具栏是否需要同步禁用由宿主按业务控制。*/
const setEditable = (editable: boolean) => {
  editor.value?.setEditable(editable);
}
/**
 * 保存当前内容到草稿
 * @param tip 保存后的提示信息，为空时提示默认提示
 */
const save = (tip: string) => {
  saveDraft(tip);
}



const insertHtml = (html: string) => {
  editor.value?.chain().focus().insertContent(html).run();
}

//插入链接
const insertLink = (title: string, knowid: string, img?: string) => {
  //title: string, knowid: string, img?: string
  linkRef.value.insertLinkHandle(title, knowid, img);
}




//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

// 暴露方法给父组件
defineExpose({
  getHtml, scrollIntoVDom, callButton, setHtml, setEditable, insertHtml, save, insertLink
});
onMounted(() => {
  if (hasDraft.value && props.saveAble) {
    //提示存在草稿
    reDraft();
  }
  //自动保存草稿
  autoSaveInterval = window.setInterval(autoSaveDraft, 5 * 60 * 1000);
  editor.value = new Editor({
    extensions: [
      Color.configure({ types: [TextStyle.name, ListItem.name] }),
      TextStyle,
      FontSize, // 添加自定义字体大小扩展
      Video,
      GraphPart,
      Audio,
      LinkCard,
      StarterKit.configure({
        codeBlock: false, // 禁用默认 CodeBlock，使用 CodeBlockLowlight 替代
      }),
      CodeBlockLowlight.configure({
        defaultLanguage: 'plaintext',
        lowlight,
      }),
      MathExtension,
      File,
      CustomImage.configure({
        inline: true, // 设置为 true 使图片行内显示
      }),
      Link.configure({
        openOnClick: false,
      }),
      EnhancedTable.configure({
        resizable: true,
      }),
    ], injectCSS: false,
    content: ``,
    editorProps: {
      /**
       * 处理粘贴事件的函数
       * @param {object} view - 编辑器视图对象
       * @param {object} event - 粘贴事件对象
       * @returns {boolean} - 返回是否处理了粘贴事件
       *
       * 该函数的主要作用是处理粘贴事件中可能包含的图片、纯文本或富文本内容
       * 它通过检查剪贴板数据的类型，来决定是插入图片、纯文本还是富文本内容
       */
      handlePaste(view, event) {
        // 获取剪贴板数据
        const clipboardData = event.clipboardData;
        // 如果没有剪贴板数据，则不执行任何操作
        if (!clipboardData) return false;
        // 获取剪贴板中的纯文本内容
        const text = clipboardData.getData('text/plain');
        // 获取剪贴板中的HTML内容
        const html = clipboardData.getData('text/html');
        //选择性粘贴图片
        if (!html && !text && (props.buttonKeys.includes("IMG") || props.buttonKeys.includes("IMGS"))) {
          //从剪切板中获取图片url，并插入编辑器
          farmHtmlPasteUtils.PasteImg(clipboardData, (url: string) => {
            editor.value?.chain().focus().setImage({ src: url }).run();
          })
          return true;
        }
        // 处理纯文本和富文本粘贴
        pasteHandleRef.value.openWin(html, text, (//
          content: string,
          type: number //粘贴类型：0文本，1html，2代码
        ) => {
          if (type == 2) {
            // 自动检测代码语言
            let detectedLang = 'plaintext';
            try {
              const result = hljs.highlightAuto(content);
              if (result.language && !['plaintext', 'text', 'plain'].includes(result.language)) {
                detectedLang = result.language;
              }

            } catch { /* 检测失败则用 plaintext */ }
            editor.value?.chain().focus()
              .insertContent({
                type: 'codeBlock',
                attrs: { language: detectedLang },
                content: [
                  {
                    type: 'text',
                    text: content
                  }
                ]
              })
              .run()
          } else {
            editor.value?.chain().focus().insertContent(content).run();
          }
        });
        // 如果有 HTML 内容，可以使用 tiptap 的 setContent 方法来处理
        // 或者根据需求选择性地提取文本内容
        // if (html) {
        //   editor.value?.chain().focus().insertContent(html).run();
        // } else if (text) {
        //   // 如果只有纯文本内容，直接插入文本
        //   editor.value?.chain().focus().insertContent(text).run();
        // }
        // 阻止默认行为（即粘贴 HTML）
        return true;
      }
    }
  });
});

onBeforeUnmount(() => {
  if (editor.value) {
    editor.value.destroy();
  }
  if (autoSaveInterval !== null) {
    clearInterval(autoSaveInterval);
    autoSaveInterval = null;
  }
});




</script>
<style scoped>
/* 样式可以根据需要添加 */
.editor-button-bar {
  text-align: left;
  background-color: #f4f4f5;
  padding: 5px;
}

.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
  padding-left: 15px;
}

.editor-button-bar .el-dropdown {
  border: 0px solid #f4f4f5;
}

.farm-editor-box {
  /* 将边框样式改为虚线 */
  padding-top: 10px;
  padding-left: 30px;
}

.ProseMirror:focus {
  font-size: 14px;
}

/* 移除 Tiptap 编辑器获得焦点时的蓝色边框 */
:deep(.ProseMirror:focus) {
  outline: none;
  border: none;
  box-shadow: none;
}

:deep(.ProseMirror-selectednode video, img) {
  border: 0px solid #adf;

}
:deep(.video-wrapper.ProseMirror-selectednode) {
  border-color:  var(--el-color-primary-light-5);

}

:deep(.ProseMirror-selectednode img) {
  border: 0px solid #adf;

}

/* 公式节点：鼠标手型 + 选中高亮，便于用户识别可点选/编辑 */
:deep(.math-node) {
  display: inline-block;
  padding: 1px 3px;
  border-radius: 3px;
  cursor: pointer;
  transition: background-color 0.15s;
}

:deep(.math-node:hover) {
  background-color: var(--el-color-primary-light-9, #ecf5ff);
}

:deep(.math-node.ProseMirror-selectednode) {
  background-color: var(--el-color-primary-light-8, #d9ecff);
  box-shadow: 0 0 0 1px var(--el-color-primary-light-5, #a0cfff) inset;
}

.editor:deep(.ProseMirror) {
  table {
    border-collapse: collapse;
    table-layout: fixed;
    width: 100%;
    margin: 0;
    overflow: hidden;

    td,
    th {
      min-width: 1em;
      border: 2px solid #ced4da;
      padding: 3px 5px;
      vertical-align: top;
      box-sizing: border-box;
      position: relative;

      >* {
        margin-bottom: 0;
      }
    }

    th {
      font-weight: bold;
      text-align: left;
      background-color: #f1f3f5;
    }

    .selectedCell:after {
      z-index: 2;
      position: absolute;
      content: "";
      left: 0;
      right: 0;
      top: 0;
      bottom: 0;
      background: rgba(200, 200, 255, 0.4);
      pointer-events: none;
    }

    .column-resize-handle {
      position: absolute;
      right: -2px;
      top: 0;
      bottom: -2px;
      width: 4px;
      background-color: #adf;
      pointer-events: none;
    }

    p {
      margin: 0;
    }
  }


}

.tableWrapper {
  padding: 1rem 0;
  overflow-x: auto;
}

.resize-cursor {
  cursor: ew-resize;
  cursor: col-resize;
}

.editor-bottom-actions {
  display: flex;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 6px 16px 10px;

  .bottom-action-btn {
    margin-left: 0 !important;
    color: #8c8c8c;
    border: none;
    width: 120px;
    background: #f5f5f5;
    font-size: 12px;
    padding: 5px 14px;
    border-radius: 6px !important;
    font-weight: 450;
    letter-spacing: 0.3px;
    box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
    transition: all 0.25s cubic-bezier(0.4, 0, 0.2, 1);

    .el-icon {
      margin-right: 4px;
      font-size: 13px;
      opacity: 0.75;
      transition: opacity 0.25s;
    }

    &:hover {
      color: var(--el-color-primary);
      background: var(--el-color-primary-light-9);
      box-shadow: 0 2px 8px rgba(var(--el-color-primary-rgb, 64, 158, 255), 0.15);
      transform: translateY(-1px);

      .el-icon {
        opacity: 1;
      }
    }

    &:active {
      transform: translateY(0);
      box-shadow: 0 1px 2px rgba(0, 0, 0, 0.06);
    }
  }
}
</style>
