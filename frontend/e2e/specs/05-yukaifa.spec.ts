import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, addRefGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight,
  runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑤ 渝开发（10 号套，定义期高表达套）：引用组+指定人/职务单元+五档等次。
 * 年度·五档（优异/优秀/称职/基本称职/不称职，分数线 80/60）+申诉期 5；
 * 总分 → 引用组"部门年度目标"(70，取最近实例) + 评价组"领导评分"(30)；
 * 领导评分组三单元：分管领导(上级职务)+总经理/董事长(指定人)；校验零错误。
 */
test.describe('L3 渝开发负责人真实录入', () => {
  const name = '渝开发负责人_L3';
  const prokey = 'l3_yk';
  const deptName = '部门年度目标_L3';
  const deptKey = 'l3_yk_dept';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('引用组+职务与指定人单元+五档等次，校验零错误', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'l3_yk_dept_ind', name: '部门目标达成_L3',
      values: [{ valuekey: 'vn', name: '达成率', valuetype: '3', scale: 2 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_yk_score', name: '领导综合评分_L3',
      values: [{ valuekey: 'vn', name: '评分', valuetype: '3', scale: 1 }],
    });

    //被引项目：部门年度目标（定档须配档线，否则默认空档线提交被拦）
    await createProject(page, {
      name: deptName, prokey: deptKey, cycleLabel: '年度',
      grades: [{ min: 80 }, { max: 80 }],
    });
    await addEvalGroup(page, '部门业绩', 'g_dept');
    await selectTreeNode(page, '部门业绩');
    await setPanelWeight(page, 100);
    await addUnit(page, { name: '组织评', key: 'u_dept', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '部门目标达成_L3');
    await setGitemWeight(page, PREFIX + '部门目标达成_L3', 100);
    await page.goto('/system/perfproject');

    //主项目：年度五档+申诉期 5，进设计页
    await createProject(page, {
      name, prokey, cycleLabel: '年度', appealDays: 5,
      grades: [
        { name: '优异', min: 90 },
        { name: '优秀', min: 80, max: 90 },
        { name: '称职', min: 70, max: 80 },
        { name: '基本称职', min: 60, max: 70 },
        { key: 'E', name: '不称职', max: 60 },
      ],
    });

    //引用组：部门年度目标 70（取最近完成实例；行权重=100 合计口径）
    await addRefGroup(page, '部门年度目标', 'g_refdept', {
      refProjectName: PREFIX + deptName,
      weight: 100,
      aggrLabel: '取最近（取最近一个完成实例）',
    });
    await selectTreeNode(page, '部门年度目标');
    await setPanelWeight(page, 70);

    //评价组：领导评分 30，三单元（职务+指定人×2）
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '领导评分', 'g_lead');
    await selectTreeNode(page, '领导评分');
    await setPanelWeight(page, 30);
    await addUnit(page, {
      name: '分管领导', key: 'u_fg', weight: 34, typeLabel: '上级职务', pickFirstDuty: true,
    });
    await addUnit(page, {
      name: '总经理', key: 'u_gm', weight: 33, typeLabel: '指定人', pickUsers: ['user001'],
    });
    await addUnit(page, {
      name: '董事长', key: 'u_chair', weight: 33, typeLabel: '指定人', pickUsers: ['user002'],
    });
    await attachIndicator(page, PREFIX + '领导综合评分_L3');
    await setGitemWeight(page, PREFIX + '领导综合评分_L3', 100);

    await runValidation(page);
    const summary = await validationSummary(page);
    expect(summary).toContain('未发现错误');
  });
});
