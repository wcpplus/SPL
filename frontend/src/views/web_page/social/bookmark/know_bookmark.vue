<template>
  <div v-loading="loadingFlag" ref="noteMenu" class="note-menu" @mouseleave="scheduleHideNoteMenu"
    @mouseenter="cancelHideNoteMenu">
    <el-button v-if="showState.bookmark && props.tools.includes('BOOKMARK')" size="small" type="primary" icon="Sunny"
      circle @click="insertBookmark(currentNoteInfo, 'rgb(216.8,235.6,255)')" />
    <el-button v-if="showState.bookmark && props.tools.includes('BOOKMARK')" size="small" type="success" icon="Sunny"
      circle @click="insertBookmark(currentNoteInfo, 'rgb(224.6,242.8,215.6)')" />
    <el-button v-if="showState.bookmark && props.tools.includes('BOOKMARK')" size="small" type="warning" icon="Sunny"
      circle @click="insertBookmark(currentNoteInfo, 'rgb(250,236.4,216)')" />
    <el-button v-if="showState.bookmark && props.tools.includes('BOOKMARK')" size="small" type="danger" icon="Sunny"
      circle @click="insertBookmark(currentNoteInfo, 'rgb(253,225.6,225.6)')" />
    <el-button v-if="showState.bookmark && props.tools.includes('BOOKMARK')" size="small" type="info" icon="Sunny"
      circle @click="insertBookmark(currentNoteInfo)" />
    <div
      :style="showState.bookmark && ((showState.note && props.tools.includes('NOTE')) || props.tools.includes('SEARCH') || (isAbleAIRef && props.tools.includes('AI'))) ? 'padding-top: 8px;' : ''">
      <el-button v-if="props.tools.includes('SEARCH')" style="margin-left: 2px;" type="info" round size="small" circle
        link @click="toSearch">
        <img class="skc-button-img" src="/icon/search.png" style="width: 24px;" />
      </el-button>
      <el-button title="AI助手" v-if="isAbleAIRef && props.tools.includes('AI')" round type="info" plain circle
        size="small" link style="margin-left: 10px;" @click="toAi">
        <img class="skc-button-img" src="/icon/AI.png" style="width: 24px;" />
      </el-button>

      <el-button style="margin-left: 10px;" v-if="showState.note && useUserInfo.isLogin" type="info" round size="small"
        icon="EditPen" @click="addToNote">笔记</el-button>
    </div>
  </div>
  <el-dialog v-model="noteWinRef" title="书签标记" width="800" @close="currentMenuNode.temporary = false"
    style="background-color: var(--el-farms-win-bg-color);max-width: 90%;">
    <div class="skc_note_quote" :style="'background-color:' + currentMenuNode.color + ' ;'">{{ currentMenuNode.text }}
    </div>
    <div style="margin-top: 20px;" v-loading="loadingFlag">
      <!--未登录临时标记：不入库，提示用户-->
      <el-alert v-if="currentMenuNode.temporary" type="warning" :closable="false" show-icon
        title="您尚未登录，该书签仅在本次浏览中临时生效，刷新页面后会消失。登录后即可永久保存书签与笔记。"
        style="margin-bottom: 12px;" />
      <!--笔记展示-->
      <div class="skc-bookmark-content farm-content" ref="htmlDomRef"
        style="white-space: pre-wrap; background-color: #fff;padding: 20px;border-radius: 10px;"
        v-html="currentMenuNode.note" v-if="!currentMenuNode.temporary && !showState.isEdit && currentMenuNode.note"></div>
      <!--笔记编辑-->
      <div style="background-color: #ffffff;" v-if="currentMenuNode.selfMark" v-show="showState.isEdit">
        <tiptap_editor :app-id="currentMenuNode.id ? currentMenuNode.id : 'NONE'" :button-keys="editorButtons"
          ref="editorRef" app-key="BOOKMARK"></tiptap_editor>
      </div>
    </div>
    <template #footer>
      <!--未登录临时标记：不入库，仅提供本地删除（刷新也会自动消失）-->
      <div class="dialog-footer" v-if="currentMenuNode.temporary" style="text-align: right;">
        <el-button type="danger" icon="Delete" size="small" @click="onDelTempMark">删除标记</el-button>
      </div>
      <div class="dialog-footer" v-else-if="!currentMenuNode.selfMark" style="font-size: 12px;color:#999999;">
        <span style="margin-right: 8px;">{{ farmViewUtils.formatDateTimeToNew(currentMenuNode.ctime) }} 分享</span>
        <span style="margin-right: 8px;">{{ currentMenuNode.cuser }}</span>
      </div>
      <div class="dialog-footer" v-else>
        <div style="float: left;">
          <el-button size="small" type="primary" icon="Sunny" circle
            @click="updateBookmarkColor(currentMenuNode.id, 'rgb(216.8,235.6,255)')" />
          <el-button size="small" type="success" icon="Sunny" circle
            @click="updateBookmarkColor(currentMenuNode.id, 'rgb(224.6,242.8,215.6)')" />
          <el-button size="small" type="warning" icon="Sunny" circle
            @click="updateBookmarkColor(currentMenuNode.id, 'rgb(250,236.4,216)')" />
          <el-button size="small" type="danger" icon="Sunny" circle
            @click="updateBookmarkColor(currentMenuNode.id, 'rgb(253,225.6,225.6)')" />
          <el-button size="small" type="info" icon="Sunny" circle @click="updateBookmarkColor(currentMenuNode.id)" />
        </div>
        <el-switch v-if="props.isMng" v-model="currentMenuNode.share" inline-prompt inactive-text="共享" active-text="共享"
          active-value="1" inactive-value="0" style="margin-right: 8px;" />
        <el-button type="primary" @click="showState.isEdit = true; editorRef.setHtml(currentMenuNode.note);" round
          v-if="!showState.isEdit" size="small">
          编辑书签
        </el-button>
        <el-button type="primary" @click="onSaveNote" round>
          保存
        </el-button>
        <el-button type="danger" icon="Delete" title="删除本标记" @click="onDelNoteMark()" circle>
        </el-button>
        <el-button type="danger" icon="DeleteFilled" size="small" title="删除本知识下全部标记" @click="onDelAllNoteMark" circle>
        </el-button>
        <el-button v-if="invalidNoteIds.length > 0" type="warning" icon="Brush" size="small" round
          :title="`有 ${invalidNoteIds.length} 条书签因正文变化无法定位`" @click="onCleanInvalidNotes">
          清理 {{ invalidNoteIds.length }} 条失效书签
        </el-button>
      </div>
    </template>
  </el-dialog>
  <note_open_win ref="noteEditWinRef"></note_open_win>
  <!--知识检索侧边栏-->
  <Search_right_bar ref="searchBarRef"></search_right_bar>
  <know_view_side title="知识预览" ref="sideKnowViewRef"></know_view_side>
</template>
<script setup lang="ts">
import know_view_side from '../../know/components/know_view_side.vue';
import note_open_win from '../mynote/note_open_win.vue';
import { nextTick, onMounted, onUnmounted, reactive, ref } from 'vue';
import farmKnowNoteTools from '../../know/hook/farmKnowNoteTools';
import type { NoteInfo } from '../../know/types/NoteInfo';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import farmUuidUtils from '@/hook/farmUuidUtils';
import farmEmojiUtils from '@/hook/farmEmojiUtils';
import { ElMessageBox } from 'element-plus';
import farmViewUtils from '@/hook/farmViewUtils';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import tiptap_editor from '../../editor/tiptap_editor.vue';
import Search_right_bar from '../../search/search_box/search_right_bar.vue';
import farmRoutUtils from '@/hook/farmRoutUtils';
const sideKnowViewRef = ref();
const htmlDomRef = ref();
const isAbleAIRef = ref(false);
const useUserInfo = useUserInfoStore();
const noteEditWinRef = ref();
const loadingFlag = ref(false);
const noteMenu = ref<HTMLDivElement | null>(null);
const noteWinRef = ref(false);
const isChoosingNote = ref(false);
const editorRef = ref();
const htmlRef = ref('');
//本次加载中，因原文变化而无法回显、且是本人创建的书签 id（可由用户一键清理）
const invalidNoteIds = ref<string[]>([]);
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { useAiDrawerStore } from '@/store/useAiDrawerStore';
const sysConfig = useSystemConfigStore();
const searchBarRef = ref();
const editorButtons = reactive(['BOLD', 'ITALIC', 'STRIKE', 'LINK', 'CODE', 'LIST', 'TABLE']);
const showState = reactive({
  bookmark: false,
  note: false,
  chooseHtml: '',
  isEdit: false,
});

const props = defineProps({
  contentDoc: {
    type: HTMLDivElement,
    required: true,
  }, appId: {
    type: String,
    required: true,
  }, appModel: {
    type: String,
    required: true,
  }, isMng: {
    type: Boolean,
    required: false,
    default: false
  }, tools: {//BOOKMARK,NOTE,SEARCH,AI
    type: Array,
    required: true,
  }
});
const currentNoteInfo: NoteInfo = reactive({//当前选择文本对应的标记信息
  able: false,
  id: '',
  text: '',
  prefix: '',
  suffix: '',
  document: props.contentDoc
});

const currentMenuNode = reactive({//当前表单操作的标记信息
  id: '',
  text: '',
  note: '',
  color: '',
  share: '0',
  selfMark: false,
  ctime: '',
  cuser: '',
  temporary: false,//未登录时创建的本地临时标记：不入库，刷新即失效
});

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 修改当前标签颜色
 */
const updateBookmarkColor = (id: string, color?: string) => {
  //修改当前颜色
  if (color) {
    currentMenuNode.color = color;
  } else {
    currentMenuNode.color = '';
  }
}
/**
 * 保存远程标记
 */
const onSaveNote = () => {
  if (showState.isEdit) {
    currentMenuNode.note = editorRef.value.getHtml();
  }
  farm2Request
    .submit('api/social/addnote', RequestTypeEnum.post, loadingFlag,
      {
        id: currentMenuNode.id,
        note: currentMenuNode.note,
        color: currentMenuNode.color,
        share: currentMenuNode.share
      })
    .then((response: DataResponse) => {
      //删除原有标记
      farmKnowNoteTools.removeNote(currentMenuNode.id);
      const note = response.data as NoteInfo;
      note.document = props.contentDoc;
      showNoteSpan(note);
      noteWinRef.value = false;
    })
    .catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}

// 鼠标离开菜单后：先保持完整显示 STAY_DELAY 毫秒（反悔缓冲），再用 FADE_DURATION 毫秒淡出隐藏；
// 期间划回菜单则取消关闭，避免误关。
const STAY_DELAY = 500;
const FADE_DURATION = 300;
let stayTimer: ReturnType<typeof setTimeout> | null = null;
let fadeTimer: ReturnType<typeof setTimeout> | null = null;

/** 立即隐藏菜单（点击空白处等） */
const hideNoteMenu = () => {
  if (stayTimer) { clearTimeout(stayTimer); stayTimer = null; }
  if (fadeTimer) { clearTimeout(fadeTimer); fadeTimer = null; }
  if (noteMenu.value) {
    noteMenu.value.classList.remove('note-menu-fading');
    noteMenu.value.style.display = 'none';
  }
}
/** 鼠标移出：先停留 STAY_DELAY，再开始淡出，FADE_DURATION 后真正关闭 */
const scheduleHideNoteMenu = () => {
  if (!noteMenu.value) return;
  if (stayTimer) clearTimeout(stayTimer);
  if (fadeTimer) { clearTimeout(fadeTimer); fadeTimer = null; }
  stayTimer = setTimeout(() => {
    stayTimer = null;
    if (!noteMenu.value) return;
    // 进入淡出：用 FADE_DURATION 把 opacity 降到 0
    noteMenu.value.classList.add('note-menu-fading');
    fadeTimer = setTimeout(() => {
      fadeTimer = null;
      if (noteMenu.value) {
        noteMenu.value.classList.remove('note-menu-fading');
        noteMenu.value.style.display = 'none';
      }
    }, FADE_DURATION);
  }, STAY_DELAY);
}
/** 鼠标划回：取消停留/淡出定时器，恢复显示 */
const cancelHideNoteMenu = () => {
  if (stayTimer) { clearTimeout(stayTimer); stayTimer = null; }
  if (fadeTimer) { clearTimeout(fadeTimer); fadeTimer = null; }
  if (noteMenu.value) {
    noteMenu.value.classList.remove('note-menu-fading');
  }
}
/**
 * 删除未登录的本地临时标记（不入库，只清 DOM 并关闭弹窗）
 */
const onDelTempMark = () => {
  if (currentMenuNode.id) {
    farmKnowNoteTools.removeNote(currentMenuNode.id);
  }
  currentMenuNode.temporary = false;
  noteWinRef.value = false;
}

/**
 * 删除标记（单条）
 */
const onDelNoteMark = (cid?: string) => {
  if (!cid) {
    cid = currentMenuNode.id;
  }
  farm2Request
    .submit('api/social/delnote', RequestTypeEnum.post, loadingFlag, { id: cid })
    .then(() => {
      farmKnowNoteTools.removeNote(currentMenuNode.id);
      noteWinRef.value = false;
    })
    .catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}
/**
 * 删除标记（全部）
 */
const onDelAllNoteMark = () => {
  //查找页面上已渲染的标记
  const ids = new Array<string>;
  const spansWithNoteClass = props.contentDoc.querySelectorAll('span.skc_social_note');
  spansWithNoteClass.forEach(span => {
    //一条书签跨多个文本节点会产生多个 span，用 data-note-id 标识，去重收集
    const nid = span.getAttribute('data-note-id');
    if (nid && !ids.includes(nid)) {
      ids.push(nid);
    }
  });
  //"全部"也包含本次加载中无法回显的失效书签（仅本人的）
  for (const nid of invalidNoteIds.value) {
    if (!ids.includes(nid)) ids.push(nid);
  }
  if (ids.length === 0) {
    notice.byInfo('没有可删除的标记');
    return;
  }
  ElMessageBox.confirm('是否删除本知识下全部标记?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/social/delnote', RequestTypeEnum.post, null,
        { id: ids.join(',') }).then(() => {
          for (const spanid of ids) {
            farmKnowNoteTools.removeNote(spanid);
          }
          invalidNoteIds.value = [];
          noteWinRef.value = false;
        }).catch((msg: string) => {
          notice.byError(msg);//报错
        });
    }).catch(() => { });
}

/**
 * 清理本次加载中无法回显的失效书签（原文已被删除/改动）。
 * 只清理本人创建的（selfMark=true，有权限删除）；共享书签的失效由其所有者处理。
 * 用户主动点击才删除，不自动删，避免误删。
 */
const onCleanInvalidNotes = () => {
  const ids = [...invalidNoteIds.value];
  if (ids.length === 0) return;
  ElMessageBox.confirm(`有 ${ids.length} 条书签因正文变化无法定位，是否删除?`, { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/social/delnote', RequestTypeEnum.post, loadingFlag,
        { id: ids.join(',') }).then(() => {
          invalidNoteIds.value = [];
          notice.bySuccess('已清理失效书签');
        }).catch((msg: string) => {
          notice.byError(msg);//报错
        });
    }).catch(() => { });
}


/**
 * 鼠标划词
 * @param event
 */
const chooseNote = (event: MouseEvent) => {
  const info: NoteInfo = farmKnowNoteTools.getNoteInfo(event);
  Object.assign(currentNoteInfo, info);
  if (noteMenu.value && farmKnowNoteTools.getHtml()) {
    showState.note = true;
    if (info.able) {
      showState.bookmark = true;
    } else {
      showState.bookmark = false;
    }
    const html = farmKnowNoteTools.getHtml();
    if (html) {
      showState.note = true;
      showState.chooseHtml = html;
    } else {
      showState.note = false;
    }
    isChoosingNote.value = true; // 设置标志为 true
    // 获取页面滚动偏移量
    const scrollX = window.scrollX || document.documentElement.scrollLeft;
    const scrollY = window.scrollY || document.documentElement.scrollTop;
    // 设置 div 的位置（考虑滚动偏移量）

    if (showState.bookmark && showState.note && useUserInfo.isLogin) {
      noteMenu.value.style.top = `${event.clientY + scrollY - 90}px`;
    } else {
      noteMenu.value.style.top = `${event.clientY + scrollY - 64}px`;
    }
    noteMenu.value.style.left = `${event.clientX + scrollX - 20}px`;
    // 显示 div
    //console.log(noteMenu.value.style.display, noteMenu.value.style.display == 'block')
    if (noteMenu.value.style.display == 'block') {
      noteMenu.value.style.display = 'none';
    } else {
      if (showState.bookmark || ((showState.note && props.tools.includes('NOTE')) //
        || props.tools.includes('SEARCH') || (isAbleAIRef.value && props.tools.includes('AI')))) {
        //只有含有可用菜单时才展示
        cancelHideNoteMenu();
        noteMenu.value.classList.remove('note-menu-fading');
        noteMenu.value.style.display = 'block';
      }
    }
  }

  setTimeout(() => {
    isChoosingNote.value = false; // 延迟重置标志
  }, 100);
}

/**
 * 解析标记到页面
 */

const showNoteSpan = (noteInfo: NoteInfo) => {
  if (useUserInfo.isLogin || noteInfo.share == '1') {
    noteInfo.clickFunc = (spanDom: HTMLSpanElement) => {
      //标记点击事件（同时创建远程标记）
      //一条书签跨多个文本节点会产生多个 span，书签 id 存在 data-note-id 上（不再用 HTML id）
      const noteId = spanDom.getAttribute('data-note-id') || '';
      currentMenuNode.id = noteId;
      currentMenuNode.text = spanDom.textContent ?? '';
      currentMenuNode.temporary = false;
      loadRemoteNote(noteId);
      noteWinRef.value = true;
    }
  } else {
    noteInfo.clickFunc = (spanDom: HTMLSpanElement) => {
      //未登录：标记是本地临时的（不入库、刷新即失效）。点击弹出书签框并提示未登录，
      //提供删除按钮，而不是直接删除——避免用户误以为"点一下标记就消失"是 bug。
      const noteId = spanDom.getAttribute('data-note-id') || '';
      currentMenuNode.id = noteId;
      currentMenuNode.text = spanDom.textContent ?? '';
      currentMenuNode.note = '';
      currentMenuNode.color = noteInfo.color || '';
      currentMenuNode.share = '0';
      currentMenuNode.selfMark = false;
      currentMenuNode.ctime = '';
      currentMenuNode.cuser = '';
      currentMenuNode.temporary = true;
      showState.isEdit = false;
      noteWinRef.value = true;
    }
  }
  //匹配不到原文时仅本次不回显，不自动删除书签（原文可能被编辑，用户仍可手动清理）
  const ok = farmKnowNoteTools.markNotes(noteInfo);
  hideNoteMenu();
  noteInfo.id = '';
  return ok;
}

/**
 * 加载一个远程书签标记内容
 */
const loadRemoteNote = (noteId: string) => {
  showState.isEdit = false;
  farm2Request
    .submit('api/social/getnote', RequestTypeEnum.post, loadingFlag, { id: noteId })
    .then((response: DataResponse) => {
      const mark = (response.data as { note: string, color: string, share: string, selfMark: boolean, ctime: string, cuser: string });
      currentMenuNode.color = mark.color;
      currentMenuNode.note = mark.note;
      currentMenuNode.share = mark.share;
      currentMenuNode.selfMark = mark.selfMark;
      currentMenuNode.ctime = mark.ctime;
      currentMenuNode.cuser = mark.cuser;
      nextTick(() => farmViewUtils.bindCardLinkClickEvents(htmlDomRef, doLink));
      nextTick(() => farmViewUtils.bindALinkClickEvents(htmlDomRef, doLink));
    })
    .catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}

/**
 * 执行超链接跳转
 * @param href
 * @param linktarget
 */
const doLink = (href?: string | null, linktarget?: string | null) => {
  if (href) {
    if (farmRoutUtils.getKnowIdByUrl(href)) {
      if (sideKnowViewRef.value) {
        sideKnowViewRef.value.openWin(true, farmRoutUtils.getKnowIdByUrl(href));
      }
    } else {
      if (linktarget && linktarget == '_blank') {
        farmRoutUtils.gotoPage(href, true);
      } else {
        ElMessageBox.confirm('即将跳转到新的页面，是否继续?', { icon: 'QuestionFilled' })
          .then(() => {
            farmRoutUtils.gotoPage(href);
          }).catch(() => {

          });
      }
    }
  }
}
/**
 * 添加选中内容到记事本
 */
const addToNote = () => {
  noteEditWinRef.value.creatNote(showState.chooseHtml);
}

const toSearch = () => {
  const text = farmHtmlUtils.removeHtmltags(showState.chooseHtml);
  searchBarRef.value.openWin(true, text);
}
const toAi = () => {
  const text = farmHtmlUtils.removeHtmltags(showState.chooseHtml);
  useAiDrawerStore().open({
    msg: "解释“" + text + "”",
    command: 'APP_QA_KNOW',
    wide: false,
    toggleClose: false,
    html: props.contentDoc?.innerHTML ?? ''
  });
}


/**创建一个标记
 *
 * @param noteInfo
 * @param color
 */
const insertBookmark = (noteInfo: NoteInfo, color?: string) => {
  if (color) {
    noteInfo.color = color;
  } else {
    noteInfo.color = '';
  }
  noteInfo.appModel = props.appModel;
  noteInfo.appId = props.appId;
  //emoji 转义后入库（规避 4 字节存储问题）；回显时 markNotes 会反转义再匹配
  noteInfo.text = farmEmojiUtils.escapeEmoji(noteInfo.text);
  noteInfo.prefix = farmEmojiUtils.escapeEmoji(noteInfo.prefix);
  noteInfo.suffix = farmEmojiUtils.escapeEmoji(noteInfo.suffix);
  if (useUserInfo.isLogin && !noteInfo.id) {
    farm2Request
      .submit('api/social/addnote', RequestTypeEnum.post, loadingFlag, noteInfo)
      .then((response: DataResponse) => {
        noteInfo.id = (response.data as { id: string }).id;
        showNoteSpan(noteInfo);
      })
      .catch((msg: string) => {
        notice.byError(msg); // 报错
      });
  } else {
    noteInfo.id = farmUuidUtils.getUUID();
    showNoteSpan(noteInfo);
  }
}

//加载全部远程标签
const loadAllNode = () => {
  farm2Request
    .submit('api/social/allnote', RequestTypeEnum.post, loadingFlag, { appId: props.appId, appModel: props.appModel })
    .then((response: DataResponse) => {
      const notes = (response.data as [NoteInfo]);
      invalidNoteIds.value = [];
      const failed: string[] = [];
      for (const note of notes) {
        note.document = props.contentDoc;
        //selfMark=true 才是本人创建、有权限删除；共享书签失效由其所有者清理
        const isSelf = note.selfMark === true;
        const noteId = note.id;
        const ok = showNoteSpan(note);
        if (!ok && isSelf && noteId) {
          failed.push(noteId);
        }
      }
      invalidNoteIds.value = failed;
    })
    .catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 监听全局点击事件
const handleClickOutside = (event: MouseEvent) => {
  if (isChoosingNote.value) {
    return; // 忽略全局点击事件
  }
  if (
    noteMenu.value &&
    !noteMenu.value.contains(event.target as Node)
  ) {
    hideNoteMenu();
  }
};
const setHtml = (html: string) => {
  htmlRef.value = html;
}
onMounted(() => {
  // 添加全局点击事件监听器
  document.addEventListener('click', handleClickOutside);
  loadAllNode();
  sysConfig.isAiAble((able: boolean) => {
    //读取AI状态
    isAbleAIRef.value = able;
  })
});
onUnmounted(() => {
  // 移除全局点击事件监听器
  document.removeEventListener('click', handleClickOutside);
  // 清理可能残留的菜单淡出定时器
  if (stayTimer) { clearTimeout(stayTimer); stayTimer = null; }
  if (fadeTimer) { clearTimeout(fadeTimer); fadeTimer = null; }
});
// 暴露方法给父组件
defineExpose({
  chooseNote,
  setHtml,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */

.skc-button-img:hover {
  opacity: 0.7;
}

.note-menu {
  position: absolute;
  border-radius: 16px;
  display: none;
  /* 初始状态下隐藏 */
  background-color: white;
  border: 1px solid #ccc;
  padding: 8px;
  padding-left: 12px;
  padding-right: 12px;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.1);
  z-index: 1000;
  opacity: 1;
  transition: opacity 0.15s ease;
}

/* 鼠标移出、停留 STAY_DELAY 后进入淡出：FADE_DURATION 内淡出到完全透明；
   淡出期间仍可交互（pointer-events 保留），鼠标划回即取消并恢复 */
.note-menu.note-menu-fading {
  opacity: 0;
  transition: opacity 0.3s ease;
}

.skc_note_quote {
  background-color: var(--el-color-info-light-9);
  font-size: 12px;
  padding: 10px;
  border-radius: 10px;
  border: 1px dashed #555555;
  text-decoration: underline dotted red;
}
</style>
