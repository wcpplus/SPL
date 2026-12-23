/**name必须等于component 必须等于组件名（注意大小写）*/
const tools_rout = [
  {
    path: "devtools",
    name: "tools_page",
    component: () => import("@/views/back_console/tools/tools_page.vue"),
    meta: { title: "配置导出" },
  },
];
export default tools_rout;
