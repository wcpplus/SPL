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
 * L3-⑩ 事业单位（01 号套，德能勤绩廉多主体测评）：数据提取单元+四档等次。
 * 年度四档 优秀[90,∞)/合格[75,90)/基本合格[60,75)/不合格[0,60)；
 * 德/能/勤/绩/廉 五评价组 20×5；德组三单元（本人+主管+民主测评360组匿名），
 * 绩组含数据提取单元（服务对象满意度，来源注记）；选项型四档指标；校验零错误。
 */
test.describe('L3 事业单位德能勤绩廉真实录入', () => {
  const name = '事业单位年度_L3';
  const prokey = 'l3_inst';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('五维组+多主体含数据提取，校验零错误', async ({ page }) => {
    const opts = [
      { label: '好', value: 'opt_aaaaaaaa', score: 100 },
      { label: '较好', value: 'opt_bbbbbbbb', score: 85 },
      { label: '一般', value: 'opt_cccccccc', score: 70 },
      { label: '差', value: 'opt_dddddddd', score: 40 },
    ];
    const dims: [string, string][] = [
      ['de', '德_L3'], ['neng', '能_L3'], ['qin', '勤_L3'],
      ['ji', '绩_L3'], ['lian', '廉_L3'],
    ];
    for (const [key, dim] of dims) {
      await seedIndicator(page, {
        indkey: 'l3_inst_' + key,
        name: PREFIX ? dim : dim,
        values: [{ valuekey: 'vc', name: '评议', valuetype: '11', scale: 2, options: opts }],
      });
    }

    //建项目（年度四档线）并进设计页
    await createProject(page, {
      name, prokey, cycleLabel: '年度',
      grades: [
        { name: '优秀', min: 90 },
        { name: '合格', min: 75, max: 90 },
        { name: '基本合格', min: 60, max: 75 },
        { name: '不合格', max: 60 },
      ],
    });

    //项目级360评价人组（德组民主测评单元引用）
    await openRaterGroups(page);
    await createRaterGroup(page, { name: '民主测评组_L3' });
    await closeRaterGroups(page);

    //德组：本人+主管+民主测评（360组匿名）；绩组：主管+服务对象（数据提取）
    const groupCfg: Record<string, { units: Parameters<typeof addUnit>[1][] }> = {
      '德': [{ name: '本人自评', key: 'u_de_self', weight: 20, typeLabel: '本人' },
        { name: '主管领导评', key: 'u_de_mgr', weight: 40, typeLabel: '直属上级' },
        {
          name: '民主测评', key: 'u_de_demo', weight: 40, typeLabel: '360评价组',
          raterGroupName: '民主测评组_L3', anonymous: true,
          aggrLabel: '去极值平均', trimN: 1, failsafeLabel: '跳过该单元',
        }],
      '绩': [{ name: '主管评', key: 'u_ji_mgr', weight: 70, typeLabel: '直属上级' },
        {
          name: '服务对象满意度', key: 'u_ji_ext', weight: 30, typeLabel: '数据提取',
          sourceName: '办事群众满意度问卷', failsafeLabel: '跳过该单元',
        }],
    };
    for (const [key, dim] of dims) {
      const gname = dim.replace('_L3', '');
      await selectTreeNode(page, '总分');
      await addEvalGroup(page, gname, 'g_' + key);
      await selectTreeNode(page, gname);
      await setPanelWeight(page, 20);
      const units = groupCfg[gname]
        ?? [{ name: '主管评', key: 'u_' + key, weight: 100, typeLabel: '直属上级' }];
      for (const u of units) {
        await addUnit(page, u);
      }
      await attachIndicator(page, PREFIX + dim);
      await setGitemWeight(page, PREFIX + dim, 100);
    }

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
