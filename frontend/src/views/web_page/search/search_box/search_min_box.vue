<template>
  <div class="header">
  </div>
  <div class="footer">
    <div class="input-container">
      <input v-model="query.word" class="skc-chart-input" placeholder="请输入关键字..." @keyup="handleKeyup" />
      <el-button type="success" plain icon="Search" @click="doQuery()" :loading="isQueryLoadingRef" round>知识检索</el-button>
    </div>
    <div style="margin-top: 8px;color: #999999;"> Tip:发送组合键&nbsp;&nbsp;Ctrl+Enter&nbsp;&nbsp; <el-button type="success"
        link style="float: right;margin-right: 20px;" @click="setWord('')">清除关键字
      </el-button></div>
    <!-- 类型切换 tab：仅在已检索后出现，避免空状态误导 -->
    <el-tabs v-if="queryedRef" v-model="query.model" class="mini-tabs" @tab-change="onTabChange">
      <el-tab-pane label="全部" name="all"></el-tab-pane>
      <el-tab-pane v-if="showColumn.knowtypes" label="知识" name="KNOW_DOC"></el-tab-pane>
      <el-tab-pane v-if="showColumn.knowtypes" label="附件" name="FILE"></el-tab-pane>
    </el-tabs>
  </div>
  <div class="content"
    :style="height ? ('height:' + height + 'px') : ('height: calc(100vh - ' + (queryedRef ? 252 : 210) + 'px)')"
    ref="contentRef">
    <div class="message">
      <!-- 用户已经检索过，且结果为空 -->
      <div v-if="queryedRef && result.totalSize <= 0">
        <Web_null_know tip="未检索到相关知识"></Web_null_know>
        <!-- 有 knowId 时添加返回推荐按钮 -->
        <div v-if="props.knowId" class="back-button">
          <el-button type="primary" plain size="small" @click="backToRecommend">
            <el-icon>
              <ArrowLeft />
            </el-icon>
            返回相关推荐
          </el-button>
        </div>
      </div>
      <!-- 用户还没检索，且有 knowId → 显示相关知识推荐 -->
      <same_knows v-else-if="props.knowId && result.totalSize <= 0" :knowId="props.knowId"></same_knows>
      <!-- 用户还没检索，且没有 knowId → 显示默认推荐（常用知识） -->
      <div v-if="!queryedRef && result.totalSize > 0 && !props.knowId" style="margin: 12px;" class="recommend-section">
        <div class="section-header">
          <div class="header-left">
            <span>推荐知识</span>
            <span class="count">({{ result.totalSize }})</span>
          </div>
        </div>
        <ul class="know-list">
          <li v-for="data in result.data" :key="(data as IndexDoc).id" class="know-item"
            @click="openKnowViewSide((data as IndexDoc).knowId)">
            <span class="know-title" v-html="farmHtmlUtils.sanitizeHtml((data as IndexDoc).title || '')"></span>
          </li>
        </ul>
      </div>
      <!-- 用户还没检索，且没有 knowId → 显示帮助提示 -->
      <div v-if="!queryedRef && result.totalSize <= 0 && !props.knowId">
        <ul style="margin-left: 10px;">
          <li>通过预览按钮可以快速访问知识</li>
          <li>可通过预览界面最上方按钮收藏知识</li>
          <li>查询条件提交快捷键<code>Ctrl+Enter</code></li>
        </ul>
      </div>

      <div class="search-results" v-if="queryedRef && result.totalSize > 0">
        <div v-for="data in result.data" :key="(data as IndexDoc).id" class="result-item">
          <div v-if="(data as IndexDoc).model != 'TAG'">
            <div class="result-title">
              <!--类型前缀图标-->
              <span v-if="((data as IndexDoc).model) == 'FILE'"> <img src="/icon/file.png"> 附件:</span>
              <!--知识/附件标题：走知识预览-->
              <span
                @click="openContentView(data as IndexDoc)"
                v-html="farmHtmlUtils.sanitizeHtml((data as IndexDoc).title || '')"> </span>
              <div style="margin-top: 8px;text-align: right;">
                <!--插入按钮：只对含 knowId 的知识/附件生效-->
                <el-button
                  @click="funcHandle((data as IndexDoc).knowId!, (data as IndexDoc).title!, (data as IndexDoc).imgs)"
                  v-if="props.linkFuncTitle && ((data as IndexDoc).knowId || (data as IndexDoc).fileId)" type="success"
                  icon="Finished" style="margin-left: 20px;" round size="small" plain>{{ props.linkFuncTitle
                  }}</el-button>
              </div>
            </div>
            <div class="result-text" v-if="(data as IndexDoc).text"
              v-html="farmStringUtils.subString(farmHtmlUtils.sanitizeHtml((data as IndexDoc).text || ''), 100) + '...'">
            </div>
            <div class="result-imgs" v-if="(data as IndexDoc).imgs">
              <div v-for="url in farmKnowViewUtils.getImgFileUrls((data as IndexDoc).imgs!, true)" :key="url">
                <img :src="url">
              </div>
            </div>
            <div class="info">
              {{ (data as
                IndexDoc).userName }}
              <span class="time">{{ farmViewUtils.formatDateTimeToNew((data as
                IndexDoc).etime as string) }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
  <know_view_side title="知识预览" ref="sideKnowViewRef"></know_view_side>
</template>
<script setup lang="ts">
import know_view_side from '../../know/components/know_view_side.vue';
import farmViewUtils from '@/hook/farmViewUtils';
import { onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import type { IndexDoc } from '@/types/commons/IndexDoc';
import farmKnowViewUtils from '@/hook/farmKnowViewUtils';
import Web_null_know from '../../components/web_null_know.vue';
import same_knows from '../components/same_knows.vue';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import farmStringUtils from '@/hook/farmStringUtils.ts';
import farmConfig from '@/hook/farmConfig';
const showMenu = reactive({
  creatKnow: false,
})
// 类型 tab 的显隐（跟随系统开关）
const showColumn = reactive({
  knowtypes: true,
});
const userInfo = useUserInfoStore();
const isQueryLoadingRef = ref(false);
const queryedRef = ref(false);
const props = defineProps({
  linkFuncHandle: {// linkFuncHandle和linkFuncTitle同时存在才有意义，linkFuncTitle为功能按钮名称，linkFuncHandle接收两个参数，知识名称和知识id
    type: Function,
    required: false,
  },
  linkFuncTitle: {//
    type: String,
    required: false,
  },
  height: {//
    type: Number,
    required: false,
  },
  creatKnowAble: {//是否允许创建知识
    type: Boolean,
    required: false,
    default: true,
  },
  knowId: {//知识id
    type: String,
    required: false,
  },
});
const query = reactive({
  word: '',
  model: 'all',
  page: 1,
});
const sideKnowViewRef = ref();
const result: DataResult = reactive({ totalSize: 0 } as DataResult);
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const handleKeyup = (event: KeyboardEvent) => {
  // 检测是否按下了 Ctrl+enter
  if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
    event.preventDefault(); // 阻止浏览器默认的行为 [ty-reference](14)
    doQuery(); // 调用发送消息的方法
  }
};
//知识预览
const openKnowViewSide = (knowId: string | undefined) => {
  sideKnowViewRef.value.openWin(true, knowId);
}

/**
 * 根据结果类型打开对应的侧边预览：
 * - KNOW_DOC / FILE / 其它默认 → 知识预览
 */
const openContentView = (data: IndexDoc) => {
  {
    sideKnowViewRef.value.openWin(true, data.knowId);
  }
}

/**
 * 插入超链接到编辑器
 */
const funcHandle = (knowid: string, title: string, imgs?: string) => {
  if (props.linkFuncHandle) {
    let img = '';
    if (imgs) {
      const minimgs = farmKnowViewUtils.getImgFileUrls(imgs, true);
      if (minimgs.length > 0) {
        img = minimgs[0];
      }
    }
    props.linkFuncHandle(title, knowid, img);
  }
}
/**
 * 加载常用知识
 */
const loadCommonKnows = () => {
  farm2Request
    .submit('api/wknow/commonKnows', RequestTypeEnum.post, null)
    .then((response: DataResponse) => {
      Object.assign(result, response.data);
    }).catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}

const doQuery = () => {
  if (query.word) {
    farm2Request.submit('api/search', RequestTypeEnum.post, isQueryLoadingRef, { word: query.word, model: query.model, page: query.page }).then((response: DataResponse) => {
      //console.log(response.data);
      Object.assign(result, response.data);
      queryedRef.value = true;
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
  } else {
    result.totalSize = 0;
  }
}
const setWord = (word: string) => {
  query.word = word;
  doQuery();
}

// 切换类型 tab：仅当已经有关键字时重新检索；无关键字则只切换标签
const onTabChange = () => {
  if (query.word) {
    query.page = 1;
    doQuery();
  }
}

// 返回推荐：清空关键字，重置检索状态，回到推荐展示
const backToRecommend = () => {
  query.word = '';
  query.model = 'all';
  result.totalSize = 0;
  queryedRef.value = false;
  // 清空后模板会自动切回 same_knows 显示，由 same_knows 自己加载推荐
};

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  if (!props.knowId) {
    loadCommonKnows();
  }
  //是否有知识创建菜单
  userInfo.containAppMenu('CREAT_KNOW', (isContain: boolean) => {
    showMenu.creatKnow = isContain;
  });
  // 类型 tab 显隐开关（复用搜索页的配置项）
  farmConfig.loadPara('farm2.config.column.head.show.know', (val) => {
    showColumn.knowtypes = val as boolean;
  });
})
defineExpose({
  setWord,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
.header {
  padding: 10px;
  font-size: 16px;
  display: flex;
  align-items: center;
  color: #666666;
  font-weight: 700;

  .right-align {
    margin-left: auto;
  }
}

.header img {
  height: 28px;
  width: 28px;
  margin-right: 10px;
}

.footer {
  font-size: 12px;
  padding: 20px;
  padding-bottom: 10px;
  padding-top: 0px;
}

/* 抽屉内类型 tab：更紧凑，避免占用列表可视高度 */
.mini-tabs {
  margin-top: 10px;

  :deep(.el-tabs__header) {
    margin: 0;
  }

  :deep(.el-tabs__nav-wrap::after) {
    height: 1px;
  }

  :deep(.el-tabs__item) {
    height: 32px;
    line-height: 32px;
    padding: 0 10px;
    font-size: 13px;
  }
}

.input-container {
  display: flex;
  align-items: center;
  background-color: #ffffff;
  border: 1px solid #dddddd;
  border-radius: 8px 22px 22px 8px;
  padding: 10px;
}

.skc-chart-input {
  border: none !important;
  outline: none !important;
  resize: none;
  color: #555555;
  width: 100%;
}

.skc-chart-input:focus {
  border-color: transparent !important;
}

.content {
  border-radius: 1em;
  background-color: #ffffff;
  margin: 20px;
  margin-bottom: 0px;
  margin-top: 10px;
  overflow: auto;
  font-size: 14px;
  color: #999999;
}

.content ul {
  margin-left: -10px;
  line-height: 3em;
  padding-top: 10px;
  margin-top: 10px;
}

.result-title {
  font-size: 14px;
  font-weight: 500;
  color: var(--el-menu-text-color);

  span {
    cursor: pointer;
  }

  img {
    height: 18px;
    cursor: default;
  }
}

.result-item {
  padding: 8px 12px;
  background-color: #fff;
  border-radius: 4px;
  margin-bottom: 6px;
  margin-top: 0;
  transition: all 0.3s;

  &:last-child {
    margin-bottom: 0;
  }

  &:hover {
    background-color: #fafafa;
  }
}

.search-results {
  padding: 0 4px;
  margin-top: 10px;

  .info {
    color: #999999;
    font-size: 12px;
    margin-top: 4px;
    text-align: right;

    .time {
      color: #999999;
      margin-left: 8px;
      opacity: 0.8;
    }
  }
}

.result-imgs {
  display: flex;
  flex-wrap: wrap;
  /* 允许图片换行 */
  gap: 8px;
  /* 图片之间的间距 */
  max-width: 100%;
  /* 确保容器不会超出父容器 */
  max-height: 100px;
  overflow: hidden;

  img {
    height: 100px;
  }
}

.result-text {
  font-size: 12px;
  color: #999999;
  line-height: 1.7em;
  margin-top: 10px;
}

.back-button {
  text-align: center;
  padding: 16px 0 24px;
}

/* 默认推荐（常用知识）列表样式 */
.recommend-section {
  margin-top: 10px;
}

.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 14px;
  font-weight: 600;
  color: #333;
  padding: 0 4px 8px;
  margin-bottom: 8px;
  border-bottom: 1px solid #f0f0f0;

  .header-left {
    display: flex;
    align-items: center;
    position: relative;
    padding-left: 10px;

    &::before {
      content: "";
      position: absolute;
      left: 0;
      top: 50%;
      transform: translateY(-50%);
      width: 3px;
      height: 14px;
      border-radius: 2px;
      background-color: var(--el-color-primary);
    }

    :deep(.el-icon) {
      margin-right: 5px;
      font-size: 15px;
      color: var(--el-color-primary);
    }

    .count {
      margin-left: 6px;
      font-size: 12px;
      font-weight: normal;
      color: #b0b0b0;
    }
  }
}

.recommend-section .know-list {
  list-style: none;
  padding: 0 6px;
  margin: 0;
  line-height: 1.3;
}

.know-item {
  position: relative;
  padding: 7px 8px 7px 20px;
  line-height: 1.3;
  cursor: pointer;
  transition: color 0.2s ease;

  &::before {
    content: "";
    position: absolute;
    left: 6px;
    top: 50%;
    transform: translateY(-50%);
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background-color: var(--el-color-primary);
    opacity: 0.6;
    transition: opacity 0.2s ease;
  }

  &:hover {
    .know-title {
      color: var(--el-color-primary);
    }

    &::before {
      opacity: 1;
    }
  }
}

.know-title {
  display: block;
  font-size: 14px;
  color: #666;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color 0.2s ease;
}
</style>
<style>
/* 其他通用样式 */
.lucene_index {
  color: var(--el-color-danger);
}
</style>
