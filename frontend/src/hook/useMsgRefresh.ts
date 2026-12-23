import { ref } from "vue";

/**
 * 消息刷新通知（轻量全局事件）：
 * 门户刷新按钮组、消息抽屉关闭（message_list watch 开合）等场景调用 notifyMsgRefresh() 递增标志；
 * 消息流卡片、顶栏未读角标等订阅方 watch 该标志自动重查，
 * 避免从页面深层组件逐层传递刷新回调。
 */
const msgRefreshFlag = ref(0);

/** 请求刷新当前用户消息（列表/未读数） */
export const notifyMsgRefresh = () => {
  msgRefreshFlag.value++;
};

/** 供 watch 订阅：watch(useMsgRefreshFlag(), () => { ...刷新... }) */
export const useMsgRefreshFlag = () => msgRefreshFlag;
