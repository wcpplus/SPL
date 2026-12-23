<template>
  <!-- 移动端：半透明社交悬浮按钮，点击后展开工具栏 -->
  <Transition name="fab-fade">
    <div v-if="isMobile && !mobilePanelOpen" class="mobile-social-fab" @click="mobilePanelOpen = true">
      <el-icon>
        <ChatDotSquare />
      </el-icon>
    </div>
  </Transition>

  <!-- 右侧悬浮社交面板 -->
  <Transition :name="isMobile ? 'mobile-panel' : 'no-transition'">
  <div class="social-panel" v-show="!isMobile || mobilePanelOpen">

    <!-- 分享 -->
    <el-popover trigger="click" width="120" placement="left-start" v-if="buttonState.share">
      <share_menu :app-id="props.knowid" :app-model="'KNOW'" :get-html-func="props.getHtmlFunc"
        :get-meta-func="props.getMetaFunc"></share_menu>
      <template #reference>
        <div class="panel-item">
          <div class="panel-icon">
            <el-icon>
              <Share />
            </el-icon>
          </div>
          <span class="panel-label">分享</span>
          <span class="panel-num" v-if="socialInfo.sharenum">{{ socialInfo.sharenum }}</span>
        </div>
      </template>
    </el-popover>

    <!-- 版本 -->
    <div class="panel-item" @click="versionSideRef.openWin(true)" v-if="!isMobile">
      <div class="panel-icon">
        <el-icon>
          <Collection />
        </el-icon>
      </div>
      <span class="panel-label">版本</span>
      <span class="panel-num" v-if="socialInfo.versionnum">{{ socialInfo.versionnum }}</span>
    </div>

    <!-- 收藏 -->
    <div class="panel-item" :class="{ 'is-joined': socialInfo.userjoin }" @click="onJoin">
      <div class="panel-icon">
        <img v-if="socialInfo.userjoin" src="/icon/collect0_b.png" style="width:18px;height:18px;">
        <img v-else src="/icon/collect1_b.png" style="width:18px;height:18px;">
      </div>
      <span class="panel-label">收藏</span>
      <span class="panel-num" v-if="socialInfo.joinnum">{{ socialInfo.joinnum }}</span>
    </div>

    <!-- 评价打分 -->
    <el-popover trigger="click" width="300" placement="left-start">
      <evalu_box v-if="loadedSocialInfoRef" :app-id="props.knowid" :load-evalu-nums="(num: number, sum: number) => {
        socialInfo.evalusum = sum;
        socialInfo.evalunum = num;
      }" :evalu-num="socialInfo.evalunum!" :evalu-sum="socialInfo.evalusum!" :app-model="'KNOW'"
        :update-point-handle="loadSocialInfo"></evalu_box>
      <template #reference>
        <div class="panel-item">
          <div class="panel-icon">
            <el-icon>
              <StarFilled />
            </el-icon>
          </div>
          <span class="panel-label">评分</span>
          <span class="panel-num score" v-if="socialInfo.evalunum && socialInfo.evalunum > 0">
            {{ Math.floor(socialInfo.evalusum! / socialInfo.evalunum!) }}
          </span>
        </div>
      </template>
    </el-popover>

    <!-- 评论 -->
    <div class="panel-item" @click="commentSideRef.openWin(true)">
      <div class="panel-icon">
        <el-icon>
          <ChatDotSquare />
        </el-icon>
      </div>
      <span class="panel-label">评论</span>
      <span class="panel-num" v-if="socialInfo.commentnum">{{ socialInfo.commentnum }}</span>
    </div>

    <!-- 检索 -->
    <div class="panel-item " @click="searchBarRef.openWin(true)" v-if="!isMobile">
      <div class="panel-icon">
        <el-icon>
          <Search />
        </el-icon>
      </div>
      <span class="panel-label">检索</span>
    </div>

    <!-- AI助手 -->
    <div class="panel-item" v-if="aiDrawerStore.appKeyState['APP_QA_KNOW']?.able&&!isMobile" @click="openAiDrawer">
      <div class="panel-icon">
        <img src="/icon/AI.png" style="width:18px;height:18px;">
      </div>
      <span class="panel-label">AI助手</span>
    </div>

    <!-- 分隔线 -->
    <div class="panel-divider"  v-if="!isMobile"></div>

    <!-- 返回顶部 -->
    <div class="panel-item top-item" @click="backTop"  v-if="!isMobile">
      <div class="panel-icon">
        <el-icon>
          <ArrowUpBold />
        </el-icon>
      </div>
    </div>

    <!-- 移动端关闭工具栏 -->
    <template v-if="isMobile">
      <div class="panel-divider"></div>
      <div class="panel-item close-item" @click="mobilePanelOpen = false">
        <div class="panel-icon">
          <el-icon>
            <Close />
          </el-icon>
        </div>
        <span class="panel-label">关闭</span>
      </div>
    </template>

  </div>
  </Transition>
  <Know_versions_side :knowPop="buttonState" :knowid="props.knowid" ref="versionSideRef"></Know_versions_side>
  <comment_side :app-id="props.knowid" app-model="KNOW" ref="commentSideRef"></comment_side>
  <Search_right_bar :know-id="props.knowid" :show-open-button="false" ref="searchBarRef"></search_right_bar>
</template>
<script setup lang="ts">
import share_menu from '../../social/share/share_menu.vue';
import evalu_box from '../../social/evalu/evalu_box.vue';
import comment_side from '../../social/comment/comment_side.vue';
import { onMounted, reactive, ref } from 'vue';
import { computed } from 'vue';
import { useDeviceStore } from '@/store/useDeviceStore';
import { useAiDrawerStore } from '@/store/useAiDrawerStore';
import notice from '@/components/msg/FarmNotice';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { KnowPop } from '@/types/knows/KnowPop';
import Know_versions_side from './know_versions_side.vue';
import type { SocialInfo } from '@/types/knows/SocialInfo';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import farmPermissionUtils from '@/hook/farmPermissionUtils';
import { KnowPopKeyEnum } from '@/types/knows/KnowPopKeyEnum';
import { Share, Collection, StarFilled, ChatDotSquare, ArrowUpBold, Close } from '@element-plus/icons-vue';
import Search_right_bar from '../../search/search_box/search_right_bar.vue';
const useUserInfo = useUserInfoStore();
const searchBarRef = ref();
const loadedSocialInfoRef = ref(false);
const buttonState: KnowPop = reactive({
  edit: false,
  share: false
});
const commentSideRef = ref();
const versionSideRef = ref();
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
// 移动端工具栏默认收起，点击悬浮按钮后展开
const mobilePanelOpen = ref(false);
const socialInfo: SocialInfo = reactive({
  commentnum: 0,
  evalunum: 1,
  evalusum: 0,
  visitnum: 0,
  joinnum: 0,
  booknum: 0,
  sharenum: 0,
  favornum: 0,
  versionnum: 0,
  userjoin: false,
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const props = defineProps({
  knowid: {
    type: String,
    required: true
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
/**
 * 返回页面顶部
 */
const backTop = () => {
  const scrollContainer = document.querySelector('.knowScrollWin') as HTMLElement | null;
  if (scrollContainer) {
    scrollContainer.scrollTo({
      top: 0,
      behavior: 'smooth'
    });
    return;
  }
  window.scrollTo({
    top: 0,
    behavior: 'smooth'
  });
}
const aiDrawerStore = useAiDrawerStore();
const openAiDrawer = () => {
  //只传知识id，知识正文+附件文本由后台校验权限后组装（避免附件解析文本缺失问题）
  aiDrawerStore.open({ msg: '', command: 'APP_QA_KNOW', knowId: props.knowid });
};
const loadSocialInfo = () => {
  farm2Request.submit('api/social/info', RequestTypeEnum.post, null, { appId: props.knowid, appModel: 'KNOW' }).then((response: DataResponse) => {
    Object.assign(socialInfo, response.data);
    loadedSocialInfoRef.value = true;
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}
const onJoin = () => {
  if (!useUserInfo.isLogin) {
    notice.byInfo('请登录后收藏');
    return;
  }


  farm2Request.submit('api/social/join', RequestTypeEnum.post, null, { appId: props.knowid, appModel: 'KNOW' }).then((response: DataResponse) => {
    socialInfo.userjoin = response.data as boolean;
    if (socialInfo.userjoin) {
      notice.bySuccess("已收藏");
      socialInfo.joinnum++;
    } else {
      notice.byInfo("取消收藏");
      socialInfo.joinnum--;
    }
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}
const loadUserPops = () => {
  farmPermissionUtils.loadKnowPops(props.knowid, KnowPopKeyEnum.edit, (isHave: boolean) => {
    buttonState.edit = isHave;
  });
  farmPermissionUtils.loadKnowPops(props.knowid, KnowPopKeyEnum.knowShare, (isHave: boolean) => {
    buttonState.share = isHave;
  });
}
onMounted(() => {
  loadUserPops();
  loadSocialInfo();
  aiDrawerStore.loadAppKeyAble('APP_QA_KNOW');
})
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* ===== 移动端半透明社交悬浮按钮 ===== */
.mobile-social-fab {
  position: fixed;
  right: 12px;
  top: 85%;
  transform: translateY(-50%);
  z-index: 200;
  width: 42px;
  height: 42px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 20px;
  background: rgba(67, 121, 198, 0.3);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
  border: 1px solid rgba(255, 255, 255, 0.35);
  box-shadow: 0 4px 16px rgba(67, 121, 198, 0.2);
  cursor: pointer;
  user-select: none;
  transition: background 0.2s;
}

.mobile-social-fab:active {
  transform: translateY(-50%) scale(0.94);
  background: rgba(67, 121, 198, 0.75);
}

/* 悬浮按钮淡入淡出 */
.fab-fade-enter-active,
.fab-fade-leave-active {
  transition: opacity 0.2s ease;
}

.fab-fade-enter-from,
.fab-fade-leave-to {
  opacity: 0;
}

/* 移动端工具栏滑入滑出（基础位移含 translateY(-50%)，与面板定位保持一致） */
.mobile-panel-enter-active,
.mobile-panel-leave-active {
  transition: opacity 0.25s ease, transform 0.25s ease;
}

.mobile-panel-enter-from,
.mobile-panel-leave-to {
  opacity: 0;
  transform: translateY(-50%) translateX(24px);
}

/* 移动端关闭按钮 */
.close-item .panel-icon {
  color: #97a0b3;
}

.close-item:hover .panel-icon,
.close-item:hover .panel-label {
  color: var(--el-color-danger);
}

/* ===== 悬浮面板外包 ===== */
.social-panel {
  position: fixed;
  right: 16px;
  top: 50%;
  transform: translateY(-50%);
  z-index: 200;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(12px);
  border-radius: 8px;
  padding: 10px 6px;
  box-shadow: 0 8px 32px rgba(0, 0, 0, 0.04), 0 2px 8px rgba(0, 0, 0, 0.08);
  border: 1px solid rgba(67, 121, 198, 0.1);
  /* Firefox切换Tab白屏修复：backdrop-filter创建合成层，提前声明防止Firefox丢弃缓存 */
  will-change: backdrop-filter;
  -webkit-backface-visibility: hidden;
  backface-visibility: hidden;
}



/* ===== 每一项 ===== */
.panel-item {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  width: 42px;
  padding: 8px 4px 6px;
  border-radius: 14px;
  cursor: pointer;
  user-select: none;
}

.panel-item:hover {
  background: rgba(67, 121, 198, 0.08);
  transform: scale(1.05);
}

.panel-item:active {
  transform: scale(0.97);
}

/* 收藏激活状态 */
.panel-item.is-joined .panel-icon {
  color: #e6a23c;
}

/* 评论项悬停颜色 */
.panel-item.comment-item:hover {
  background: rgba(239, 109, 89, 0.08);
}

.panel-item.comment-item .panel-icon {
  color: var(--el-color-danger);
}

.panel-item.comment-item:hover .panel-icon {
  background: rgba(239, 109, 89, 0.12);
}

/* 图标圆圈 */
.panel-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  color: var(--el-skc-theme-h-color);
  font-size: 17px;
  transition: background 0.2s, color 0.2s;
}

.panel-item:hover .panel-icon {
  color: var(--el-skc-theme-h-color);
}

/* 奖励图标渐变背景 */
.award-icon {
  background: linear-gradient(135deg, rgba(230, 162, 60, 0.12), rgba(230, 162, 60, 0.08));
  color: #e6a23c;
}

.panel-item:hover .award-icon {
  background: linear-gradient(135deg, rgba(230, 162, 60, 0.2), rgba(230, 162, 60, 0.14));
}

/* 返回顶部颜色 */
.top-item .panel-icon {
  background: linear-gradient(135deg, var(--el-color-primary), var(--el-skc-theme-h-color));
  color: #fff;
}

.top-item:hover .panel-icon {
  background: linear-gradient(135deg, var(--el-skc-theme-h-color), var(--el-color-primary));
  color: #fff;
}

/* 文字标签 */
.panel-label {
  font-size: 11px;
  color: #7a8399;
  line-height: 1;
  transition: color 0.2s;
}

.panel-item:hover .panel-label {
  color: var(--el-skc-theme-h-color);
}

.comment-item:hover .panel-label {
  color: var(--el-color-danger);
}

/* 数字徽章 */
.panel-num {
  position: absolute;
  top: 4px;
  right: 4px;
  min-width: 16px;
  height: 16px;
  padding: 2px;
  border-radius: 8px;
  color: var(--el-skc-theme-h-color);
  font-size: 10px;
  font-weight: 600;
  line-height: 16px;
  text-align: center;
}


/* 分隔线 */
.panel-divider {
  width: 28px;
  height: 1px;
  background: linear-gradient(to right, transparent, var(--el-color-primary), transparent);
  margin: 2px 0;
}
</style>
