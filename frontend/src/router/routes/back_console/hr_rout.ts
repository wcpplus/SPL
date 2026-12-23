/**name必须等于component 必须等于组件名（注意大小写）*/
const hr_rout = [
  {
    path: "hrsetting",
    name: "hrsetting_page",
    component: () =>
      import("@/views/back_console/hr/hrsetting/hrsetting_page.vue"),
    meta: { title: "职岗定义" },
  },
  {
    path: "hrposition",
    name: "hrposition_page",
    component: () =>
      import("@/views/back_console/hr/hrposition/hrposition_page.vue"),
    meta: { title: "岗位管理" },
  },
  {
    path: "hremproster",
    name: "hremproster_page",
    component: () =>
      import("@/views/back_console/hr/hremproster/hremproster_page.vue"),
    meta: { title: "员工管理" },
  },
  {
    path: "hrcontract",
    name: "hrcontract_page",
    component: () =>
      import("@/views/back_console/hr/hrcontract/hrcontract_page.vue"),
    meta: { title: "合同台账" },
  },
  {
    path: "hrcheckinrecord",
    name: "hrcheckinrecord_page",
    component: () =>
      import("@/views/back_console/hr/hrcheckinrecord/hrcheckinrecord_page.vue"),
    meta: { title: "考勤查询" },
  },
];
export default hr_rout;
