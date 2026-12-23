// store/useSearchDrawerStore.ts
import { defineStore } from 'pinia';

/**
 * 知识全文检索抽屉全局状态 Store
 *
 * 检索抽屉（search_right_bar）挂载在 frame_page 内，原本只能由顶栏按钮
 * 通过本地 ref 唤起。本 store 提供全局唤起能力（如门户 HR 知识卡的检索入口），
 * frame_page / 门户页 watch triggerId 后调用抽屉的 openWin。
 * 模式与 useKnowDrawerStore / useAiDrawerStore 一致：每次 open 自增，保证重复唤起可触发。
 */
export const useSearchDrawerStore = defineStore('search-drawer', {
  state: () => ({
    /** 打开时预填的检索关键词（空串表示不预填） */
    word: '',
    /** 自增计数器，每次 open() 都变化，确保 watch 总能触发 */
    triggerId: 0,
  }),
  actions: {
    /**
     * 打开检索抽屉
     * @param searchWord 可选预填关键词
     */
    open(searchWord = '') {
      this.word = searchWord;
      this.triggerId++;
    },
  },
});
