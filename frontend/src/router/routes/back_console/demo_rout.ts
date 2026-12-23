/**name必须等于component 必须等于组件名（注意大小写）*/
const demo_rout = [
  {
    path: "demotask",
    name: "demotask_page",
    component: () =>
      import("@/views/back_console/demo/demotask/demotask_page.vue"),
    meta: { title: "演示任务" },
  },
  {
    path: "demotype",
    name: "demotype_page",
    component: () =>
      import("@/views/back_console/demo/demotype/demotype_page.vue"),
    meta: { title: "演示分类" },
  },
];
export default demo_rout;
