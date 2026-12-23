/**name必须等于component 必须等于组件名（注意大小写）*/
const system_rout = [
  {
    path: "home",
    name: "frame_home",
    component: () => import("@/views/frame/frame_home.vue"),
    meta: { title: "首页" },
  },
  {
    path: "localuser",
    name: "localuser_page",
    component: () => import("@/views/system/localuser/localuser_page.vue"),
    meta: { title: "账户管理" },
  },
  {
    path: "userstats",
    name: "localuser_stats",
    component: () => import("@/views/system/localuser/localuser_stats.vue"),
    meta: { title: "用户排名" },
  },
  {
    path: "localorg",
    name: "localorg_page",
    component: () => import("@/views/system/localorg/localorg_page.vue"),
    meta: { title: "组织机构" },
  },
  {
    path: "actions",
    name: "actions_page",
    component: () => import("@/views/system/actions/actions_page.vue"),
    meta: { title: "菜单权限" },
  },
  {
    path: "role",
    name: "role_page",
    component: () => import("@/views/system/role/role_page.vue"),
    meta: { title: "角色管理" },
  },
  {
    path: "dicentity",
    name: "dicentity_page",
    component: () => import("@/views/system/dicentity/dicentity_page.vue"),
    meta: { title: "数据字典" },
  },
  {
    path: "parameter",
    name: "parameter_page",
    component: () => import("@/views/system/parameter/parameter_page.vue"),
    meta: { title: "系统参数" },
  },
  {
    path: "eventlog",
    name: "eventlog_page",
    component: () => import("@/views/system/eventlog/eventlog_page.vue"),
    meta: { title: "事件日志" },
  },
  {
    path: "resourcefile",
    name: "resourcefile_page",
    component: () =>
      import("@/views/system/resourcefile/resourcefile_page.vue"),
    meta: { title: "附件管理" },
  },
  {
    path: "resourcedoc",
    name: "resourcedoc_page",
    component: () => import("@/views/system/resourcedoc/resourcedoc_page.vue"),
    meta: { title: "文档管理" },
  },
  {
    path: "onlineuser",
    name: "onlineuser_page",
    component: () => import("@/views/system/onlineuser/onlineuser_page.vue"),
    meta: { title: "在线用户" },
  },
  {
    path: "apihelp",
    name: "api_help",
    component: () => import("@/views/system/apihelp/api_help.vue"),
    meta: { title: "接口说明" },
  },
  {
    path: "caches",
    name: "caches_page",
    component: () => import("@/views/system/caches/caches_page.vue"),
    meta: { title: "系统缓存" },
  },
  {
    path: "externaluser",
    name: "externaluser_page",
    component: () => import("@/views/system/externaluser/externaluser_page.vue"),
    meta: { title: "外部用户" },
  },
  {
    path: "formdefine",
    name: "formdefine_page",
    component: () => import("@/views/system/formdefine/formdefine_page.vue"),
    meta: { title: "表单管理" },
  },
  {
    path: "flowdefine",
    name: "flowdefine_page",
    component: () => import("@/views/system/flowdefine/flowdefine_page.vue"),
    meta: { title: "流程管理" },
  },
  {
    path: "localcontacts",
    name: "localcontacts_page",
    component: () => import("@/views/system/localcontacts/localcontacts_page.vue"),
    meta: { title: "联系方式" },
  },
];
export default system_rout;
