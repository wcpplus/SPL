import system_rout from "./back_console/system_rout";
import wdap_rout from "./back_console/wdap_rout";
import know_rout from "./back_console/know_rout";
import llm_rout from "./back_console/llm_rout";
import social_rout from "./back_console/social_rout";
import web_know_rout from "./web/know_rout";
import login_rout from "./web/login_rout";
import aiflow_rout from "./back_console/aiflow_rout";
import demo_rout from "./back_console/demo_rout";
import hr_rout from "./back_console/hr_rout";
import flowcenter_rout from "./back_console/flowcenter_rout";
import tools_rout from "./back_console/tools_rout";
import perf_rout from "./back_console/perf_rout";
/**name必须等于component */
const home_rout = [
  {
    path: "/",
    meta: { title: "根目录" },
    component: { template: "<div></div>" },
  },
  {
    path: "/home",
    name: "PortalMobilePage",
    component: () => import("@/views/web_page/portal/portal_mobile_page.vue"),
    meta: { title: "SPL 人力资源门户" },
  },
  {
    path: "/info",
    name: "PortalInfosPage",
    component: () => import("@/views/web_page/portal/portal_infos_page.vue"),
    meta: { title: "SPL 人力资源门户" },
  },
  {
    path: "/system",
    redirect: "/system/home",
    name: "frame_page",
    component: () => import("@/views/frame/frame_page.vue"),
    children: [
      ...system_rout,
      ...wdap_rout,
      ...know_rout,
      ...llm_rout,
      ...social_rout,
      ...aiflow_rout, //智能应用
      ...demo_rout, //演示样例（单表维护规范验证）
      ...hr_rout, //HR 岗位职级主数据
      ...flowcenter_rout, //流程中心（发起/待办/我发起的）
      ...tools_rout, //配置导出（初始化SQL导出等）
      ...perf_rout, //绩效管理（目标管理/指标库，第二期）
    ],
    meta: { title: "框架" },
  },
  ...login_rout, //登录相关页面（本地登录/sso/企微OAuth/扫码）
  ...web_know_rout, //前台知识页面
];
export default home_rout;
