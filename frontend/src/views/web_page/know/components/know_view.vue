<template>
  <div style="display: flex;width: 100%;overflow: hidden;">
    <div class="skc-print-box" v-loading="loadingFlag" style="width: 100%;min-width: 0">
      <web_null_know :tip="showErrorTipRef" v-if="showErrorTipRef"></web_null_know>
      <div v-if="!props.versionid || (props.versionid && !props.knowid)" class="skc-doc-title-infos">
        <div v-if="know.state == '9'" class="know_title delete">
          <el-tag type="danger" size="large" style="margin-right: 20px;">已删除</el-tag>{{ know.title }}
        </div>
        <div v-if="know.state != '9'" class="know_title">
          <!--标题-->
          {{ know.title }}
          <div style="float: right;font-size: 16px;font-weight: 200;">
            <span style="font-size: 14px;">查询码:</span> <code>{{ farmViewUtils.formatSNO(know.sno) }}</code>
          </div>
          <el-tag v-if="know.version?.state == '3' || know.state == '2'" type="danger" size="large"
            style="margin-right: 20px;margin-left: 20px;">待审核</el-tag>
          <el-tag v-if="isKnowExpired" type="danger" size="large"
            style="margin-right: 20px;margin-left: 20px;">已过期</el-tag>
        </div>
        <div v-if="!props.shareKey && !showErrorTipRef" style="font-size: 14px;color: #999999;padding: 20px;">
          <b>作者</b>： {{ know.author }}
          &nbsp;&nbsp;&nbsp;&nbsp;
          <b>更新时间</b>：{{ farmViewUtils.formatDateTime(know.etime!) }}
          <know_view_info :info="know.info"></know_view_info>
          <br />
          <div style="margin-top: 8px;" :class="'skc-validity-' + (isKnowExpired ? 'false' : 'true')"
            v-if="know.validitys && know.validitye && know.validitys !== 'NONE' && know.validitye !== 'NONE'">
            <!--有效期-->
            <span v-if="!isKnowExpired"><b>有效期</b>
              :
            </span>
            <span v-if="isKnowExpired"><b>知识过期</b> :
            </span>
            <span v-if="know.validitys">{{ farmTimeUtils.formatDate(know.validitys) }} 至 </span>
            <span v-if="know.validitye">{{ farmTimeUtils.formatDate(know.validitye) }}</span>
          </div>
        </div>
        <!-- 分类 -->
        <know_types_info v-if="!props.shareKey" :types="know.types"></know_types_info>
        <!-- 标签 -->
        <tags_view v-if="!props.shareKey" :tags="know.tags"></tags_view>
        <!-- 摘要 -->
        <know_view_summary :summary="know.docdescribe"></know_view_summary>
      </div>
      <!-- 正文-->
      <div :class="thisWinUuidRef + ' farm-content farm-view-content'" ref="contentDivRef" @mouseup="handleMouseUp"
        v-if="!hasFullFileRef" v-html="farmHtmlUtils.sanitizeHtml(know.text || '')">
      </div>
      <!-- 正文-->
      <!-- 全屏预览附件-->
      <file_view_full ref="fileFullViewRef" :has-head="props.hasHead" :share-key="props.shareKey"
        :share-pops="know.sharePops" v-if="hasFullFileRef"></file_view_full>
      <!-- 全屏预览附件-->
      <div style="margin-bottom: 20px;"></div>
    </div>
    <div v-if="props.isShowMenu && (htmlTitles.length > 0)">
      <div v-if="htmlTitles.length > 0" class="hidden-md-and-down">
        <el-affix :offset="50">
          <div style="margin-top: 50px;max-height: 100ch;width: 250px;">
            <div class="farm-know-sys-title">
              目录
            </div>
            <div :class="thisWinUuidRef + ' farm-know-title-box'">
              <div class="farm-konw-inside">
                <div :class="'link leve' + node.level + ' no_' + node.index" v-for="node in htmlTitles"
                  :key="node.index" @click="scrollIntoVDom(node.index)">
                  {{ node.title }}
                </div>
              </div>
            </div>
          </div>
        </el-affix>
      </div>
    </div>
  </div>
  <file_view_win :share-key="props.shareKey" :share-pops="know.sharePops" :know-id="know.id" ref="fileViewRef"
    :manage-pop="popState.isMng">
  </file_view_win>
  <view_viewer_image ref="imgViewerRef"></view_viewer_image>
  <know_tools_bar :key="knowToolsBarKey" :knowid="props.knowid" :get-html-func="getHtml" :get-meta-func="getExportMeta"
    v-if="props.isShowMenu && props.hasHead && !props.shareKey && !showErrorTipRef && props.knowid">
  </know_tools_bar>
  <!--划词操作（选中搜索/问 AI；原书签笔记功能已随用户笔记/记事本功能移除）-->
  <know_select_tools :tools="props.shareKey ? [] : ['SEARCH', 'AI']"
    v-if="props.isShowMenu && props.hasHead && contentDivRef && know.versionid && !props.versionid"
    :content-doc="contentDivRef" ref="viewNoteRef"></know_select_tools>
  <know_view_side title="知识预览" ref="sideKnowViewRef"></know_view_side>
</template>
<script setup lang="ts">
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
import know_view_side from './know_view_side.vue';
import know_view_info from './know_view_info.vue';
import know_select_tools from './know_select_tools.vue';
import web_null_know from '../../components/web_null_know.vue';
import know_types_info from './know_types_info.vue';
import know_view_summary from './know_view_summary.vue';
import file_view_full from './file_view_full.vue';
import know_tools_bar from './know_tools_bar.vue';
import 'element-plus/theme-chalk/display.css'
import tags_view from '../../tag/tags_view.vue';
import view_viewer_image from '@/views/file_view/view_viewer_image.vue';
import file_view_win from '@/views/web_page/know/components/file_view_win.vue'
import { onMounted, reactive, ref, nextTick, computed } from 'vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import type { HtmlTitle } from '@/types/knows/HtmlTitle';
import farmViewUtils from '@/hook/farmViewUtils';
import type { Know } from '@/types/knows/Know';
import farmPermissionUtils from '@/hook/farmPermissionUtils';
import { KnowPopKeyEnum } from '@/types/knows/KnowPopKeyEnum';
import farmRoutUtils from '@/hook/farmRoutUtils';
import type { ViewImg } from '@/types/file/viewImg';
import farmUuidUtils from '@/hook/farmUuidUtils';
import farmTimeUtils from '@/hook/farmTimeUtils';
import { farmLinkUtils } from '@/hook/farmLinkUtils';
//import { computed } from 'vue';
//import { useDeviceStore } from '@/store/useDeviceStore';
//const deviceStore = useDeviceStore();
//const isMobile = computed(() => { return deviceStore.$state.isMobile });
const sideKnowViewRef = ref();
const showErrorTipRef = ref('');
const contentDivRef = ref();
const viewNoteRef = ref();
const loadingFlag = ref(false);//加载中遮罩
const know = reactive({ text: '', title: '', author: '', pubtime: '' }) as Know;
const htmlTitles: Array<HtmlTitle> = reactive([]);
const imgViewerRef = ref();
const fileViewRef = ref();
const currentTitleIndex = ref(0);
const fileFullViewRef = ref();
const popState = reactive({//管理权限
  isMng: false
});
const knowToolsBarKey = ref(0);
const hasFullFileRef = ref(false);//是否全屏展示附件
const images: Array<ViewImg> = reactive([]);
const thisWinUuidRef = ref('know_' + farmUuidUtils.getUUIDMin());
//知识是否已过期（有效期结束时间早于当前时间）
const isKnowExpired = computed(() => {
  if (!know.validitye || know.validitye === 'NONE') return false;
  const endDate = farmTimeUtils.digitString14ToDate(know.validitye);
  if (!endDate) return false;
  return endDate.getTime() <= new Date().getTime();
});
//-------------------------------------------------------------------------
const props = defineProps({
  knowid: {
    type: String,
    required: false
  },
  versionid: {
    type: String,
    required: false
  },
  shareKey: {
    type: String,
    required: false
  },
  setHtmlHandle: {
    type: Function,
    required: false
  },
  setKnowHandle: {
    type: Function,
    required: false
  },
  cacheAble: {
    type: Boolean,
    required: false,
    default: true
  },
  isShowMenu: {
    type: Boolean,
    required: false,
    default: true
  },
  showDocumentTitle: {
    type: Boolean,
    required: false,
    default: false,
  },
  hasHead: {
    type: Boolean,
    required: false,
    default: true
  }
});
/**
 * 提示创建笔记
 * @param event
 */
const handleMouseUp = (event: MouseEvent) => {
  if (viewNoteRef.value) {
    viewNoteRef.value.chooseNote(event);
  }
}

const loadKnow = (knowid: string, handle?: () => void, cacheAble?: boolean) => {
  //alert(knowid);
  let url = 'api/wknow/view';
  let submitId = knowid;
  if (props.versionid) {
    //查看版本
    url = 'api/wknow/version';
    submitId = props.versionid;
  }
  if (props.shareKey) {
    //查看知识分享
    url = 'api/wknow/share';
    submitId = props.shareKey;
  }
  if (cacheAble == undefined) {
    cacheAble = props.cacheAble;
  }
  know.versionid = undefined;
  Farm2Request.submit(url, RequestTypeEnum.post, loadingFlag, { id: submitId, cacheAble: cacheAble })
    .then((response: DataResponse) => {
      const cknow = (response.data as Know);
      Object.assign(know, cknow);
      const html = Farm2Request.initBasePathToHtml(cknow.text!);
      loadKnowPop(know);//加载权限
      know.text = html;
      if (props.setHtmlHandle) {
        props.setHtmlHandle(html);
        nextTick(() => {
          if (viewNoteRef.value) {
            viewNoteRef.value.setHtml(html);
          }
        })
      }
      if (props.setKnowHandle) {
        props.setKnowHandle(cknow);
      }
      know.pubtime = farmViewUtils.formatDateTime(know.pubtime!)
      hasFullFileRef.value = false;
      //是否有全屏预览文件
      if (cknow.fullFileId) {
        //加载全屏预览文件
        loadFileView(cknow);
      }
      //强制刷新knowToolBar组件
      knowToolsBarKey.value++;
      nextTick(() => {
        //加载图片
        farmViewUtils.bindImgClickEvents(images, imgViewerRef, contentDivRef);
        //加载附件预览组件
        farmViewUtils.bindFileClickEvents(fileViewRef, contentDivRef);
        //附件懒加载
        imgsLazyEvents();
        //卡片链接
        farmViewUtils.bindCardLinkClickEvents(contentDivRef, doLink);
        //链接点击事件
        farmViewUtils.bindALinkClickEvents(contentDivRef, doLink);
        //数学公式
        farmViewUtils.bindMath(contentDivRef);
        //代码高亮
        farmViewUtils.bindCodeHighlight(contentDivRef);
        //生成目录
        initTitles();
      });
      // 设置浏览器tab页标题为知识名称
      if (cknow.title && props.showDocumentTitle) {
        document.title = cknow.title;
      }
      nextTick(() => {
        if (handle) {
          handle();
        }
      });
    }).catch((msg: string) => {
      notice.byError(msg);//报错
      showErrorTipRef.value = msg;
    });

}
/**
 * 生成知识目录
 */
const initTitles = () => {
  {
    const uuid = thisWinUuidRef.value;
    const selector = `.${uuid}.farm-content h1, .${uuid}.farm-content h2, .${uuid}.farm-content h3`;
    const titleDoms = document.querySelectorAll<HTMLElement>(selector);
    const titles: Array<HtmlTitle> = farmHtmlUtils.getTitlesByDom(titleDoms, (index: number) => {
      setTitleStyle(index);
    });
    htmlTitles.length = 0;
    Object.assign(htmlTitles, titles);
  }
}

const setTitleStyle = (index: number) => {
  if (currentTitleIndex.value >= 0) {
    index = currentTitleIndex.value;
    setTimeout(() => {
      currentTitleIndex.value = -1;
    }, 200);
  }
  const titleMk = document.querySelectorAll<HTMLElement>('.' + thisWinUuidRef.value + '.farm-know-title-box .no_' + index);
  const titleALL = document.querySelectorAll<HTMLElement>('.' + thisWinUuidRef.value + '.farm-know-title-box .link');
  titleALL.forEach(el => {
    el.style.fontWeight = '';   // 取消加粗
    el.style.color = '';
  });
  titleMk.forEach(el => {
    el.style.color = '#f3616d';
  });
}


const loadFileView = (cknow: Know) => {
  farmPermissionUtils.loadKnowPops(cknow.id!, KnowPopKeyEnum.fileView, (isHave: boolean) => {
    //分享场景：按"分享人已有 FILE_VIEW"判断（sharePops 来自后端 /api/wknow/share，按分享人身份计算）；
    //非分享场景：按当前访问者自己的 pop 判断。
    //这样 file_view_full 挂载前就先做过一层"分享人有没有让渡预览权"的把关，避免让访客进入连预览都不该看的分支。
    const canView = props.shareKey
      ? (cknow.sharePops?.includes(KnowPopKeyEnum.fileView) ?? false)
      : isHave;
    if (canView) {
      hasFullFileRef.value = true;
      nextTick(() => {
        fileFullViewRef.value.loadView(cknow.fullFileId, cknow.id);
      });
    } else {
      hasFullFileRef.value = false;
    }
  })

}

const loadKnowPop = (cknow: Know) => {
  farmPermissionUtils.loadKnowPops(cknow.id!, KnowPopKeyEnum.typeManage, (isHave: boolean) => {
    if (isHave) {
      popState.isMng = true;
    } else {
      popState.isMng = false;
    }
  })
}

/**
 * 处理图片懒加载
 */
const imgsLazyEvents = () => {
  //const lazyImages = document.getElementsByClassName('farm-view-content')![0].querySelectorAll('img[data-lazy]');

  const lazyImages: HTMLImageElement[] = Array.from(document.querySelectorAll('.farm-view-content img[data-lazy]'));

  const config = {
    rootMargin: '50px 0px',
    threshold: 0.01
  };
  const observer = new IntersectionObserver((entries, self) => {
    entries.forEach(entry => {
      if (entry.isIntersecting) {
        const img = entry.target as HTMLImageElement;
        img.src = img.getAttribute('data-lazy')!;
        img.onload = () => {
          img.removeAttribute('data-lazy');
        }
        self.unobserve(img);
      }
    });
  }, config);
  lazyImages.forEach(image => {
    if (image.getAttribute('data-src')) {
      observer.observe(image);
    }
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
        farmLinkUtils.open(href)
      }
    }
  }
}

/**
 * 滚动到指定 h1 或 h2 或 h3
 * @param index - 目标标题的序号（从 1 开始）
 */
const scrollIntoVDom = (index: number) => {
  currentTitleIndex.value = index;

  // ✅ 使用 ref 获取当前组件内的 farm-content，避免受外部干扰
  const farmContent = contentDivRef.value as HTMLElement | null;
  if (!farmContent) {
    console.error('未找到当前组件的 contentDivRef（.farm-content）');
    return;
  }

  // 在当前组件的内容区域内查找所有 h1, h2, h3
  const tags = farmContent.querySelectorAll('h1, h2, h3');
  if (index > 0 && index <= tags.length) {
    const targetHeading = tags[index - 1] as HTMLElement;

    // 获取滚动容器（可能是 .knowScrollWin 或 window）
    const scrollContainer = getScrollDom();

    let targetTop: number;

    if (scrollContainer === window) {
      // 页面级滚动：使用 getBoundingClientRect 计算视口位置
      const rect = targetHeading.getBoundingClientRect();
      targetTop = window.scrollY + rect.top - 70; // 70px 顶部偏移（适配 header 等）
    } else {
      // 容器内滚动：使用 offsetTop（需确保 scrollContainer 是目标 heading 的祖先）
      // 注意：offsetTop 是相对于 offsetParent 的，所以更安全的方式是累加 offsetTop
      let top = 0;
      let el: HTMLElement | null = targetHeading;
      while (el && el !== scrollContainer) {
        top += el.offsetTop;
        el = el.offsetParent as HTMLElement | null;
      }
      targetTop = top - 70;
    }

    // 执行平滑滚动
    scrollContainer.scrollTo({
      top: Math.max(0, targetTop), // 防止负值
      behavior: 'smooth'
    });

    // 高亮目录项（可选）
    setTitleStyle(index);
  } else {
    console.warn('无效的标题序号:', index, '，共', tags.length, '个标题');
  }
};

/**
 * 获取实际的滚动容器
 * 从当前知识正文向上查找最近的 .knowScrollWin 滚动容器，
 * 避免页面上存在多个 .knowScrollWin（如标签知识页同时存在主区域与侧栏抽屉）时
 * 误取文档中第一个元素而滚动了错误的容器。
 */
const getScrollDom = (): HTMLElement | Window => {
  const farmContent = contentDivRef.value as HTMLElement | null;
  if (farmContent) {
    const scrollContainer = farmContent.closest('.knowScrollWin') as HTMLElement | null;
    if (scrollContainer) {
      return scrollContainer;
    }
  }
  return window;
};



/**
 * 获得知识内容
 */
const getHtml = () => {
  return know.text;
}

/**
 * 获得知识元信息（用于导出 Markdown 时拼接标题、作者等头部）
 */
const getExportMeta = () => {
  return {
    title: know.title,
    author: know.author,
    etime: know.etime ? farmViewUtils.formatDateTime(know.etime) : '',
    sno: know.sno ? farmViewUtils.formatSNO(know.sno) : '',
    docdescribe: know.docdescribe,
    tags: (know.tags || []).map((t) => t.name).filter((n): n is string => !!n),
    types: (know.types || [])
      .map((t) => (t.allPath || []).map((p) => p.name).filter((n): n is string => !!n).join(' / '))
      .filter((s) => !!s),
  };
}


onMounted(() => {
  loadKnow(props.knowid as string);
});
// 暴露方法给父组件
defineExpose({
  loadKnow, getHtml
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
.skc-validity-true {
  color: var(--bs-green);
}

.skc-validity-false {
  /*--bs-red 项目中未定义，改用 element-plus 危险色，与"已过期"标签统一*/
  color: var(--el-color-danger);
  font-weight: 600;
}

.know-conten-box {
  display: flex;
  justify-content: center;
  min-height: calc(100vh - 140px);

}

.know_title {
  font-size: 32px;
  color: #555555;
  font-weight: 700;
  padding: 20px;
  margin-top: 20px;
  word-break: break-all;
}

.know_title.delete {
  color: #f3616d;
  text-decoration: line-through;
}

/* 样式可以根据需要添加 */
.farm-know-sys-title {
  font-size: 16px;
  font-weight: 700;
  color: #999999;
  padding-left: 16px;
  border-bottom: 1px dashed #cccccc;
  padding-bottom: 10px;
  display: none;
}
</style>
