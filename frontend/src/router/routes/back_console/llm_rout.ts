//import llmclient_page from "@/views/back_console/llm/llmclient/llmclient_page.vue";
/**name必须等于component 必须等于组件名（注意大小写）*/
const client_rout = [
  {
    path: "llmclient",
    name: "llmclient_page",
    component: () => import("@/views/back_console/llm/llmclient/llmclient_page.vue"),
    meta: { title: "模型接口管理" },
  },
];
export default client_rout;
