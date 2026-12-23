/**name必须等于component 必须等于组件名（注意大小写）*/
const know_rout = [
  {
    path: "skcknow",
    name: "skcknow_page",
    component: () => import("@/views/back_console/skc_know/skcknow/skcknow_page.vue"),
    meta: { title: "知识管理" },
  },
  {
    path: "skctag",
    name: "skctag_page",
    component: () => import("@/views/back_console/skc_know/skctag/skctag_page.vue"),
    meta: { title: "知识标签" },
  },
  {
    path: "lucene",
    name: "lucene_page",
    component: () => import("@/views/back_console/lucene/lucene_page.vue"),
    meta: { title: "索引管理" },
  },
   {
    path: "skctype",
    name: "skctype_page",
    component: () => import("@/views/back_console/skc_know/skctype/skctype_page.vue"),
    meta: { title: "知识分类" },
  },
  {
    path: "skcpermission",
    name: "skcpermission_page",
    component: () => import("@/views/back_console/skc_know/skcpermission/skcpermission_page.vue"),
    meta: { title: "权限明细" },
  },
];
export default know_rout;
