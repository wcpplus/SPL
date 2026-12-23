<template>
  <el-dropdown @visible-change="handleDropdownVisible">
    <el-button class="editor-button-bar" title="超链接" type="info" plain icon="Link"></el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item v-if="isOnLink" key="edit" @click="addLink" icon="Edit">编辑链接</el-dropdown-item>
        <el-dropdown-item v-else key="new" @click="addLink" icon="Link">插入链接</el-dropdown-item>
        <el-dropdown-item @click="openSearchKnowWin" icon="Link">插入知识</el-dropdown-item>
        <el-dropdown-item :disabled="!isOnLink" @click="removeLink" icon="Minus">清除链接</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
  <el-dialog v-model="dialogFormVisible" :title="form.isAdd ? '插入链接' : '编辑链接'" width="500" :append-to-body="true" :before-close="clearLinkForm">
    <el-form :model="form">
      <el-form-item label="文本" :label-width="formLabelWidth">
        <el-input v-model="form.title" autocomplete="off" :disabled="!form.isAdd" />
      </el-form-item>
      <el-form-item label="链接URL" :label-width="formLabelWidth">
        <el-input v-model="form.url" autocomplete="off" />
      </el-form-item>
      <el-form-item label="类型" :label-width="formLabelWidth">
        <el-select v-model="form.type">
          <el-option label="当前页面" value="_self" />
          <el-option label="新页面" value="_blank" />
        </el-select>
      </el-form-item>
      <el-form-item label="卡片风格" v-if="form.isAdd" :label-width="formLabelWidth">
        <el-switch v-model="form.isCard" inline-prompt active-text="是" inactive-text="否" />
      </el-form-item>
      <el-form-item label="卡片图片" :label-width="formLabelWidth" v-if="form.isCard && props.imgAble">
        <el-input disabled v-model="form.imgSrc" class="input-with-select">
          <template #append>
            <el-button style="width: 100px;" type="success" @click="openImgWin" plain>上传图片</el-button>
          </template>
        </el-input>
      </el-form-item>
      <div>
        <div class="skc-link-card" v-if="form.isCard">
          <div><img :src="form.imgSrc ? form.imgSrc : '/icon/link.png'"></div>
          <div class="skc-text-box">
            <span class="skc-text">{{ form.title }}</span>
            <span class="skc-link">{{ form.url }}</span>
          </div>
        </div>
      </div>
    </el-form>
    <template #footer>
      <div class="dialog-footer" style="height: 40px;">
        <el-row>
          <el-col :span="12">
            <el-alert v-if="form.errorTip" :description="form.errorTip" :closable="false" type="error" />
          </el-col>
          <el-col :span="12">
            <el-button type="primary" @click="doAddLink()">
              {{ form.isAdd ? "插入" : "设置" }}
            </el-button>
          </el-col>
        </el-row>
      </div>
    </template>
  </el-dialog>
  <el-dialog v-model="isOpenImgWin" title="图片上传" width="400" :append-to-body="true">
    <file_upload_box :error-handle="imgErrorHandle" :multiple="false" :success-handle="imgSuccessHandle" model="IMG">
    </file_upload_box>
  </el-dialog>
  <!--知识检索侧边栏-->
  <search_right_bar link-func-title="插入编辑器" :link-func-handle="insertLinkHandle" ref="searchBarRef"></search_right_bar>
</template>
<script setup lang="ts">
import file_upload_box from "@/views/system/resourcefile/components/file_upload_box.vue";
import farmHtmlUtils from "@/hook/farmHtmlUtils";
import search_right_bar from "../../search/search_box/search_right_bar.vue";
import { Editor } from "@tiptap/vue-3";
import notice from '@/components/msg/FarmNotice';
import { onBeforeUnmount, onMounted, reactive, ref } from "vue";
import type { PropType } from "vue";
import type { DataResponse } from "@/types/commons/DataResponse";
import Farm2Request from "@/service/remoteRequests/Farm2Request";
import farmConfig from "@/hook/farmConfig";
import tiptap_editor_utils from "../utils/tiptap_editor_utils";
import type { ShortButton } from "../../know/types/shortButton";
const isOpenImgWin = ref(false);
const formLabelWidth = '80px';
const searchBarRef = ref();//知识检索侧边栏
const form = reactive({
  title: '',
  url: '',
  type: '_self',
  isAdd: true,
  errorTip: '',
  imgSrc: '/icon/link.png',
  isCard: false,
})
const dialogFormVisible = ref(false)
// 当前选区/光标是否在超链接上：用于工具栏下拉菜单文案与"清除链接"是否可用
const isOnLink = ref(false);
const props = defineProps({
  editor: {
    type: Editor,
    required: true,
  },
  imgAble: {
    type: Boolean, // 返回当前操作的快捷菜单
    required: false,
    default: true
  },
  setShortButtons: {
    type: Function as PropType<(buttons: Array<ShortButton>) => void>,
    required: false
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const openImgWin = () => {
  isOpenImgWin.value = true;
}
const imgSuccessHandle = (response: DataResponse) => {
  const img = response.data as { id: string, filename: string, title: string };
  form.imgSrc = Farm2Request.getFullPath('api/files/download/' + img.id);
  isOpenImgWin.value = false;
}
const imgErrorHandle = (msg: { message: string }) => {
  notice.byError(msg.message);
}
const clearLinkForm = (done?: () => void) => {
  Object.assign(form, {
    title: '',
    url: '',
    isAdd: true,
    errorTip: '',
    imgSrc: '/icon/link.png',
    isCard: false,
  });
  if (done) {
    done();
  }
}

/**
 * 提取当前光标/选区命中的 link 文本
 *  - 空选区（光标在链接内）：手动遍历 $from.parent 的 children，找到包含光标且
 *    带 link mark 的 text 节点，再向前后扩展到连续的 link 文本段（同一段 link
 *    文本可能拆成多个 text 节点，因内嵌其它 mark 如 bold/italic）。
 *  - 范围选区（拖选覆盖到链接）：扫描选区收集带 link mark 的 text 节点。
 *  - 不在链接上：返回空字符串。
 *
 * 为什么不直接用 Tiptap 的 getMarkRange：
 *   @tiptap/core@2.27.x 的 getMarkRange 是 helper（参数是 ResolvedPos + MarkType），
 *   没有挂到 editor 实例上；editor.getMarkRange 是 undefined，调用即返回空。
 *   走内部 helper 还要 import + 拼 MarkType，不如直接走 ProseMirror 的 parent
 *   children，逻辑更可控。
 */
const extractLinkText = (): string => {
  const { state } = props.editor;
  const { from, to } = state.selection;
  const linkType = state.schema.marks.link;
  if (!linkType) return '';

  // 1) 范围选区：扫描选区内的 text 节点，拼接带 link mark 的文本
  if (from !== to) {
    let text = '';
    state.doc.nodesBetween(from, to, (node) => {
      if (node.isText && linkType.isInSet(node.marks)) {
        text += node.text || '';
      }
    });
    return text;
  }

  // 2) 空选区（光标在链接内）：mark 不会跨 block 边界，整个 link 一定在 $from.parent 内
  const $from = state.selection.$from;
  if (!linkType.isInSet($from.marks())) return '';

  const parent = $from.parent;
  const cursorOffset = $from.parentOffset;

  // 找到包含光标且带 link mark 的 child（边界处取 link 那一侧）
  let cursorChildIdx = -1;
  let runningOffset = 0;
  for (let i = 0; i < parent.childCount; i++) {
    const child = parent.child(i);
    if (child.isText && linkType.isInSet(child.marks)
        && runningOffset <= cursorOffset && cursorOffset <= runningOffset + child.nodeSize) {
      cursorChildIdx = i;
      break;
    }
    runningOffset += child.nodeSize;
  }
  if (cursorChildIdx === -1) return '';

  // 向后扩展到连续 link 段的起点
  let startIdx = cursorChildIdx;
  while (startIdx > 0) {
    const prev = parent.child(startIdx - 1);
    if (prev.isText && linkType.isInSet(prev.marks)) {
      startIdx--;
    } else {
      break;
    }
  }
  // 向前扩展到连续 link 段的终点
  let endIdx = cursorChildIdx;
  while (endIdx < parent.childCount - 1) {
    const next = parent.child(endIdx + 1);
    if (next.isText && linkType.isInSet(next.marks)) {
      endIdx++;
    } else {
      break;
    }
  }

  // 拼接这一段连续 link 的所有 text 节点内容
  let text = '';
  for (let i = startIdx; i <= endIdx; i++) {
    const child = parent.child(i);
    if (child.isText) {
      text += child.text || '';
    }
  }
  return text;
}

const addLink = () => {
  const link = props.editor.getAttributes('link');
  const linkcard = props.editor.getAttributes('linkcard');
  form.isAdd = false;
  if (link.href) {
    form.url = link.href;
    form.type = link.target;
    form.isCard = false;
    // 回显 link 文本（修复右键修改链接无文本的问题）
    form.title = extractLinkText();
  } else if (linkcard.href) {
    form.url = linkcard.href;
    form.title = linkcard.text;
    form.type = linkcard.target;
    form.imgSrc = linkcard.src;
    form.isCard = true;
  } else {
    // 无现有链接：按"是否有选中文本"决定插入模式
    // form.url / form.type / form.isCard 保留上次值或 farmConfig 默认值，
    // 不在此处重置，避免覆盖用户的偏好（如上次选过的 _blank 打开方式）
    const { from, to } = props.editor.state.selection;
    const selectedText = props.editor.state.doc.textBetween(from, to);
    if (selectedText) {
      // 选中文本转链接：把选中文本回显到 form.title，doAddLink 走 setLink 流程
      form.title = selectedText;
    } else {
      // 无选区：插入模式
      form.isAdd = true;
      form.title = '';
    }
  }
  dialogFormVisible.value = true;
}
/**
 * 打开检索框
 */
const openSearchKnowWin = () => {
  searchBarRef.value.openWin(true);
}


/**
 * 插入超链接到编辑器中
 */
const insertLinkHandle = (title: string, knowid: string, img?: string) => {
  form.url = '/knowview/' + knowid;
  form.title = farmHtmlUtils.removeHtmltags(title);
  form.isAdd = true; // 插入新知识链接时，应设置为插入模式而非编辑模式
  form.isCard = !!img; // 如果有图片则使用卡片样式
  if (img && props.imgAble) {
    form.imgSrc = img;
  } else {
    form.imgSrc = '/icon/link.png';
  }
  dialogFormVisible.value = true; // 直接打开对话框，而不是调用addLink()
}

/**
 * 为文本添加连接
 */
const doAddLink = () => {
  if (form.isAdd) {
    if (!form.url.trim() || !form.title.trim()) {
      form.errorTip = "请完善链接属性";
      return;
    }
    if (form.isCard) {
      //插入卡片
      insertCard(form.imgSrc ? form.imgSrc : '/icon/link.png', form.title, form.url, form.type);
    } else {
      //插入超链接
      const link = ('<a target="' + form.type + '"  href="' + form.url + '">' + form.title + '</a>');
      props.editor
        .chain()
        .focus().insertContent(link)
        .run();
    }
  } else if (form.isCard) {
    // 设置卡片链接：右键命中 linkcard 节点时选区为该节点的 NodeSelection，
    // updateAttributes 直接改节点 attrs（src/text/href/target），
    // 不能用 setLink —— linkcard 是 atom 块节点，没有 link 行内 mark 可改
    props.editor
      .chain()
      .focus()
      .updateAttributes('linkcard', {
        src: form.imgSrc ? form.imgSrc : '/icon/link.png',
        text: form.title,
        href: form.url,
        target: form.type,
      })
      .run();
  } else {
    //设置超链接
    props.editor
      .chain()
      .focus()
      .extendMarkRange('link')
      .setLink({ href: form.url, target: form.type })
      .run();
  }
  clearLinkForm();
  dialogFormVisible.value = false;
}
const insertCard = (src: string, text: string, href: string, target: string) => {
  props.editor.chain().focus()
    .insertContent([{ type: 'paragraph' },
    {
      type: 'linkcard', // 这里的 'linkcard' 是您在自定义节点中定义的 name
      attrs: {
        src,
        text,
        href,
        target
      },
    }, { type: 'paragraph' },
    ])
    .run();
}
const removeLink = () => {
  props.editor
    .chain()
    .focus()
    .unsetLink()
    .run()
}

/**
 * 检测当前选区/光标是否落在超链接上，并写入 isOnLink
 *  - 光标在 link 文本 mark 内
 *  - 拖选/框选覆盖到 link 文本
 *  - 卡片式 linkcard 块节点
 */
const refreshIsOnLink = () => {
  tiptap_editor_utils.isSelectionOnLink(props.editor, (onLink) => {
    isOnLink.value = onLink;
  });
}

/**
 * 工具栏超链接下拉打开/关闭时回调
 * 仅在打开时刷新一次 isOnLink，避免下拉展开期间来回切换选区造成菜单抖动
 */
const handleDropdownVisible = (visible: boolean) => {
  if (visible) {
    refreshIsOnLink();
  }
}

/**
 * 由父组件在右键命中链接时调用，向右键上下文菜单注入"编辑链接"项
 * 父组件调用前已通过 isSelectionOnLink 验证为 true，无需在内部再校验。
 * _attr 暂未使用（addLink 内部会通过 getAttributes('link') 重新读取），
 * 保留以备后续扩展（例如把 linkAttrs 直接透传给 addLink 省去一次 schema 查询）。
 */
const chooseHandle = (name: string, _attr?: Record<string, unknown>) => {
  if (name !== 'link' && name !== 'linkcard') {
    return;
  }
  if (props.setShortButtons) {
    props.setShortButtons([{
      title: '编辑链接',
      icon: 'Edit',
      func: () => { addLink(); }
    }]);
  }
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  farmConfig.loadPara("farm2.config.system.windows.new", (able) => {
    form.type = able as boolean ? '_blank' : '_self';
  });
  // 选区变化时实时更新 isOnLink，供下次打开工具栏下拉时使用
  // （不需要监听 transaction：选区变化已经被 selectionUpdate 覆盖，
  //   transaction 在每次输入/撤销/粘贴都触发，纯属冗余计算）
  props.editor.on('selectionUpdate', refreshIsOnLink);
});
onBeforeUnmount(() => {
  props.editor.off('selectionUpdate', refreshIsOnLink);
});
// 暴露方法给父组件
defineExpose({
  openSearchKnowWin, insertLinkHandle, addLink, chooseHandle
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
}

.editor-button-bar .el-dropdown {
  border: 0px solid #f4f4f5;
}
</style>
