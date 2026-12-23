import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight, addUnit,
  attachIndicator, setGitemWeight, setGitemTarget, setGitemVeto,
  runValidation, validationSummary,
  openResultRuleWin, closeResultRuleWin, addResultRule, resultRuleCount,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-② 销售年度 KPI（L2-① 样板同套双路互证）：常规 KPI 全链路+加减分+档线。
 * 年度·定档（A[80,∞)/D[0,80) 首尾衔接）；根→业绩(70，自评20+领导80两单元)+素质(30)；
 * 业绩组 4 数字指标各 25（第一个带三级目标 60/80/100）；
 * 素质组 BARS(50)+重大投诉(50，投诉成立→总分置 0 跨级加减分)；校验零错误。
 */
test.describe('L3 销售年度 KPI 真实录入', () => {
  const name = '销售年度KPI_L3';
  const prokey = 'l3_sales';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('双组四指标+三级目标+投诉否决+两档等次+F7结果规则2条，校验零错误', async ({ page }) => {
    //指标库预置（API）：4 数字 + BARS 五档 + 重大投诉两档
    const bars = [
      { label: '1分', value: 'opt_aaaaaaaa', score: 1 },
      { label: '2分', value: 'opt_bbbbbbbb', score: 2 },
      { label: '3分', value: 'opt_cccccccc', score: 3 },
      { label: '4分', value: 'opt_dddddddd', score: 4 },
      { label: '5分', value: 'opt_eeeeeeee', score: 5 },
    ];
    await seedIndicator(page, {
      indkey: 'l3_sales_amt', name: '销售额达成_L3',
      values: [{ valuekey: 'vn', name: '达成值', valuetype: '3', scale: 2 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_sales_new', name: '新客户开发_L3',
      values: [{ valuekey: 'vn', name: '开发数', valuetype: '3', scale: 0 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_sales_back', name: '回款率_L3',
      values: [{ valuekey: 'vn', name: '回款率', valuetype: '3', scale: 0 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_sales_cost', name: '销售费用控制_L3',
      values: [{ valuekey: 'vn', name: '费用额', valuetype: '3', scale: 0 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_sales_bars', name: '服务行为锚定_L3',
      values: [{ valuekey: 'vc', name: '评级', valuetype: '11', scale: 2, options: bars }],
    });
    await seedIndicator(page, {
      indkey: 'l3_complaint', name: '重大投诉_L3',
      values: [{
        valuekey: 'vc', name: '是否成立', valuetype: '11', scale: 2,
        options: [
          { label: '投诉成立', value: 'opt_aaaaaaaa', score: 0 },
          { label: '无', value: 'opt_bbbbbbbb', score: 100 },
        ],
      }],
    });

    //建项目（年度·定档 A/D 两档线）并进设计页
    await createProject(page, {
      name, prokey, cycleLabel: '年度',
      grades: [{ min: 80 }, { max: 80 }],
    });

    //业绩考核组（70）：自评 20 + 直属领导 80，4 数字指标各 25（第一个三级目标）
    await addEvalGroup(page, '业绩考核', 'g_perf');
    await selectTreeNode(page, '业绩考核');
    await setPanelWeight(page, 70);
    await addUnit(page, { name: '自评', key: 'u_self', weight: 20, typeLabel: '本人' });
    await addUnit(page, { name: '直属领导评', key: 'u_mgr', weight: 80, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '销售额达成_L3');
    await setGitemWeight(page, PREFIX + '销售额达成_L3', 25);
    await setGitemTarget(page, PREFIX + '销售额达成_L3', '达成值',
      { base: 60, target: 80, stretch: 100 });
    await attachIndicator(page, PREFIX + '新客户开发_L3');
    await setGitemWeight(page, PREFIX + '新客户开发_L3', 25);
    await attachIndicator(page, PREFIX + '回款率_L3');
    await setGitemWeight(page, PREFIX + '回款率_L3', 25);
    await attachIndicator(page, PREFIX + '销售费用控制_L3');
    await setGitemWeight(page, PREFIX + '销售费用控制_L3', 25);

    //回根组再建素质评价组（30）：领导单评 + BARS(50) + 重大投诉(50，置总分 0)
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '素质评价', 'g_qual');
    await selectTreeNode(page, '素质评价');
    await setPanelWeight(page, 30);
    await addUnit(page, { name: '领导评', key: 'u_qmgr', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '服务行为锚定_L3');
    await setGitemWeight(page, PREFIX + '服务行为锚定_L3', 50);
    await attachIndicator(page, PREFIX + '重大投诉_L3');
    await setGitemWeight(page, PREFIX + '重大投诉_L3', 50);
    await setGitemVeto(page, PREFIX + '重大投诉_L3', {
      valueName: '是否成立',
      optLabel: '投诉成立',
      scopeText: '总分（总分）',
      value: 0,
    });

    //F7 结果规则：设计页头部「结果规则」窗直配两条（即时落库，R34 起不必退出设计页）
    await openResultRuleWin(page);

    //规则①：D 当次→系统·预发送通知（零参数事件，验证"无可配置参数"分支）
    await addResultRule(page, {
      grade: 'D', triggerLabel: '当次',
      eventGroup: '系统与知识库', eventObject: '系统', eventAction: '预发送通知',
    });
    //规则②：D 连续 2 次→用户·调岗（带 TEXT 参数，验证参数表单与持久化）
    await addResultRule(page, {
      grade: 'D', triggerLabel: '连续 N 次', num: 2,
      eventGroup: '员工与组织', eventObject: '用户', eventAction: '调岗',
      params: [{ label: '员工姓名', value: '被考核人（P5 运行期注入示例）' }],
    });
    await expect.poll(() => resultRuleCount(page)).toBe(2);
    await closeResultRuleWin(page);

    //设计页内直接跑发布前校验：规则通过 E8（零错误）
    await runValidation(page);
    const summary = await validationSummary(page);
    expect(summary).toContain('未发现错误');
  });
});
