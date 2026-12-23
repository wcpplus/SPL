import { ref } from "vue";

/**
 * 知识变更通知（轻量全局事件）：
 * 创建/更新/删除知识成功后调用 notifyKnowChanged() 递增标志；
 * 列表类页面（如知识库抽屉 type_knows_min）watch 该标志自动刷新，
 * 避免多层弹窗逐层传递"刷新回调"。
 */
const knowChangeFlag = ref(0);

/** 知识发生变更（创建/更新/删除成功）后调用，通知所有订阅方刷新 */
export const notifyKnowChanged = () => {
  knowChangeFlag.value++;
};

/** 供 watch 订阅：watch(useKnowChangeFlag(), () => { ...刷新... }) */
export const useKnowChangeFlag = () => knowChangeFlag;
