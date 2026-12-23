/**name必须等于component 必须等于组件名（注意大小写）*/
const aiflow_rout = [
  {
    path: "aiflowchunkinfo",
    name: "aiflowchunkinfo_page",
    component: () =>
      import("@/views/back_console/aiflow/aiflowchunkinfo/aiflowchunkinfo_page.vue"),
    meta: { title: "内容切片管理" },
  },
  {
    path: "aiflowapp",
    name: "aiflowapp_page",
    component: () =>
      import("@/views/back_console/aiflow/aiflowapp/aiflowapp_page.vue"),
    meta: { title: "智能应用管理" },
  },
  {
    path: "aiflowchunkflow",
    name: "aiflowchunkflow_page",
    component: () =>
      import("@/views/back_console/aiflow/aiflowchunkflow/aiflowchunkflow_page.vue"),
    meta: { title: "内容切片策略" },
  },
];
export default aiflow_rout;
