/**name必须等于component 必须等于组件名（注意大小写）*/
const social_rout = [
  {
    path: "socialinfo",
    name: "socialinfo_page",
    component: () =>
      import("@/views/back_console/social/socialinfo/socialinfo_page.vue"),
    meta: { title: "社交信息" },
  },
  {
    path: "socialcomment",
    name: "socialcomment_page",
    component: () =>
      import("@/views/back_console/social/socialcomment/socialcomment_page.vue"),
    meta: { title: "评论管理" },
  },
  {
    path: "socialshare",
    name: "socialshare_page",
    component: () =>
      import("@/views/back_console/social/socialshare/socialshare_page.vue"),
    meta: { title: "链接分享" },
  },
  {
    path: "usermessage",
    name: "usermessage_page",
    component: () =>
      import("@/views/back_console/social/usermessage/usermessage_page.vue"),
    meta: { title: "用户消息" },
  },
  {
    path: "socialjoin",
    name: "socialjoin_page",
    component: () =>
      import("@/views/back_console/social/socialjoin/socialjoin_page.vue"),
    meta: { title: "用户收藏" },
  },
];
export default social_rout;
