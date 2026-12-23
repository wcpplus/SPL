/**name必须等于component 必须等于组件名（注意大小写）*/
const perf_rout = [
  {
    path: "perftarget",
    name: "perftarget_page",
    component: () =>
      import("@/views/back_console/perf/perftarget/perftarget_page.vue"),
    meta: { title: "目标管理" },
  },
  {
    path: "perfindicator",
    name: "perfindicator_page",
    component: () =>
      import("@/views/back_console/perf/perfindicator/perfindicator_page.vue"),
    meta: { title: "指标管理" },
  },
  {
    path: "perfproject",
    name: "perfproject_page",
    component: () =>
      import("@/views/back_console/perf/perfproject/perfproject_page.vue"),
    meta: { title: "考核项目" },
  },
  {
    //菜单 027 MENUKEY=/system/perfdataregister，与路由拼路径同构（F6 数据注册）
    path: "perfdataregister",
    name: "perfdataregister_page",
    component: () =>
      import("@/views/back_console/perf/perfdataregister/perfdataregister_page.vue"),
    meta: { title: "数据注册" },
  },
  {
    path: "perfcycle",
    name: "perfcycle_page",
    component: () =>
      import("@/views/back_console/perf/perfcycle/perfcycle_page.vue"),
    meta: { title: "考核周期" },
  },
  {
    //菜单 134 MENUKEY=/system/perfrrun，结果规则命中与派发记录
    path: "perfrrun",
    name: "perfrrun_page",
    component: () =>
      import("@/views/back_console/perf/perfrrun/perfrrun_page.vue"),
    meta: { title: "结果执行" },
  },
  {
    //菜单 029 MENUKEY=/system/perfetask，与路由拼路径同构
    path: "perfetask",
    name: "perfetask_page",
    component: () =>
      import("@/views/back_console/perf/perfetask/perfetask_page.vue"),
    meta: { title: "我的评价" },
  },
  {
    //菜单 095 MENUKEY=/system/perfconfirm，与路由拼路径同构（F1b 目标确认；F4 起菜单显示名改"我的绩效"）
    path: "perfconfirm",
    name: "perfconfirm_page",
    component: () =>
      import("@/views/back_console/perf/perfconfirm/perfconfirm_page.vue"),
    meta: { title: "我的绩效" },
  },
  {
    //菜单 136 MENUKEY=/system/perfinterview，管理端跨周期点评面谈列表
    path: "perfinterview",
    name: "perfinterview_page",
    component: () =>
      import("@/views/back_console/perf/perfinterview/perfinterview_page.vue"),
    meta: { title: "点评面谈" },
  },
  {
    //菜单 127 MENUKEY=/system/perfpublic；跨周期公示查询独立于我的绩效
    path: "perfpublic",
    name: "perfpublic_page",
    component: () =>
      import("@/views/back_console/perf/perfpublic/perfpublic_page.vue"),
    meta: { title: "绩效公示" },
  },
  {
    //菜单 129 MENUKEY=/system/perfappealreceipt（R3b 申诉受理总台，与路由拼路径同构）
    path: "perfappealreceipt",
    name: "perfappealreceipt_page",
    component: () =>
      import("@/views/back_console/perf/perfappeal/perfappealreceipt_page.vue"),
    meta: { title: "申诉受理" },
  },
  {
    //菜单 131 MENUKEY=/system/perfappealtask（R3c 申诉处理任务菜单，与路由拼路径同构）
    path: "perfappealtask",
    name: "perfappealtask_page",
    component: () =>
      import("@/views/back_console/perf/perfappeal/perfappealtask_page.vue"),
    meta: { title: "申诉处理" },
  },
  //方案设计器为列表页 95% 无头大抽屉（P2-F2，蓝本 flowdesign_win），不占路由/页签
  {
    //菜单 140 MENUKEY=/system/perftreview，人才盘点（P6-1）
    path: "perftreview",
    name: "perftreview_page",
    component: () =>
      import("@/views/back_console/perf/perftreview/perftreview_page.vue"),
    meta: { title: "人才盘点" },
  },
];
export default perf_rout;
