// store/useAiDrawerStore.ts
import { defineStore } from 'pinia';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
/**
 * AI 抽屉（AI Assistant Drawer）状态管理 Store
 *
 * 该 Store 用于全局控制右侧 AI 助手抽屉的显示/隐藏状态，
 * 并支持在打开时传递初始消息内容（如用户选中的文本、指令等）。
 * 通过响应式状态驱动 UI，避免父子组件间直接操作 ref，
 * 实现松耦合通信。
 *
 * 目的：避免同时打开多个AI抽屉
 */
export interface AiDrawerOptions {
  /** 初始消息 */
  msg?: string;
  /** 是否宽屏展示（默认 false，400px；true 则 700px） */
  wide?: boolean;
  /** AI 应用 command key */
  command?: string;
  /** 已打开时再次调用 open 是否关闭侧栏（默认 true） */
  toggleClose?: boolean;
  /** 提问背景 HTML 内容 */
  html?: string;
  /** 提问背景知识 ID（传入后由后台组装知识正文+附件文本，html 与 knowId 二选一，knowId 优先） */
  knowId?: string;
}

export const useAiDrawerStore = defineStore('ai-drawer', {
  state: () => ({
    isOpen: false,
    openMessage: '',
    wide: false,
    command: 'APP_QA_DEFAULT' as string,
    /** 已打开时再次调用 open 是否关闭侧栏 */
    toggleClose: true,
    /** 自增计数器，每次 open() 都变化，确保 watch 总能触发 */
    triggerId: 0,
    /** 各 appKey 的可用状态，key 为 appKey，value 为 { loading: boolean, able: boolean } */
    appKeyState: {} as Record<string, { loading: boolean; able: boolean }>,
    /** 提问背景 HTML 内容 */
    contextHtml: '' as string,
    /** 提问背景知识 ID（空串表示无，优先于 contextHtml 生效） */
    contextKnowId: '' as string,
  }),
  actions: {
    open(msgOrOptions: string | AiDrawerOptions = '') {
      this.isOpen = true;
      this.triggerId++;
      if (typeof msgOrOptions === 'string') {
        this.openMessage = msgOrOptions;
        this.toggleClose = true;
        this.contextHtml = '';
        this.contextKnowId = '';
      } else {
        this.openMessage = msgOrOptions.msg ?? '';
        this.wide = msgOrOptions.wide ?? false;
        this.toggleClose = msgOrOptions.toggleClose ?? true;
        this.contextHtml = msgOrOptions.html ?? '';
        this.contextKnowId = msgOrOptions.knowId ?? '';
        if (msgOrOptions.command) {
          this.command = msgOrOptions.command;
        }
      }
    },
    close() {
      this.isOpen = false;
      this.openMessage = '';
      this.contextKnowId = '';
    },
    /**
     * 加载指定 appKey 的智能应用是否可用，结果写入 appKeyState
     * @param appKey AI 应用 key，如 'APP_QA_DEFAULT'
     */
    loadAppKeyAble(appKey: string) {
      // 避免重复加载
      if (this.appKeyState[appKey]?.loading) return;
      this.appKeyState[appKey] = { loading: true, able: false };
      // 检查特定 appKey 是否可用
      const checkAppState = () => {
        Farm2Request.submit('api/current/aiAppState', RequestTypeEnum.post, null, { key: appKey })
          .then((response: DataResponse) => {
            this.appKeyState[appKey] = { loading: false, able: response.data as unknown as boolean };
          })
          .catch(() => {
            this.appKeyState[appKey] = { loading: false, able: false };
          });
      };
      // 先检查全局 AI 开关
      Farm2Request.submit('api/current/config', RequestTypeEnum.post, null, { keys: ['farm2.compute.ai.able'] })
        .then((response: DataResponse) => {
          const data = response.data as Record<string, unknown>;
          const value = data['farm2.compute.ai.able'];
          const able = value === true || value === 1 || value === 'true' || value === '1';
          if (able) {
            checkAppState();
          } else {
            this.appKeyState[appKey] = { loading: false, able: false };
          }
        })
        .catch(() => {
          this.appKeyState[appKey] = { loading: false, able: false };
        });
    },
  },
});
