/**name必须等于component 必须等于组件名（注意大小写）*/
const home = [
  {
    path: "/aimin",
    name: "ai_min_page",
    component: () => import("@/views/web_page/ai/ai_min_page.vue"),
    meta: { title: "智能问答" },
  },
  {
    path: "/knowview/:id",
    name: "know_view_page",
    component: () => import("@/views/web_page/know/know_view_page.vue"),
    meta: { title: "知识浏览" },
  },
  {
    path: "/share/:id",
    name: "know_share_page",
    component: () => import("@/views/web_page/know/know_share_page.vue"),
    meta: { title: "知识分享" },
  },
];
export default home;
