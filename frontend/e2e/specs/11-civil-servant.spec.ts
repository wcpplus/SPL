import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight,
  runValidation, validationSummary,
  openRaterGroups, createRaterGroup, closeRaterGroups,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑪ 公务员（02 号套，同构差异版）：等次称谓差异+公示天数。
 * 年度四档 优秀/称职/基本称职/不称职 + 公示 5 个工作日；
 * 德能勤绩廉五组（简化每组单主管单元）+ 民主测评360组（领导职务必评）；
 * 校验零错误。（跨年累计触发=F7、评优资格=P4，均不在定义期）
 */
test.describe('L3 公务员年度考核真实录入', () => {
  const name = '公务员年度_L3';
  const prokey = 'l3_civil';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('五维组+称职等次+公示期，校验零错误', async ({ page }) => {
    const opts = [
      { label: '好', value: 'opt_aaaaaaaa', score: 100 },
      { label: '较好', value: 'opt_bbbbbbbb', score: 85 },
      { label: '一般', value: 'opt_cccccccc', score: 70 },
      { label: '差', value: 'opt_dddddddd', score: 40 },
    ];
    const dims: [string, string][] = [
      ['de', '德'], ['neng', '能'], ['qin', '勤'], ['ji', '绩'], ['lian', '廉'],
    ];
    for (const [key, dim] of dims) {
      await seedIndicator(page, {
        indkey: 'l3_civil_' + key,
        name: dim + '_L3',
        values: [{ valuekey: 'vc', name: '评议', valuetype: '11', scale: 2, options: opts }],
      });
    }

    //建项目（年度四档线+申诉期 5）并进设计页
    await createProject(page, {
      name, prokey, cycleLabel: '年度', appealDays: 5,
      grades: [
        { name: '优秀', min: 90 },
        { name: '称职', min: 75, max: 90 },
        { name: '基本称职', min: 60, max: 75 },
        { name: '不称职', max: 60 },
      ],
    });

    //项目级360评价人组（绩组民主测评单元引用）
    await openRaterGroups(page);
    await createRaterGroup(page, { name: '民主测评组_L3' });
    await closeRaterGroups(page);

    for (const [key, dim] of dims) {
      await selectTreeNode(page, '总分');
      await addEvalGroup(page, dim, 'g_' + key);
      await selectTreeNode(page, dim);
      await setPanelWeight(page, 20);
      //绩组加民主测评（360组匿名表达）
      if (key === 'ji') {
        await addUnit(page, {
          name: '民主测评', key: 'u_ji_demo', weight: 30, typeLabel: '360评价组',
          raterGroupName: '民主测评组_L3', anonymous: true,
          aggrLabel: '去极值平均', trimN: 1, failsafeLabel: '跳过该单元',
        });
        await addUnit(page, { name: '主管评', key: 'u_ji_mgr', weight: 70, typeLabel: '直属上级' });
      } else {
        await addUnit(page, { name: '主管评', key: 'u_' + key, weight: 100, typeLabel: '直属上级' });
      }
      await attachIndicator(page, PREFIX + dim + '_L3');
      await setGitemWeight(page, PREFIX + dim + '_L3', 100);
    }

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
