/**name必须等于component 必须等于组件名（注意大小写）*/
const flowcenter_rout = [
  {
    path: "flowcenter/flowstart",
    name: "flowstart_page",
    component: () =>
      import("@/views/flowcenter/flowstart/flowstart_page.vue"),
    meta: { title: "发起中心" },
  },
  {
    path: "flowcenter/flowtask",
    name: "flowtask_page",
    component: () =>
      import("@/views/flowcenter/flowtask/flowtask_page.vue"),
    meta: { title: "待办中心" },
  },
  {
    path: "flowcenter/flowmine",
    name: "flowmine_page",
    component: () =>
      import("@/views/flowcenter/flowmine/flowmine_page.vue"),
    meta: { title: "我发起的" },
  },
  {
    path: "flowcenter/flowdone",
    name: "flowdone_page",
    component: () =>
      import("@/views/flowcenter/flowdone/flowdone_page.vue"),
    meta: { title: "我已办的" },
  },
  {
    path: "flowcenter/flowinstance",
    name: "flowinstance_page",
    component: () =>
      import("@/views/flowcenter/flowinstance/flowinstance_page.vue"),
    meta: { title: "实例管理" },
  },
];
export default flowcenter_rout;
