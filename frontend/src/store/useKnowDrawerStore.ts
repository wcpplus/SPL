// store/useKnowDrawerStore.ts
import { defineStore } from 'pinia';

/**
 * 知识库抽屉全局状态 Store
 *
 * 知识库抽屉（Type_knows_drawer）挂载在 frame_page 内，原本只能由顶栏按钮
 * 通过本地 ref 唤起。本 store 提供全局唤起能力（如门户知识卡的快捷按钮），
 * frame_page watch triggerId 后调用抽屉的 openWin。
 * 模式与 useAiDrawerStore 的 triggerId 一致：每次 open 都自增，保证重复唤起也能触发。
 */
export const useKnowDrawerStore = defineStore('know-drawer', {
  state: () => ({
    /** 打开时定位的分类 id（空串表示分类树根） */
    typeId: '',
    /** 自增计数器，每次 open() 都变化，确保 watch 总能触发 */
    triggerId: 0,
  }),
  actions: {
    /**
     * 打开知识库抽屉
     * @param typeid 可选，定位到指定一级分类；不传则显示分类树根
     */
    open(typeid = '') {
      this.typeId = typeid;
      this.triggerId++;
    },
  },
});
