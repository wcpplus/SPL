import portalService from '@/views/web_page/portal/service/portalService';
import portalPerfService from '@/views/web_page/portal/service/portalPerfService';
import type {
  HrPortalSummary,
  MePortalSummary,
  PerfSummary,
  PortalViewMode,
} from '@/views/web_page/portal/types/portal';
import { defineStore } from 'pinia';

/**
 * 门户视图模式与三个聚合 summary 的缓存。
 * viewMode 被 PC /info 与后台嵌入态共用；普通员工锁 employee。
 * 第三刀起三视图：hr（PORTAL_HR）/ perf（PORTAL_PERF）/ employee（登录即可）。
 */
export const usePortalStore = defineStore('portalStore', {
  state: () => ({
    viewMode: 'employee' as PortalViewMode,
    /** 当前用户是否拥有 PORTAL_HR 应用组菜单（由页面用 containAppMenu 计算后注入） */
    canHr: false,
    /** 当前用户是否拥有 PORTAL_PERF 应用组菜单（P6-4 第三刀） */
    canPerf: false,
    /** 用户是否显式切换过视图：已切换则 configure 不再重置其选择（P3 审查：frame_home 重挂载会重放 configure 弹回默认视图） */
    viewModeTouched: false,
    hrSummary: null as HrPortalSummary | null,
    meSummary: null as MePortalSummary | null,
    perfSummary: null as PerfSummary | null,
    hrLoading: false,
    meLoading: false,
    perfLoading: false,
  }),
  actions: {
    /**
     * 注入视图权限：两个管理视图都没有时强制 employee；
     * 有权限且用户未手动切换过时给默认档——HR 优先（沿用既有行为），无 HR 有 PERF 时进绩效视图。
     */
    configure(canHr: boolean, canPerf = false) {
      this.canHr = canHr;
      this.canPerf = canPerf;
      if (!canHr && !canPerf) {
        this.viewMode = 'employee';
        return;
      }
      if (this.viewModeTouched) return;
      this.viewMode = canHr ? 'hr' : 'perf';
    },
    setViewMode(mode: PortalViewMode) {
      if (mode === 'hr' && !this.canHr) return; // 无权不允许切 HR
      if (mode === 'perf' && !this.canPerf) return; // 无权不允许切绩效视图
      if (mode === this.viewMode) return; // 重复点当前视图不算切换，不重拉
      this.viewModeTouched = true;
      this.viewMode = mode;
      //切视图即强制重拉目标视图汇总：视图组件销毁重建后子卡片会自行拉数，
      //但 store 汇总带缓存，不强制就会读到旧数据（loadX 内部有 loading 防重入）
      if (mode === 'hr') {
        this.loadHr(true);
      } else if (mode === 'perf') {
        this.loadPerf(true);
      } else {
        this.loadMe(true);
      }
    },
    async loadHr(force = false) {
      if ((this.hrSummary && !force) || this.hrLoading) return;
      this.hrLoading = true;
      try {
        this.hrSummary = await portalService.hrSummary();
      } finally {
        this.hrLoading = false;
      }
    },
    async loadMe(force = false) {
      if ((this.meSummary && !force) || this.meLoading) return;
      this.meLoading = true;
      try {
        this.meSummary = await portalService.meSummary();
      } finally {
        this.meLoading = false;
      }
    },
    async loadPerf(force = false) {
      if ((this.perfSummary && !force) || this.perfLoading) return;
      this.perfLoading = true;
      try {
        this.perfSummary = await portalPerfService.perfSummary();
      } finally {
        this.perfLoading = false;
      }
    },
  },
});
